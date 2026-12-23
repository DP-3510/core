package io.github.dp3510.core.interfaces.logging;

/**
 * Result of one bounded-time enqueue attempt by an
 * {@link LxLogOverflowPolicyInt} (lifecycle-hardening c-04).
 *
 * @since 2.0.0
 */
public enum LogEnqueueOutcome {

    /** The entry was accepted into the queue. */
    ENQUEUED,

    /**
     * The entry was accepted only after the policy evicted an older
     * entry to make room; the evicted entry counts as a policy drop.
     */
    DROPPED_EVICTED,

    /**
     * The entry was NOT accepted: the bounded wait expired or the
     * policy drops immediately (fail-fast); counted as a policy drop.
     */
    DROPPED_POLICY,

    /**
     * The enqueue attempt itself failed (interrupt or queue error);
     * the entry was NOT accepted.
     */
    FAILED
}
