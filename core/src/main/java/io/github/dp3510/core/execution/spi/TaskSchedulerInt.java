package io.github.dp3510.core.execution.spi;
// java
import java.util.List;
// mvn
// own
import io.github.dp3510.core.execution.models.TaskRun;
import io.github.dp3510.core.execution.models.TaskSchedulingMode;
import io.github.dp3510.core.interfaces.execution.LxWorkloadContextInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Engine SPI — task-level scheduling inside a workload run (sibling role
 * of {@link ExecutionStrategyInt}, sections/04 §4.6); implemented only
 * by built-in scheduler modules in {@code execution/}, consumed by the
 * execution scheduler/manager. NOT a consumer contract.
 *
 * <p><b>Async contract:</b> {@link #scheduleTasks} returns once work is
 * ACCEPTED for execution, not when it finishes — per-task completion is
 * reported through the {@code LxExecutionListenerInt} callbacks
 * registered on the {@code WorkloadRun}.
 *
 * <p><b>Dispatch-state marking contract (AUD-001):</b> implementations
 * SHOULD mark each {@link TaskRun}'s {@code TaskDispatchState} while
 * dispatching ({@code tryMarkSubmissionStarted()} before submit,
 * {@code tryMarkDispatchAccepted()} immediately after a successful
 * {@code WorkerPoolInt.submit}, {@code tryMarkDispatchRejected()} plus
 * {@code TaskRunExecutionSupport.failTaskRunDispatch} on rejection) and
 * SHOULD reconcile undispatched slots through
 * {@code TaskRunExecutionSupport.reconcileUndispatchedTaskRuns} before
 * returning an error, accounting every slot against the shared
 * {@code WorkloadRun.getPendingTaskCount()} counter armed on the run.
 *
 * @since 2.0.0-beta
 */
public interface TaskSchedulerInt {

    /**
     * @return the {@link TaskSchedulingMode} this scheduler implements
     */
    public TaskSchedulingMode getMode();

    /**
     * Schedules the task runs of one workload run.
     *
     * @param taskRuns the task runs to schedule, in declared order
     * @param workloadContext the workload-scoped execution context
     * @return {@code true} when work was accepted; an error
     *         {@link ProcessingResult} on failure
     */
    public ProcessingResult<Boolean> scheduleTasks(
        List<TaskRun> taskRuns,
        LxWorkloadContextInt workloadContext
    );
}
