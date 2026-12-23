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
    TERMINATED,
    /** The run was force-finalized while a worker may still be executing;
     *  the recorded outcome is a declaration, not an observation. */
    ABANDONED
}
