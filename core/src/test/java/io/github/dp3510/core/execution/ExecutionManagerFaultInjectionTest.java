package io.github.dp3510.core.execution;
// java
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
// mvn
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// core
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.execution.models.ExecutionFailurePolicy;
import io.github.dp3510.core.execution.models.TaskRunOutcome;
import io.github.dp3510.core.execution.models.TaskRunState;
import io.github.dp3510.core.execution.models.WorkloadOutcome;
import io.github.dp3510.core.execution.models.WorkloadRun;
import io.github.dp3510.core.execution.spi.CycleControllerInt;
import io.github.dp3510.core.execution.spi.ExecutionSchedulerInt;
import io.github.dp3510.core.execution.spi.TaskSchedulerInt;
import io.github.dp3510.core.execution.spi.WorkerPoolInt;
import io.github.dp3510.core.fault.FaultPolicy;
import io.github.dp3510.core.fault.ModuleFaultSupport;
import io.github.dp3510.core.fault.modules.FakeExecutionListener;
import io.github.dp3510.core.fault.modules.ThrowingTask;
import io.github.dp3510.core.interfaces.configuration.LxWorkloadConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxTaskInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadContextInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadInt;
import io.github.dp3510.core.interfaces.progress.LxProgressControllerInt;
import io.github.dp3510.core.modules.ExecutionModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

import static org.junit.jupiter.api.Assertions.*;

// mat-09d legs 2+4 — progress-controller faults and the dispatch seam.
// Progress is best-effort per the CNF-01 convention: an error result or
// a thrown Exception from LxProgressControllerInt is swallowed inside
// startWorkloadProgress/startTaskProgress (return null = no bar) and the
// run proceeds. A thrown ERROR is NOT caught there — it escapes to
// runWorkload's catch (Throwable) rollback, which is the designed
// last-resort net; the characterization asserted here is that the run
// fails cleanly with no activeRuns/in-flight leak and the manager
// survives for the next run. The dispatch-scheduler Error leg pins the
// same rollback contract one seam later: scheduleWorkload throwing an
// Error still produces exactly one FAILED onWorkloadFinished through
// forceFinalizeRun and releases the admission slot.
public class ExecutionManagerFaultInjectionTest {

    // pool tracking — same hygiene as ExecutionManagerModuleTest so no
    // execution-worker-* thread leaks into the suite
    private static final List<WorkerPoolInt> CREATED_POOLS = new CopyOnWriteArrayList<>();

    private LxProgressControllerInt originalProgressController;

    @BeforeEach
    public void captureProgressController() {
        ModuleManager.resetForTests();
        this.originalProgressController = ModuleFaultSupport.captureProgressController();
    }

    @AfterEach
    public void restoreState() {
        ModuleFaultSupport.restoreProgressController(this.originalProgressController);

        for (int i = 0; i < CREATED_POOLS.size(); i++)
            CREATED_POOLS.get(i).shutdown(1000L);

        CREATED_POOLS.clear();
        ModuleManager.resetForTests();
    }

    // PROGRESS — controller returning an error result: startWorkloadProgress
    // maps it to a null session and the run dispatches/completes normally
    @Test
    public void testProgressControllerErrorResultIsBestEffortRunStillCompletes() {
        io.github.dp3510.core.fault.modules.RecordingProgressController progressController =
            new io.github.dp3510.core.fault.modules.RecordingProgressController();
        progressController.forceResult(ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "progress-unavailable"));
        ModuleFaultSupport.installProgressController(progressController);

        ManagerHarness harness = newManagerHarness(new FaultScheduler(null));
        FakeExecutionListener listener = new FakeExecutionListener();
        assertTrue(harness.manager.registerWorkload(new FakeWorkload("wl-progress-error", new ThrowingTask("task-1"))).getSuccess());
        assertTrue(harness.manager.addRunListener("wl-progress-error", listener).getSuccess());

        ProcessingResult<String> runResult = harness.manager.runWorkloadSync("wl-progress-error");

        assertTrue(runResult.getSuccess(), "an error-result progress controller must not fail the run, got [" + runResult.getMessage() + "]");
        assertEquals(1, listener.getWorkloadFinishedCount(), "the run must still finalize with exactly one onWorkloadFinished");
        assertEquals(WorkloadOutcome.COMPLETED, listener.getWorkloadResult().getOutcome());
        assertEquals(0, harness.manager.getActiveRunCount());
    }

    // PROGRESS — controller throwing a RuntimeException: caught inside
    // startWorkloadProgress (catch Exception -> null session), run proceeds
    @Test
    public void testProgressControllerThrowingExceptionIsBestEffortRunStillCompletes() {
        io.github.dp3510.core.fault.modules.RecordingProgressController progressController =
            new io.github.dp3510.core.fault.modules.RecordingProgressController();
        progressController.setThrowable(new RuntimeException("progress-boom"));
        ModuleFaultSupport.installProgressController(progressController);

        ManagerHarness harness = newManagerHarness(new FaultScheduler(null));
        FakeExecutionListener listener = new FakeExecutionListener();
        assertTrue(harness.manager.registerWorkload(new FakeWorkload("wl-progress-throw", new ThrowingTask("task-1"))).getSuccess());
        assertTrue(harness.manager.addRunListener("wl-progress-throw", listener).getSuccess());

        ProcessingResult<String> runResult = harness.manager.runWorkloadSync("wl-progress-throw");

        assertTrue(runResult.getSuccess(), "a throwing progress controller must not fail the run, got [" + runResult.getMessage() + "]");
        assertEquals(1, listener.getWorkloadFinishedCount());
        assertEquals(WorkloadOutcome.COMPLETED, listener.getWorkloadResult().getOutcome());
        assertEquals(0, harness.manager.getActiveRunCount());
    }

    // PROGRESS — controller throwing an ERROR: the catch (Exception)
    // inside startWorkloadProgress does not isolate it; the Error
    // reaches runWorkload's catch (Throwable) BEFORE the run is
    // registered, so the rollback is a no-op and the call returns a
    // clean EXCEPTION result with zero leaks; the manager then serves
    // a healthy run (proves the engine survived the Error)
    @Test
    public void testProgressControllerThrowingErrorFailsRunCleanlyManagerSurvives() {
        io.github.dp3510.core.fault.modules.RecordingProgressController progressController =
            new io.github.dp3510.core.fault.modules.RecordingProgressController();
        progressController.setThrowable(new StackOverflowError("progress-error"));
        ModuleFaultSupport.installProgressController(progressController);

        ManagerHarness harness = newManagerHarness(new FaultScheduler(null));
        FakeExecutionListener listener = new FakeExecutionListener();
        assertTrue(harness.manager.registerWorkload(new FakeWorkload("wl-progress-error", new ThrowingTask("task-1"))).getSuccess());
        assertTrue(harness.manager.addRunListener("wl-progress-error", listener).getSuccess());

        ProcessingResult<String> errorRun = harness.manager.runWorkload("wl-progress-error");

        assertFalse(errorRun.getSuccess(), "the progress Error must surface as a failed run result");
        assertEquals(LogStatus.EXCEPTION, errorRun.getLogStatus());
        assertEquals(0, harness.manager.getActiveRunCount(), "no activeRuns entry may leak from the pre-registration escape");
        assertEquals(0, listener.getWorkloadFinishedCount(), "the run never reached listener attachment, so no notification fires");

        // the same manager serves a healthy run once the fault is gone —
        // progress is fetched per-run, so removing the fake restores it
        ModuleFaultSupport.restoreProgressController(this.originalProgressController);

        ProcessingResult<String> healthyRun = harness.manager.runWorkloadSync("wl-progress-error");
        assertTrue(healthyRun.getSuccess(), "the manager must survive the progress Error, got [" + healthyRun.getMessage() + "]");
        assertEquals(WorkloadOutcome.COMPLETED, listener.getWorkloadResult().getOutcome());
    }

    // DISPATCH — the scheduler's scheduleWorkload throwing an ERROR is
    // caught by runWorkload's catch (Throwable): rollbackEscapedRun ->
    // forceFinalizeRun emits exactly one ABANDONED onWorkloadFinished to
    // the already-attached listeners (b-04 — the escaped run's workers
    // may be live, so force-finalize declares ABANDONED, never FAILED),
    // the admission slot is released and the manager survives for the
    // next dispatch
    @Test
    public void testSchedulerDispatchErrorRollsBackWithSingleFailedNotification() {
        FaultScheduler scheduler = new FaultScheduler(null);
        ManagerHarness harness = newManagerHarness(scheduler);
        FakeExecutionListener listener = new FakeExecutionListener();
        assertTrue(harness.manager.registerWorkload(new FakeWorkload("wl-dispatch-error", new ThrowingTask("task-1"))).getSuccess());
        assertTrue(harness.manager.addRunListener("wl-dispatch-error", listener).getSuccess());

        scheduler.throwable = new StackOverflowError("dispatch-error");

        ProcessingResult<String> errorRun = harness.manager.runWorkload("wl-dispatch-error");

        assertFalse(errorRun.getSuccess(), "the dispatch Error must surface as a failed run result");
        assertEquals(LogStatus.EXCEPTION, errorRun.getLogStatus());
        assertEquals(0, harness.manager.getActiveRunCount(), "the escaped run must be rolled back out of activeRuns");
        assertEquals(1, listener.getWorkloadFinishedCount(), "exactly one ABANDONED onWorkloadFinished must reach the listeners");
        assertEquals(WorkloadOutcome.ABANDONED, listener.getWorkloadResult().getOutcome());
        assertEquals(0, listener.getTaskFinishedCount(), "no task ever dispatched, so no per-task notification fires");

        // healthy dispatch on the same manager — the slot and the
        // scheduler both recovered
        scheduler.throwable = null;

        ProcessingResult<String> healthyRun = harness.manager.runWorkloadSync("wl-dispatch-error");
        assertTrue(healthyRun.getSuccess(), "the manager must survive the dispatch Error, got [" + healthyRun.getMessage() + "]");
        assertEquals(WorkloadOutcome.COMPLETED, listener.getWorkloadResult().getOutcome());
    }

    // HELPERS
    private static ExecutionModule newExecutionModule() {
        return new ExecutionModule(
            true,
            4,
            8,
            4,
            -1L,
            64,
            5000L,
            ExecutionFailurePolicy.FAIL_FAST.ordinal(),
            true,
            250L,
            true,
            60000L
        );
    }

    private static ManagerHarness newManagerHarness(
        FaultScheduler scheduler
    ) {
        ModuleManager.setExecutionModule(newExecutionModule());

        WorkerPoolInt workerPool = new ExecutionWorkerPoolModule(ModuleManager.getExecutionModule());
        CREATED_POOLS.add(workerPool);

        List<io.github.dp3510.core.execution.spi.ExecutionStrategyInt> strategies = new ArrayList<>();
        strategies.add(new BatchDistributionStrategyModule(workerPool));
        strategies.add(new PartitioningStrategyModule(workerPool));

        List<TaskSchedulerInt> taskSchedulers = new ArrayList<>();
        taskSchedulers.add(new SequentialTaskSchedulerModule(workerPool));
        taskSchedulers.add(new ParallelTaskSchedulerModule(workerPool));

        ExecutionSchedulerInt realScheduler = new ExecutionSchedulerModule(strategies, taskSchedulers);
        scheduler.delegate = realScheduler;

        CycleControllerInt cycleController = new CycleControllerModule(new ArrayList<io.github.dp3510.core.interfaces.execution.LxDataStrategyInt>());
        io.github.dp3510.core.execution.spi.ConfigurationResolverInt resolver = new ExecutionProfileResolverModule();

        return new ManagerHarness(new ExecutionManagerModule(workerPool, scheduler, cycleController, resolver));
    }

    private static class ManagerHarness {

        private final ExecutionManagerModule manager;

        private ManagerHarness(
            ExecutionManagerModule manager
        ) {
            this.manager = manager;
        }
    }

    // scheduler fake — delegates every SPI call to the real
    // ExecutionSchedulerModule except scheduleWorkload, which throws
    // the configured unchecked throwable once set (Error legs use
    // sneakyThrow semantics: the interface declares no throws)
    private static class FaultScheduler implements ExecutionSchedulerInt {

        private volatile ExecutionSchedulerInt delegate;
        private volatile Throwable throwable;

        private FaultScheduler(
            ExecutionSchedulerInt delegate
        ) {
            this.delegate = delegate;
        }

        @Override
        public ProcessingResult<Boolean> scheduleWorkload(
            WorkloadRun run,
            LxWorkloadContextInt workloadContext
        ) {
            Throwable fault = this.throwable;
            if (fault != null)
                FaultPolicy.sneakyThrow(fault);

            return this.delegate.scheduleWorkload(run, workloadContext);
        }

        @Override
        public ProcessingResult<Boolean> markTaskRunRunning(
            String taskRunId
        ) {
            return this.delegate.markTaskRunRunning(taskRunId);
        }

        @Override
        public ProcessingResult<Boolean> markTaskRunFinished(
            String taskRunId,
            TaskRunOutcome outcome
        ) {
            return this.delegate.markTaskRunFinished(taskRunId, outcome);
        }

        @Override
        public ProcessingResult<TaskRunState> fetchTaskRunState(
            String taskRunId
        ) {
            return this.delegate.fetchTaskRunState(taskRunId);
        }

        @Override
        public ProcessingResult<Map<String, TaskRunState>> fetchWorkloadStates(
            String workloadRunId
        ) {
            return this.delegate.fetchWorkloadStates(workloadRunId);
        }

        @Override
        public ProcessingResult<Boolean> releaseWorkload(
            String workloadRunId
        ) {
            return this.delegate.releaseWorkload(workloadRunId);
        }
    }

    // minimal workload returning the given processor tasks — mirrors the
    // ExecutionManagerModuleTest fakes (null configuration -> default
    // profile resolution)
    private static class FakeWorkload implements LxWorkloadInt {

        private final String workloadId;
        private final List<LxTaskInt> tasks;

        private FakeWorkload(
            String workloadId,
            LxTaskInt... tasks
        ) {
            this.workloadId = workloadId;
            this.tasks = new ArrayList<>();
            for (int i = 0; i < tasks.length; i++)
                this.tasks.add(tasks[i]);
        }

        @Override
        public String getWorkloadId() { return this.workloadId; }
        @Override
        public String getWorkloadName() { return "Fake Workload"; }
        @Override
        public ProcessingResult<List<LxTaskInt>> fetchTasks() {
            return ProcessingResult.success(new ArrayList<>(this.tasks));
        }
        @Override
        public LxWorkloadConfigurationInt getConfiguration() { return null; }
        @Override
        public ProcessingResult<Boolean> validate() {
            return ProcessingResult.success(true);
        }
    }
}
