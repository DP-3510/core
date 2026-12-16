package io.github.dp3510.core.execution.models;
// java
// mvn
// own

/**
 * Contract-level immutable snapshot of one finished task run — the only
 * run data consumers ever see (delivered via
 * {@code LxExecutionListenerInt#onTaskRunFinished}).
 *
 * @since 2.0.0-beta
 */
public final class TaskRunResult {

    // VARIABLES
    private final String workloadRunId;
    private final String workloadId;
    private final String taskRunId;
    private final String taskId;
    private final int taskIndex;
    private final TaskRunOutcome outcome;
    private final long durationNanos;
    private final long itemsProcessed;
    private final String errorMessage;
    private final String failureResultSummary;

    // CONSTRUCTORS
    public TaskRunResult(
        String workloadRunId,
        String workloadId,
        String taskRunId,
        String taskId,
        int taskIndex,
        TaskRunOutcome outcome,
        long durationNanos,
        long itemsProcessed,
        String errorMessage,
        String failureResultSummary
    ) {
        this.workloadRunId = workloadRunId;
        this.workloadId = workloadId;
        this.taskRunId = taskRunId;
        this.taskId = taskId;
        this.taskIndex = taskIndex;
        this.outcome = outcome;
        this.durationNanos = durationNanos;
        this.itemsProcessed = itemsProcessed;
        this.errorMessage = errorMessage;
        this.failureResultSummary = failureResultSummary;
    }

    // GETTERS
    public String getWorkloadRunId() { return this.workloadRunId; }
    public String getWorkloadId() { return this.workloadId; }
    public String getTaskRunId() { return this.taskRunId; }
    public String getTaskId() { return this.taskId; }
    public int getTaskIndex() { return this.taskIndex; }
    public TaskRunOutcome getOutcome() { return this.outcome; }
    public long getDurationNanos() { return this.durationNanos; }
    public long getItemsProcessed() { return this.itemsProcessed; }
    public String getErrorMessage() { return this.errorMessage; }
    public String getFailureResultSummary() { return this.failureResultSummary; }
}
