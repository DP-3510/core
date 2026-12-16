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

    // CONSTRUCTORS
    public WorkloadStateSnapshot(
        String runId,
        ExecutionLifecycleState state,
        String reason,
        long createdAtNanos,
        long stateChangedAtNanos,
        long finishedAtNanos
    ) {
        this.runId = runId;
        this.state = state;
        this.reason = reason;
        this.createdAtNanos = createdAtNanos;
        this.stateChangedAtNanos = stateChangedAtNanos;
        this.finishedAtNanos = finishedAtNanos;
    }

    // GETTERS & SETTERS
    public String getRunId() { return this.runId; }
    public ExecutionLifecycleState getState() { return this.state; }
    public String getReason() { return this.reason; }
    public long getCreatedAtNanos() { return this.createdAtNanos; }
    public long getStateChangedAtNanos() { return this.stateChangedAtNanos; }
    public long getFinishedAtNanos() { return this.finishedAtNanos; }

    // OTHER
    public boolean isTerminal() {
        return this.state == ExecutionLifecycleState.COMPLETED
            || this.state == ExecutionLifecycleState.STOPPED
            || this.state == ExecutionLifecycleState.FAILED;
    }
}
