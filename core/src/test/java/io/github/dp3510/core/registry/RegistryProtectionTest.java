package io.github.dp3510.core.registry;
// java
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
// mvn
import io.github.dp3510.core.interfaces.registry.RegistryLockState;
import io.github.dp3510.core.interfaces.security.LxTokenInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

// ur-04/sec-03: root registry protection — UNLOCK privilege (LxTokenInt
// credentials of the "registry-unlock" token type), LOCKED default
// after bootstrap, atomic UNLOCK -> mutate -> LOCK batches and the
// WARNING-only event contract for root security transitions
public class RegistryProtectionTest {

    @Test
    public void testRootUnlockRequiresBoundToken() {
        RegistryModule root = new RegistryModule("protected-root", true, RegistryLockState.LOCKED);

        // the no-arg contract transition is always rejected on a root
        // registry — D-UR-2 has no exceptions
        ProcessingResult<RegistryLockState> noArg = root.requestUnlock();
        assertFalse(noArg.getSuccess());
        assertEquals(LogStatus.WARNING, noArg.getLogStatus());
        assertEquals(RegistryLockState.LOCKED, root.getLockState());

        // a missing or foreign-scoped token is rejected the same way
        assertFalse(root.requestUnlock(null).getSuccess());
        assertFalse(root.requestUnlock(RegistryTokenAuthorizationTest.issueRegistryToken("other-registry")).getSuccess());
        assertEquals(RegistryLockState.LOCKED, root.getLockState());

        // only a token scoped to THIS registry id and permitting UNLOCK
        // unlocks it; root transitions are security events -> WARNING
        LxTokenInt token = RegistryTokenAuthorizationTest.issueRegistryToken("protected-root");
        assertNotNull(token);
        ProcessingResult<RegistryLockState> unlocked = root.requestUnlock(token);
        assertTrue(unlocked.getSuccess());
        assertEquals(LogStatus.WARNING, unlocked.getLogStatus());
        assertEquals(RegistryLockState.UNLOCKED, unlocked.getData());
        assertEquals(RegistryLockState.UNLOCKED, root.getLockState());

        // LOCK stays unprivileged and is also WARNING-class on a root
        ProcessingResult<RegistryLockState> locked = root.requestLock();
        assertTrue(locked.getSuccess());
        assertEquals(LogStatus.WARNING, locked.getLogStatus());
        assertEquals(RegistryLockState.LOCKED, root.getLockState());

        // mutations are gated again
        assertFalse(root.register("o", "k", "v").getSuccess());
    }

    @Test
    public void testNonRootUnlockStaysUnprivileged() {
        RegistryModule worker = new RegistryModule("worker", false, RegistryLockState.LOCKED);

        // non-root registries keep the unprivileged contract transition
        ProcessingResult<RegistryLockState> unlocked = worker.requestUnlock();
        assertTrue(unlocked.getSuccess());
        assertEquals(LogStatus.INFO, unlocked.getLogStatus());
        assertEquals(RegistryLockState.UNLOCKED, worker.getLockState());

        // a foreign-scoped token is still rejected; own-scoped and null pass
        assertFalse(worker.requestUnlock(RegistryTokenAuthorizationTest.issueRegistryToken("protected-root")).getSuccess());
        assertTrue(worker.requestUnlock(RegistryTokenAuthorizationTest.issueRegistryToken("worker")).getSuccess());
        assertTrue(worker.requestUnlock(null).getSuccess());
    }

    @Test
    public void testIssuedTokenBindsToScopeTarget() {
        // sec-03: issuance moved to the universal token manager — a
        // "registry-unlock" token scoped to one registry unlocks exactly
        // that registry and no other
        RegistryManagerModule manager = new RegistryManagerModule();
        RegistryModule worker = new RegistryModule("worker", false);
        assertTrue(manager.registerRegistry(worker).getSuccess());

        LxTokenInt issued = RegistryTokenAuthorizationTest.issueRegistryToken("worker");
        assertNotNull(issued);
        assertEquals("worker", issued.getScope().getTargetSecurityId());
        assertEquals("registry-unlock", issued.getTokenTypeId());

        worker.requestLock();
        assertTrue(worker.requestUnlock(issued).getSuccess());
        assertEquals(RegistryLockState.UNLOCKED, worker.getLockState());

        // the same token does not unlock a different registry
        RegistryModule other = new RegistryModule("other", false, RegistryLockState.LOCKED);
        assertFalse(other.requestUnlock(issued).getSuccess());
        assertEquals(RegistryLockState.LOCKED, other.getLockState());
    }

    @Test
    public void testMutateUnlockedAppliesBatchAndRestoresLock() {
        RegistryModule root = new RegistryModule("batch-root", true, RegistryLockState.LOCKED);
        LxTokenInt token = RegistryTokenAuthorizationTest.issueRegistryToken("batch-root");
        assertNotNull(token);

        RegistryMutationBatch batch = new RegistryMutationBatch();
        batch.addTypedRegister("owner", String.class, "typed-value");
        batch.addKeyedRegister("owner", "key-a", "value-a");
        batch.addKeyedReplace("owner", "key-b", "value-b");

        ProcessingResult<Boolean> applied = root.mutateUnlocked(token, batch);
        assertTrue(applied.getSuccess(), "Batch failed: " + applied.getMessage());
        assertEquals(LogStatus.WARNING, applied.getLogStatus(), "Root batch mutations are security events -> WARNING.");

        // every op landed and the registry is LOCKED again — the window
        // was never observable
        assertEquals("typed-value", root.get(String.class));
        assertEquals("value-a", root.get("key-a"));
        assertEquals("value-b", root.get("key-b"));
        assertEquals(RegistryLockState.LOCKED, root.getLockState());

        // an already-UNLOCKED root keeps its state: the batch does not
        // relock what it did not lock
        assertTrue(root.requestUnlock(token).getSuccess());
        RegistryMutationBatch second = new RegistryMutationBatch();
        second.addKeyedRegister("owner", "key-c", "value-c");
        assertTrue(root.mutateUnlocked(token, second).getSuccess());
        assertEquals("value-c", root.get("key-c"));
        assertEquals(RegistryLockState.UNLOCKED, root.getLockState());
    }

    @Test
    public void testMutateUnlockedRejectsMissingPrivilegeAndEmptyBatch() {
        RegistryModule root = new RegistryModule("priv-batch-root", true, RegistryLockState.LOCKED);

        RegistryMutationBatch batch = new RegistryMutationBatch();
        batch.addKeyedRegister("owner", "key-a", "value-a");

        // no token, null token and foreign token are all rejected before
        // any state is touched
        assertFalse(root.mutateUnlocked(null, batch).getSuccess());
        assertEquals(LogStatus.WARNING, root.mutateUnlocked(null, batch).getLogStatus());
        assertFalse(root.mutateUnlocked(RegistryTokenAuthorizationTest.issueRegistryToken("other"), batch).getSuccess());
        assertNull(root.get("key-a"));
        assertEquals(RegistryLockState.LOCKED, root.getLockState());

        // empty batch is an ERROR regardless of privilege
        assertFalse(root.mutateUnlocked(RegistryTokenAuthorizationTest.issueRegistryToken("priv-batch-root"), new RegistryMutationBatch()).getSuccess());
        assertFalse(root.mutateUnlocked(null, null).getSuccess());
    }

    @Test
    public void testUnlockedRootRejectsDirectEntryMutation() {
        // rgp-4a: requestUnlock(token) still performs the lock-state
        // transition, but a persistently-UNLOCKED root authorizes NO
        // direct entry mutation — every root entry mutation must go
        // through mutateUnlocked(token, batch)
        RegistryModule root = new RegistryModule("unlocked-root", true, RegistryLockState.LOCKED);
        LxTokenInt token = RegistryTokenAuthorizationTest.issueRegistryToken("unlocked-root");
        assertNotNull(token);

        assertTrue(root.requestUnlock(token).getSuccess());
        assertEquals(RegistryLockState.UNLOCKED, root.getLockState());

        // all six direct entry-mutation entry points are rejected with
        // WARNING even though the registry reports UNLOCKED
        List<ProcessingResult<Boolean>> directMutations = new ArrayList<>();
        directMutations.add(root.register("owner", String.class, "typed-v"));
        directMutations.add(root.replace("owner", String.class, "typed-v2"));
        directMutations.add(root.remove(String.class));
        directMutations.add(root.register("owner", "key-a", "value-a"));
        directMutations.add(root.replace("owner", "key-a", "value-a2"));
        directMutations.add(root.remove("key-a"));

        for (int i = 0; i < directMutations.size(); i++) {
            ProcessingResult<Boolean> mutation = directMutations.get(i);
            assertFalse(mutation.getSuccess(), "Direct mutation [" + i + "] must be rejected on an UNLOCKED root.");
            assertEquals(LogStatus.WARNING, mutation.getLogStatus());
            assertTrue(mutation.getMessage().contains("rejects direct entry mutation"), "Direct mutation [" + i + "] must hit the rgp-4a root-mutation gate, not the LOCKED gate.");
        }

        assertNull(root.get(String.class));
        assertNull(root.get("key-a"));
        assertTrue(root.getEntries().isEmpty());

        // the same mutations succeed inside the atomic batch window; the
        // prior UNLOCKED state is preserved (the batch does not relock)
        RegistryMutationBatch batch = new RegistryMutationBatch();
        batch.addTypedRegister("owner", String.class, "typed-v");
        batch.addKeyedRegister("owner", "key-a", "value-a");
        batch.addKeyedReplace("owner", "key-b", "value-b");

        ProcessingResult<Boolean> applied = root.mutateUnlocked(token, batch);
        assertTrue(applied.getSuccess(), "Batch failed: " + applied.getMessage());
        assertEquals("typed-v", root.get(String.class));
        assertEquals("value-a", root.get("key-a"));
        assertEquals("value-b", root.get("key-b"));
        assertEquals(RegistryLockState.UNLOCKED, root.getLockState());

        // a failed batch is all-or-nothing AND leaves the privileged
        // window closed: entries and lock state untouched, and direct
        // mutation is still rejected afterwards
        RegistryMutationBatch failing = new RegistryMutationBatch();
        failing.addKeyedRegister("owner", "rolled-back", "value");
        failing.addKeyedRegister("owner", "rolled-back", "duplicate");

        ProcessingResult<Boolean> failed = root.mutateUnlocked(token, failing);
        assertFalse(failed.getSuccess());
        assertNull(root.get("rolled-back"), "The earlier batch op must be rolled back.");
        assertEquals(RegistryLockState.UNLOCKED, root.getLockState());

        ProcessingResult<Boolean> stillDirect = root.register("owner", "still-direct", "v");
        assertFalse(stillDirect.getSuccess());
        assertEquals(LogStatus.WARNING, stillDirect.getLogStatus());
        assertTrue(stillDirect.getMessage().contains("rejects direct entry mutation"), "The privileged window must be closed after the failed batch.");
    }

    @Test
    public void testMutateUnlockedRollsBackWholeBatchOnFailure() {
        // non-root needs no token: LOCKED -> internal unlock -> ops ->
        // rollback -> LOCKED, all inside one monitor hold
        RegistryModule worker = new RegistryModule("rollback-worker", false, RegistryLockState.LOCKED);

        RegistryMutationBatch batch = new RegistryMutationBatch();
        batch.addKeyedRegister("owner", "kept?", "value");
        batch.addKeyedRegister("owner", "kept?", "duplicate"); // duplicate ACTIVE -> WARNING failure
        batch.addTypedRegister("owner", Integer.class, 7);

        ProcessingResult<Boolean> failed = worker.mutateUnlocked(null, batch);
        assertFalse(failed.getSuccess());
        assertEquals(LogStatus.WARNING, failed.getLogStatus());

        // all-or-nothing: the first op was rolled back, nothing landed
        assertNull(worker.get("kept?"));
        assertNull(worker.get(Integer.class));
        assertEquals(RegistryLockState.LOCKED, worker.getLockState());

        // a clean batch on the same registry succeeds afterwards
        RegistryMutationBatch clean = new RegistryMutationBatch();
        clean.addKeyedRegister("owner", "kept?", "value");
        assertTrue(worker.mutateUnlocked(null, clean).getSuccess());
        assertEquals("value", worker.get("kept?"));
        assertEquals(RegistryLockState.LOCKED, worker.getLockState());
    }

    @Test
    @SuppressWarnings({ "rawtypes", "unchecked" })
    public void testMutateUnlockedRollsBackAndRestoresLockOnUnexpectedException() {
        // review-ur-04 F2: an unexpected RuntimeException mid-batch must
        // roll back every already-applied op AND restore the prior LOCK
        // state — the registry can never be left silently UNLOCKED with a
        // partial batch. The failure is injected by polluting the
        // caller-owned op list through its raw type: the second "op" is
        // not a Mutation, so the defensive copy carries it into the atomic
        // window and the typed read fails with ClassCastException AFTER
        // op 0 was already applied — the worst-case mid-batch exception
        RegistryModule root = new RegistryModule("exception-batch-root", true, RegistryLockState.LOCKED);
        LxTokenInt token = RegistryTokenAuthorizationTest.issueRegistryToken("exception-batch-root");
        assertNotNull(token);

        RegistryMutationBatch batch = new RegistryMutationBatch();
        batch.addKeyedRegister("owner", "applied-then-rolled-back", "value-0");
        batch.addKeyedRegister("owner", "never-reached", "value-1");

        List rawOps = (List) batch.getMutations();
        rawOps.set(1, new Object());

        ProcessingResult<Boolean> failed = root.mutateUnlocked(token, batch);
        assertFalse(failed.getSuccess());
        assertEquals(LogStatus.EXCEPTION, failed.getLogStatus(), "An unexpected mid-batch exception must surface as an EXCEPTION result.");

        // full rollback: op 0 was applied inside the window and then
        // restored from the pre-batch snapshots; nothing partial survives
        assertNull(root.get("applied-then-rolled-back"));
        assertNull(root.get("never-reached"));
        assertEquals(RegistryLockState.LOCKED, root.getLockState(), "The prior lock state must be restored even on exception.");

        // the registry is fully usable afterwards
        RegistryMutationBatch clean = new RegistryMutationBatch();
        clean.addKeyedRegister("owner", "after-exception", "value");
        assertTrue(root.mutateUnlocked(token, clean).getSuccess());
        assertEquals("value", root.get("after-exception"));
        assertEquals(RegistryLockState.LOCKED, root.getLockState());

        // rgp-4a: the privileged-batch flag is cleared on the exception
        // exit path too — an UNLOCKED root still rejects direct mutation
        assertTrue(root.requestUnlock(token).getSuccess());
        ProcessingResult<Boolean> direct = root.register("owner", "direct-after-exception", "v");
        assertFalse(direct.getSuccess());
        assertEquals(LogStatus.WARNING, direct.getLogStatus());
        assertTrue(direct.getMessage().contains("rejects direct entry mutation"));
    }

    // lifecycle-hardening a-04: the terminal freeze denies root entry
    // mutations even inside the privileged mutateUnlocked window with a
    // VALID token — "terminal beats token"; the batch fails at the first
    // non-whitelisted op and rolls back
    @Test
    public void testTerminatedRootRejectsPrivilegedBatch() {
        RegistryModule root = new RegistryModule("terminated-root", true, RegistryLockState.LOCKED);
        LxTokenInt token = RegistryTokenAuthorizationTest.issueRegistryToken("terminated-root");
        assertNotNull(token);

        assertTrue(root.terminateMutations().getSuccess());
        assertTrue(root.areMutationsTerminated());

        RegistryMutationBatch batch = new RegistryMutationBatch();
        batch.addKeyedRegister("owner", "key-a", "value-a");

        ProcessingResult<Boolean> applied = root.mutateUnlocked(token, batch);
        assertFalse(applied.getSuccess());
        assertEquals(LogStatus.WARNING, applied.getLogStatus());
        assertNull(root.get("key-a"));
        assertEquals(RegistryLockState.LOCKED, root.getLockState());

        // lock transitions still work on the frozen root
        assertTrue(root.requestUnlock(token).getSuccess());
        assertEquals(RegistryLockState.UNLOCKED, root.getLockState());
    }

    @Test
    public void testAtomicWindowRejectsInterleavedMutation() throws Exception {
        // non-vacuous atomicity proof: while the batch holds MUTATION_LOCK
        // a concurrent mutation can only observe LOCKED (rejected) — if the
        // window were three separate calls the contender could slip a
        // mutation into the UNLOCKED gap and succeed. The roles are
        // inverted on purpose: the BATCH runs on a worker thread and the
        // TEST thread is the contender, whose first mutation attempt is
        // unconditional — a starved contender thread can no longer finish
        // zero loop iterations before batchDone (CI flake 49914080547), so
        // the LOCKED-gate / rgp-4a root-mutation-gate rejection is
        // deterministic, not timing-dependent
        final RegistryModule root = new RegistryModule("atomic-root", true, RegistryLockState.LOCKED);
        final LxTokenInt token = RegistryTokenAuthorizationTest.issueRegistryToken("atomic-root");
        assertNotNull(token);

        final int opCount = 200;
        RegistryMutationBatch batch = new RegistryMutationBatch();
        for (int i = 0; i < opCount; i++)
            batch.addKeyedRegister("owner", "batch-" + i, "value-" + i);

        final CountDownLatch batchStarted = new CountDownLatch(1);
        final CountDownLatch batchDone = new CountDownLatch(1);
        final AtomicInteger contenderRejected = new AtomicInteger(0);
        final AtomicInteger contenderApplied = new AtomicInteger(0);
        final AtomicInteger unlockedObserved = new AtomicInteger(0);
        final AtomicReference<ProcessingResult<Boolean>> batchResult = new AtomicReference<>();

        Thread batchWorker = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    batchStarted.countDown();
                    batchResult.set(root.mutateUnlocked(token, batch));
                }
                catch (Throwable t) {
                    batchResult.set(ProcessingResult.<Boolean>error(LogStatus.EXCEPTION, "Exception while running the atomic mutation batch.", t));
                }
                finally {
                    batchDone.countDown();
                }
            }
        });

        batchWorker.start();
        batchStarted.await();

        // the test thread IS the contender: the do-while guarantees at
        // least one attempt even if the batch already finished, and every
        // further attempt continues while the window is open. Each attempt
        // acquires MUTATION_LOCK, so an attempt landing mid-batch blocks
        // until the window closes and then observes the restored LOCKED
        // state — UNLOCKED can never be seen and a mutation can never
        // succeed at any externally reachable lock state
        do {
            if (root.getLockState() == RegistryLockState.UNLOCKED)
                unlockedObserved.incrementAndGet();

            ProcessingResult<Boolean> mutation = root.register("intruder", "intruded-" + System.nanoTime(), "v");
            if (mutation.getSuccess())
                contenderApplied.incrementAndGet();
            else if (mutation.getLogStatus() == LogStatus.WARNING)
                contenderRejected.incrementAndGet();
        }
        while (batchDone.getCount() > 0);

        batchWorker.join(TimeUnit.SECONDS.toMillis(60));

        assertFalse(batchWorker.isAlive(), "The batch worker must have finished.");
        ProcessingResult<Boolean> applied = batchResult.get();
        assertNotNull(applied, "The batch worker must have produced a result.");
        assertTrue(applied.getSuccess(), "Batch failed: " + applied.getMessage());
        assertEquals(0, contenderApplied.get(), "No mutation may land inside the atomic UNLOCK window.");
        assertTrue(contenderRejected.get() > 0, "The contender must have been rejected by the root-mutation gate.");
        assertEquals(0, unlockedObserved.get(), "No observer may see the registry UNLOCKED during the batch.");
        assertEquals(RegistryLockState.LOCKED, root.getLockState());

        for (int i = 0; i < opCount; i++)
            assertEquals("value-" + i, root.get("batch-" + i));
    }

    @Test
    public void testRootTransitionWarningReachesSinkOnlyThroughProcessingResult() {
        // WARNING-class root transitions still flow exclusively through
        // ProcessingResult — same gating contract as lock rejections
        RegistryModule root = new RegistryModule("warn-root", true, RegistryLockState.LOCKED);

        ProcessingResult<RegistryLockState> rejected = root.requestUnlock();
        assertFalse(rejected.getSuccess());
        assertEquals(LogStatus.WARNING, rejected.getLogStatus());

        ProcessingResult<RegistryLockState> unlocked = root.requestUnlock(RegistryTokenAuthorizationTest.issueRegistryToken("warn-root"));
        assertTrue(unlocked.getSuccess());
        assertEquals(LogStatus.WARNING, unlocked.getLogStatus());
    }
}
