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
import io.github.dp3510.core.core.RegistryBootstrapModule;
import io.github.dp3510.core.execution.models.WorkloadStateSnapshot;
import io.github.dp3510.core.fault.ModuleFaultSupport;
import io.github.dp3510.core.interfaces.execution.LxExecutionListenerInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionManagerInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadInt;
import io.github.dp3510.core.interfaces.registry.LxRegistryManagerInt;
import io.github.dp3510.core.interfaces.registry.RegistryBootstrapPhase;
import io.github.dp3510.core.registry.RegistryModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

import static org.junit.jupiter.api.Assertions.*;

// mat-09d leg 3 — registry-mutation-during-shutdown CHARACTERIZATION.
// Updated for lifecycle-hardening a-02: the module registry
// (ModuleManagerModule MODULE_STORE) is now LIFECYCLE-GATED — once the
// shutdown sequence latches SHUTTING_DOWN (before the drain) every
// module-domain mutation is denied with WARNING while reads stay open.
// This test pins the gated contract:
//   - keyed add/replace/remove and typed replace/remove attempted while
//     ShutdownControllerModule.shutdown drains are REJECTED — the store
//     is not LOCKed, the lifecycle gate denies them;
//   - the in-flight shutdown is unaffected: drainExecutionWorkloads
//     fetches LxExecutionManagerInt/ExecutionModule once at sequence
//     start, and the denied mutations change nothing for the running
//     sequence anyway;
//   - the shutdown itself writes CoreLifecycleStatus into the same
//     registry after the drain (markLifecycleStatus) — whitelisted by
//     the gate in every lifecycle state, so the lifecycle machine can
//     still record SHUTTING_DOWN and TERMINATED.
// Determinism: the fake manager parks inside requestGlobalShutdown on
// latches; every mutation happens while the drain is provably blocked
// and the SHUTTING_DOWN mark is already latched.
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
    // drain is blocked must all be REJECTED by the a-02 lifecycle gate
    // (SHUTTING_DOWN is already latched) and must not disturb the
    // in-flight sequence; reads stay open throughout
    @Test
    public void testRegistryMutationsDuringBlockedDrainAreDeniedAndShutdownCompletes() throws Exception {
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

        // keyed mutations while the drain is blocked — the a-02
        // lifecycle gate denies them (SHUTTING_DOWN latched); the
        // stored value is untouched and reads stay open
        assertFalse(ModuleManager.replaceAdditionalModule(PROBE_KEY, "probe-v2"), "keyed replace during drain must be denied by the lifecycle gate");
        assertEquals("probe-v1", ModuleManager.getAdditionalModules(PROBE_KEY), "the denied replace must not change the stored value");
        assertFalse(ModuleManager.addAdditionalModule(PROBE_KEY + "-late", "probe-late"), "keyed add during drain must be denied by the lifecycle gate");
        assertNull(ModuleManager.getAdditionalModules(PROBE_KEY + "-late"));
        assertFalse(ModuleManager.removeAdditionalModule(PROBE_KEY), "keyed remove during drain must be denied by the lifecycle gate");
        assertEquals("probe-v1", ModuleManager.getAdditionalModules(PROBE_KEY), "the denied remove must not change the stored value");

        // typed mutation while the drain is blocked — the drain already
        // holds the manager reference, and the gate denies the write
        // anyway, so the swap cannot affect it
        LxExecutionManagerInt replacement = new LatchDrainManager(this.handlerEvents);
        assertFalse(ModuleManager.replaceModule(LxExecutionManagerInt.class, replacement), "typed replace during drain must be denied by the lifecycle gate");
        assertSame(drainManager, ModuleManager.getModule(LxExecutionManagerInt.class), "the denied replace must leave the original manager registered");

        drainManager.release();
        shutdownThread.join(15000L);
        assertFalse(shutdownThread.isAlive(), "shutdown did not complete after the drain was released");

        ProcessingResult<Boolean> result = shutdownResult.get();
        assertNotNull(result);
        assertTrue(result.getSuccess(), "the shutdown sequence must complete, got [" + (result == null ? "null" : result.getMessage()) + "]");
        assertEquals(1, drainManager.drainCalls.get(), "the drain must have run exactly once");
        assertTrue(this.handlerEvents.contains("handler-exit"), "the exit handler must still run as the last step");

        // post-completion the lifecycle is TERMINATED — the gate still
        // denies module mutations while reads stay open
        assertFalse(ModuleManager.removeAdditionalModule(PROBE_KEY), "keyed remove after TERMINATED must be denied");
        assertEquals("probe-v1", ModuleManager.getAdditionalModules(PROBE_KEY));
        assertSame(drainManager, ModuleManager.getModule(LxExecutionManagerInt.class));

        // a second shutdown call returns the stored result — the
        // sequence never re-executes even though the registry was probed
        ProcessingResult<Boolean> second = ShutdownControllerModule.shutdown(0);
        assertSame(result, second, "the completed shutdown result must be returned verbatim");
        assertEquals(1, drainManager.drainCalls.get(), "the drain must not re-run on a repeated shutdown");
    }

    // removing the execution manager from the registry mid-drain is now
    // DENIED by the a-02 lifecycle gate — the removal attempt changes
    // nothing for the in-flight shutdown (which holds the manager
    // reference anyway) and the entry survives intact
    @Test
    public void testManagerRemovalDuringDrainIsDeniedAndDoesNotAffectInFlightShutdown() throws Exception {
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

        // typed remove while the drain is blocked — denied by the
        // lifecycle gate; drainExecutionWorkloads already resolved the
        // manager instance, so even a successful removal would have been
        // a registry-state change only, never a drain abort
        assertFalse(ModuleManager.removeModule(LxExecutionManagerInt.class), "typed remove during drain must be denied by the lifecycle gate");
        assertSame(drainManager, ModuleManager.getModule(LxExecutionManagerInt.class), "the denied remove must leave the manager registered");

        drainManager.release();
        shutdownThread.join(15000L);
        assertFalse(shutdownThread.isAlive(), "shutdown did not complete after the drain was released");

        ProcessingResult<Boolean> result = shutdownResult.get();
        assertNotNull(result);
        assertTrue(result.getSuccess(), "the in-flight shutdown must complete on the stale manager reference, got [" + (result == null ? "null" : result.getMessage()) + "]");
        assertEquals(1, drainManager.drainCalls.get(), "the drain must have run exactly once on the pre-removal reference");
        assertTrue(this.handlerEvents.contains("handler-exit"));
    }

    // lifecycle-hardening a-05 — the registry freeze at shutdown slot-3:
    // consumer-store writes DURING the blocked drain still land (the
    // freeze has not run yet — drain-window writes are legitimate), and
    // once the sequence passes slot-3 every RegistryModule entry
    // mutation is permanently denied while reads stay live
    @Test
    public void testConsumerRegistryWritesLandDuringDrainAndFreezeAfterSlot3() throws Exception {
        RegistryBootstrapModule registryBootstrap = new RegistryBootstrapModule();
        assertTrue(registryBootstrap.processing().getSuccess(), "registry bootstrap must open the manager.");

        LxRegistryManagerInt registryManager = ModuleManager.getRegistryManager();
        assertNotNull(registryManager);

        RegistryModule consumerStore = new RegistryModule("mat09d-consumer-store", false);
        assertTrue(registryManager.registerRegistry(consumerStore).getSuccess());
        assertTrue(consumerStore.register("mat09d", "pre-drain", "v").getSuccess());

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
        }, "mat09d-freeze-shutdown-thread");
        shutdownThread.setDaemon(true);
        shutdownThread.start();

        // deterministic rendezvous: the drain is parked — slot-3 has
        // NOT run, so the consumer store is still mutable
        assertTrue(drainManager.awaitEntered(10L, TimeUnit.SECONDS), "shutdown never reached the execution drain");
        assertFalse(consumerStore.areMutationsTerminated(), "the consumer store must not be frozen while the drain is blocked.");
        assertTrue(consumerStore.register("mat09d", "drain-window", "v").getSuccess(), "a consumer-store write during the drain window must land.");
        assertEquals("v", consumerStore.get("drain-window"));

        drainManager.release();
        shutdownThread.join(15000L);
        assertFalse(shutdownThread.isAlive(), "shutdown did not complete after the drain was released");

        ProcessingResult<Boolean> result = shutdownResult.get();
        assertNotNull(result);
        assertTrue(result.getSuccess(), "the shutdown sequence must complete, got [" + (result == null ? "null" : result.getMessage()) + "]");
        assertTrue(this.handlerEvents.contains("handler-exit"), "the exit handler must still run as the last step");

        // post-slot-3: the freeze denied every entry mutation on the
        // consumer store and latched the manager TERMINATED; reads stay
        // live and the drain-window write is still readable
        assertEquals(RegistryBootstrapPhase.TERMINATED, registryManager.getBootstrapPhase());
        assertTrue(consumerStore.areMutationsTerminated());
        assertFalse(consumerStore.register("mat09d", "post-freeze", "v").getSuccess());
        assertFalse(consumerStore.replace("mat09d", "drain-window", "v2").getSuccess());
        assertFalse(consumerStore.remove("drain-window").getSuccess());
        assertEquals("v", consumerStore.get("drain-window"));
        assertNotNull(registryManager.getRegistry("mat09d-consumer-store"));
        assertFalse(registryManager.registerRegistry(new RegistryModule("mat09d-late", false)).getSuccess());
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
