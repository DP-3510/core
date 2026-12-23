package io.github.dp3510.core.terminal.invocation;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

/**
 * Immutable tab-completion candidate: {@code insertText} is the text
 * TAB inserts/extends toward (e.g. {@code help}, {@code --name},
 * {@code -y}), {@code displayText} is an optional right-column
 * description rendered next to the candidate row, and
 * {@code appendSpace} marks candidates that take a value or end a
 * command name — the editor appends one trailing space on exact
 * completion.
 *
 * <p>{@code insertText} must never be {@code null} (normalized to the
 * empty string, which matches nothing useful and is tolerated rather
 * than thrown); {@code displayText} may be {@code null}.
 *
 * @since 2.0.0-beta
 */
public final class TerminalCompletionCandidate {

    // VARIABLES
    private final String INSERT_TEXT;
    private final String DISPLAY_TEXT;
    private final boolean APPEND_SPACE;

    // CONSTRUCTORS
    public TerminalCompletionCandidate(
        String insertText,
        String displayText,
        boolean appendSpace
    ) {
        this.INSERT_TEXT = insertText == null ? "" : insertText;
        this.DISPLAY_TEXT = displayText;
        this.APPEND_SPACE = appendSpace;

        if (insertText == null)
            ProcessingResult.error(LogStatus.ERROR,
                "Terminal completion candidate insert text is null; normalized to empty.");
    }

    // FACTORIES
    /**
     * @param insertText the text TAB completes toward; never
     *        {@code null} expected
     * @return candidate with no description and no trailing space
     */
    public static TerminalCompletionCandidate of(
        String insertText
    ) {
        return new TerminalCompletionCandidate(insertText, null, false);
    }

    /**
     * @param insertText the text TAB completes toward
     * @param displayText optional right-column description; may be
     *        {@code null}
     * @param appendSpace {@code true} when exact completion should be
     *        followed by one space (command names and value-taking
     *        flags)
     * @return immutable candidate
     */
    public static TerminalCompletionCandidate of(
        String insertText,
        String displayText,
        boolean appendSpace
    ) {
        return new TerminalCompletionCandidate(insertText, displayText, appendSpace);
    }

    // GETTERS
    /**
     * @return the text TAB inserts toward (never {@code null})
     */
    public String fetchInsertText() { return this.INSERT_TEXT; }

    /**
     * @return the optional right-column description, or {@code null}
     */
    public String fetchDisplayText() { return this.DISPLAY_TEXT; }

    /**
     * @return {@code true} when an exact completion is followed by one
     *         trailing space
     */
    public boolean fetchAppendSpace() { return this.APPEND_SPACE; }
}
