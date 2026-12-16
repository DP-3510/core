package io.github.dp3510.core.execution.models;
// java
// mvn
// own

/**
 * Contract-level immutable snapshot of one finished workload run — fired
 * via {@code LxExecutionListenerInt#onWorkloadFinished} exactly once,
 * after all task runs are terminal.
 *
 * @since 2.0.0-beta
 */
public final class WorkloadRunResult {

    // VARIABLES
    private final String workloadRunId;
    private final String workloadId;
    private final WorkloadOutcome outcome;
    private final long durationNanos;
    private final int totalTasks;
    private final int completedTasks;
    private final int failedTasks;
    private final int cancelledTasks;
    private final long itemsProcessed;
    private final String errorMessage;

    // CONSTRUCTORS
    public WorkloadRunResult(
        String workloadRunId,
        String workloadId,
        WorkloadOutcome outcome,
        long durationNanos,
        int totalTasks,
        int completedTasks,
        int failedTasks,
        int cancelledTasks,
        long itemsProcessed,
        String errorMessage
    ) {
        this.workloadRunId = workloadRunId;
        this.workloadId = workloadId;
        this.outcome = outcome;
        this.durationNanos = durationNanos;
        this.totalTasks = totalTasks;
        this.completedTasks = completedTasks;
        this.failedTasks = failedTasks;
        this.cancelledTasks = cancelledTasks;
        this.itemsProcessed = itemsProcessed;
        this.errorMessage = errorMessage;
    }

    // GETTERS
    public String getWorkloadRunId() { return this.workloadRunId; }
    public String getWorkloadId() { return this.workloadId; }
    public WorkloadOutcome getOutcome() { return this.outcome; }
    public long getDurationNanos() { return this.durationNanos; }
    public int getTotalTasks() { return this.totalTasks; }
    public int getCompletedTasks() { return this.completedTasks; }
    public int getFailedTasks() { return this.failedTasks; }
    public int getCancelledTasks() { return this.cancelledTasks; }
    public long getItemsProcessed() { return this.itemsProcessed; }
    public String getErrorMessage() { return this.errorMessage; }
}
