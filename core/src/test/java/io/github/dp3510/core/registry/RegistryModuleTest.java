package io.github.dp3510.core.registry;
// java
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
// mvn
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.logging.LxLogSinkInt;
import io.github.dp3510.core.interfaces.registry.LxRegistryEntryInt;
import io.github.dp3510.core.interfaces.registry.LxRegistryMutationGateInt;
import io.github.dp3510.core.interfaces.registry.RegistryEntryState;
import io.github.dp3510.core.interfaces.registry.RegistryLockState;
import io.github.dp3510.core.interfaces.security.LxTokenInt;
import io.github.dp3510.core.lifecycle.CoreLifecycleMutationGateModule;
import io.github.dp3510.core.lifecycle.CoreLifecycleState;
import io.github.dp3510.core.lifecycle.CoreLifecycleStatus;
import io.github.dp3510.core.modules.DebuggingModule;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class RegistryModuleTest {

    // lifecycle-hardening a-02: the gate tests below drive the shared
    // lifecycle mirror through the test seam — capture the status this
    // test instance observed and restore it afterwards so class ordering
    // cannot leak a terminal state into sibling tests
    private final CoreLifecycleStatus originalLifecycleStatus = ModuleManager.getCoreLifecycleStatus();

    @AfterEach
    public void restoreLifecycleStatus() {
        ModuleManager.setCoreLifecycleStatusForTests(
            this.originalLifecycleStatus != null ? this.originalLifecycleStatus.getState() : CoreLifecycleState.NOT_STARTED,
            "registry-module-test-restore"
        );
    }

    @Test
    public void testTypedEntryLifecycle() {
        RegistryModule registry = new RegistryModule("typed-lifecycle", false);

        assertEquals("typed-lifecycle", registry.getRegistryId());
        assertFalse(registry.isRoot());
        assertEquals(RegistryLockState.UNLOCKED, registry.getLockState());

        ProcessingResult<Boolean> registered = registry.register("test-owner", String.class, "value-1");
        assertTrue(registered.getSuccess());
        assertTrue(registered.getData());

        assertSame("value-1", registry.get(String.class));
        assertTrue(registry.exists(String.class));
        assertTrue(registry.getRegisteredTypes().contains(String.class));

        ProcessingResult<String> required = registry.require(String.class);
        assertTrue(required.getSuccess());
        assertEquals("value-1", required.getData());

        ProcessingResult<LxRegistryEntryInt> entryResult = registry.getEntry(String.class);
        assertTrue(entryResult.getSuccess());
        LxRegistryEntryInt entry = entryResult.getData();
        assertNotNull(entry);
        assertEquals(registry.getRegistryId(), entry.getRegistryId());
        assertEquals(String.class, entry.getType());
        assertNull(entry.getKey());
        assertSame("value-1", entry.getEntry());
        assertEquals("test-owner", entry.getOwner());
        assertTrue(entry.getRegisteredAtMicros() > 0);
        assertEquals(RegistryEntryState.ACTIVE, entry.getState());
        assertNotNull(entry.getEntryId());

        // replace updates the entry and the owner metadata
        ProcessingResult<Boolean> replaced = registry.replace("new-owner", String.class, "value-2");
        assertTrue(replaced.getSuccess());
        assertEquals("value-2", registry.get(String.class));

        LxRegistryEntryInt replacedEntry = registry.getEntry(String.class).getData();
        assertEquals("new-owner", replacedEntry.getOwner());
        assertSame("value-2", replacedEntry.getEntry());

        // remove drops the live entry and leaves a REMOVED tombstone
        ProcessingResult<Boolean> removed = registry.remove(String.class);
        assertTrue(removed.getSuccess());
        assertTrue(removed.getData());

        assertNull(registry.get(String.class));
        assertFalse(registry.exists(String.class));
        assertFalse(registry.getRegisteredTypes().contains(String.class));
        assertFalse(registry.require(String.class).getSuccess());

        LxRegistryEntryInt tombstone = registry.getEntry(String.class).getData();
        assertNotNull(tombstone);
        assertEquals(RegistryEntryState.REMOVED, tombstone.getState());

        boolean tombstoneFound = false;
        List<LxRegistryEntryInt> entries = new ArrayList<>(registry.getEntries());
        for (int i = 0; i < entries.size(); i++) {
            LxRegistryEntryInt knownEntry = entries.get(i);
            if (String.class.equals(knownEntry.getType()) && knownEntry.getState() == RegistryEntryState.REMOVED)
                tombstoneFound = true;
        }
        assertTrue(tombstoneFound, "getEntries must retain the REMOVED tombstone.");

        // re-registering over a tombstone is allowed
        assertTrue(registry.register("test-owner", String.class, "value-3").getSuccess());
        assertEquals("value-3", registry.get(String.class));

        // replace upserts over a REMOVED tombstone as well (contract semantics)
        assertTrue(registry.remove(String.class).getSuccess());
        assertTrue(registry.replace("tombstone-owner", String.class, "value-4").getSuccess());
        assertEquals("value-4", registry.get(String.class));
        assertEquals("tombstone-owner", registry.getEntry(String.class).getData().getOwner());
        assertEquals(RegistryEntryState.ACTIVE, registry.getEntry(String.class).getData().getState());
    }

    @Test
    public void testKeyedEntryLifecycle() {
        // rgp-4a: a ROOT registry authorizes entry mutation only inside
        // the atomic mutateUnlocked(token, batch) window — a persistently
        // UNLOCKED root still rejects every direct register/replace/remove,
        // so this lifecycle is driven through one-op batches
        RegistryModule registry = new RegistryModule("keyed-lifecycle", true);
        LxTokenInt token = RegistryTokenAuthorizationTest.issueRegistryToken("keyed-lifecycle");
        assertNotNull(token);

        assertTrue(registry.isRoot());

        RegistryMutationBatch registerService = new RegistryMutationBatch();
        registerService.addKeyedRegister("test-owner", "service-a", "endpoint-a");
        assertTrue(registry.mutateUnlocked(token, registerService).getSuccess());

        RegistryMutationBatch registerCount = new RegistryMutationBatch();
        registerCount.addKeyedRegister("test-owner", "count", 41);
        assertTrue(registry.mutateUnlocked(token, registerCount).getSuccess());

        assertEquals("endpoint-a", registry.get("service-a"));
        assertTrue(registry.exists("service-a"));
        assertTrue(registry.getRegisteredKeys().contains("service-a"));

        // typed-keyed accessors verify the stored type in one call
        assertEquals("endpoint-a", registry.get("service-a", String.class));
        assertNull(registry.get("service-a", Integer.class));
        assertEquals(41, registry.get("count", Integer.class));

        ProcessingResult<String> typedRequired = registry.require("service-a", String.class);
        assertTrue(typedRequired.getSuccess());
        assertEquals("endpoint-a", typedRequired.getData());

        ProcessingResult<Integer> mismatched = registry.require("service-a", Integer.class);
        assertFalse(mismatched.getSuccess());
        assertEquals(LogStatus.ERROR, mismatched.getLogStatus());

        ProcessingResult<Object> untypedRequired = registry.require("count");
        assertTrue(untypedRequired.getSuccess());
        assertEquals(41, untypedRequired.getData());

        LxRegistryEntryInt keyedEntry = registry.getEntry("service-a").getData();
        assertNotNull(keyedEntry);
        assertNull(keyedEntry.getType());
        assertEquals("service-a", keyedEntry.getKey());
        assertEquals("test-owner", keyedEntry.getOwner());
        assertEquals(RegistryEntryState.ACTIVE, keyedEntry.getState());

        // registration order is preserved for keys
        List<String> keys = new ArrayList<>(registry.getRegisteredKeys());
        assertEquals("service-a", keys.get(0));
        assertEquals("count", keys.get(1));

        RegistryMutationBatch replaceService = new RegistryMutationBatch();
        replaceService.addKeyedReplace("new-owner", "service-a", "endpoint-b");
        assertTrue(registry.mutateUnlocked(token, replaceService).getSuccess());
        assertEquals("endpoint-b", registry.get("service-a"));
        assertEquals("new-owner", registry.getEntry("service-a").getData().getOwner());

        RegistryMutationBatch removeCount = new RegistryMutationBatch();
        removeCount.addKeyedRemove("count");
        assertTrue(registry.mutateUnlocked(token, removeCount).getSuccess());
        assertFalse(registry.exists("count"));
        assertNull(registry.get("count"));
    }

    @Test
    public void testDuplicateMissingAndAbsentOutcomes() {
        RegistryModule registry = new RegistryModule("outcomes", false);

        assertTrue(registry.register("o", String.class, "v").getSuccess());

        // duplicate register is rejected with WARNING
        ProcessingResult<Boolean> duplicate = registry.register("o", String.class, "v2");
        assertFalse(duplicate.getSuccess());
        assertEquals(LogStatus.WARNING, duplicate.getLogStatus());
        assertEquals("v", registry.get(String.class));

        // replace is an UPSERT per contract: it registers when no entry
        // exists for the type yet
        ProcessingResult<Boolean> upsertReplace = registry.replace("o", Integer.class, 1);
        assertTrue(upsertReplace.getSuccess());
        assertEquals(1, registry.get(Integer.class));

        // remove of an unregistered type is an error result (no entry exists)
        ProcessingResult<Boolean> absentRemove = registry.remove(Long.class);
        assertFalse(absentRemove.getSuccess());
        assertEquals(LogStatus.ERROR, absentRemove.getLogStatus());

        // keyed replace upserts the same way
        assertTrue(registry.register("o", "k", "v").getSuccess());
        assertFalse(registry.register("o", "k", "v2").getSuccess());
        assertTrue(registry.replace("o", "missing", "v").getSuccess());
        assertEquals("v", registry.get("missing"));

        ProcessingResult<Boolean> absentKeyedRemove = registry.remove("still-missing");
        assertFalse(absentKeyedRemove.getSuccess());
        assertEquals(LogStatus.ERROR, absentKeyedRemove.getLogStatus());
    }

    @Test
    public void testNullAndInvalidArgs() {
        RegistryModule registry = new RegistryModule("invalid-args", false);

        assertFalse(registry.register("o", (Class<String>) null, "v").getSuccess());
        assertFalse(registry.register("o", String.class, null).getSuccess());
        assertFalse(registry.register("o", (String) null, "v").getSuccess());
        assertFalse(registry.register("o", "", "v").getSuccess());
        assertFalse(registry.register("o", "k", null).getSuccess());
        assertFalse(registry.replace("o", (Class<String>) null, "v").getSuccess());
        assertFalse(registry.replace("o", "k", null).getSuccess());

        assertFalse(registry.remove((Class<?>) null).getSuccess());
        assertFalse(registry.remove((String) null).getSuccess());
        assertFalse(registry.require((Class<String>) null).getSuccess());
        assertFalse(registry.require((String) null).getSuccess());
        assertFalse(registry.require("k", (Class<String>) null).getSuccess());
        assertFalse(registry.getEntry((Class<?>) null).getSuccess());
        assertFalse(registry.getEntry((String) null).getSuccess());

        assertNull(registry.get((Class<String>) null));
        assertNull(registry.get((String) null));
        assertNull(registry.get("k", (Class<String>) null));
        assertFalse(registry.exists((Class<?>) null));
        assertFalse(registry.exists((String) null));
    }

    @Test
    public void testLockGateBlocksEveryMutation() {
        RegistryModule registry = new RegistryModule("locked", false);
        registry.register("o", String.class, "typed");
        registry.register("o", "keyed", "value");

        assertTrue(registry.requestLock().getSuccess());
        assertEquals(RegistryLockState.LOCKED, registry.getLockState());

        // every mutating operation is rejected with WARNING while LOCKED
        String[] mutationNames = { "typed-register", "typed-replace", "typed-remove", "keyed-register", "keyed-replace", "keyed-remove" };
        List<ProcessingResult<Boolean>> mutations = new ArrayList<>();
        mutations.add(registry.register("o", Integer.class, 1));
        mutations.add(registry.replace("o", String.class, "v2"));
        mutations.add(registry.remove(Integer.class));
        mutations.add(registry.register("o", "other", "v"));
        mutations.add(registry.replace("o", "keyed", "v2"));
        mutations.add(registry.remove("keyed"));

        for (int i = 0; i < mutations.size(); i++) {
            ProcessingResult<Boolean> mutation = mutations.get(i);
            assertFalse(mutation.getSuccess(), "Mutation [" + mutationNames[i] + "] must be rejected while LOCKED.");
            assertEquals(LogStatus.WARNING, mutation.getLogStatus(), "Mutation [" + mutationNames[i] + "] must be rejected with WARNING.");
        }

        // reads keep working while LOCKED
        assertEquals("typed", registry.get(String.class));
        assertEquals("value", registry.get("keyed"));
        assertTrue(registry.exists(String.class));
        assertTrue(registry.exists("keyed"));

        // transitions are idempotent
        ProcessingResult<RegistryLockState> relock = registry.requestLock();
        assertTrue(relock.getSuccess());
        assertEquals(RegistryLockState.LOCKED, relock.getData());

        assertTrue(registry.requestUnlock().getSuccess());
        assertEquals(RegistryLockState.UNLOCKED, registry.getLockState());

        // mutations work again after UNLOCK
        assertTrue(registry.register("o", Integer.class, 1).getSuccess());
        assertTrue(registry.replace("o", "keyed", "v2").getSuccess());

        // and are blocked again after the next LOCK
        assertTrue(registry.requestLock().getSuccess());
        assertFalse(registry.register("o", Long.class, 1L).getSuccess());
    }

    @Test
    public void testConcurrentMutationDuringLockWindow() throws Exception {
        // deterministic interleaving: a mutation attempted while the registry
        // is LOCKED must be rejected with WARNING even when a concurrent
        // thread is parked between the lock acquisition and the attempt
        final RegistryModule registry = new RegistryModule("gate-window", false);
        final CountDownLatch contenderReady = new CountDownLatch(1);
        final CountDownLatch attemptNow = new CountDownLatch(1);
        final AtomicReference<ProcessingResult<Boolean>> outcome = new AtomicReference<>();

        Thread contender = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    contenderReady.countDown();
                    attemptNow.await();
                    outcome.set(registry.register("o", "race", "v"));
                }
                catch (Exception ignored) {

                }
            }
        });

        assertTrue(registry.requestLock().getSuccess());
        contender.start();
        contenderReady.await();
        attemptNow.countDown();
        contender.join(TimeUnit.SECONDS.toMillis(30));

        ProcessingResult<Boolean> rejected = outcome.get();
        assertNotNull(rejected);
        assertFalse(rejected.getSuccess());
        assertEquals(LogStatus.WARNING, rejected.getLogStatus());
        assertNull(registry.get("race"));

        // after UNLOCK the same mutation succeeds
        assertTrue(registry.requestUnlock().getSuccess());
        assertTrue(registry.register("o", "race", "v").getSuccess());
        assertEquals("v", registry.get("race"));
    }

    @Test
    public void testSharedKeyContentionStaysConsistent() throws Exception {
        // non-vacuous contention: every thread hammers the SAME typed entry
        // and the SAME keyed entry while one thread toggles the lock state;
        // a missing MUTATION_LOCK would corrupt the LinkedHashMap stores or
        // surface EXCEPTION results, both of which the assertions catch
        final RegistryModule registry = new RegistryModule("contended", false);
        registry.register("seed-owner", String.class, "initial-typed");
        registry.register("seed-owner", "shared-key", "initial-keyed");

        final int threadCount = 8;
        final int iterations = 150;
        final CountDownLatch startLatch = new CountDownLatch(1);
        final AtomicInteger applied = new AtomicInteger(0);
        final AtomicInteger rejectedLocked = new AtomicInteger(0);
        final AtomicInteger unexpected = new AtomicInteger(0);

        Thread[] threads = new Thread[threadCount];
        for (int t = 0; t < threadCount; t++) {
            final int index = t;
            threads[t] = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        startLatch.await();

                        if (index == 0) {
                            // dedicated lock toggler: keeps flipping the gate
                            // so mutators observe both LOCKED and UNLOCKED
                            for (int i = 0; i < iterations; i++) {
                                registry.requestLock();
                                registry.requestUnlock();
                            }
                            return;
                        }

                        for (int i = 0; i < iterations; i++) {
                            ProcessingResult<Boolean> mutation;
                            if (i % 2 == 0)
                                mutation = registry.replace("owner-" + index, "shared-key", "keyed-" + index + "-" + i);
                            else
                                mutation = registry.replace("owner-" + index, String.class, "typed-" + index + "-" + i);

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

        startLatch.countDown();
        for (int t = 0; t < threadCount; t++)
            threads[t].join(TimeUnit.SECONDS.toMillis(60));

        // no mutation may fail for any reason other than the LOCKED gate
        assertEquals(0, unexpected.get(), "Mutations must only fail via the WARNING lock rejection.");
        assertTrue(applied.get() + rejectedLocked.get() > 0, "The contention run must have executed mutations.");

        // normalize the gate and prove the shared entries are still coherent:
        // index, entry map, metadata snapshot and live reads all agree
        registry.requestUnlock();

        assertTrue(registry.exists("shared-key"));
        assertTrue(registry.exists(String.class));
        assertNotNull(registry.get("shared-key"));
        assertNotNull(registry.get(String.class));

        LxRegistryEntryInt keyedEntry = registry.getEntry("shared-key").getData();
        assertNotNull(keyedEntry);
        assertEquals(RegistryEntryState.ACTIVE, keyedEntry.getState());
        assertEquals("shared-key", keyedEntry.getKey());

        LxRegistryEntryInt typedEntry = registry.getEntry(String.class).getData();
        assertNotNull(typedEntry);
        assertEquals(RegistryEntryState.ACTIVE, typedEntry.getState());
        assertEquals(String.class, typedEntry.getType());

        // the two shared entries are distinct metadata records
        assertNotEquals(keyedEntry.getEntryId(), typedEntry.getEntryId());
        assertEquals(registry.getEntries().size(), new LinkedHashSet<>(registry.getEntries()).size());
    }

    @Test
    public void testLockedMutationCoreEventRespectsCoreEventOutPut() {
        DebuggingModule originalDebugging = ModuleManager.getDebuggingModule();
        RecordingSink sink = new RecordingSink();
        LogOutputModule.getInstance().setSink(sink);

        try {
            RegistryModule registry = new RegistryModule("warning-gated", false);
            registry.requestLock();
            sink.LINES.clear();

            // CORE-category console output needs BOTH the dedicated
            // CORE_EVENT_OUT_PUT toggle and the per-status WARNING_OUT_PUT —
            // with WARNING_OUT_PUT off the line must be muted
            ModuleManager.setDebuggingModule(new DebuggingModule(0, true, true, false, false, false, false, false, false));

            ProcessingResult<Boolean> statusMuted = registry.register("test-owner", String.class, "value");
            assertFalse(statusMuted.getSuccess());
            assertEquals(LogStatus.WARNING, statusMuted.getLogStatus());
            assertTrue(sink.LINES.isEmpty(), "The CORE-category WARNING line must not reach the sink while WARNING_OUT_PUT is false.");

            // WARNING_OUT_PUT on + CORE_EVENT_OUT_PUT on -> the line prints
            sink.LINES.clear();
            ModuleManager.setDebuggingModule(new DebuggingModule(0, true, true, false, false, false, true, false, false));

            ProcessingResult<Boolean> shown = registry.register("test-owner", String.class, "value");
            assertFalse(shown.getSuccess());
            assertEquals(LogStatus.WARNING, shown.getLogStatus());
            assertFalse(sink.LINES.isEmpty(), "The CORE-category WARNING line must reach the sink when both toggles are on.");
            assertTrue(sink.LINES.get(sink.LINES.size() - 1).contains("[WARNING]"));

            // CORE_EVENT_OUT_PUT = false mutes the dedicated channel
            sink.LINES.clear();
            ModuleManager.setDebuggingModule(new DebuggingModule(0, true, false, false, false, false, true, false, false));

            ProcessingResult<Boolean> gated = registry.register("test-owner", String.class, "value");
            assertFalse(gated.getSuccess());
            assertEquals(LogStatus.WARNING, gated.getLogStatus());
            assertTrue(sink.LINES.isEmpty(), "The CORE-category WARNING line must not reach the sink while CORE_EVENT_OUT_PUT is false.");
        }
        finally {
            ModuleManager.setDebuggingModule(originalDebugging);
            LogOutputModule.getInstance().resetSink();
        }
    }

    // ur-17 gap G-2 — the TYPED_REMOVE / KEYED_REMOVE batch legs of
    // applyUnlockedBatch had zero call sites; these tests exercise them
    // through mutateUnlocked including tombstone retention, same-batch
    // remove+register ordering and the all-or-nothing rollback
    @Test
    public void testMutationBatchRemoveOpsApplyAtomically() {
        RegistryModule registry = new RegistryModule("batch-remove-ops", false);

        RegistryMutationBatch seed = new RegistryMutationBatch();
        seed.addKeyedRegister("seed-owner", "keep", "v-keep");
        seed.addKeyedRegister("seed-owner", "drop", "v-drop");
        seed.addTypedRegister("seed-owner", String.class, "typed-v");
        assertTrue(registry.mutateUnlocked(null, seed).getSuccess());

        RegistryMutationBatch batch = new RegistryMutationBatch();
        batch.addKeyedRemove("drop");
        batch.addTypedRemove(String.class);
        batch.addKeyedRegister("batch-owner", "added", "v-added");

        ProcessingResult<Boolean> applied = registry.mutateUnlocked(null, batch);
        assertTrue(applied.getSuccess());
        assertTrue(applied.getData());

        // removed entries are gone from every read path
        assertFalse(registry.exists("drop"));
        assertNull(registry.get("drop"));
        assertFalse(registry.exists(String.class));
        assertNull(registry.get(String.class));
        assertFalse(registry.require(String.class).getSuccess());

        // untouched and newly registered entries survived the batch
        assertEquals("v-keep", registry.get("keep"));
        assertEquals("v-added", registry.get("added"));
        assertEquals("batch-owner", registry.getEntry("added").getData().getOwner());

        // removals leave REMOVED tombstones like the single-op remove path
        boolean keyedTombstoneFound = false;
        boolean typedTombstoneFound = false;
        List<LxRegistryEntryInt> entries = new ArrayList<>(registry.getEntries());
        for (int i = 0; i < entries.size(); i++) {
            LxRegistryEntryInt knownEntry = entries.get(i);
            if ("drop".equals(knownEntry.getKey()) && knownEntry.getState() == RegistryEntryState.REMOVED)
                keyedTombstoneFound = true;
            if (String.class.equals(knownEntry.getType()) && knownEntry.getState() == RegistryEntryState.REMOVED)
                typedTombstoneFound = true;
        }
        assertTrue(keyedTombstoneFound, "The keyed remove must leave a REMOVED tombstone.");
        assertTrue(typedTombstoneFound, "The typed remove must leave a REMOVED tombstone.");

        assertEquals(RegistryLockState.UNLOCKED, registry.getLockState());
    }

    @Test
    public void testMutationBatchFailingRemoveRollsBackEarlierOps() {
        RegistryModule registry = new RegistryModule("batch-remove-rollback", false);

        assertTrue(registry.register("seed-owner", "keep", "v-keep").getSuccess());

        // op order matters: the register would succeed, the keyed remove
        // of an absent key fails with ERROR — the whole batch must roll
        // back so the register never becomes visible
        RegistryMutationBatch batch = new RegistryMutationBatch();
        batch.addKeyedRegister("batch-owner", "new-key", "v-new");
        batch.addKeyedRemove("absent-key");
        batch.addTypedRemove(String.class);

        ProcessingResult<Boolean> result = registry.mutateUnlocked(null, batch);
        assertFalse(result.getSuccess());
        assertEquals(LogStatus.ERROR, result.getLogStatus());

        assertNull(registry.get("new-key"), "The earlier register must be rolled back with the failed batch.");
        assertFalse(registry.exists("new-key"));
        assertEquals("v-keep", registry.get("keep"), "Pre-existing entries must survive the rollback untouched.");
        assertEquals(RegistryLockState.UNLOCKED, registry.getLockState(), "The prior lock state must be restored after the rollback.");
    }

    @Test
    public void testMutationBatchRemoveThenRegisterAndLockedStatePreserved() {
        RegistryModule registry = new RegistryModule("batch-remove-readd", false);

        assertTrue(registry.register("seed-owner", "cycle", "old-value").getSuccess());
        assertTrue(registry.register("seed-owner", Integer.class, 7).getSuccess());

        // remove + re-register of the SAME key inside one batch is a legal
        // sequence: the final state is the re-registered ACTIVE entry
        RegistryMutationBatch batch = new RegistryMutationBatch();
        batch.addKeyedRemove("cycle");
        batch.addKeyedRegister("batch-owner", "cycle", "new-value");
        batch.addTypedRemove(Integer.class);
        batch.addTypedRegister("batch-owner", Integer.class, 8);

        assertTrue(registry.mutateUnlocked(null, batch).getSuccess());

        assertEquals("new-value", registry.get("cycle"));
        assertEquals("batch-owner", registry.getEntry("cycle").getData().getOwner());
        assertEquals(RegistryEntryState.ACTIVE, registry.getEntry("cycle").getData().getState());
        assertEquals(8, registry.get(Integer.class));

        // an invalid op argument (empty keyed-remove key) fails argument
        // validation and rolls back the whole batch
        RegistryMutationBatch invalidBatch = new RegistryMutationBatch();
        invalidBatch.addKeyedRegister("batch-owner", "tmp", "v-tmp");
        invalidBatch.addKeyedRemove("");

        ProcessingResult<Boolean> invalidResult = registry.mutateUnlocked(null, invalidBatch);
        assertFalse(invalidResult.getSuccess());
        assertNull(registry.get("tmp"), "The register before the invalid op must be rolled back.");
        assertFalse(registry.exists("tmp"));

        // the batch restores a prior LOCKED state as well: park the
        // registry LOCKED, run a remove batch and prove LOCKED survives
        assertTrue(registry.requestLock().getSuccess());

        RegistryMutationBatch lockedBatch = new RegistryMutationBatch();
        lockedBatch.addKeyedRemove("cycle");

        assertTrue(registry.mutateUnlocked(null, lockedBatch).getSuccess());
        assertEquals(RegistryLockState.LOCKED, registry.getLockState(), "The batch must restore the prior LOCKED state.");
        assertFalse(registry.exists("cycle"), "The remove op itself must have applied inside the atomic window.");

        assertTrue(registry.requestUnlock().getSuccess());
        assertFalse(registry.exists("cycle"));
    }

    @Test
    public void testRemovedTombstonesArePayloadlessAndBounded() {
        RegistryModule registry = new RegistryModule("tombstone-bound", false);

        int totalRemovals = RegistryModule.MAX_REMOVED_TOMBSTONES + 50;

        for (int i = 0; i < totalRemovals; i++) {
            String key = "churn-" + i;
            assertTrue(registry.register("churn-owner", key, "payload-" + i).getSuccess());
            assertTrue(registry.remove(key).getSuccess());
        }

        // the tombstone window is bounded: only the most recent
        // MAX_REMOVED_TOMBSTONES removals keep metadata
        int removedCount = 0;
        LxRegistryEntryInt retainedTombstone = null;
        List<LxRegistryEntryInt> entries = new ArrayList<>(registry.getEntries());
        for (int i = 0; i < entries.size(); i++) {
            LxRegistryEntryInt knownEntry = entries.get(i);
            if (knownEntry.getState() == RegistryEntryState.REMOVED) {
                removedCount++;
                retainedTombstone = knownEntry;
            }
        }

        assertEquals(RegistryModule.MAX_REMOVED_TOMBSTONES, removedCount, "The REMOVED tombstone window must stay bounded at MAX_REMOVED_TOMBSTONES.");

        // tombstones retain metadata only — the removed payload is dropped
        assertNotNull(retainedTombstone);
        assertNull(retainedTombstone.getEntry(), "A REMOVED tombstone must not retain the entry payload.");
        assertEquals("churn-owner", retainedTombstone.getOwner());
        assertTrue(retainedTombstone.getRegisteredAtMicros() > 0);

        // the oldest removals were evicted entirely; the newest survive
        assertFalse(registry.getEntry("churn-0").getSuccess());
        LxRegistryEntryInt recentTombstone = registry.getEntry("churn-" + (totalRemovals - 1)).getData();
        assertNotNull(recentTombstone);
        assertEquals(RegistryEntryState.REMOVED, recentTombstone.getState());
        assertNull(recentTombstone.getEntry());

        // re-registration over a retained tombstone still works and frees
        // its tombstone slot
        String reusableKey = "churn-" + (totalRemovals - 1);
        assertTrue(registry.register("churn-owner", reusableKey, "payload-new").getSuccess());
        assertEquals("payload-new", registry.get(reusableKey));
    }

    // lifecycle-hardening a-02 — store-level mutation gate: once the
    // core lifecycle latches FAILED/SHUTTING_DOWN/TERMINATED every
    // typed/keyed register/replace/remove is rejected WARNING inside
    // MUTATION_LOCK while reads, existence checks, listings and lock
    // transitions stay open; the CoreLifecycleStatus typed entry is
    // whitelisted so the terminal marks themselves can still land
    @Test
    public void testMutationGateDeniesEntryMutationsInTerminalLifecycleStates() {
        RegistryModule registry = new RegistryModule("gate-terminal", false);
        registry.installMutationGate(CoreLifecycleMutationGateModule.INSTANCE);

        CoreLifecycleState[] deniedStates = {
            CoreLifecycleState.FAILED,
            CoreLifecycleState.SHUTTING_DOWN,
            CoreLifecycleState.TERMINATED
        };

        for (int i = 0; i < deniedStates.length; i++) {
            CoreLifecycleState state = deniedStates[i];
            ModuleManager.setCoreLifecycleStatusForTests(state, "gate-" + state.name());

            // the gate check is the FIRST check in every apply* body, so
            // even a remove of an ABSENT entry reports WARNING (gate
            // denial), never the ERROR of a missing entry — this pins
            // the check order
            ProcessingResult<Boolean> typedRegister = registry.register("gate-owner", String.class, "v-" + state.name());
            assertFalse(typedRegister.getSuccess(), "typed register must be denied in [" + state.name() + "].");
            assertEquals(LogStatus.WARNING, typedRegister.getLogStatus());

            ProcessingResult<Boolean> typedReplace = registry.replace("gate-owner", String.class, "v2-" + state.name());
            assertFalse(typedReplace.getSuccess(), "typed replace must be denied in [" + state.name() + "].");
            assertEquals(LogStatus.WARNING, typedReplace.getLogStatus());

            ProcessingResult<Boolean> typedRemove = registry.remove(String.class);
            assertFalse(typedRemove.getSuccess(), "typed remove must be denied in [" + state.name() + "].");
            assertEquals(LogStatus.WARNING, typedRemove.getLogStatus(), "the gate denial must win over the absent-entry ERROR in [" + state.name() + "].");

            ProcessingResult<Boolean> keyedRegister = registry.register("gate-owner", "key-" + state.name(), "v");
            assertFalse(keyedRegister.getSuccess(), "keyed register must be denied in [" + state.name() + "].");
            assertEquals(LogStatus.WARNING, keyedRegister.getLogStatus());

            ProcessingResult<Boolean> keyedReplace = registry.replace("gate-owner", "key-" + state.name(), "v2");
            assertFalse(keyedReplace.getSuccess(), "keyed replace must be denied in [" + state.name() + "].");
            assertEquals(LogStatus.WARNING, keyedReplace.getLogStatus());

            ProcessingResult<Boolean> keyedRemove = registry.remove("key-" + state.name());
            assertFalse(keyedRemove.getSuccess(), "keyed remove must be denied in [" + state.name() + "].");
            assertEquals(LogStatus.WARNING, keyedRemove.getLogStatus());

            // reads, existence checks and listings are NEVER gated
            assertNull(registry.get(String.class));
            assertFalse(registry.exists(String.class));
            assertFalse(registry.getRegisteredTypes().contains(String.class));
            assertNull(registry.get("key-" + state.name()));
            assertFalse(registry.exists("key-" + state.name()));
            assertFalse(registry.getRegisteredKeys().contains("key-" + state.name()));

            // lock transitions mutate coordination state, not entries —
            // they stay permitted in every lifecycle state
            assertTrue(registry.requestLock().getSuccess(), "requestLock must stay permitted in [" + state.name() + "].");
            assertTrue(registry.requestUnlock().getSuccess(), "requestUnlock must stay permitted in [" + state.name() + "].");

            // the lifecycle-status channel is whitelisted unconditionally
            // — replace upserts so the repeated typed entry stays legal
            // across loop iterations
            assertTrue(registry.replace("gate-owner", CoreLifecycleStatus.class, new CoreLifecycleStatus(state, "gate-status-" + state.name())).getSuccess(),
                "the CoreLifecycleStatus typed entry must stay writable in [" + state.name() + "].");
        }
    }

    @Test
    public void testMutationGatePermitsEntryMutationsInPreTerminalLifecycleStates() {
        RegistryModule registry = new RegistryModule("gate-preterminal", false);
        registry.installMutationGate(CoreLifecycleMutationGateModule.INSTANCE);

        CoreLifecycleState[] permittedStates = {
            CoreLifecycleState.NOT_STARTED,
            CoreLifecycleState.BASIC_STARTED,
            CoreLifecycleState.STARTED
        };

        for (int i = 0; i < permittedStates.length; i++) {
            CoreLifecycleState state = permittedStates[i];
            ModuleManager.setCoreLifecycleStatusForTests(state, "gate-" + state.name());

            assertTrue(registry.register("gate-owner", String.class, "v-" + state.name()).getSuccess(), "typed register must be permitted in [" + state.name() + "].");
            assertEquals("v-" + state.name(), registry.get(String.class));
            assertTrue(registry.replace("gate-owner", "key-" + state.name(), "kv").getSuccess(), "keyed replace must be permitted in [" + state.name() + "].");
            assertEquals("kv", registry.get("key-" + state.name()));

            assertTrue(registry.remove(String.class).getSuccess());
            assertTrue(registry.remove("key-" + state.name()).getSuccess());
        }
    }

    // the gate is opt-in per store: a RegistryModule with NO installed
    // gate ignores the lifecycle entirely — this is exactly the F1
    // consumer-store contract (drain-window writes stay legal; terminal
    // protection for consumer stores is the a-04 terminateMutations
    // sweep, not this gate)
    @Test
    public void testUngatedStoreMutationsIgnoreLifecycleStates() {
        RegistryModule registry = new RegistryModule("gate-ungated", false);

        ModuleManager.setCoreLifecycleStatusForTests(CoreLifecycleState.SHUTTING_DOWN, "drain-window");
        assertTrue(registry.register("consumer-owner", "drain-key", "v").getSuccess(), "an ungated store must accept drain-window writes.");
        assertEquals("v", registry.get("drain-key"));

        ModuleManager.setCoreLifecycleStatusForTests(CoreLifecycleState.TERMINATED, "terminal");
        assertTrue(registry.replace("consumer-owner", "drain-key", "v2").getSuccess(), "an ungated store stays writable until the a-04 sweep.");
        assertEquals("v2", registry.get("drain-key"));
    }

    // installMutationGate single-assignment semantics: first gate wins,
    // a DIFFERENT second gate is rejected, the SAME instance is an
    // idempotent no-op and null is refused
    @Test
    public void testInstallMutationGateFirstWinsAndRejectsForeignSecondGate() {
        RegistryModule registry = new RegistryModule("gate-install", false);

        LxRegistryMutationGateInt denyAll = new LxRegistryMutationGateInt() {
            @Override
            public boolean permitsEntryMutation(String registryId, Class<?> type, String key) {
                return false;
            }
        };
        LxRegistryMutationGateInt permitAll = new LxRegistryMutationGateInt() {
            @Override
            public boolean permitsEntryMutation(String registryId, Class<?> type, String key) {
                return true;
            }
        };

        registry.installMutationGate(denyAll);
        assertFalse(registry.register("gate-owner", String.class, "v").getSuccess(), "the installed deny-all gate must deny.");

        registry.installMutationGate(permitAll);
        assertFalse(registry.register("gate-owner", String.class, "v").getSuccess(), "a different second gate must be rejected — the first gate wins.");

        registry.installMutationGate(denyAll);
        assertFalse(registry.register("gate-owner", String.class, "v").getSuccess(), "re-installing the same gate instance must be a no-op.");

        registry.installMutationGate(null);
        assertFalse(registry.register("gate-owner", String.class, "v").getSuccess(), "a null gate install must be refused.");
    }

    // the additive five-argument constructor installs the gate at
    // construction time — identical consult semantics to
    // installMutationGate
    @Test
    public void testMutationGateViaConstructor() {
        RegistryModule registry = new RegistryModule("gate-ctor", false, RegistryLockState.UNLOCKED, null, CoreLifecycleMutationGateModule.INSTANCE);

        ModuleManager.setCoreLifecycleStatusForTests(CoreLifecycleState.FAILED, "ctor-gate");
        assertFalse(registry.register("gate-owner", String.class, "v").getSuccess());
        assertFalse(registry.register("gate-owner", "k", "v").getSuccess());
        assertNull(registry.get(String.class));
    }

    // batch ops funnel through the same apply* bodies: a gated store
    // denies the first op and the all-or-nothing rollback leaves the
    // registry untouched
    @Test
    public void testMutationGateDeniesBatchOpsAtomically() {
        RegistryModule registry = new RegistryModule("gate-batch", false);
        registry.installMutationGate(CoreLifecycleMutationGateModule.INSTANCE);

        assertTrue(registry.register("seed-owner", "keep", "v-keep").getSuccess());

        ModuleManager.setCoreLifecycleStatusForTests(CoreLifecycleState.TERMINATED, "batch-gate");

        RegistryMutationBatch batch = new RegistryMutationBatch();
        batch.addKeyedRegister("batch-owner", "new-key", "v-new");
        batch.addTypedRegister("batch-owner", Integer.class, 1);

        ProcessingResult<Boolean> result = registry.mutateUnlocked(null, batch);
        assertFalse(result.getSuccess(), "the gated batch must fail at the first op.");
        assertEquals(LogStatus.WARNING, result.getLogStatus());

        assertNull(registry.get("new-key"), "the denied batch op must not be stored.");
        assertFalse(registry.exists(Integer.class));
        assertEquals("v-keep", registry.get("keep"), "pre-existing entries must survive untouched.");
    }

    // concurrency unit test (a-06 owns the jcstress scenario): a
    // mutation that starts BEFORE the FAILED latch may succeed, but once
    // setCoreLifecycleStatus(FAILED) returns, the mirror is latched and
    // every subsequent mutation on the gated store must be denied —
    // never a stored entry after the latch
    @Test
    public void testMutationRacingFailedLatchNeverStoresAfterLatch() throws Exception {
        RegistryModule registry = new RegistryModule("gate-race", false);
        registry.installMutationGate(CoreLifecycleMutationGateModule.INSTANCE);

        ModuleManager.setCoreLifecycleStatusForTests(CoreLifecycleState.STARTED, "race-baseline");

        final CountDownLatch firstDone = new CountDownLatch(1);
        final CountDownLatch proceed = new CountDownLatch(1);
        final AtomicReference<ProcessingResult<Boolean>> firstOutcome = new AtomicReference<>();
        final AtomicInteger postLatchAttempts = new AtomicInteger(0);
        final AtomicInteger postLatchSuccesses = new AtomicInteger(0);

        Thread mutator = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    // the first mutation completes BEFORE the FAILED
                    // latch is set — it may legitimately succeed
                    firstOutcome.set(registry.register("race-owner", "race-key-0", "v0"));
                    firstDone.countDown();
                    proceed.await(30L, TimeUnit.SECONDS);

                    for (int i = 1; i <= 20; i++) {
                        ProcessingResult<Boolean> outcome = registry.register("race-owner", "race-key-" + i, "v" + i);
                        postLatchAttempts.incrementAndGet();
                        if (outcome.getSuccess())
                            postLatchSuccesses.incrementAndGet();
                    }
                }
                catch (Exception ignored) {

                }
            }
        });
        mutator.setDaemon(true);
        mutator.start();

        assertTrue(firstDone.await(30L, TimeUnit.SECONDS), "the first mutation did not complete");

        // legal forward transition STARTED -> FAILED; the mirror is
        // updated inside CORE_LIFECYCLE_LOCK before this call returns,
        // so every gate consult after it must deny
        ModuleManager.setCoreLifecycleStatus(CoreLifecycleState.FAILED, "race-failed-mark");
        proceed.countDown();
        mutator.join(TimeUnit.SECONDS.toMillis(60));
        assertFalse(mutator.isAlive(), "the mutator thread did not finish");

        assertEquals(20, postLatchAttempts.get(), "every post-latch mutation attempt must have run.");
        assertEquals(0, postLatchSuccesses.get(), "no mutation may succeed after the FAILED latch.");
        assertNull(registry.get("race-key-1"), "no post-latch entry may be stored.");

        ProcessingResult<Boolean> first = firstOutcome.get();
        assertNotNull(first, "the pre-latch mutation must have produced an outcome.");
        // the pre-latch outcome is either a success (won before the
        // latch) or a WARNING gate rejection — never an EXCEPTION or a
        // silently dropped write
        assertTrue(first.getSuccess() || first.getLogStatus() == LogStatus.WARNING,
            "the pre-latch mutation outcome must be success or WARNING rejection, got [" + first.getLogStatus() + "]");
    }

    // lifecycle-hardening a-04: the MUTATIONS_TERMINATED denial is
    // pinned BEFORE the LOCK_STATE check in every apply* body, so a
    // terminated+LOCKED store reports the terminal freeze as the denial
    // reason while lock transitions stay unaffected
    @Test
    public void testMutationsTerminatedDenialPrecedesLockStateCheck() {
        RegistryModule registry = new RegistryModule("terminated-locked", false, RegistryLockState.LOCKED);

        assertFalse(registry.areMutationsTerminated());
        assertTrue(registry.terminateMutations().getSuccess());
        assertTrue(registry.areMutationsTerminated());

        ProcessingResult<Boolean> denied = registry.register("o", String.class, "v");
        assertFalse(denied.getSuccess());
        assertEquals(LogStatus.WARNING, denied.getLogStatus());
        assertTrue(denied.getMessage().contains("entry mutations are terminated"),
            "The terminate freeze must be the denial reason ahead of the LOCKED gate: " + denied.getMessage());

        // lock-state transitions are unaffected by the freeze
        assertTrue(registry.requestUnlock().getSuccess());
        assertEquals(RegistryLockState.UNLOCKED, registry.getLockState());
        assertFalse(registry.register("o", String.class, "v").getSuccess());
    }

    // INTERNAL TYPES
    private static final class RecordingSink implements LxLogSinkInt {

        private final List<String> LINES = new ArrayList<>();

        @Override
        public void print(
            String output,
            boolean errorStream
        ) {
            this.LINES.add(output);
        }

    }
}
