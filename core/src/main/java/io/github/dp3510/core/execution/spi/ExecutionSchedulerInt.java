package io.github.dp3510.core.execution.spi;
// java
import java.util.Map;
// mvn
// own
import io.github.dp3510.core.execution.models.TaskRun;
import io.github.dp3510.core.execution.models.TaskRunOutcome;
import io.github.dp3510.core.execution.models.TaskRunState;
import io.github.dp3510.core.execution.models.WorkloadRun;
import io.github.dp3510.core.interfaces.execution.LxWorkloadContextInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Engine SPI — workload-run dispatcher + run-ordering bookkeeping
 * (sections/05 §5.3); implemented only by
 * {@code ExecutionSchedulerModule}, consumed by the execution manager.
 * NOT a consumer contract.
 *
 * <p><b>Async contract:</b> {@link #scheduleWorkload} returns once work is
 * ACCEPTED for execution, not when it finishes — per-task completion is
 * reported through the {@code LxExecutionListenerInt} callbacks
 * registered on the {@link WorkloadRun}.
 *
 * <p><b>Diagnostic projection (D6/ki-12):</b> the bookkeeping below uses
 * the separate {@link TaskRunState} enum, may lag the authoritative
 * {@link LifecycleControllerInt} track, and has no production consumers —
 * lifecycle truth is
 * {@code LxExecutionManagerInt.fetchWorkloadStates()} plus
 * {@code LxExecutionListenerInt} events.
 *
 * @since 2.0.0-beta
 */
public interface ExecutionSchedulerInt {

    /**
     * Translates the run's resolved {@code ExecutionStrategyType} /
     * {@code TaskSchedulingMode} into strategy-module or
     * task-scheduler-module pool submissions and registers the task runs
     * in the bookkeeping map as {@code QUEUED}; bookkeeping transitions
     * to terminal states are driven by the run's
     * {@code LxExecutionListenerInt} events (or explicit {@code mark*}
     * calls). Diagnostic projection only — see the type-level note.
     *
     * @param run the workload run to schedule
     * @param workloadContext the workload-scoped execution context
     * @return {@code true} when work was accepted; an error
     *         {@link ProcessingResult} on failure
     */
    public ProcessingResult<Boolean> scheduleWorkload(
        WorkloadRun run,
        LxWorkloadContextInt workloadContext
    );

    /**
     * Explicit bookkeeping transition (also driven internally by the
     * scheduler's run listener).
     *
     * @param taskRunId the task run id
     * @return {@code true} when marked; an error {@link ProcessingResult}
     *         for unknown taskRunId. Diagnostic projection only — these
     *         marks never feed back into run execution.
     */
    public ProcessingResult<Boolean> markTaskRunRunning(
        String taskRunId
    );

    /**
     * Explicit bookkeeping transition to a terminal state.
     *
     * @param taskRunId the task run id
     * @param outcome the terminal {@link TaskRunOutcome}
     * @return {@code true} when marked; an error {@link ProcessingResult}
     *         for unknown taskRunId. Diagnostic projection only.
     */
    public ProcessingResult<Boolean> markTaskRunFinished(
        String taskRunId,
        TaskRunOutcome outcome
    );

    /**
     * Diagnostic-only read of the scheduler bookkeeping projection — may
     * lag or miss runs entirely; use
     * {@code LxExecutionManagerInt.fetchWorkloadStates()} for lifecycle
     * truth.
     *
     * @param taskRunId the task run id
     * @return the {@link TaskRunState}; an error {@link ProcessingResult}
     *         when unknown
     */
    public ProcessingResult<TaskRunState> fetchTaskRunState(
        String taskRunId
    );

    /**
     * Diagnostic-only read: immutable view of one workload run's
     * bookkeeping entries ({@code taskRunId -> TaskRunState}); empty map
     * when the run is unknown.
     *
     * @param workloadRunId the workload run id
     * @return the bookkeeping map; an error {@link ProcessingResult} on
     *         failure
     */
    public ProcessingResult<Map<String, TaskRunState>> fetchWorkloadStates(
        String workloadRunId
    );

    /**
     * Drops all bookkeeping entries of one workload run.
     *
     * @param workloadRunId the workload run id
     * @return {@code true} when released; idempotent — releasing an
     *         unknown run still succeeds
     */
    public ProcessingResult<Boolean> releaseWorkload(
        String workloadRunId
    );
}
