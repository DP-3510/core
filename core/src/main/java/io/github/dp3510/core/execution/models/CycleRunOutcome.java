package io.github.dp3510.core.execution.models;
// java
// mvn
// own

/**
 * Cycle loop result — richer than boolean so cancel/terminate/fail stay
 * distinguishable from normal completion. Returned as the SUCCESS payload
 * of {@code CycleControllerInt.runCycles}; see that contract for the
 * success/error split.
 *
 * @since 2.0.0-beta
 */
public enum CycleRunOutcome {
    /** All configured cycles completed normally. */
    COMPLETED,
    /** The loop ended because cancellation was requested. */
    CANCELLED,
    /** The loop ended early via a termination condition or
     *  {@code requestEarlyTermination}. */
    TERMINATED,
    /** The loop ended because a cycle or the termination-condition
     *  evaluation failed. */
    FAILED
}
