package io.github.dp3510.core.terminal.invocation;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

/**
 * Immutable outcome of one {@code LxTerminalMetaFlagInt.apply} call: the
 * {@link Kind} deciding the flow plus optional payloads an enum cannot
 * carry — a {@code patchedInvocation} for flags that rewrite args, a
 * {@code helpText} for {@code SHOW_HELP} renderers that compose docs,
 * and a {@code message} for {@code REJECT} reasons.
 *
 * <p>{@code patchedInvocation}, {@code helpText} and {@code message} are
 * all optional and {@code null} when absent; getters document which
 * kind each payload belongs to. The object is immutable — the patched
 * invocation is itself an immutable
 * {@link TerminalCommandInvocation}.
 *
 * @since 2.0.0-beta
 */
public final class TerminalMetaFlagOutcome {

    // ENUMS
    /**
     * Flow decision returned by a meta flag:
     * <ul>
     *   <li>{@link #CONTINUE} — flag consumed; the engine keeps scanning
     *       the segment (optionally continuing with
     *       {@link #fetchPatchedInvocation()}).</li>
     *   <li>{@link #SHOW_HELP} — print {@link #fetchHelpText()} (or the
     *       command docs) and stop processing this segment; the command
     *       is NOT executed.</li>
     *   <li>{@link #REJECT} — bad usage; print {@link #fetchMessage()} as
     *       the error and stop processing this segment.</li>
     * </ul>
     */
    public enum Kind {
        CONTINUE,
        SHOW_HELP,
        REJECT
    }

    // VARIABLES
    private final Kind KIND;
    private final TerminalCommandInvocation PATCHED_INVOCATION;
    private final String HELP_TEXT;
    private final String MESSAGE;

    // CONSTRUCTORS
    public TerminalMetaFlagOutcome(
        Kind kind,
        TerminalCommandInvocation patchedInvocation,
        String helpText,
        String message
    ) {
        this.KIND = kind != null
            ? kind
            : Kind.REJECT;
        this.PATCHED_INVOCATION = patchedInvocation;
        this.HELP_TEXT = helpText;
        this.MESSAGE = message;

        if (kind == null)
            ProcessingResult.error(LogStatus.ERROR,
                "Terminal meta flag outcome kind is null; using REJECT.");
    }

    // FACTORIES
    /**
     * @param patchedInvocation the invocation to continue with, or
     *        {@code null} to continue with the invocation unchanged
     *        (e.g. {@code -y} returns the invocation with
     *        {@code approved=true})
     * @return {@code CONTINUE} outcome
     */
    public static TerminalMetaFlagOutcome continueOutcome(
        TerminalCommandInvocation patchedInvocation
    ) {
        return new TerminalMetaFlagOutcome(
            Kind.CONTINUE,
            patchedInvocation,
            null,
            null
        );
    }

    /**
     * @param helpText pre-rendered help/docs text to print; may be
     *        {@code null} when the engine should render the command's
     *        {@code fetchCommandDocs()} itself
     * @return {@code SHOW_HELP} outcome
     */
    public static TerminalMetaFlagOutcome showHelp(
        String helpText
    ) {
        return new TerminalMetaFlagOutcome(
            Kind.SHOW_HELP,
            null,
            helpText,
            null
        );
    }

    /**
     * @param message human-readable rejection reason printed as the
     *        error; must not be {@code null} expected ({@code null} is
     *        tolerated and renders empty)
     * @return {@code REJECT} outcome
     */
    public static TerminalMetaFlagOutcome reject(
        String message
    ) {
        return new TerminalMetaFlagOutcome(
            Kind.REJECT,
            null,
            null,
            message
        );
    }

    // GETTERS
    /**
     * @return the flow decision; never {@code null}
     */
    public Kind fetchKind() { return this.KIND; }

    /**
     * @return the invocation to continue with for {@link Kind#CONTINUE};
     *         {@code null} means continue with the invocation unchanged.
     *         Ignored for {@link Kind#SHOW_HELP} and {@link Kind#REJECT}
     */
    public TerminalCommandInvocation fetchPatchedInvocation() { return this.PATCHED_INVOCATION; }

    /**
     * @return pre-rendered help text for {@link Kind#SHOW_HELP};
     *         {@code null} means the engine renders the command docs
     *         itself. {@code null} for other kinds
     */
    public String fetchHelpText() { return this.HELP_TEXT; }

    /**
     * @return rejection reason for {@link Kind#REJECT}; {@code null} for
     *         other kinds
     */
    public String fetchMessage() { return this.MESSAGE; }
}
