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

// PARALLEL task scheduler (sections/04 §4.6) — submits one ExecutionTask
// per task run to the worker pool; the pool's permit gate enforces the
// composed concurrency ceiling. Completion order is irrelevant; start
// order equals declared order because submissions are issued sequentially
// into the pool's FIFO queue (the isOrderPreserving consumer flag named in
// §4.6 has no config contract yet — ordering guarantee documented here for
// the engine wiring step)
public class ParallelTaskSchedulerModule implements TaskSchedulerInt {

    // VARIABLES
    private final WorkerPoolInt workerPool;

    // CONSTRUCTORS
    public ParallelTaskSchedulerModule(
        WorkerPoolInt workerPool
    ) {
        this.workerPool = workerPool;
    }

    // GETTERS & SETTERS
    @Override
    public TaskSchedulingMode getMode() {
        return TaskSchedulingMode.PARALLEL;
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
            boolean allAccepted = true;

            for (int i = 0; i < taskRuns.size(); i++) {
                final TaskRun taskRun = taskRuns.get(i);

                ExecutionTask executionTask = new ExecutionTask(
                    run.getRunId(),
                    "task-" + taskRun.getTaskRunId(),
                    new Runnable() {
                        @Override
                        public void run() {
                            TaskRunExecutionSupport.runTaskRunAndNotify(taskRun, pendingTaskCount);
                        }
                    }
                );

                // submission-in-progress mark before the submit call —
                // ACCEPTED/REJECTED is claimed immediately after the
                // atomic accept-or-reject result (D-EXE-1 linearization)
                taskRun.tryMarkSubmissionStarted();

                ProcessingResult<Boolean> submitResult = this.workerPool.submit(executionTask);

                if (!submitResult.getSuccess()) {
                    ProcessingResult.error(LogStatus.ERROR, "Worker pool rejected task run [" + taskRun.getTaskRunId() + "] during parallel dispatch.");
                    // rejected dispatch — the slot must still reach a terminal
                    // notification exactly once (synthesized FAILED result)
                    taskRun.tryMarkDispatchRejected();
                    TaskRunExecutionSupport.failTaskRunDispatch(taskRun, pendingTaskCount, "Worker pool rejected task run [" + taskRun.getTaskRunId() + "] during parallel dispatch.");
                    allAccepted = false;
                }
                else {
                    taskRun.tryMarkDispatchAccepted();
                }
            }

            if (!allAccepted)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot schedule all tasks, worker pool rejected part of the dispatch.");

            return ProcessingResult.success(LogStatus.INFO, "Scheduled [" + taskRuns.size() + "] task runs in parallel for workload run [" + run.getRunId() + "].", true);
        }
        catch (Exception e) {
            // mid-dispatch exception escape — reconcile every slot that
            // provably never reached a worker through the shared pending
            // counter; ACCEPTED slots are skipped, never falsified
            // (AUD-001, D-EXE-4)
            if (run != null)
                TaskRunExecutionSupport.reconcileUndispatchedTaskRuns(run, taskRuns, run.getPendingTaskCount(), "Exception while scheduling tasks in parallel.");

            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while scheduling tasks.", e);
        }
    }
}
