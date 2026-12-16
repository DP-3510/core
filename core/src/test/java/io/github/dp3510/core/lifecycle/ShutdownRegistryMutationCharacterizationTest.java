package io.github.dp3510.core.lifecycle;
// java
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
// mvn
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
// core
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.execution.models.WorkloadStateSnapshot;
import io.github.dp3510.core.fault.ModuleFaultSupport;
import io.github.dp3510.core.interfaces.execution.LxExecutionListenerInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionManagerInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

import static org.junit.jupiter.api.Assertions.*;

// mat-09d leg 3 — registry-mutation-during-shutdown CHARACTERIZATION.
// B-REGISTRY-MUTATION-DURING-SHUTDOWN is D9-scoped design; this test pins
// the CURRENT contract, it does not assert a fix:
//   - the module registry (ModuleManagerModule MODULE_STORE) stays
//     writable while ShutdownControllerModule.shutdown drains — keyed
//     add/replace/remove and typed replace/remove all succeed mid-drain;
//   - the in-flight shutdown is unaffected: drainExecutionWorkloads
//     fetches LxExecutionManagerInt/ExecutionModule once at sequence
//     start, so removing or replacing them mid-drain changes nothing
//     for the running sequence;
//   - the shutdown itself writes CoreLifecycleStatus into the same
//     registry after the drain (markLifecycleStatus), so registry
//     mutation during shutdown is already part of the designed flow.
// Determinism: the fake manager parks inside requestGlobalShutdown on
// latches; every mutation happens while the drain is provably blocked.
@Tag("concurrency")
public class ShutdownRegistryMutationCharacterizationTest {

    private static final String PROBE_KEY = "mat09d-registry-probe";

    private LxExecutionManagerInt originalExecutionManager;
    private final List<String> handlerEvents = new ArrayList<>();

    @BeforeEach
    public void resetState() {
        ModuleManager.resetForTests();
        this.originalExecutionManager = ModuleFaultSupport.captureTyped(LxExecutionManagerInt.class);
        this.handlerEvents.clear();
    }

    @AfterEach
    public void restoreState() {
        ShutdownControllerModule.resetToDefault();
        ModuleFaultSupport.restoreTyped(LxExecutionManagerInt.class, this.originalExecutionManager);
        ModuleManager.removeAdditionalModule(PROBE_KEY);
        ModuleManager.resetForTests();
    }

    // keyed + typed registry mutations executed while the shutdown
    // drain is blocked must all succeed (the store is not LOCKed during
    // shutdown) and must not disturb the in-flight sequence
    @Test
    public void testRegistryMutationsDuringBlockedDrainSucceedAndShutdownCompletes() throws Exception {
        assertTrue(ModuleManager.addAdditionalModule(PROBE_KEY, "probe-v1"));

        LatchDrainManager drainManager = new LatchDrainManager(this.handlerEvents);
        ModuleFaultSupport.installTyped(LxExecutionManagerInt.class, drainManager);

        RecordingShutdownHandler handler = new RecordingShutdownHandler(this.handlerEvents);
        ShutdownControllerModule.setShutdownHandler(handler);

        AtomicReference<ProcessingResult<Boolean>> shutdownResult = new AtomicReference<>();
        Thread shutdownThread = new Thread(new Runnable() {
            @Override
            public void run() {
                shutdownResult.set(ShutdownControllerModule.shutdown(0));
            }
        }, "mat09d-shutdown-thread");
        shutdownThread.setDaemon(true);
        shutdownThread.start();

        // deterministic rendezvous: the drain is inside
        // requestGlobalShutdown and parked on the release latch
        assertTrue(drainManager.awaitEntered(10L, TimeUnit.SECONDS), "shutdown never reached the execution drain");

        // keyed mutations while the drain is blocked
        assertTrue(ModuleManager.replaceAdditionalModule(PROBE_KEY, "probe-v2"), "keyed replace during drain must succeed");
        assertEquals("probe-v2", ModuleManager.getAdditionalModules(PROBE_KEY));
        assertTrue(ModuleManager.removeAdditionalModule(PROBE_KEY), "keyed remove during drain must succeed");
        assertNull(ModuleManager.getAdditionalModules(PROBE_KEY));

        // typed mutation while the drain is blocked — the drain already
        // holds the manager reference, so the swap cannot affect it
        LxExecutionManagerInt replacement = new LatchDrainManager(this.handlerEvents);
        assertTrue(ModuleManager.replaceModule(LxExecutionManagerInt.class, replacement), "typed replace during drain must succeed");
        assertSame(replacement, ModuleManager.getModule(LxExecutionManagerInt.class));

        drainManager.release();
        shutdownThread.join(15000L);
        assertFalse(shutdownThread.isAlive(), "shutdown did not complete after the drain was released");

        ProcessingResult<Boolean> result = shutdownResult.get();
        assertNotNull(result);
        assertTrue(result.getSuccess(), "the shutdown sequence must complete, got [" + (result == null ? "null" : result.getMessage()) + "]");
        assertEquals(1, drainManager.drainCalls.get(), "the drain must have run exactly once");
        assertTrue(this.handlerEvents.contains("handler-exit"), "the exit handler must still run as the last step");

        // a second shutdown call returns the stored result — the
        // sequence never re-executes even though the registry changed
        ProcessingResult<Boolean> second = ShutdownControllerModule.shutdown(0);
        assertSame(result, second, "the completed shutdown result must be returned verbatim");
        assertEquals(1, drainManager.drainCalls.get(), "the drain must not re-run on a repeated shutdown");
    }

    // removing the execution manager from the registry mid-drain does
    // not affect the in-flight shutdown — the reference was fetched
    // before the drain call — but the removal itself is honored
    // immediately afterwards (characterization of fetch-once semantics)
    @Test
    public void testManagerRemovalDuringDrainDoesNotAffectInFlightShutdown() throws Exception {
        LatchDrainManager drainManager = new LatchDrainManager(this.handlerEvents);
        ModuleFaultSupport.installTyped(LxExecutionManagerInt.class, drainManager);

        RecordingShutdownHandler handler = new RecordingShutdownHandler(this.handlerEvents);
        ShutdownControllerModule.setShutdownHandler(handler);

        AtomicReference<ProcessingResult<Boolean>> shutdownResult = new AtomicReference<>();
        Thread shutdownThread = new Thread(new Runnable() {
            @Override
            public void run() {
                shutdownResult.set(ShutdownControllerModule.shutdown(0));
            }
        }, "mat09d-shutdown-thread-2");
        shutdownThread.setDaemon(true);
        shutdownThread.start();

        assertTrue(drainManager.awaitEntered(10L, TimeUnit.SECONDS), "shutdown never reached the execution drain");

        // typed remove while the drain is blocked — drainExecutionWorkloads
        // already resolved the manager instance, so the removal is a
        // registry-state change only, never a drain abort
        assertTrue(ModuleManager.removeModule(LxExecutionManagerInt.class), "typed remove during drain must succeed");
        assertNull(ModuleManager.getModule(LxExecutionManagerInt.class));

        drainManager.release();
        shutdownThread.join(15000L);
        assertFalse(shutdownThread.isAlive(), "shutdown did not complete after the drain was released");

        ProcessingResult<Boolean> result = shutdownResult.get();
        assertNotNull(result);
        assertTrue(result.getSuccess(), "the in-flight shutdown must complete on the stale manager reference, got [" + (result == null ? "null" : result.getMessage()) + "]");
        assertEquals(1, drainManager.drainCalls.get(), "the drain must have run exactly once on the pre-removal reference");
        assertTrue(this.handlerEvents.contains("handler-exit"));
    }

    // SUPPORT
    private static class RecordingShutdownHandler implements ShutdownHandler {

        private final List<String> events;
        private final int[] receivedStatus;

        private RecordingShutdownHandler(
            List<String> events
        ) {
            this.events = events;
            this.receivedStatus = new int[1];
            this.receivedStatus[0] = -1;
        }

        @Override
        public void shutdown(
            int status
        ) {
            this.receivedStatus[0] = status;
            this.events.add("handler-exit");
        }
    }

    // LxExecutionManagerInt fake whose requestGlobalShutdown parks on
    // latches so the test can mutate the registry mid-drain
    // deterministically; every other method is a recorded stub error
    private static class LatchDrainManager implements LxExecutionManagerInt {

        private final List<String> events;
        private final CountDownLatch enteredLatch;
        private final CountDownLatch releaseLatch;
        private final java.util.concurrent.atomic.AtomicInteger drainCalls;

        private LatchDrainManager(
            List<String> events
        ) {
            this.events = events;
            this.enteredLatch = new CountDownLatch(1);
            this.releaseLatch = new CountDownLatch(1);
            this.drainCalls = new java.util.concurrent.atomic.AtomicInteger(0);
        }

        public boolean awaitEntered(
            long timeout,
            TimeUnit unit
        ) throws InterruptedException {
            return this.enteredLatch.await(timeout, unit);
        }

        public void release() {
            this.releaseLatch.countDown();
        }

        @Override
        public ProcessingResult<String> registerWorkload(
            LxWorkloadInt workload
        ) {
            return ProcessingResult.error(LogStatus.ERROR, "Not supported by the latch drain fake.");
        }

        @Override
        public ProcessingResult<Boolean> unregisterWorkload(
            String workloadId
        ) {
            return ProcessingResult.error(LogStatus.ERROR, "Not supported by the latch drain fake.");
        }

        @Override
        public ProcessingResult<String> runWorkload(
            String workloadId
        ) {
            return ProcessingResult.error(LogStatus.ERROR, "Not supported by the latch drain fake.");
        }

        @Override
        public ProcessingResult<String> runWorkloadSync(
            String workloadId
        ) {
            return ProcessingResult.error(LogStatus.ERROR, "Not supported by the latch drain fake.");
        }

        @Override
        public ProcessingResult<Boolean> requestWorkloadCancellation(
            String workloadRunId,
            String reason
        ) {
            return ProcessingResult.error(LogStatus.ERROR, "Not supported by the latch drain fake.");
        }

        @Override
        public ProcessingResult<Boolean> requestGlobalShutdown(
            long drainTimeoutMillis
        ) {
            this.drainCalls.incrementAndGet();
            this.events.add("exec-drain");
            this.enteredLatch.countDown();

            try {
                this.releaseLatch.await(30L, TimeUnit.SECONDS);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return ProcessingResult.error(LogStatus.WARNING, "Drain interrupted.", e);
            }

            return ProcessingResult.success(LogStatus.INFO, "Drain completed.", true);
        }

        @Override
        public ProcessingResult<List<WorkloadStateSnapshot>> fetchWorkloadStates() {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "No states.", new ArrayList<WorkloadStateSnapshot>());
        }

        @Override
        public ProcessingResult<Boolean> awaitTermination(
            long timeoutMillis
        ) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Nothing to await.", true);
        }

        @Override
        public ProcessingResult<String> addRunListener(
            String workloadRunId,
            LxExecutionListenerInt listener
        ) {
            return ProcessingResult.error(LogStatus.ERROR, "Not supported by the latch drain fake.");
        }
    }
}
