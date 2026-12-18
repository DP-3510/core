package io.github.dp3510.core.lifecycle;
// java
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.execution.models.WorkloadStateSnapshot;
import io.github.dp3510.core.interfaces.execution.LxExecutionListenerInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionManagerInt;
import io.github.dp3510.core.interfaces.performance.LxPerformanceMonitorInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.ExecutionModule;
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
}
