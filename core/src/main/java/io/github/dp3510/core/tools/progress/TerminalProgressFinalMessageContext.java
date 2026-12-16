package io.github.dp3510.core.tools.progress;
// java
// mvn
// own

/**
 * Immutable carrier of the message prefixes used to build a progress
 * session's final line for each terminal outcome — consumed by
 * {@code LxProgressContextualCompletionInt}.
 *
 * @since 2.0.0-beta
 */
public final class TerminalProgressFinalMessageContext {

    // VARIABLES
    private final String COMPLETED_MESSAGE_PREFIX;
    private final String INTERRUPTED_MESSAGE_PREFIX;
    private final String FAILED_MESSAGE_PREFIX;

    // CONSTRUCTORS
    public TerminalProgressFinalMessageContext(
        String completedMessagePrefix,
        String interruptedMessagePrefix,
        String failedMessagePrefix
    ) {
        this.COMPLETED_MESSAGE_PREFIX = completedMessagePrefix;
        this.INTERRUPTED_MESSAGE_PREFIX = interruptedMessagePrefix;
        this.FAILED_MESSAGE_PREFIX = failedMessagePrefix;
    }

    // GETTERS
    public String getCompletedMessagePrefix() { return this.COMPLETED_MESSAGE_PREFIX; }
    public String getInterruptedMessagePrefix() { return this.INTERRUPTED_MESSAGE_PREFIX; }
    public String getFailedMessagePrefix() { return this.FAILED_MESSAGE_PREFIX; }
}
