package io.github.dp3510.core.interfaces.terminal;
// java
// mvn
// own
import io.github.dp3510.core.terminal.invocation.TerminalCompletionResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Tab-completion provider seam for the terminal line editor
 * (line-editor.md §2.1): the editor calls
 * {@link #fetchCandidates(String, int)} on every TAB keystroke while a
 * line session is active and renders the returned candidates as
 * transient footer rows.
 *
 * <p>Implementations resolve candidates against the live command and
 * meta-flag registries (e.g. {@code TerminalCompletionProviderModule}
 * backed by {@link LxTerminalInt}); they MUST NOT throw — failures are
 * reported through the returned {@link ProcessingResult} and the
 * editor treats them as an empty candidate set.
 *
 * @since 2.0.0-beta
 */
public interface LxTerminalCompletionProviderInt {

    /**
     * Computes completion candidates for the text before the cursor.
     *
     * @param linePrefix the BUFFER content BEFORE the cursor (the
     *        logical line so far, cursor excluded); never {@code null}
     *        expected — implementations tolerate {@code null} as empty
     * @param cursorOffset chars between line start and cursor; equals
     *        {@code linePrefix.length()} for the built-in editor
     * @return {@link ProcessingResult} carrying an immutable
     *         {@link TerminalCompletionResult} — never {@code null}
     *         data on success; {@link TerminalCompletionResult#none()}
     *         when nothing completes
     */
    public ProcessingResult<TerminalCompletionResult> fetchCandidates(
        String linePrefix,
        int cursorOffset
    );
}
