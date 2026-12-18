package io.github.dp3510.core.registry;
// java
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
// mvn
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
// core
// sdk
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.RegistryBootstrapModule;
import io.github.dp3510.core.interfaces.logging.LxLogInterceptorInt;
import io.github.dp3510.core.interfaces.registry.LxRegistryInt;
import io.github.dp3510.core.interfaces.registry.LxRegistryManagerInt;
import io.github.dp3510.core.interfaces.registry.RegistryLockState;
import io.github.dp3510.core.interfaces.security.LxTokenInt;
import io.github.dp3510.core.interfaces.security.LxTokenScopeInt;
import io.github.dp3510.core.interfaces.security.LxTokenSecretInt;
import io.github.dp3510.core.interfaces.security.SecurityOperationKind;
import io.github.dp3510.core.interfaces.security.SecurityTokenState;
import io.github.dp3510.core.tools.debugging.LogEvent;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

import static org.junit.jupiter.api.Assertions.*;

// ur-18: deterministic concurrency evidence for the registry level of
// research/concurrency-model.md — parallel lock/unlock transitions, root
// UNLOCK privilege contention, mutateUnlocked atomicity under real
// interleavings, lazy consumer-store self-registration races, the
// root-unregister lockIfUnlocked TOCTOU closure and exactly-once
// registry-operation events under parallel mutations.
//
// every scenario is orchestrated with CountDownLatch start gates and
// bounded joins — no sleeps; assertions are on exact per-call outcomes
// or on the documented end-state space (concurrency-model.md section 11
// accepted edges are never asserted against)
@Tag("concurrency")
public class RegistryConcurrencyTest {

    @BeforeEach
    public void resetSharedState() {
        ModuleManager.resetForTests();
    }

    @AfterEach
    public void restoreSharedState() {
        ModuleManager.resetForTests();
    }

    @Test
    public void testParallelRootUnlockPrivilegeContention() throws Exception {
        // every UNLOCK call on a root registry is privileged and
        // idempotent: valid-token calls are WARNING successes, no-arg and
        // foreign-token calls are WARNING rejections — each outcome is
        // independent of the interleaving, so the per-group counters are
        // exact
        final RegistryModule root = new RegistryModule("ur18-root", true, RegistryLockState.LOCKED);
        final LxTokenInt token = RegistryTokenAuthorizationTest.issueRegistryToken("ur18-root");
        final LxTokenInt foreignToken = RegistryTokenAuthorizationTest.issueRegistryToken("foreign-registry");
        assertNotNull(token);
        assertNotNull(foreignToken);

        final int contendersPerGroup = 6;
        final CountDownLatch start = new CountDownLatch(1);
        final AtomicInteger tokenApplied = new AtomicInteger(0);
        final AtomicInteger tokenUnexpected = new AtomicInteger(0);
        final AtomicInteger noArgRejected = new AtomicInteger(0);
        final AtomicInteger noArgUnexpected = new AtomicInteger(0);
        final AtomicInteger foreignRejected = new AtomicInteger(0);
        final AtomicInteger foreignUnexpected = new AtomicInteger(0);

        Thread[] threads = new Thread[contendersPerGroup * 3];
        for (int t = 0; t < threads.length; t++) {
            final int group = t % 3;
            threads[t] = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        start.await();

                        ProcessingResult<RegistryLockState> result;
                        if (group == 0)
                            result = root.requestUnlock(token);
                        else if (group == 1)
                            result = root.requestUnlock();
                        else
                            result = root.requestUnlock(foreignToken);

                        if (result.getSuccess()) {
                            if (group == 0)
                                tokenApplied.incrementAndGet();
                            else if (group == 1)
                                noArgUnexpected.incrementAndGet();
                            else
                                foreignUnexpected.incrementAndGet();
                        }
                        else if (result.getLogStatus() == LogStatus.WARNING) {
                            if (group == 1)
                                noArgRejected.incrementAndGet();
                            else if (group == 2)
                                foreignRejected.incrementAndGet();
                            else
                                tokenUnexpected.incrementAndGet();
                        }
                        else if (group == 0)
                            tokenUnexpected.incrementAndGet();
                        else if (group == 1)
                            noArgUnexpected.incrementAndGet();
                        else
                            foreignUnexpected.incrementAndGet();
                    }
                    catch (Exception ignored) {

                    }
                }
            });
            threads[t].start();
        }

        start.countDown();
        for (int t = 0; t < threads.length; t++) {
            threads[t].join(TimeUnit.SECONDS.toMillis(60));
            assertFalse(threads[t].isAlive(), "Thread [" + t + "] did not finish.");
        }

        assertEquals(contendersPerGroup, tokenApplied.get(), "Every valid-token UNLOCK must succeed (idempotent).");
        assertEquals(0, tokenUnexpected.get(), "No valid-token UNLOCK may be rejected.");
        assertEquals(contendersPerGroup, noArgRejected.get(), "Every no-arg root UNLOCK must be WARNING-rejected.");
        assertEquals(0, noArgUnexpected.get());
        assertEquals(contendersPerGroup, foreignRejected.get(), "Every foreign-token root UNLOCK must be WARNING-rejected.");
        assertEquals(0, foreignUnexpected.get());

        // all successful transitions target UNLOCKED, so the end state is
        // deterministic regardless of the interleaving
        assertEquals(RegistryLockState.UNLOCKED, root.getLockState());

        assertTrue(root.requestLock().getSuccess());
        assertEquals(RegistryLockState.LOCKED, root.getLockState());
        assertFalse(root.register("owner", "key", "value").getSuccess());
    }

    @Test
    public void testParallelNonRootTransitionsAndMutations() throws Exception {
        // non-root registries keep the unprivileged transition contract:
        // parallel lockers/unlockers always succeed (idempotent) and
        // parallel mutations may only fail via the WARNING LOCKED gate —
        // never with ERROR/EXCEPTION
        final RegistryModule registry = new RegistryModule("ur18-nonroot", false, RegistryLockState.LOCKED);

        final int lockers = 4;
        final int unlockers = 4;
        final int mutators = 4;
        final int iterations = 40;
        final int togglers = 1;

        final CountDownLatch start = new CountDownLatch(1);
        final AtomicInteger transitionFailures = new AtomicInteger(0);
        final AtomicInteger applied = new AtomicInteger(0);
        final AtomicInteger rejectedLocked = new AtomicInteger(0);
        final AtomicInteger unexpected = new AtomicInteger(0);
        final AtomicInteger mutationAttempts = new AtomicInteger(0);

        int threadCount = lockers + unlockers + mutators + togglers;
        Thread[] threads = new Thread[threadCount];
        for (int t = 0; t < threads.length; t++) {
            final int role = t;
            threads[t] = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        start.await();

                        if (role < lockers) {
                            for (int i = 0; i < iterations; i++)
                                if (!registry.requestLock().getSuccess())
                                    transitionFailures.incrementAndGet();
                            return;
                        }

                        if (role < lockers + unlockers) {
                            for (int i = 0; i < iterations; i++)
                                if (!registry.requestUnlock().getSuccess())
                                    transitionFailures.incrementAndGet();
                            return;
                        }

                        if (role == threadCount - 1) {
                            // dedicated toggler keeps flipping the gate so
                            // mutators observe both LOCKED and UNLOCKED
                            for (int i = 0; i < iterations * 4; i++) {
                                registry.requestLock();
                                registry.requestUnlock();
                            }
                            return;
                        }

                        for (int i = 0; i < iterations; i++) {
                            ProcessingResult<Boolean> mutation;
                            if (i % 2 == 0)
                                mutation = registry.register("owner-" + role, "key-" + role + "-" + i, "value-" + i);
                            else
                                mutation = registry.replace("owner-" + role, "shared-key", "shared-" + role + "-" + i);

                            mutationAttempts.incrementAndGet();

                            if (mutation.getSuccess())
                                applied.incrementAndGet();
                            else if (mutation.getLogStatus() == LogStatus.WARNING)
                                rejectedLocked.incrementAndGet();
                            else
                                unexpected.incrementAndGet();
                        }
                    }
                    catch (Exception ignored) {

                    }
                }
            });
            threads[t].start();
        }

        start.countDown();
        for (int t = 0; t < threads.length; t++) {
            threads[t].join(TimeUnit.SECONDS.toMillis(60));
            assertFalse(threads[t].isAlive(), "Thread [" + t + "] did not finish.");
        }

        assertEquals(0, transitionFailures.get(), "Idempotent lock transitions must never fail.");
        assertEquals(0, unexpected.get(), "Mutations must only fail via the WARNING lock rejection.");
        assertEquals(mutationAttempts.get(), applied.get() + rejectedLocked.get());
        assertTrue(applied.get() + rejectedLocked.get() > 0, "The contention run must have executed mutations.");

        // normalize the gate and prove the shared keyed entry is coherent.
        // the concurrent replaces race the LOCKED windows, so whether any
        // of them landed is scheduler-dependent — a deterministic probe
        // replace proves entry coherence without the flaky precondition
        assertTrue(registry.requestUnlock().getSuccess());
        assertTrue(registry.replace("owner", "shared-key", "probe").getSuccess());
        assertEquals("probe", registry.get("shared-key"));
        assertTrue(registry.exists("shared-key"));

        assertTrue(registry.requestLock().getSuccess());
        assertFalse(registry.register("owner", "late", "v").getSuccess());
    }

    @Test
    public void testConcurrentMutateUnlockedBatchesAreAllOrNothing() throws Exception {
        // the atomic UNLOCK -> ops -> restore window is unobservable:
        // while batches hold MUTATION_LOCK a contender can only ever see
        // the restored LOCKED state, so EVERY contender mutation is
        // WARNING-rejected and getLockState never reports UNLOCKED
        final RegistryModule registry = new RegistryModule("ur18-batches", false, RegistryLockState.LOCKED);

        final int batchThreads = 4;
        final int opsPerBatch = 25;
        final int contenderAttempts = 300;

        final CountDownLatch start = new CountDownLatch(1);
        final AtomicInteger batchApplied = new AtomicInteger(0);
        final AtomicInteger batchUnexpected = new AtomicInteger(0);
        final AtomicInteger contenderApplied = new AtomicInteger(0);
        final AtomicInteger contenderRejected = new AtomicInteger(0);
        final AtomicInteger contenderUnexpected = new AtomicInteger(0);
        final AtomicInteger unlockedObserved = new AtomicInteger(0);

        Thread[] threads = new Thread[batchThreads + 1];
        for (int t = 0; t < batchThreads; t++) {
            final int batchIndex = t;
            threads[t] = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        start.await();

                        RegistryMutationBatch batch = new RegistryMutationBatch();
                        for (int i = 0; i < opsPerBatch; i++)
                            batch.addKeyedRegister("owner-" + batchIndex, "b" + batchIndex + "-k" + i, "b" + batchIndex + "-v" + i);

                        ProcessingResult<Boolean> applied = registry.mutateUnlocked(null, batch);
                        if (applied.getSuccess())
                            batchApplied.incrementAndGet();
                        else
                            batchUnexpected.incrementAndGet();
                    }
                    catch (Exception ignored) {

                    }
                }
            });
            threads[t].start();
        }

        threads[batchThreads] = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    start.await();

                    for (int i = 0; i < contenderAttempts; i++) {
                        if (registry.getLockState() == RegistryLockState.UNLOCKED)
                            unlockedObserved.incrementAndGet();

                        ProcessingResult<Boolean> mutation = registry.register("intruder", "contender-" + i, "v");
                        if (mutation.getSuccess())
                            contenderApplied.incrementAndGet();
                        else if (mutation.getLogStatus() == LogStatus.WARNING)
                            contenderRejected.incrementAndGet();
                        else
                            contenderUnexpected.incrementAndGet();
                    }
                }
                catch (Exception ignored) {

                }
            }
        });
        threads[batchThreads].start();

        start.countDown();
        for (int t = 0; t < threads.length; t++) {
            threads[t].join(TimeUnit.SECONDS.toMillis(60));
            assertFalse(threads[t].isAlive(), "Thread [" + t + "] did not finish.");
        }

        assertEquals(batchThreads, batchApplied.get(), "Every disjoint batch must apply atomically.");
        assertEquals(0, batchUnexpected.get());

        for (int b = 0; b < batchThreads; b++) {
            for (int i = 0; i < opsPerBatch; i++)
                assertEquals("b" + b + "-v" + i, registry.get("b" + b + "-k" + i), "Batch entry [b" + b + "-k" + i + "] is missing or torn.");
        }

        assertEquals(RegistryLockState.LOCKED, registry.getLockState(), "The prior LOCKED state must be restored after every batch.");
        assertEquals(0, contenderApplied.get(), "No mutation may land inside or between the atomic windows.");
        assertEquals(0, contenderUnexpected.get());
        assertEquals(contenderAttempts, contenderRejected.get(), "Every contender mutation must hit the restored LOCKED gate.");
        assertEquals(0, unlockedObserved.get(), "No observer may see the registry UNLOCKED during a batch.");
    }

    @Test
    public void testConcurrentMutateUnlockedAndLockTransitions() throws Exception {
        // mutateUnlocked batches racing plain requestLock calls: every
        // participant preserves or re-asserts LOCKED, so the end state is
        // deterministically LOCKED and every batch op must be present
        final RegistryModule registry = new RegistryModule("ur18-mix", false, RegistryLockState.LOCKED);

        final int batchThreads = 2;
        final int opsPerBatch = 15;
        final int lockers = 3;

        final CountDownLatch start = new CountDownLatch(1);
        final AtomicInteger batchApplied = new AtomicInteger(0);
        final AtomicInteger batchUnexpected = new AtomicInteger(0);
        final AtomicInteger lockFailures = new AtomicInteger(0);

        Thread[] threads = new Thread[batchThreads + lockers];
        for (int t = 0; t < batchThreads; t++) {
            final int batchIndex = t;
            threads[t] = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        start.await();

                        RegistryMutationBatch batch = new RegistryMutationBatch();
                        for (int i = 0; i < opsPerBatch; i++)
                            batch.addKeyedRegister("owner-" + batchIndex, "m" + batchIndex + "-k" + i, "m" + batchIndex + "-v" + i);

                        ProcessingResult<Boolean> applied = registry.mutateUnlocked(null, batch);
                        if (applied.getSuccess())
                            batchApplied.incrementAndGet();
                        else
                            batchUnexpected.incrementAndGet();
                    }
                    catch (Exception ignored) {

                    }
                }
            });
            threads[t].start();
        }

        for (int t = batchThreads; t < threads.length; t++) {
            threads[t] = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        start.await();

                        for (int i = 0; i < 10; i++)
                            if (!registry.requestLock().getSuccess())
                                lockFailures.incrementAndGet();
                    }
                    catch (Exception ignored) {

                    }
                }
            });
            threads[t].start();
        }

        start.countDown();
        for (int t = 0; t < threads.length; t++) {
            threads[t].join(TimeUnit.SECONDS.toMillis(60));
            assertFalse(threads[t].isAlive(), "Thread [" + t + "] did not finish.");
        }

        assertEquals(batchThreads, batchApplied.get());
        assertEquals(0, batchUnexpected.get());
        assertEquals(0, lockFailures.get());

        for (int b = 0; b < batchThreads; b++) {
            for (int i = 0; i < opsPerBatch; i++)
                assertEquals("m" + b + "-v" + i, registry.get("m" + b + "-k" + i));
        }

        assertEquals(RegistryLockState.LOCKED, registry.getLockState());
        assertFalse(registry.register("owner", "late", "v").getSuccess());
    }

    @Test
    public void testRootUnregisterConsumesUnlockAtomically() throws Exception {
        // ur-04 TOCTOU closure under a real race: after bootstrap
        // COMPLETED the root-unregister gate consumes the UNLOCKED state
        // via lockIfUnlocked — either the unregister wins (registry
        // removed, root left LOCKED) or the concurrent requestLock wins
        // (unregister WARNING-rejected, registry kept). Both branches are
        // asserted; the root always ends LOCKED
        RegistryManagerModule manager = new RegistryManagerModule();
        RegistryModule root = new RegistryModule("ur18-mgr-root", true);
        assertTrue(manager.registerRegistry(root).getSuccess());
        assertTrue(manager.completeBootstrap().getSuccess(), "Phase flip must succeed while the root stays UNLOCKED.");
        assertEquals(RegistryLockState.UNLOCKED, root.getLockState());

        final CountDownLatch start = new CountDownLatch(1);
        final AtomicReference<ProcessingResult<Boolean>> unregisterOutcome = new AtomicReference<>();
        final AtomicReference<ProcessingResult<RegistryLockState>> lockOutcome = new AtomicReference<>();

        Thread unregisterThread = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    start.await();
                    unregisterOutcome.set(manager.unregisterRegistry("ur18-mgr-root"));
                }
                catch (Exception ignored) {

                }
            }
        });

        Thread lockThread = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    start.await();
                    lockOutcome.set(root.requestLock());
                }
                catch (Exception ignored) {

                }
            }
        });

        unregisterThread.start();
        lockThread.start();
        start.countDown();
        unregisterThread.join(TimeUnit.SECONDS.toMillis(60));
        lockThread.join(TimeUnit.SECONDS.toMillis(60));
        assertFalse(unregisterThread.isAlive());
        assertFalse(lockThread.isAlive());

        assertNotNull(unregisterOutcome.get(), "The unregister call must have produced a result.");
        assertNotNull(lockOutcome.get(), "The lock call must have produced a result.");
        assertTrue(lockOutcome.get().getSuccess(), "requestLock is idempotent and must always succeed.");

        if (unregisterOutcome.get().getSuccess()) {
            // the unregister consumed the UNLOCKED state atomically: the
            // registry is gone and the stale root reference is LOCKED
            assertNull(manager.getRegistry("ur18-mgr-root"));
        }
        else {
            // the lock landed first: the gate rejected the removal and
            // the registry is still registered
            assertEquals(LogStatus.WARNING, unregisterOutcome.get().getLogStatus());
            assertNotNull(manager.getRegistry("ur18-mgr-root"));
        }

        assertEquals(RegistryLockState.LOCKED, root.getLockState(), "A removed or gated root must never stay UNLOCKED.");
    }

    @Test
    public void testLazyConsumerStoreSelfRegistrationRace() throws Exception {
        // ur-07/ur-08 lazy self-registration: concurrent first-uses of
        // the same store serialize on the store-instance monitor — the
        // check+register pair cannot double-register, and a lost race
        // between DIFFERENT store instances with the same id degrades to
        // the manager's duplicate rejection, never to a wrong store
        assertTrue(new RegistryBootstrapModule().processing().getSuccess(), "The registry bootstrap phase must open.");

        LxRegistryManagerInt registryManager = ModuleManager.getRegistryManager();
        assertNotNull(registryManager);

        // same-instance race: every caller registers the identical store
        final RegistryModule sharedStore = new RegistryModule("ur18-shared-store", false);
        final int sameInstanceCallers = 8;
        final CountDownLatch sharedStart = new CountDownLatch(1);

        Thread[] sharedThreads = new Thread[sameInstanceCallers];
        for (int t = 0; t < sharedThreads.length; t++) {
            sharedThreads[t] = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        sharedStart.await();
                        ModuleManager.registerConsumerRegistryStore(sharedStore);
                    }
                    catch (Exception ignored) {

                    }
                }
            });
            sharedThreads[t].start();
        }

        sharedStart.countDown();
        for (int t = 0; t < sharedThreads.length; t++) {
            sharedThreads[t].join(TimeUnit.SECONDS.toMillis(60));
            assertFalse(sharedThreads[t].isAlive());
        }

        assertSame(sharedStore, registryManager.getRegistry("ur18-shared-store"), "The raced store must be registered exactly once.");

        // contested-id race: distinct store instances compete for one id
        final int racers = 8;
        final RegistryModule[] stores = new RegistryModule[racers];
        for (int i = 0; i < racers; i++)
            stores[i] = new RegistryModule("ur18-contested-store", false);

        final CountDownLatch contestedStart = new CountDownLatch(1);
        Thread[] contestedThreads = new Thread[racers];
        for (int t = 0; t < contestedThreads.length; t++) {
            final int index = t;
            contestedThreads[t] = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        contestedStart.await();
                        ModuleManager.registerConsumerRegistryStore(stores[index]);
                    }
                    catch (Exception ignored) {

                    }
                }
            });
            contestedThreads[t].start();
        }

        contestedStart.countDown();
        for (int t = 0; t < contestedThreads.length; t++) {
            contestedThreads[t].join(TimeUnit.SECONDS.toMillis(60));
            assertFalse(contestedThreads[t].isAlive());
        }

        LxRegistryInt winner = registryManager.getRegistry("ur18-contested-store");
        assertNotNull(winner, "Exactly one contested store must win the registration.");
        assertFalse(winner.isRoot(), "A consumer store must never carry the root flag.");

        int winnerCount = 0;
        for (int i = 0; i < racers; i++)
            if (stores[i] == winner)
                winnerCount++;

        assertEquals(1, winnerCount, "The registered store must be one of the raced instances — never a foreign object.");
    }

    @Test
    public void testRegistryOperationEventsExactlyOnceUnderParallelMutations() {
        // ur-13 exactly-once contract under real parallelism: every
        // mutation entry point emits ONE structured event through the
        // pipeline — N threads x M distinct keyed registers must produce
        // exactly N*M KEYED_REGISTER events for this registry id
        OperationEventCapture capture = new OperationEventCapture();
        assertTrue(LogOutputModule.getInstance().registerLogInterceptor(capture).getSuccess());

        try {
            final RegistryModule registry = new RegistryModule("ur18-events", false);

            final int threads = 6;
            final int registersPerThread = 25;
            final CountDownLatch start = new CountDownLatch(1);
            final AtomicInteger applied = new AtomicInteger(0);
            final AtomicInteger failed = new AtomicInteger(0);
            final AtomicInteger unexpected = new AtomicInteger(0);

            Thread[] workers = new Thread[threads];
            for (int t = 0; t < workers.length; t++) {
                final int threadIndex = t;
                workers[t] = new Thread(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            start.await();

                            for (int i = 0; i < registersPerThread; i++) {
                                ProcessingResult<Boolean> result = registry.register("owner-" + threadIndex, "k-" + threadIndex + "-" + i, "v-" + threadIndex + "-" + i);
                                if (result.getSuccess())
                                    applied.incrementAndGet();
                                else if (result.getLogStatus() == LogStatus.WARNING || result.getLogStatus() == LogStatus.ERROR)
                                    failed.incrementAndGet();
                                else
                                    unexpected.incrementAndGet();
                            }
                        }
                        catch (Exception ignored) {

                        }
                    }
                });
                workers[t].start();
            }

            start.countDown();
            for (int t = 0; t < workers.length; t++) {
                try {
                    workers[t].join(TimeUnit.SECONDS.toMillis(60));
                }
                catch (InterruptedException e) {
                    fail("Interrupted while waiting for worker [" + t + "].");
                }
                assertFalse(workers[t].isAlive(), "Worker [" + t + "] did not finish.");
            }

            int expected = threads * registersPerThread;
            assertEquals(expected, applied.get(), "Every distinct-key register must succeed.");
            assertEquals(0, failed.get());
            assertEquals(0, unexpected.get());

            List<RegistryOperationEvent> events = capture.fetchOperationEvents("ur18-events", RegistryOperationKind.KEYED_REGISTER);
            assertEquals(expected, events.size(), "Every mutation must emit exactly ONE structured operation event.");

            LinkedHashSet<String> entryIds = new LinkedHashSet<>();
            for (int i = 0; i < events.size(); i++) {
                RegistryOperationEvent event = events.get(i);
                assertTrue(event.isSuccess());
                assertEquals(LogStatus.INFO, event.getLogStatus());
                assertEquals("ur18-events", event.getRegistryId());
                entryIds.add(event.getEntryId());
            }
            assertEquals(expected, entryIds.size(), "Each emitted event must carry a distinct entry id — no duplicates, no drops.");
        }
        finally {
            LogOutputModule.getInstance().unregisterLogInterceptor(capture);
        }
    }

    @Test
    public void testForeignTokenScopeDoesNotSerializeMutateUnlocked() throws Exception {
        // final-sec-002: the WRITE applicability check is resolved BEFORE
        // MUTATION_LOCK (mirroring requestUnlock(token)) — a foreign
        // LxTokenScopeInt whose permits() blocks must not hold the
        // registry monitor. While the hostile SPI is parked a concurrent
        // valid-token batch on the SAME registry must complete, proving
        // the applicability read no longer serializes registry operations
        // on foreign code; the blocked call itself ends in the unchanged
        // WARNING denial once the latch is released
        final RegistryModule root = new RegistryModule("fsr02-root", true, RegistryLockState.LOCKED);
        final LxTokenInt validToken = RegistryTokenAuthorizationTest.issueRegistryToken("fsr02-root");
        assertNotNull(validToken);

        final CountDownLatch scopeEntered = new CountDownLatch(1);
        final CountDownLatch releaseScope = new CountDownLatch(1);
        final LxTokenInt foreignToken = new ForeignToken(new BlockingForeignScope(scopeEntered, releaseScope));

        RegistryMutationBatch foreignBatch = new RegistryMutationBatch();
        foreignBatch.addKeyedRegister("owner", "foreign-key", "foreign-value");

        final AtomicReference<ProcessingResult<Boolean>> foreignOutcome = new AtomicReference<>();
        Thread foreignCaller = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    foreignOutcome.set(root.mutateUnlocked(foreignToken, foreignBatch));
                }
                catch (Exception e) {
                    foreignOutcome.set(ProcessingResult.error(LogStatus.EXCEPTION, "Exception while applying the foreign-token batch.", e));
                }
            }
        });
        foreignCaller.start();

        // the foreign permits() is now parked inside the pre-lock
        // applicability check — before the fix it would have been parked
        // INSIDE MUTATION_LOCK
        assertTrue(scopeEntered.await(60, TimeUnit.SECONDS), "The foreign scope permits() was not entered.");

        // proof the monitor is free: an unrelated privileged batch on the
        // same registry completes while the hostile SPI is still blocked
        RegistryMutationBatch validBatch = new RegistryMutationBatch();
        validBatch.addKeyedRegister("owner", "valid-key", "valid-value");
        ProcessingResult<Boolean> validOutcome = root.mutateUnlocked(validToken, validBatch);
        assertTrue(validOutcome.getSuccess(), "A valid-token batch must not be serialized behind foreign token code: " + validOutcome.getMessage());
        assertEquals("valid-value", root.get("valid-key"));

        // a plain lock-state read (same monitor) is not blocked either
        assertEquals(RegistryLockState.LOCKED, root.getLockState());

        releaseScope.countDown();
        foreignCaller.join(TimeUnit.SECONDS.toMillis(60));
        assertFalse(foreignCaller.isAlive(), "The foreign-token caller did not finish.");

        assertNotNull(foreignOutcome.get(), "The foreign-token call must have produced a result.");
        assertFalse(foreignOutcome.get().getSuccess(), "The released foreign scope denies WRITE — the batch must fail closed.");
        assertEquals(LogStatus.WARNING, foreignOutcome.get().getLogStatus());
        assertNull(root.get("foreign-key"), "A denied batch must leave no entries.");
        assertEquals(RegistryLockState.LOCKED, root.getLockState(), "The prior LOCKED state must be restored.");
    }

    // INNER CLASSES
    // final-sec-002 test doubles: a foreign LxTokenInt whose scope is
    // caller-supplied hostile SPI; getSecret() is never reached because
    // the open policy authorizes without touching the credential
    private static final class ForeignToken implements LxTokenInt {

        private final LxTokenScopeInt SCOPE;

        public ForeignToken(
            LxTokenScopeInt scope
        ) {
            this.SCOPE = scope;
        }

        @Override
        public String getTokenId() { return "fsr02-foreign-token"; }

        @Override
        public String getTokenTypeId() { return "fsr02-foreign-type"; }

        @Override
        public String getOwner() { return "fsr02-foreign-owner"; }

        @Override
        public SecurityTokenState getState() { return SecurityTokenState.ACTIVE; }

        @Override
        public long getIssuedAtMicros() { return 0L; }

        @Override
        public Long getExpiresAtMicros() { return null; }

        @Override
        public LxTokenScopeInt getScope() { return this.SCOPE; }

        @Override
        public LxTokenSecretInt getSecret() { return null; }

    }

    // hostile scope: permits() parks on a latch pair and then denies —
    // the bounded await keeps a regression from hanging the suite
    private static final class BlockingForeignScope implements LxTokenScopeInt {

        private final CountDownLatch ENTERED;
        private final CountDownLatch RELEASE;

        public BlockingForeignScope(
            CountDownLatch entered,
            CountDownLatch release
        ) {
            this.ENTERED = entered;
            this.RELEASE = release;
        }

        @Override
        public String getTargetSecurityId() { return "fsr02-foreign-target"; }

        @Override
        public Set<SecurityOperationKind> getPermittedOperations() {
            return new LinkedHashSet<>();
        }

        @Override
        public boolean permits(
            SecurityOperationKind operation,
            String targetSecurityId
        ) {
            this.ENTERED.countDown();

            try {
                this.RELEASE.await(60, TimeUnit.SECONDS);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }

            return false;
        }

    }

    // thread-safe pipeline interceptor capturing only this registry's
    // structured operation events; CopyOnWriteArrayList because intercept()
    // runs concurrently on every emitting thread
    private static final class OperationEventCapture implements LxLogInterceptorInt {

        private final List<RegistryOperationEvent> EVENTS;

        public OperationEventCapture() {
            this.EVENTS = new CopyOnWriteArrayList<>();
        }

        public List<RegistryOperationEvent> fetchOperationEvents(
            String registryId,
            RegistryOperationKind operation
        ) {
            List<RegistryOperationEvent> matched = new CopyOnWriteArrayList<>();
            for (int i = 0; i < this.EVENTS.size(); i++) {
                RegistryOperationEvent event = this.EVENTS.get(i);
                if (event.getOperation() == operation && registryId.equals(event.getRegistryId()))
                    matched.add(event);
            }

            return matched;
        }

        @Override
        public String getInterceptorId() {
            return "ur18-operation-capture";
        }

        @Override
        public ProcessingResult<LogEvent<?>> intercept(
            LogEvent<?> event
        ) {
            if (event.getData() instanceof RegistryOperationEvent)
                this.EVENTS.add((RegistryOperationEvent) event.getData());

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "event intercepted.", event);
        }

    }

}
