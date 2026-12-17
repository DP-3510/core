package io.github.dp3510.core.execution;
// java
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
// own
import io.github.dp3510.core.execution.models.ExecutionTask;
import io.github.dp3510.core.execution.models.TaskRun;
import io.github.dp3510.core.execution.models.TaskSchedulingMode;
import io.github.dp3510.core.execution.models.WorkloadRun;
import io.github.dp3510.core.execution.spi.TaskSchedulerInt;
import io.github.dp3510.core.execution.spi.WorkerPoolInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadContextInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// SEQUENTIAL task scheduler (sections/04 §4.6) — used when
// maxParallelTasks == 1 or the scheduling mode is SEQUENTIAL. Dispatches
// ONE ExecutionTask to the worker pool whose runnable walks the task runs
// in declared order: each task run executes, its onTaskRunFinished fires,
// and only then the next task run starts. scheduleTasks still returns on
// acceptance — the run appears synchronous to the caller only because the
// manager awaits the workload-finished listener event
public class SequentialTaskSchedulerModule implements TaskSchedulerInt {

    // VARIABLES
    private final WorkerPoolInt workerPool;

    // CONSTRUCTORS
    public SequentialTaskSchedulerModule(
        WorkerPoolInt workerPool
    ) {
        this.workerPool = workerPool;
    }

    // GETTERS & SETTERS
    @Override
    public TaskSchedulingMode getMode() {
        return TaskSchedulingMode.SEQUENTIAL;
    }

    // VALIDATORS
    private boolean validateScheduleArgs(
        List<TaskRun> taskRuns,
        LxWorkloadContextInt workloadContext
    ) {
        try {
            if (taskRuns == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [taskRuns] is null.");
                return false;
            }

            if (workloadContext == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [workloadContext] is null.");
                return false;
            }

            if (this.workerPool == null) {
                ProcessingResult.error(LogStatus.ERROR, "Worker pool is not set.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating schedule args.", e);
            return false;
        }
    }

    // WRITE
    @Override
    public ProcessingResult<Boolean> scheduleTasks(
        List<TaskRun> taskRuns,
        LxWorkloadContextInt workloadContext
    ) {
        WorkloadRun run = null;

        try {
            if (!validateScheduleArgs(taskRuns, workloadContext))
                return ProcessingResult.error(LogStatus.ERROR, "Cannot schedule tasks, validations are not passed.");

            if (taskRuns.isEmpty()) {
                ProcessingResult.success(LogStatus.INFO, "No task runs to schedule.", true);
                return ProcessingResult.success(true);
            }

            for (int i = 0; i < taskRuns.size(); i++) {
                if (taskRuns.get(i) == null) {
                    ProcessingResult.error(LogStatus.ERROR, "Task run at index [" + i + "] is null.");
                    return ProcessingResult.error(LogStatus.ERROR, "Cannot schedule tasks, validations are not passed.");
                }

                if (run == null)
                    run = taskRuns.get(i).getWorkloadRun();
                else if (taskRuns.get(i).getWorkloadRun() != run) {
                    ProcessingResult.error(LogStatus.ERROR, "Task run [" + taskRuns.get(i).getTaskRunId() + "] belongs to a different workload run.");
                    return ProcessingResult.error(LogStatus.ERROR, "Cannot schedule tasks, validations are not passed.");
                }
            }

            if (run == null) {
                ProcessingResult.error(LogStatus.ERROR, "Workload run is not set on the task runs.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot schedule tasks, validations are not passed.");
            }

            // arm the shared run-level pending-slot counter (D-EXE-3) —
            // idempotent fallback for direct scheduler use without the
            // manager; every terminal accounting path decrements it
            // exactly once through TaskRunExecutionSupport.completeTaskRunSlot
            run.tryArmPendingTaskCount(taskRuns.size());

            final AtomicInteger pendingTaskCount = run.getPendingTaskCount();

            // mark every slot SUBMISSION_IN_PROGRESS before the single
            // group submit — ACCEPTED/REJECTED is claimed for all slots
            // together on the atomic accept-or-reject result (D-EXE-1)
            for (int i = 0; i < taskRuns.size(); i++)
                taskRuns.get(i).tryMarkSubmissionStarted();

            final List<TaskRun> scheduledRuns = taskRuns;

            ExecutionTask executionTask = new ExecutionTask(
                run.getRunId(),
                "sequential-tasks-" + run.getRunId(),
                new Runnable() {
                    @Override
                    public void run() {
                        for (int i = 0; i < scheduledRuns.size(); i++)
                            TaskRunExecutionSupport.runTaskRunAndNotify(scheduledRuns.get(i), pendingTaskCount);
                    }
                }
            );

            ProcessingResult<Boolean> submitResult = this.workerPool.submit(executionTask);

            if (!submitResult.getSuccess()) {
                // rejected dispatch — every scheduled slot must still reach a
                // terminal notification exactly once or the workload-finished
                // latch can never complete
                for (int i = 0; i < taskRuns.size(); i++) {
                    taskRuns.get(i).tryMarkDispatchRejected();
                    TaskRunExecutionSupport.failTaskRunDispatch(taskRuns.get(i), pendingTaskCount, "Worker pool rejected the sequential dispatch.");
                }

                return ProcessingResult.error(LogStatus.ERROR, "Cannot schedule tasks, worker pool rejected the dispatch.");
            }

            for (int i = 0; i < taskRuns.size(); i++)
                taskRuns.get(i).tryMarkDispatchAccepted();

            return ProcessingResult.success(LogStatus.INFO, "Scheduled [" + taskRuns.size() + "] task runs sequentially for workload run [" + run.getRunId() + "].", true);
        }
        catch (Exception e) {
            // mid-dispatch exception escape — reconcile every slot that
            // provably never reached a worker through the shared pending
            // counter; ACCEPTED slots are skipped, never falsified
            // (AUD-001, D-EXE-4)
            if (run != null)
                TaskRunExecutionSupport.reconcileUndispatchedTaskRuns(run, taskRuns, run.getPendingTaskCount(), "Exception while scheduling tasks sequentially.");

            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while scheduling tasks.", e);
        }
    }
}
