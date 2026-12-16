package io.github.dp3510.core.execution.models;
// java
// mvn
// own

/**
 * Terminal outcome classification of one workload run.
 *
 * @since 2.0.0-beta
 */
public enum WorkloadOutcome {
    /** All task runs completed successfully. */
    COMPLETED,
    /** The workload run failed. */
    FAILED,
    /** The workload run was cancelled cooperatively. */
    CANCELLED,
    /** The workload run was terminated early. */
    TERMINATED
}
