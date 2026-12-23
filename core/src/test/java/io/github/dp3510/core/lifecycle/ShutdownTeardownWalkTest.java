package io.github.dp3510.core.lifecycle;
// java
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.execution.models.WorkloadStateSnapshot;
import io.github.dp3510.core.interfaces.execution.LxExecutionListenerInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionManagerInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadInt;
import io.github.dp3510.core.interfaces.lifecycle.LxStoppableInt;
import io.github.dp3510.core.interfaces.lifecycle.LxTeardownInt;
import io.github.dp3510.core.interfaces.lifecycle.TeardownOwnership;
import io.github.dp3510.core.interfaces.performance.LxAdaptivePolicyInt;
import io.github.dp3510.core.interfaces.performance.LxGcMonitoringInt;
import io.github.dp3510.core.interfaces.performance.LxMemoryManagementInt;
import io.github.dp3510.core.interfaces.performance.LxPerfMetricsInt;
import io.github.dp3510.core.interfaces.performance.LxPerfModuleInt;
import io.github.dp3510.core.interfaces.performance.LxPerformanceConstraintsInt;
import io.github.dp3510.core.interfaces.performance.LxPerformanceMonitorInt;
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.tools.debugging.FileLoggingControllerModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// lifecycle-hardening b-02 — registry-driven teardown walk coverage:
// pinned step order, APP->CORE_INFRA LIFO invocation order,
// EXTERNAL/non-stoppable/self/explicit-step-owned exclusions,
// per-candidate failure isolation, WARNING non-fatality, idempotent
// single-flight execution, and the empty-registry no-op.
public class ShutdownTeardownWalkTest {

    // hermetic registry per test: resetForTests() reseeds the module
    // registry to its post-seed state (zero stoppable seeds) and
    // resets the lifecycle mirror to NOT_STARTED so the
    // SHUTTING_DOWN -> TERMINATED marks land legally; the shutdown
    // latch is released so every test runs a fresh sequence
    @BeforeEach
    public void resetSharedState() {
        ModuleManager.resetForTests();
        ShutdownControllerModule.resetToDefault();
    }

    @AfterEach
    public void cleanSharedState() {
        ModuleManager.resetForTests();
        ShutdownControllerModule.resetToDefault();
    }

    // SUPPORT — recording teardown fake: configurable ownership,
    // intra-class order, scripted result/throw, invocation counter
    private static class FakeTeardownModule implements LxTeardownInt {

        public final String name;
        public final TeardownOwnership ownership;
        public final int order;
        public final List<String> events;
        public ProcessingResult<Boolean> result = null;
        public RuntimeException failure = null;
        public int stopCalls = 0;

        public FakeTeardownModule(
            String name,
            TeardownOwnership ownership,
            int order,
            List<String> events
        ) {
            this.name = name;
            this.ownership = ownership;
            this.order = order;
            this.events = events;
        }

        @Override
        public TeardownOwnership teardownOwnership() { return this.ownership; }

        @Override
        public int teardownOrder() { return this.order; }

        @Override
        public ProcessingResult<Boolean> stop() {
            this.stopCalls++;
            this.events.add("stop:" + this.name);

            if (this.failure != null)
                throw this.failure;

            if (this.result != null)
                return this.result;

            return ProcessingResult.success(LogStatus.INFO, "Fake teardown module [" + this.name + "] stopped.", true);
        }
    }

    // SUPPORT — plain LxStoppableInt that never migrated to
    // LxTeardownInt: the walk must still invoke it (defaulted
    // CORE_INFRA order 0 with the one-time undeclared-ownership
    // WARNING audit from TeardownCandidate)
    private static class FakeStoppableModule implements LxStoppableInt {

        public final String name;
        public final List<String> events;
        public int stopCalls = 0;

        public FakeStoppableModule(
            String name,
            List<String> events
        ) {
            this.name = name;
            this.events = events;
        }

        @Override
        public ProcessingResult<Boolean> stop() {
            this.stopCalls++;
            this.events.add("stop:" + this.name);
            return ProcessingResult.success(LogStatus.INFO, "Fake stoppable module [" + this.name + "] stopped.", true);
        }
    }

    // SUPPORT — recording performance monitor: LxPerformanceMonitorInt
    // IS LxStoppableInt, but the monitor is owned by the explicit
    // performance-monitor-stop step — the walk must NOT preempt it
    private static class RecordingPerformanceMonitor implements LxPerformanceMonitorInt {

        public final List<String> events;

        public RecordingPerformanceMonitor(
            List<String> events
        ) {
            this.events = events;
        }

        @Override
        public ProcessingResult<Boolean> start() {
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
            return ProcessingResult.success(LogStatus.INFO, "The test performance monitor was stopped.", true);
        }

        @Override
        public boolean isActive() { return true; }
    }

    // SUPPORT — recording perf umbrella: same explicit-step ownership
    // as the monitor (perf-module-stop step)
    private static class RecordingPerfModule implements LxPerfModuleInt {

        public final List<String> events;

        public RecordingPerfModule(
            List<String> events
        ) {
            this.events = events;
        }

        @Override
        public ProcessingResult<Boolean> start() {
            return ProcessingResult.success(LogStatus.INFO, "The test perf module was started.", true);
        }

        @Override
        public ProcessingResult<Boolean> stop() {
            this.events.add("perf-module-stop");
            return ProcessingResult.success(LogStatus.INFO, "The test perf module was stopped.", true);
        }

        @Override
        public boolean isActive() { return true; }

        @Override
        public LxMemoryManagementInt getMemoryManagement() { return null; }

        @Override
        public LxGcMonitoringInt getGcMonitoring() { return null; }

        @Override
        public LxAdaptivePolicyInt getAdaptivePolicy() { return null; }

        @Override
        public LxPerfMetricsInt getPerfMetrics() { return null; }

        @Override
        public LxPerformanceConstraintsInt getPerformanceConstraints() { return null; }
    }

    // SUPPORT — recording file-logging controller: real
    // FileLoggingControllerModule subclass so the instanceof
    // exclusion is exercised; stop() on a never-started controller is
    // a cheap success, and super.stop() keeps the real contract
    private static class RecordingFileLoggingController extends FileLoggingControllerModule {

        public final List<String> events;

        public RecordingFileLoggingController(
            List<String> events
        ) {
            super(ModuleManager.getFileLoggingModule());
            this.events = events;
        }

        @Override
        public ProcessingResult<Boolean> stop() {
            this.events.add("file-logging-stop");
            return super.stop();
        }
    }

    // SUPPORT — recording shutdown handler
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

    // SUPPORT — recording execution manager for the drain marker
    private static class RecordingExecutionManager implements LxExecutionManagerInt {

        public final List<String> events;

        public RecordingExecutionManager(
            List<String> events
        ) {
            this.events = events;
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

    // TESTS — step-list order pinning (shared contract with a-05's
    // integration test: freeze MUST sit at position 3 — after drain and
    // the teardown walk, before the perf/file-logging stops)
    @Test
    public void testShutdownStepListPinsFreezeSlotAtPosition3() {
        List<ShutdownControllerModule.ShutdownStep> steps = ShutdownControllerModule.buildShutdownSteps(0);
        List<String> names = new ArrayList<String>();

        for (ShutdownControllerModule.ShutdownStep step : steps)
            names.add(step.name());

        assertEquals(
            Arrays.asList(
                "execution-drain",
                "teardown-walk",
                "registry-freeze",
                "performance-monitor-stop",
                "perf-module-stop",
                "file-logging-stop",
                "shutdown-handler"
            ),
            names
        );
    }

    // TESTS — full runtime order: drain marker -> walk candidates
    // (APP before CORE_INFRA; teardownOrder asc; registration LIFO)
    // -> freeze slot (no-op until a-05; position pinned by the step-list
    // test above) -> monitor -> perf module -> file logging -> handler.
    // EXTERNAL, non-stoppable, self and explicit-step-owned modules are
    // never invoked by the walk.
    @Test
    public void testShutdownRunsTeardownWalkInPinnedOrder() {
        List<String> events = new ArrayList<String>();

        // APP candidates — registered in this order; within order 0 the
        // LAST registered stops FIRST (LIFO); appC's negative order
        // hint runs before both
        FakeTeardownModule appA = new FakeTeardownModule("app-a", TeardownOwnership.APP, 0, events);
        FakeTeardownModule appB = new FakeTeardownModule("app-b", TeardownOwnership.APP, 0, events);
        FakeTeardownModule appC = new FakeTeardownModule("app-c", TeardownOwnership.APP, -1, events);

        // CORE_INFRA candidates — infraB's negative order runs first;
        // among order 0 the last registered (stoppableOnly) stops first
        FakeTeardownModule infraA = new FakeTeardownModule("infra-a", TeardownOwnership.CORE_INFRA, 0, events);
        FakeTeardownModule infraB = new FakeTeardownModule("infra-b", TeardownOwnership.CORE_INFRA, -1, events);
        FakeStoppableModule stoppableOnly = new FakeStoppableModule("stoppable-only", events);

        FakeTeardownModule external = new FakeTeardownModule("external", TeardownOwnership.EXTERNAL, 0, events);
        Object nonStoppable = new Object();
        // self-exclusion: a registered ShutdownControllerModule must
        // never be walk-invoked — its stop() IS the shutdown sequence
        // itself (re-entrancy would recurse into the latch); the
        // override counts invocations so exclusion is directly
        // observable
        final int[] selfStopCalls = new int[1];
        ShutdownControllerModule self = new ShutdownControllerModule() {
            @Override
            public ProcessingResult<Boolean> stop() {
                selfStopCalls[0]++;
                return super.stop();
            }
        };

        ModuleManager.addAdditionalModule("walk-test-app-a", appA);
        ModuleManager.addAdditionalModule("walk-test-app-b", appB);
        ModuleManager.addAdditionalModule("walk-test-app-c", appC);
        ModuleManager.addAdditionalModule("walk-test-infra-a", infraA);
        ModuleManager.addAdditionalModule("walk-test-infra-b", infraB);
        ModuleManager.addAdditionalModule("walk-test-stoppable-only", stoppableOnly);
        ModuleManager.addAdditionalModule("walk-test-external", external);
        ModuleManager.addAdditionalModule("walk-test-non-stoppable", nonStoppable);
        ModuleManager.addAdditionalModule("walk-test-self", self);

        // explicit-step-owned modules: typed registrations so the
        // dedicated later steps fetch them; the walk must skip them
        ModuleManager.addModule(LxExecutionManagerInt.class, new RecordingExecutionManager(events));
        ModuleManager.addModule(LxPerformanceMonitorInt.class, new RecordingPerformanceMonitor(events));
        ModuleManager.addModule(LxPerfModuleInt.class, new RecordingPerfModule(events));
        ModuleManager.setFileLoggingControllerModule(new RecordingFileLoggingController(events));

        RecordingShutdownHandler handler = new RecordingShutdownHandler(events);
        ShutdownControllerModule.setShutdownHandler(handler);

        ProcessingResult<Boolean> result = ShutdownControllerModule.shutdown(0);

        assertTrue(result.getSuccess(), "shutdown sequence should succeed: " + result.getMessage());

        assertEquals(
            Arrays.asList(
                "exec-drain",
                // APP phase: order asc (-1 first), then registration LIFO
                "stop:app-c",
                "stop:app-b",
                "stop:app-a",
                // CORE_INFRA phase: order asc, then registration LIFO —
                // stoppableOnly registered last among order-0 entries
                "stop:infra-b",
                "stop:stoppable-only",
                "stop:infra-a",
                // freeze slot runs here (no-op until a-05 lands)
                "monitor-stop",
                "perf-module-stop",
                "file-logging-stop",
                "handler-exit"
            ),
            events
        );

        // every real candidate invoked exactly once; excluded modules
        // never invoked by the walk
        assertEquals(1, appA.stopCalls);
        assertEquals(1, appB.stopCalls);
        assertEquals(1, appC.stopCalls);
        assertEquals(1, infraA.stopCalls);
        assertEquals(1, infraB.stopCalls);
        assertEquals(1, stoppableOnly.stopCalls);
        assertEquals(0, external.stopCalls);
        assertEquals(0, selfStopCalls[0]);
        assertEquals(0, handler.receivedStatus);
    }

    // TESTS — a throwing stop() never aborts the walk: later candidates
    // still run, the sequence result reports failure, the latch is
    // released and the exit handler still executes
    @Test
    public void testShutdownContinuesWalkAfterCandidateThrows() {
        List<String> events = new ArrayList<String>();

        FakeTeardownModule first = new FakeTeardownModule("first", TeardownOwnership.CORE_INFRA, -1, events);
        first.failure = new RuntimeException("stop failed on purpose");
        FakeTeardownModule second = new FakeTeardownModule("second", TeardownOwnership.CORE_INFRA, 0, events);
        FakeTeardownModule third = new FakeTeardownModule("third", TeardownOwnership.APP, 0, events);

        ModuleManager.addAdditionalModule("walk-test-throw-first", first);
        ModuleManager.addAdditionalModule("walk-test-throw-second", second);
        ModuleManager.addAdditionalModule("walk-test-throw-third", third);

        RecordingShutdownHandler handler = new RecordingShutdownHandler(events);
        ShutdownControllerModule.setShutdownHandler(handler);

        ProcessingResult<Boolean> result = ShutdownControllerModule.shutdown(0);

        // APP candidate runs before CORE_INFRA regardless of the
        // CORE_INFRA failure; both CORE_INFRA candidates still invoked
        assertEquals(
            Arrays.asList("stop:third", "stop:first", "stop:second", "handler-exit"),
            events
        );
        assertEquals(1, first.stopCalls);
        assertEquals(1, second.stopCalls);
        assertEquals(1, third.stopCalls);
        assertFalse(result.getSuccess());
        assertEquals(0, handler.receivedStatus);
    }

    // TESTS — a WARNING-result stop() is expected-but-unusual and must
    // NOT fail the sequence (isFailedStep contract, D16)
    @Test
    public void testShutdownWalkWarningResultIsNonFatal() {
        List<String> events = new ArrayList<String>();

        FakeTeardownModule warning = new FakeTeardownModule("warning", TeardownOwnership.CORE_INFRA, 0, events);
        warning.result = ProcessingResult.error(LogStatus.WARNING, "The fake module warned on stop.");
        FakeTeardownModule healthy = new FakeTeardownModule("healthy", TeardownOwnership.CORE_INFRA, 1, events);

        ModuleManager.addAdditionalModule("walk-test-warning", warning);
        ModuleManager.addAdditionalModule("walk-test-healthy", healthy);

        RecordingShutdownHandler handler = new RecordingShutdownHandler(events);
        ShutdownControllerModule.setShutdownHandler(handler);

        ProcessingResult<Boolean> result = ShutdownControllerModule.shutdown(0);

        assertTrue(result.getSuccess(), "a WARNING stop result must not fail the sequence: " + result.getMessage());
        assertEquals(1, warning.stopCalls);
        assertEquals(1, healthy.stopCalls);
        assertEquals(0, handler.receivedStatus);
    }

    // TESTS — a null stop() result counts as a failed step but does not
    // abort the walk (isFailedStep null contract)
    @Test
    public void testShutdownWalkNullResultCountsAsFailure() {
        List<String> events = new ArrayList<String>();

        // a literal null result — isFailedStep(null) is a failed step
        LxTeardownInt nullStop = new LxTeardownInt() {
            @Override
            public TeardownOwnership teardownOwnership() { return TeardownOwnership.CORE_INFRA; }

            @Override
            public ProcessingResult<Boolean> stop() {
                events.add("stop:null-literal");
                return null;
            }
        };

        ModuleManager.addAdditionalModule("walk-test-null-result", nullStop);

        RecordingShutdownHandler handler = new RecordingShutdownHandler(events);
        ShutdownControllerModule.setShutdownHandler(handler);

        ProcessingResult<Boolean> result = ShutdownControllerModule.shutdown(0);

        assertFalse(result.getSuccess());
        assertEquals(Arrays.asList("stop:null-literal", "handler-exit"), events);
        assertEquals(0, handler.receivedStatus);
    }

    // TESTS — idempotent single-flight: shutdown(0) twice returns the
    // stored result and the walk ran exactly once; two concurrent
    // callers still produce exactly one walk
    @Test
    public void testShutdownWalkRunsExactlyOnce() {
        List<String> events = new ArrayList<String>();

        FakeTeardownModule module = new FakeTeardownModule("once", TeardownOwnership.CORE_INFRA, 0, events);
        ModuleManager.addAdditionalModule("walk-test-once", module);

        RecordingShutdownHandler handler = new RecordingShutdownHandler(events);
        ShutdownControllerModule.setShutdownHandler(handler);

        ProcessingResult<Boolean> first = ShutdownControllerModule.shutdown(0);
        ProcessingResult<Boolean> second = ShutdownControllerModule.shutdown(9);

        assertTrue(first.getSuccess());
        assertSame(first, second);
        assertEquals(1, module.stopCalls);
        assertEquals(1L, events.stream().filter("handler-exit"::equals).count());
    }

    @Test
    public void testConcurrentShutdownExecutesWalkOnce() throws Exception {
        List<String> events = new ArrayList<String>();

        FakeTeardownModule module = new FakeTeardownModule("concurrent", TeardownOwnership.CORE_INFRA, 0, events);
        ModuleManager.addAdditionalModule("walk-test-concurrent", module);

        // park the claiming shutdown inside the explicit
        // performance-monitor step — AFTER the walk already ran — so
        // the competing callers deterministically hit the in-progress
        // guard while the walk's single invocation is observable
        final CountDownLatch monitorEntered = new CountDownLatch(1);
        final CountDownLatch monitorRelease = new CountDownLatch(1);

        ModuleManager.addModule(LxPerformanceMonitorInt.class, new LxPerformanceMonitorInt() {
            @Override
            public ProcessingResult<Boolean> start() {
                return ProcessingResult.success(LogStatus.INFO, "started.", true);
            }

            @Override
            public ProcessingResult<TerminalFooterLine> fetchMetricsRow(int terminalWidth) {
                return ProcessingResult.error(LogStatus.ERROR, "no rows.");
            }

            @Override
            public ProcessingResult<Boolean> stop() {
                monitorEntered.countDown();
                try {
                    monitorRelease.await(10L, TimeUnit.SECONDS);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return ProcessingResult.success(LogStatus.INFO, "stopped.", true);
            }

            @Override
            public boolean isActive() { return true; }
        });

        RecordingShutdownHandler handler = new RecordingShutdownHandler(events);
        ShutdownControllerModule.setShutdownHandler(handler);

        final int callerCount = 3;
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

        assertTrue(callersReady.await(10L, TimeUnit.SECONDS), "shutdown callers never started.");
        assertTrue(monitorEntered.await(10L, TimeUnit.SECONDS), "the claiming shutdown never reached the monitor stop step.");
        assertTrue(callersDone.await(10L, TimeUnit.SECONDS), "the non-claiming shutdown callers did not return the in-progress result.");

        monitorRelease.countDown();

        for (int i = 0; i < callerCount; i++)
            callers[i].join(10000L);

        // the walk invoked the candidate exactly once even though
        // multiple shutdown calls raced
        assertEquals(1, module.stopCalls);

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
    }

    // TESTS — empty candidate set: a registry with no teardown-
    // participating modules makes the walk a no-op success (the absent
    // registry branch is the same quiet return — peekModuleRegistry()
    // null is unreachable in tests because any ModuleManager access
    // builds the registry; both paths return false without side
    // effects)
    @Test
    public void testTeardownWalkWithNoCandidatesIsNoOp() {
        // post-reset registry holds only non-stoppable seeds
        assertFalse(TeardownWalkModule.run());

        List<String> events = new ArrayList<String>();
        RecordingShutdownHandler handler = new RecordingShutdownHandler(events);
        ShutdownControllerModule.setShutdownHandler(handler);

        ProcessingResult<Boolean> result = ShutdownControllerModule.shutdown(0);

        assertTrue(result.getSuccess());
        assertEquals(Arrays.asList("handler-exit"), events);
    }

    // TESTS — non-exiting shutdown coverage: LxStoppableInt.stop()
    // routes through terminate() which runs the same sequence; the
    // walk is still single-flight
    @Test
    public void testStopEntryPointRunsWalkOnce() {
        List<String> events = new ArrayList<String>();

        FakeTeardownModule module = new FakeTeardownModule("via-stop", TeardownOwnership.CORE_INFRA, 0, events);
        ModuleManager.addAdditionalModule("walk-test-via-stop", module);

        RecordingShutdownHandler handler = new RecordingShutdownHandler(events);
        ShutdownControllerModule.setShutdownHandler(handler);

        ProcessingResult<Boolean> result = new ShutdownControllerModule().stop();

        assertTrue(result.getSuccess());
        assertEquals(1, module.stopCalls);
        assertEquals(0, handler.receivedStatus);
    }
}
