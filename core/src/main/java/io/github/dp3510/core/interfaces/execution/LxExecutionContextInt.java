package io.github.dp3510.core.interfaces.execution;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.interfaces.progress.LxProgressSessionInt;

// task scope — one per task run; received by processTask/processCycle/
// processSubtask. getCancellationToken() is scope-relative: at task scope it
// returns the TASK token (covariant override of the workload-scope contract);
// the task token already cascades parent cancellation
public interface LxExecutionContextInt extends LxWorkloadContextInt {

    public String getTaskId();

    // resolved per-task profile (non-null at task scope)
    public LxExecutionProfileInt getProfile();

    // NULLABLE — same null contract as getWorkloadProgress(): null when no
    // progress controller module is registered, progress was disabled for the
    // run via config, or the session failed to start; consumers MUST null-check
    public LxProgressSessionInt getTaskProgress();

    // null outside cycle processing
    public LxExecutionCycleInt getCurrentCycle();

    public ProcessingResult<LxExecutionCheckpointInt> fetchCheckpoint();

    public ProcessingResult<Boolean> saveCheckpoint(
        LxExecutionCheckpointInt checkpoint
    );

    // child of the workload token
    public LxCancellationTokenInt getTaskCancellationToken();
}
