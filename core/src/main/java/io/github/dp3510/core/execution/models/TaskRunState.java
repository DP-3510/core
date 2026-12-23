package io.github.dp3510.core.execution.models;
// java
// mvn
// own

/**
 * Scheduler run-ordering bookkeeping state for one task run
 * (sections/05 §5.3) — {@link #QUEUED}/{@link #RUNNING} are live states,
 * the remaining values mirror {@link TaskRunOutcome} terminal
 * classifications; maintained by {@code ExecutionSchedulerModule} in a
 * {@code ConcurrentHashMap<String, TaskRunState>}.
 *
 * <p>Diagnostic projection only (D6/ki-12): may lag the authoritative
 * {@code LifecycleControllerInt} track; lifecycle truth is
 * {@code LxExecutionManagerInt.fetchWorkloadStates()}.
 *
 * @since 2.0.0-beta
 */
public enum TaskRunState {
    /** Scheduled, not yet started. */
    QUEUED,
    /** Currently executing on a worker. */
    RUNNING,
    /** Completed successfully (terminal). */
    COMPLETED,
    /** Failed (terminal). */
    FAILED,
    /** Cancelled (terminal). */
    CANCELLED,
    /** Terminated early, e.g. by a termination condition (terminal). */
    TERMINATED,
    /** Force-closed while its worker may still be in flight — declared
     *  terminal, not a claim of physical termination (terminal). */
    ABANDONED
}
