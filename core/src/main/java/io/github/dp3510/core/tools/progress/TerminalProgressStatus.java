package io.github.dp3510.core.tools.progress;
// java
// mvn
// own

/**
 * Terminal status of a {@link TerminalProgressState} session; anything
 * but {@link #RUNNING} makes {@code isFinal()} return {@code true}.
 *
 * @since 2.0.0-beta
 */
public enum TerminalProgressStatus {
    /** Session is live and accepting updates. */
    RUNNING,
    /** Session completed successfully. */
    COMPLETED,
    /** Session was interrupted. */
    INTERRUPTED,
    /** Session failed. */
    FAILED
}
