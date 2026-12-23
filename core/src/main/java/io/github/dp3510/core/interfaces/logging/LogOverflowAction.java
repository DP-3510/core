package io.github.dp3510.core.interfaces.logging;
import io.github.dp3510.core.tools.debugging.LogEventCategory;

/**
 * Descriptive overflow action an {@link LxLogOverflowPolicyInt}
 * applies when its queue is full for an entry of the given category
 * (lifecycle-hardening c-04). Returned by
 * {@link LxLogOverflowPolicyInt#onOverflow(LogEventCategory, int)} for
 * diagnostics and metrics attribution; the authoritative behavior is
 * {@link LxLogOverflowPolicyInt#tryEnqueue}.
 *
 * @since 2.0.0
 */
public enum LogOverflowAction {

    /** Evict the oldest evictable (non-CORE, non-control) entry, then retry the offer. */
    EVICT_ROUTINE_ENTRY,

    /** Wait up to the configured bounded timeout for space, then drop counted. */
    BOUNDED_OFFER,

    /** Drop the incoming entry immediately, counted. */
    DROP
}
