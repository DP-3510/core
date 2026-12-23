package io.github.dp3510.core.execution.models;
// java
// mvn
// own

/**
 * Immutable lifecycle snapshot of one run (workload run or task run —
 * the name is fixed by the plan; the controller is scope-agnostic);
 * produced by {@code LifecycleControllerModule.fetchSnapshot} for stats
 * surfaces such as {@code LxExecutionManagerInt.fetchWorkloadStates}.
 *
 * <p>b-06 cancellation vocabulary: {@code cancelRequestedAtNanos} is the
 * first cooperative cancel request stamp (0 = never requested);
 * {@code cancelAcknowledgedAtNanos} is the first ENGINE-observed stamp
 * (0 = requested but never observed through a checkpoint/poll — the
 * honest "still cancelling or foreign-token" signal); {@code
 * lastCheckpointLocation} is the last checkpoint location recorded on
 * the observing token, {@code null} when no checkpoint ran.
 *
 * @since 2.0.0-beta
 */
public final class WorkloadStateSnapshot {

    // VARIABLES
    private final String runId;
    private final ExecutionLifecycleState state;
    private final String reason;
    private final long createdAtNanos;
    private final long stateChangedAtNanos;
    private final long finishedAtNanos;
    private final long cancelRequestedAtNanos;
    private final long cancelAcknowledgedAtNanos;
    private final String lastCheckpointLocation;

    // CONSTRUCTORS
    public WorkloadStateSnapshot(
        String runId,
        ExecutionLifecycleState state,
        String reason,
        long createdAtNanos,
        long stateChangedAtNanos,
        long finishedAtNanos,
        long cancelRequestedAtNanos,
        long cancelAcknowledgedAtNanos,
        String lastCheckpointLocation
    ) {
        this.runId = runId;
        this.state = state;
        this.reason = reason;
        this.createdAtNanos = createdAtNanos;
        this.stateChangedAtNanos = stateChangedAtNanos;
        this.finishedAtNanos = finishedAtNanos;
        this.cancelRequestedAtNanos = cancelRequestedAtNanos;
        this.cancelAcknowledgedAtNanos = cancelAcknowledgedAtNanos;
        this.lastCheckpointLocation = lastCheckpointLocation;
    }

    // GETTERS & SETTERS
    public String getRunId() { return this.runId; }
    public ExecutionLifecycleState getState() { return this.state; }
    public String getReason() { return this.reason; }
    public long getCreatedAtNanos() { return this.createdAtNanos; }
    public long getStateChangedAtNanos() { return this.stateChangedAtNanos; }
    public long getFinishedAtNanos() { return this.finishedAtNanos; }
    public long getCancelRequestedAtNanos() { return this.cancelRequestedAtNanos; }
    public long getCancelAcknowledgedAtNanos() { return this.cancelAcknowledgedAtNanos; }
    public String getLastCheckpointLocation() { return this.lastCheckpointLocation; }

    // OTHER
    public boolean isTerminal() {
        return this.state == ExecutionLifecycleState.COMPLETED
            || this.state == ExecutionLifecycleState.STOPPED
            || this.state == ExecutionLifecycleState.FAILED
            || this.state == ExecutionLifecycleState.ABANDONED;
    }
}
