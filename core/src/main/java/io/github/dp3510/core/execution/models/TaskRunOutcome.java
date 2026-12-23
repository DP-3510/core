package io.github.dp3510.core.execution.models;
// java
// mvn
// own

/**
 * Terminal outcome classification of one task run.
 *
 * @since 2.0.0-beta
 */
public enum TaskRunOutcome {
    /** The task completed all its work successfully. */
    COMPLETED,
    /** The task failed. */
    FAILED,
    /** The task was cancelled cooperatively. */
    CANCELLED,
    /** The task was terminated early (e.g. termination condition). */
    TERMINATED,
    /** The slot was force-closed while its worker was still in flight;
     *  the recorded outcome is a declaration, not an observation. */
    ABANDONED
}
