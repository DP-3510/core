package io.github.dp3510.core.interfaces.execution;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.interfaces.progress.LxProgressSessionInt;

/**
 * Task scope — one per task run; received by
 * {@code processTask}/{@code processCycle}/{@code processSubtask}.
 * {@link #getCancellationToken()} is scope-relative: at task scope it
 * returns the TASK token (covariant override of the workload-scope
 * contract); the task token already cascades parent cancellation.
 *
 * @since 2.0.0-beta
 */
public interface LxExecutionContextInt extends LxWorkloadContextInt {

    /**
     * @return the unique id of the task this context belongs to
     */
    public String getTaskId();

    /**
     * @return the resolved per-task profile (non-null at task scope)
     */
    public LxExecutionProfileInt getProfile();

    /**
     * NULLABLE — same null contract as {@link #getWorkloadProgress()}:
     * {@code null} when no progress controller module is registered,
     * progress was disabled for the run via config, or the session failed
     * to start; consumers MUST null-check.
     *
     * @return the task-level progress session, or {@code null}
     */
    public LxProgressSessionInt getTaskProgress();

    /**
     * @return the cycle currently being processed, or {@code null} outside
     *         cycle processing
     */
    public LxExecutionCycleInt getCurrentCycle();

    /**
     * Fetches the latest checkpoint stored at task scope.
     *
     * @return the stored {@link LxExecutionCheckpointInt}; an error
     *         {@link ProcessingResult} when none exists
     */
    public ProcessingResult<LxExecutionCheckpointInt> fetchCheckpoint();

    /**
     * Stores a checkpoint at task scope.
     *
     * @param checkpoint the checkpoint to store
     * @return {@code true} when stored; an error {@link ProcessingResult}
     *         on failure
     */
    public ProcessingResult<Boolean> saveCheckpoint(
        LxExecutionCheckpointInt checkpoint
    );

    /**
     * @return the task-level cancellation token — a child of the
     *         workload token that cascades parent cancellation
     */
    public LxCancellationTokenInt getTaskCancellationToken();
}
