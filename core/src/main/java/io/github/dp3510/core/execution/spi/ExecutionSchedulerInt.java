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

// engine SPI — workload-run dispatcher + run-ordering bookkeeping
// (sections/05 §5.3); implemented only by ExecutionSchedulerModule,
// consumed by the execution manager. NOT a consumer contract.
// Async contract: scheduleWorkload returns once work is ACCEPTED for
// execution, not when it finishes — per-task completion is reported through
// the LxExecutionListenerInt callbacks registered on the WorkloadRun
public interface ExecutionSchedulerInt {

    // translates the run's resolved ExecutionStrategyType /
    // TaskSchedulingMode into strategy-module or task-scheduler-module
    // pool submissions and registers the task runs in the bookkeeping map
    // as QUEUED; bookkeeping transitions to terminal states are driven by
    // the run's LxExecutionListenerInt events (or explicit mark* calls).
    // The bookkeeping below is a DIAGNOSTIC PROJECTION only (D6/ki-12):
    // it uses the separate TaskRunState enum, may lag the authoritative
    // LifecycleControllerInt track, and has no production consumers —
    // lifecycle truth is LxExecutionManagerInt.fetchWorkloadStates()
    // plus LxExecutionListenerInt events
    public ProcessingResult<Boolean> scheduleWorkload(
        WorkloadRun run,
        LxWorkloadContextInt workloadContext
    );

    // explicit bookkeeping transitions (also driven internally by the
    // scheduler's run listener); unknown taskRunId -> error result.
    // Diagnostic projection only — see scheduleWorkload for the authority
    // note; these marks never feed back into run execution
    public ProcessingResult<Boolean> markTaskRunRunning(
        String taskRunId
    );

    public ProcessingResult<Boolean> markTaskRunFinished(
        String taskRunId,
        TaskRunOutcome outcome
    );

    // diagnostic-only reads of the scheduler bookkeeping projection —
    // may lag or miss runs entirely; use
    // LxExecutionManagerInt.fetchWorkloadStates() for lifecycle truth
    public ProcessingResult<TaskRunState> fetchTaskRunState(
        String taskRunId
    );

    // immutable view of one workload run's bookkeeping entries
    // (taskRunId -> TaskRunState); empty map when the run is unknown.
    // Diagnostic-only projection — see fetchTaskRunState
    public ProcessingResult<Map<String, TaskRunState>> fetchWorkloadStates(
        String workloadRunId
    );

    // drops all bookkeeping entries of one workload run; idempotent
    public ProcessingResult<Boolean> releaseWorkload(
        String workloadRunId
    );
}
