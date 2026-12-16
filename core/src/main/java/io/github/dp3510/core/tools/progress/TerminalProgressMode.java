package io.github.dp3510.core.tools.progress;
// java
// mvn
// own

/**
 * Progress measurement mode of a {@link TerminalProgressState} session.
 *
 * @since 2.0.0-beta
 */
public enum TerminalProgressMode {
    /** Percent-based progress (0-100). */
    PERCENT,
    /** Step-based progress (completed/total steps). */
    STEPS
}
