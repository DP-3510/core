package io.github.dp3510.core.lifecycle;
// java
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.ModuleManagerModule;
import io.github.dp3510.core.core.RegistryBootstrapModule;
import io.github.dp3510.core.execution.models.WorkloadStateSnapshot;
import io.github.dp3510.core.interfaces.execution.LxExecutionListenerInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionManagerInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadInt;
import io.github.dp3510.core.interfaces.lifecycle.LxStoppableInt;
import io.github.dp3510.core.interfaces.performance.LxPerformanceMonitorInt;
import io.github.dp3510.core.interfaces.registry.LxRegistryInt;
import io.github.dp3510.core.interfaces.registry.LxRegistryManagerInt;
import io.github.dp3510.core.interfaces.registry.RegistryBootstrapPhase;
import io.github.dp3510.core.interfaces.registry.RootProtectionMode;
import io.github.dp3510.core.modules.ExecutionModule;
import io.github.dp3510.core.registry.RegistryManagerModule;
import io.github.dp3510.core.registry.RegistryModule;
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.tools.debugging.FileLoggingControllerModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class ShutdownControllerModuleTest {

    private final LxPerformanceMonitorInt originalPerformanceMonitor = ModuleManager.getPerformanceMonitor();
    private final FileLoggingControllerModule originalFileLoggingControllerModule = ModuleManager.getFileLoggingControllerModule();
    private final LxExecutionManagerInt originalExecutionManager = ModuleManager.getModule(LxExecutionManagerInt.class);
    private final CoreLifecycleStatus originalLifecycleStatus = ModuleManager.getCoreLifecycleStatus();

    // the execution-manager slot is shared JVM state — remove it before
    // every test so shutdown() does not drain a real manager registered
    // by an earlier test class, then restore it afterwards
    @BeforeEach
    public void detachExecutionManager() {
        ModuleManager.removeModule(LxExecutionManagerInt.class);
    }

    @AfterEach
    public void restoreRuntimeState() {
        ShutdownControllerModule.resetToDefault();
        ModuleManager.setPerformanceMonitor(this.originalPerformanceMonitor);
        ModuleManager.setFileLoggingControllerModule(this.originalFileLoggingControllerModule);

        ModuleManager.removeModule(LxExecutionManagerInt.class);

        if (this.originalExecutionManager != null)
            ModuleManager.addModule(LxExecutionManagerInt.class, this.originalExecutionManager);

        if (this.originalLifecycleStatus != null)
            ModuleManager.setCoreLifecycleStatusForTests(this.originalLifecycleStatus.getState(), this.originalLifecycleStatus.getMessage());
    }

    // SUPPORT
    private static class RecordingShutdownHandler implements ShutdownHandler {

        public final List<String> events;
        public int receivedStatus = -1;

        public RecordingShutdownHandler(
            List<String> events
        ) {
            this.events = events;
        }

        @Override
        public void shutdown(
            int status
        ) {
            this.events.add("handler-exit");
            this.receivedStatus = status;
        }
    }

    private static class RecordingPerformanceMonitor implements LxPerformanceMonitorInt {

        public final List<String> events;
        public boolean active = true;
        public boolean failOnStop = false;
        public CountDownLatch stopEnteredLatch = null;
        public CountDownLatch stopReleaseLatch = null;
        // a-05 ordering probe: invoked inside stop() right after the
        // "monitor-stop" event is recorded — runs strictly AFTER the
        // registry-freeze step, so a probe sampling registry freeze
        // state here observes the post-slot-3 world
        public Runnable stopHook = null;

        public RecordingPerformanceMonitor(
            List<String> events
        ) {
            this.events = events;
        }

        @Override
        public ProcessingResult<Boolean> start() {
            this.active = true;
            return ProcessingResult.success(LogStatus.INFO, "The test performance monitor was started.", true);
        }

        @Override
        public ProcessingResult<TerminalFooterLine> fetchMetricsRow(
            int terminalWidth
        ) {
            return ProcessingResult.error(LogStatus.ERROR, "The test performance monitor does not provide metrics rows.");
        }

        @Override
        public ProcessingResult<Boolean> stop() {
            this.events.add("monitor-stop");

            if (this.stopHook != null)
                this.stopHook.run();

            // optional blocking seam for the concurrent-shutdown test —
            // parks the claiming shutdown inside the sequence so other
            // callers deterministically hit the in-progress guard
            if (this.stopEnteredLatch != null && this.stopReleaseLatch != null) {
                this.stopEnteredLatch.countDown();

                try {
                    this.stopReleaseLatch.await();
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new RuntimeException("The test performance monitor stop was interrupted.", e);
                }
            }

            if (this.failOnStop)
                throw new RuntimeException("The test performance monitor failed to stop on purpose.");

            if (!this.active)
                return ProcessingResult.error(LogStatus.WARNING, "Cannot stop the test performance monitor because it is not active.");

            this.active = false;
            return ProcessingResult.success(LogStatus.INFO, "The test performance monitor was stopped.", true);
        }

        @Override
        public boolean isActive() { return this.active; }
    }

    // TESTS
    @Test
    public void testShutdownStopsPerformanceMonitorBeforeHandlerExit() {
        ModuleManager.setFileLoggingControllerModule(null);

        List<String> events = new ArrayList<String>();
        RecordingPerformanceMonitor monitor = new RecordingPerformanceMonitor(events);
        ModuleManager.setPerformanceMonitor(monitor);

        RecordingShutdownHandler handler = new RecordingShutdownHandler(events);
        ShutdownControllerModule.setShutdownHandler(handler);

        ShutdownControllerModule.shutdown(0);

        assertEquals(2, events.size());
        assertEquals("monitor-stop", events.get(0));
        assertEquals("handler-exit", events.get(1));
        assertEquals(0, handler.receivedStatus);
    }

    @Test
    public void testShutdownWithoutPerformanceMonitorStillRunsHandler() {
        ModuleManager.setFileLoggingControllerModule(null);
        ModuleManager.setPerformanceMonitor(null);

        List<String> events = new ArrayList<String>();
        RecordingShutdownHandler handler = new RecordingShutdownHandler(events);
        ShutdownControllerModule.setShutdownHandler(handler);

        ShutdownControllerModule.shutdown(3);

        assertEquals(1, events.size());
        assertEquals("handler-exit", events.get(0));
        assertEquals(3, handler.receivedStatus);
    }

    @Test
    public void testShutdownProceedsWhenMonitorStopReportsNotActive() {
        ModuleManager.setFileLoggingControllerModule(null);

        List<String> events = new ArrayList<String>();
        RecordingPerformanceMonitor monitor = new RecordingPerformanceMonitor(events);
        monitor.active = false;
        ModuleManager.setPerformanceMonitor(monitor);

        RecordingShutdownHandler handler = new RecordingShutdownHandler(events);
        ShutdownControllerModule.setShutdownHandler(handler);

        ShutdownControllerModule.shutdown(0);

        // the inactive-monitor WARNING result is not escalated; shutdown continues
        assertEquals(2, events.size());
        assertEquals("monitor-stop", events.get(0));
        assertEquals("handler-exit", events.get(1));
        assertEquals(0, handler.receivedStatus);
    }

    @Test
    public void testShutdownContinuesWhenMonitorStopThrows() {
        ModuleManager.setFileLoggingControllerModule(null);

        List<String> events = new ArrayList<String>();
        RecordingPerformanceMonitor monitor = new RecordingPerformanceMonitor(events);
        monitor.failOnStop = true;
        ModuleManager.setPerformanceMonitor(monitor);

        RecordingShutdownHandler handler = new RecordingShutdownHandler(events);
        ShutdownControllerModule.setShutdownHandler(handler);

        ProcessingResult<Boolean> result = ShutdownControllerModule.shutdown(0);

        // a throwing monitor stop() must not skip the remaining steps or
        // the exit handler — the handler still runs and the aggregate
        // result reports the failure
        assertEquals(2, events.size());
        assertEquals("monitor-stop", events.get(0));
        assertEquals("handler-exit", events.get(1));
        assertEquals(0, handler.receivedStatus);
        assertFalse(result.getSuccess());
    }

    // EXE-13 — §5.8 drain wiring
    @Test
    public void testShutdownDrainsExecutionBeforeMonitorStop() {
        ModuleManager.setFileLoggingControllerModule(null);
        ModuleManager.setExecutionModule(new ExecutionModule());

        List<String> events = new ArrayList<String>();
        RecordingExecutionManager executionManager = new RecordingExecutionManager(events, true);
        ModuleManager.addModule(LxExecutionManagerInt.class, executionManager);

        RecordingPerformanceMonitor monitor = new RecordingPerformanceMonitor(events);
        ModuleManager.setPerformanceMonitor(monitor);

        RecordingShutdownHandler handler = new RecordingShutdownHandler(events);
        ShutdownControllerModule.setShutdownHandler(handler);

        ShutdownControllerModule.shutdown(0);

        // drain runs FIRST, then perf monitor, then the exit handler —
        // and the drain budget is EXECUTION_MODULE_SHUTDOWN_DRAIN_MS
        assertEquals(3, events.size());
        assertEquals("exec-drain", events.get(0));
        assertEquals("monitor-stop", events.get(1));
        assertEquals("handler-exit", events.get(2));
        assertEquals(new ExecutionModule().EXECUTION_MODULE_SHUTDOWN_DRAIN_MS, executionManager.receivedDrainMillis);
        assertEquals(0, handler.receivedStatus);
    }

    @Test
    public void testShutdownContinuesWhenExecutionDrainFails() {
        ModuleManager.setFileLoggingControllerModule(null);

        List<String> events = new ArrayList<String>();
        RecordingExecutionManager executionManager = new RecordingExecutionManager(events, false);
        ModuleManager.addModule(LxExecutionManagerInt.class, executionManager);

        RecordingPerformanceMonitor monitor = new RecordingPerformanceMonitor(events);
        ModuleManager.setPerformanceMonitor(monitor);

        RecordingShutdownHandler handler = new RecordingShutdownHandler(events);
        ShutdownControllerModule.setShutdownHandler(handler);

        ShutdownControllerModule.shutdown(7);

        // a failed drain is best-effort — the rest of the sequence still runs
        assertEquals(3, events.size());
        assertEquals("exec-drain", events.get(0));
        assertEquals("monitor-stop", events.get(1));
        assertEquals("handler-exit", events.get(2));
        assertEquals(7, handler.receivedStatus);
    }

    // D9 minimal option (b) — re-entry after a completed shutdown
    // returns the stored result; the sequence never runs twice
    @Test
    public void testShutdownAfterCompletedShutdownReturnsStoredResult() {
        ModuleManager.setFileLoggingControllerModule(null);
        ModuleManager.setPerformanceMonitor(null);

        List<String> events = new ArrayList<String>();
        RecordingShutdownHandler handler = new RecordingShutdownHandler(events);
        ShutdownControllerModule.setShutdownHandler(handler);

        ProcessingResult<Boolean> firstResult = ShutdownControllerModule.shutdown(0);
        ProcessingResult<Boolean> secondResult = ShutdownControllerModule.shutdown(9);

        assertTrue(firstResult.getSuccess());
        assertTrue(secondResult.getSuccess());
        assertSame(firstResult, secondResult);

        // the exit handler ran exactly once with the FIRST status — the
        // second call's status [9] never reached the sequence
        assertEquals(1, events.size());
        assertEquals("handler-exit", events.get(0));
        assertEquals(0, handler.receivedStatus);

        assertEquals(CoreLifecycleState.TERMINATED, ModuleManager.getCoreLifecycleStatus().getState());
    }

    // D9 minimal option (b) — concurrent shutdown calls: exactly one
    // caller claims and runs the sequence; the others get the
    // in-progress result without executing any step
    @Test
    public void testConcurrentShutdownCallsExecuteSequenceOnce() throws Exception {
        ModuleManager.setFileLoggingControllerModule(null);

        List<String> events = new ArrayList<String>();
        RecordingPerformanceMonitor monitor = new RecordingPerformanceMonitor(events);
        monitor.stopEnteredLatch = new CountDownLatch(1);
        monitor.stopReleaseLatch = new CountDownLatch(1);
        ModuleManager.setPerformanceMonitor(monitor);

        RecordingShutdownHandler handler = new RecordingShutdownHandler(events);
        ShutdownControllerModule.setShutdownHandler(handler);

        final int callerCount = 4;
        final CountDownLatch callersReady = new CountDownLatch(callerCount);
        final CountDownLatch callersDone = new CountDownLatch(callerCount - 1);
        final List<ProcessingResult<Boolean>> results = new ArrayList<ProcessingResult<Boolean>>();

        for (int i = 0; i < callerCount; i++)
            results.add(null);

        Thread[] callers = new Thread[callerCount];

        for (int i = 0; i < callerCount; i++) {
            final int index = i;
            callers[i] = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        callersReady.countDown();
                        results.set(index, ShutdownControllerModule.shutdown(0));
                    }
                    finally {
                        callersDone.countDown();
                    }
                }
            });
            callers[i].start();
        }

        // all callers are about to enter shutdown(); the first claim
        // parks inside monitor.stop() until released below
        assertTrue(callersReady.await(10L, TimeUnit.SECONDS), "shutdown callers never started.");
        assertTrue(monitor.stopEnteredLatch.await(10L, TimeUnit.SECONDS), "the claiming shutdown never reached the monitor stop step.");

        // the non-claiming callers must all return the in-progress
        // result while the claimer is still parked — callersDone counts
        // down callerCount - 1 because the claimer cannot finish yet
        assertTrue(callersDone.await(10L, TimeUnit.SECONDS), "the non-claiming shutdown callers did not return the in-progress result.");

        monitor.stopReleaseLatch.countDown();

        for (int i = 0; i < callerCount; i++)
            callers[i].join(10000L);

        int completedCount = 0;
        int inProgressCount = 0;

        for (int i = 0; i < callerCount; i++) {
            assertNotNull(results.get(i));
            assertTrue(results.get(i).getSuccess());

            if (results.get(i).getLogStatus() == LogStatus.WARNING)
                inProgressCount++;
            else
                completedCount++;
        }

        assertEquals(1, completedCount);
        assertEquals(callerCount - 1, inProgressCount);

        // the shutdown body executed exactly once
        assertEquals(2, events.size());
        assertEquals("monitor-stop", events.get(0));
        assertEquals("handler-exit", events.get(1));
        assertEquals(0, handler.receivedStatus);
    }

    // SUPPORT
    private static class RecordingExecutionManager implements LxExecutionManagerInt {

        public final List<String> events;
        public final boolean drainSucceeds;
        public long receivedDrainMillis = -1L;

        public RecordingExecutionManager(
            List<String> events,
            boolean drainSucceeds
        ) {
            this.events = events;
            this.drainSucceeds = drainSucceeds;
        }

        @Override
        public ProcessingResult<String> registerWorkload(
            LxWorkloadInt workload
        ) {
            return ProcessingResult.error(LogStatus.ERROR, "Not supported by the recording fake.");
        }

        @Override
        public ProcessingResult<Boolean> unregisterWorkload(
            String workloadId
        ) {
            return ProcessingResult.error(LogStatus.ERROR, "Not supported by the recording fake.");
        }

        @Override
        public ProcessingResult<String> runWorkload(
            String workloadId
        ) {
            return ProcessingResult.error(LogStatus.ERROR, "Not supported by the recording fake.");
        }

        @Override
        public ProcessingResult<String> runWorkloadSync(
            String workloadId
        ) {
            return ProcessingResult.error(LogStatus.ERROR, "Not supported by the recording fake.");
        }

        @Override
        public ProcessingResult<Boolean> requestWorkloadCancellation(
            String workloadRunId,
            String reason
        ) {
            return ProcessingResult.error(LogStatus.ERROR, "Not supported by the recording fake.");
        }

        @Override
        public ProcessingResult<Boolean> requestGlobalShutdown(
            long drainTimeoutMillis
        ) {
            this.events.add("exec-drain");
            this.receivedDrainMillis = drainTimeoutMillis;

            if (!this.drainSucceeds)
                return ProcessingResult.error(LogStatus.ERROR, "Drain failed on purpose.");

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
            return ProcessingResult.error(LogStatus.ERROR, "Not supported by the recording fake.");
        }
    }

    // lifecycle-hardening a-05 — ORDER PIN (shared contract with b-02's
    // step-list test): the registry freeze MUST run AFTER the drain and
    // the teardown walk and BEFORE the performance-monitor/perf-module/
    // file-logging stops. Proven deterministically: the drain parks on
    // latches while the consumer store is still mutable (a drain-window
    // write lands), the teardown-walk candidate samples the store as
    // NOT frozen, the monitor stopHook samples it as frozen.
    @Test
    public void testRegistryFreezeRunsAtSlot3AfterDrainAndWalkBeforeMonitorStop() throws Exception {
        ModuleManager.resetForTests();
        ModuleManager.setFileLoggingControllerModule(null);
        ModuleManager.setExecutionModule(new ExecutionModule());

        try {
            RegistryBootstrapModule registryBootstrap = new RegistryBootstrapModule();
            assertTrue(registryBootstrap.processing().getSuccess(), "registry bootstrap must open the manager.");

            LxRegistryManagerInt registryManager = ModuleManager.getRegistryManager();
            assertTrue(registryManager instanceof RegistryManagerModule);

            RegistryModule consumerStore = new RegistryModule("freeze-probe-store", false);
            assertTrue(registryManager.registerRegistry(consumerStore).getSuccess());
            assertTrue(consumerStore.register("freeze-probe", "pre-drain", "v").getSuccess());

            List<String> events = new ArrayList<String>();

            LatchDrainExecutionManager executionManager = new LatchDrainExecutionManager(events);
            ModuleManager.addModule(LxExecutionManagerInt.class, executionManager);

            AtomicReference<Boolean> frozenDuringWalk = new AtomicReference<Boolean>();
            FreezeProbeTeardown walkProbe = new FreezeProbeTeardown(consumerStore, frozenDuringWalk, events);
            ModuleManager.addAdditionalModule("freeze-probe-walk", walkProbe);

            RecordingPerformanceMonitor monitor = new RecordingPerformanceMonitor(events);
            AtomicBoolean frozenAtMonitorStop = new AtomicBoolean(false);
            monitor.stopHook = new Runnable() {
                @Override
                public void run() {
                    frozenAtMonitorStop.set(consumerStore.areMutationsTerminated());
                }
            };
            ModuleManager.setPerformanceMonitor(monitor);

            RecordingShutdownHandler handler = new RecordingShutdownHandler(events);
            ShutdownControllerModule.setShutdownHandler(handler);

            AtomicReference<ProcessingResult<Boolean>> shutdownResult = new AtomicReference<ProcessingResult<Boolean>>();
            Thread shutdownThread = new Thread(new Runnable() {
                @Override
                public void run() {
                    shutdownResult.set(ShutdownControllerModule.shutdown(0));
                }
            }, "a05-freeze-shutdown");
            shutdownThread.setDaemon(true);
            shutdownThread.start();

            // deterministic rendezvous: the drain is parked inside
            // requestGlobalShutdown — the freeze slot has NOT run yet,
            // so consumer-store mutations must still land (drain-window
            // writes are legitimate; only module-domain stores are gated
            // by a-02 during SHUTTING_DOWN)
            assertTrue(executionManager.awaitEntered(10L, TimeUnit.SECONDS), "shutdown never reached the execution drain.");
            assertFalse(consumerStore.areMutationsTerminated(), "the consumer store must not be frozen while the drain is still running.");
            assertTrue(consumerStore.register("freeze-probe", "drain-window", "v").getSuccess(), "a consumer-store write during the drain window must succeed.");

            executionManager.release();
            shutdownThread.join(15000L);
            assertFalse(shutdownThread.isAlive(), "shutdown did not complete after the drain was released.");

            ProcessingResult<Boolean> result = shutdownResult.get();
            assertNotNull(result);
            assertTrue(result.getSuccess(), "shutdown must succeed, got [" + (result == null ? "null" : result.getMessage()) + "]");

            // slot-3 position proof: the teardown walk (step 2) observed
            // the store UNFROZEN and the monitor stop (step 4) observed
            // it FROZEN — the freeze ran exactly between them
            assertEquals(Boolean.FALSE, frozenDuringWalk.get(), "the teardown walk must run before the registry freeze.");
            assertTrue(frozenAtMonitorStop.get(), "the registry freeze must run before the performance monitor stop.");
            assertTrue(events.contains("handler-exit"), "the exit handler must still run last.");

            // post-shutdown: registry-set + entry mutations denied,
            // reads stay live, phase TERMINATED, lifecycle TERMINATED
            // (the CoreLifecycleStatus whitelist let the post-sequence
            // mark land on the frozen MODULE_STORE)
            assertEquals(RegistryBootstrapPhase.TERMINATED, registryManager.getBootstrapPhase());
            assertFalse(registryManager.registerRegistry(new RegistryModule("late-store", false)).getSuccess());
            assertFalse(registryManager.unregisterRegistry("freeze-probe-store").getSuccess());
            assertTrue(consumerStore.areMutationsTerminated());
            assertFalse(consumerStore.register("freeze-probe", "post-freeze", "v").getSuccess());
            assertFalse(consumerStore.replace("freeze-probe", "drain-window", "v2").getSuccess());
            assertFalse(consumerStore.remove("drain-window").getSuccess());
            assertEquals("v", consumerStore.get("drain-window"));
            assertTrue(consumerStore.getEntries().size() >= 2);
            assertNotNull(registryManager.getRegistry("freeze-probe-store"));
            assertTrue(registryManager.getRegistryIds().contains("freeze-probe-store"));
            assertEquals(CoreLifecycleState.TERMINATED, ModuleManager.getCoreLifecycleStatus().getState());
        }
        finally {
            // the freeze latches MUTATIONS_TERMINATED on every registered
            // store including MODULE_STORE — only a full test reset
            // restores a writable registry for the shared-state restores
            // in @AfterEach and for later test classes
            ModuleManager.resetForTests();
        }
    }

    // a-05 — full bootstrap (COMPLETED) -> shutdown: the freeze latches
    // TERMINATED on the manager and freezes the root AND consumer
    // stores; reads and lock transitions stay live
    @Test
    public void testShutdownFreezesRegistryManagementAfterCompletedBootstrap() {
        ModuleManager.resetForTests();
        ModuleManager.setFileLoggingControllerModule(null);
        ModuleManager.setPerformanceMonitor(null);

        try {
            RegistryBootstrapModule registryBootstrap = new RegistryBootstrapModule();
            assertTrue(registryBootstrap.processing().getSuccess());

            LxRegistryManagerInt registryManager = ModuleManager.getRegistryManager();
            assertTrue(registryManager instanceof RegistryManagerModule);

            RegistryModule consumerStore = new RegistryModule("freeze-full-store", false);
            assertTrue(registryManager.registerRegistry(consumerStore).getSuccess());
            assertTrue(consumerStore.register("freeze-full", "entry", "v").getSuccess());

            // drive the manager to COMPLETED directly (the protection
            // mode/root-lock ceremony is RegistryBootstrapModule's
            // concern, not this step's)
            assertTrue(((RegistryManagerModule) registryManager).completeBootstrap().getSuccess());
            assertEquals(RegistryBootstrapPhase.COMPLETED, registryManager.getBootstrapPhase());

            List<String> events = new ArrayList<String>();
            RecordingShutdownHandler handler = new RecordingShutdownHandler(events);
            ShutdownControllerModule.setShutdownHandler(handler);

            ProcessingResult<Boolean> result = ShutdownControllerModule.shutdown(0);

            assertTrue(result.getSuccess(), "shutdown must succeed, got [" + result.getMessage() + "]");
            assertEquals(1, events.size());
            assertEquals("handler-exit", events.get(0));

            // manager-level freeze: phase TERMINATED, every registry-set
            // mutation denied, reads open
            assertEquals(RegistryBootstrapPhase.TERMINATED, registryManager.getBootstrapPhase());
            assertFalse(registryManager.registerRegistry(new RegistryModule("post-freeze-store", false)).getSuccess());
            assertFalse(registryManager.registerRegistry(new RegistryModule("post-freeze-root", true)).getSuccess());
            assertFalse(registryManager.unregisterRegistry("freeze-full-store").getSuccess());
            assertFalse(registryManager.unregisterRegistry(LxRegistryManagerInt.ROOT_REGISTRY_ID).getSuccess());
            assertNotNull(registryManager.getRegistry("freeze-full-store"));
            assertNotNull(registryManager.getRootRegistry());
            assertTrue(registryManager.getRegistryIds().contains("freeze-full-store"));
            assertFalse(registryManager.completeBootstrap().getSuccess());

            // entry-level freeze on the consumer store AND the root
            // registry module; reads + lock transitions stay live
            assertTrue(consumerStore.areMutationsTerminated());
            assertFalse(consumerStore.register("freeze-full", String.class, "late").getSuccess());
            assertFalse(consumerStore.register("freeze-full", "late-key", "v").getSuccess());
            assertEquals("v", consumerStore.get("entry"));
            assertTrue(consumerStore.exists("entry"));

            LxRegistryInt rootRegistry = registryManager.getRootRegistry();
            assertTrue(rootRegistry instanceof RegistryModule);
            assertTrue(((RegistryModule) rootRegistry).areMutationsTerminated());

            // the a-02 module-domain gate still denies post-TERMINATED
            assertFalse(ModuleManager.addAdditionalModule("post-shutdown-module", new Object()));

            // the CoreLifecycleStatus whitelist let the post-sequence
            // TERMINATED mark land on the frozen MODULE_STORE
            assertEquals(CoreLifecycleState.TERMINATED, ModuleManager.getCoreLifecycleStatus().getState());
        }
        finally {
            ModuleManager.resetForTests();
        }
    }

    // a-05 — absent manager: the freeze slot is a silent no-op and the
    // sequence still succeeds end-to-end
    @Test
    public void testShutdownWithoutRegistryManagerLeavesFreezeSlotInert() {
        ModuleManager.resetForTests();
        ModuleManager.setFileLoggingControllerModule(null);
        ModuleManager.setPerformanceMonitor(null);

        assertNull(ModuleManager.getRegistryManager());

        List<String> events = new ArrayList<String>();
        RecordingShutdownHandler handler = new RecordingShutdownHandler(events);
        ShutdownControllerModule.setShutdownHandler(handler);

        ProcessingResult<Boolean> result = ShutdownControllerModule.shutdown(0);

        assertTrue(result.getSuccess(), "shutdown must succeed without a registry manager, got [" + result.getMessage() + "]");
        assertEquals(1, events.size());
        assertEquals("handler-exit", events.get(0));
        assertEquals(CoreLifecycleState.TERMINATED, ModuleManager.getCoreLifecycleStatus().getState());

        ModuleManager.resetForTests();
    }

    // a-05 — foreign LxRegistryManagerInt: the impl-cast trust model
    // skips the freeze quietly (a foreign manager cannot prove the
    // terminate path); the sequence still succeeds
    @Test
    public void testShutdownSkipsForeignRegistryManager() {
        ModuleManager.resetForTests();
        ModuleManager.setFileLoggingControllerModule(null);
        ModuleManager.setPerformanceMonitor(null);

        try {
            ForeignRegistryManagerStub foreignManager = new ForeignRegistryManagerStub();
            ((ModuleManagerModule) ModuleManager.getModuleRegistry()).storeFixedRootModule(ModuleManagerModule.REGISTRY_MANAGER_KEY, foreignManager);
            assertSame(foreignManager, ModuleManager.getRegistryManager());

            List<String> events = new ArrayList<String>();
            RecordingShutdownHandler handler = new RecordingShutdownHandler(events);
            ShutdownControllerModule.setShutdownHandler(handler);

            ProcessingResult<Boolean> result = ShutdownControllerModule.shutdown(0);

            assertTrue(result.getSuccess(), "shutdown must succeed with a foreign registry manager, got [" + result.getMessage() + "]");
            assertEquals(1, events.size());
            assertEquals("handler-exit", events.get(0));
            // the foreign manager was never touched — its phase is whatever
            // the stub reports, unchanged by the shutdown sequence
            assertEquals(RegistryBootstrapPhase.COMPLETED, foreignManager.getBootstrapPhase());
        }
        finally {
            ModuleManager.resetForTests();
        }
    }

    // a-05 — freeze-step failure isolation: a throwing
    // terminateRegistryManagement is caught inside the step, aggregated
    // into stepsFailed (shutdown result reports failure) and never
    // blocks the remaining steps or the JVM-exit handler
    @Test
    public void testShutdownFreezeFailureIsIsolatedAndAggregated() {
        ModuleManager.resetForTests();
        ModuleManager.setFileLoggingControllerModule(null);
        ModuleManager.setPerformanceMonitor(null);

        try {
            FailingFreezeManager failingManager = new FailingFreezeManager();
            ((ModuleManagerModule) ModuleManager.getModuleRegistry()).storeFixedRootModule(ModuleManagerModule.REGISTRY_MANAGER_KEY, failingManager);

            List<String> events = new ArrayList<String>();
            RecordingShutdownHandler handler = new RecordingShutdownHandler(events);
            ShutdownControllerModule.setShutdownHandler(handler);

            ProcessingResult<Boolean> result = ShutdownControllerModule.shutdown(0);

            assertFalse(result.getSuccess(), "a freeze-step failure must be aggregated into the shutdown result.");
            assertEquals(1, events.size());
            assertEquals("handler-exit", events.get(0));
            assertEquals(0, handler.receivedStatus);
            // the sequence still ran to completion — TERMINATED is marked
            // regardless of step failures
            assertEquals(CoreLifecycleState.TERMINATED, ModuleManager.getCoreLifecycleStatus().getState());
        }
        finally {
            ModuleManager.resetForTests();
        }
    }

    // EXIT WATCHDOG — the default shutdown handler arms a daemon
    // watchdog that halts with the SAME exit status after a bounded
    // delay; package-private seams inject a recording halter and a
    // short delay so the behavior is proven hermetically (Runtime.halt
    // itself is never invoked by tests)
    @Test
    public void testShutdownWatchdogArmsOnceIsDaemonAndDoesNotFireEarly() {
        List<Integer> halts = new ArrayList<Integer>();
        ShutdownControllerModule.SHUTDOWN_WATCHDOG_HALTER = status -> halts.add(status);
        ShutdownControllerModule.SHUTDOWN_WATCHDOG_DELAY_MS = 60000L;

        Thread first = ShutdownControllerModule.armShutdownWatchdog(0);
        Thread second = ShutdownControllerModule.armShutdownWatchdog(9);

        // double-arm guard: the second call returns the SAME thread and
        // the first status wins — the sequence runs exactly once anyway
        assertNotNull(first);
        assertSame(first, second);
        assertTrue(first.isDaemon(), "the exit watchdog must be a daemon thread.");
        assertEquals("shutdown-watchdog", first.getName());
        assertTrue(halts.isEmpty(), "the watchdog must not fire before the delay elapses.");
    }

    @Test
    public void testShutdownWatchdogHaltsWithSameStatusAfterDelay() throws Exception {
        List<Integer> halts = new ArrayList<Integer>();
        ShutdownControllerModule.SHUTDOWN_WATCHDOG_HALTER = status -> halts.add(status);
        ShutdownControllerModule.SHUTDOWN_WATCHDOG_DELAY_MS = 50L;

        Thread watchdog = ShutdownControllerModule.armShutdownWatchdog(42);
        assertNotNull(watchdog);
        assertTrue(watchdog.isDaemon());
        assertTrue(halts.isEmpty(), "the watchdog fired before its delay elapsed.");

        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10L);
        while (halts.isEmpty() && System.nanoTime() < deadline)
            Thread.sleep(10L);

        assertEquals(1, halts.size(), "the watchdog must halt exactly once.");
        assertEquals(42, halts.get(0).intValue(), "the watchdog must halt with the SAME exit status.");
    }

    // SUPPORT — a-05: RecordingExecutionManager whose drain parks on
    // latches so the test can mutate registries mid-drain
    private static class LatchDrainExecutionManager extends RecordingExecutionManager {

        private final CountDownLatch enteredLatch = new CountDownLatch(1);
        private final CountDownLatch releaseLatch = new CountDownLatch(1);

        public LatchDrainExecutionManager(
            List<String> events
        ) {
            super(events, true);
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
        public ProcessingResult<Boolean> requestGlobalShutdown(
            long drainTimeoutMillis
        ) {
            this.enteredLatch.countDown();

            try {
                this.releaseLatch.await(30L, TimeUnit.SECONDS);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return ProcessingResult.error(LogStatus.WARNING, "Drain interrupted.", e);
            }

            return super.requestGlobalShutdown(drainTimeoutMillis);
        }
    }

    // SUPPORT — a-05: teardown-walk candidate (step 2) that samples the
    // consumer store's freeze state while the walk runs — must observe
    // NOT frozen because the freeze slot is step 3
    private static class FreezeProbeTeardown implements LxStoppableInt {

        private final RegistryModule store;
        private final AtomicReference<Boolean> frozenSample;
        private final List<String> events;

        public FreezeProbeTeardown(
            RegistryModule store,
            AtomicReference<Boolean> frozenSample,
            List<String> events
        ) {
            this.store = store;
            this.frozenSample = frozenSample;
            this.events = events;
        }

        @Override
        public ProcessingResult<Boolean> stop() {
            this.frozenSample.set(this.store.areMutationsTerminated());
            this.events.add("walk-stop");
            return ProcessingResult.success(LogStatus.INFO, "The freeze probe teardown ran.", true);
        }
    }

    // SUPPORT — a-05: foreign LxRegistryManagerInt that cannot prove the
    // terminate path — every SPI returns a trivial denial/empty shape
    private static class ForeignRegistryManagerStub implements LxRegistryManagerInt {

        @Override
        public ProcessingResult<Boolean> registerRegistry(LxRegistryInt registry) {
            return ProcessingResult.error(LogStatus.ERROR, "Foreign stub does not support registerRegistry.");
        }

        @Override
        public ProcessingResult<Boolean> unregisterRegistry(String registryId) {
            return ProcessingResult.error(LogStatus.ERROR, "Foreign stub does not support unregisterRegistry.");
        }

        @Override
        public LxRegistryInt getRegistry(String registryId) { return null; }

        @Override
        public ProcessingResult<LxRegistryInt> requireRegistry(String registryId) {
            return ProcessingResult.error(LogStatus.ERROR, "Foreign stub does not support requireRegistry.");
        }

        @Override
        public Set<String> getRegistryIds() { return new LinkedHashSet<String>(); }

        @Override
        public LxRegistryInt getRootRegistry() { return null; }

        @Override
        public RegistryBootstrapPhase getBootstrapPhase() { return RegistryBootstrapPhase.COMPLETED; }

        @Override
        public ProcessingResult<RegistryBootstrapPhase> completeBootstrap() {
            return ProcessingResult.error(LogStatus.ERROR, "Foreign stub does not support completeBootstrap.");
        }

        @Override
        public RootProtectionMode getProtectionMode() { return null; }
    }

    // SUPPORT — a-05: RegistryManagerModule whose freeze throws, to
    // prove the slot-3 step isolates the failure like every other step
    private static class FailingFreezeManager extends RegistryManagerModule {

        @Override
        public ProcessingResult<Boolean> terminateRegistryManagement() {
            throw new RuntimeException("Registry freeze failed on purpose.");
        }
    }
}
