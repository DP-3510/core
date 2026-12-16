package io.github.dp3510.core.interfaces.terminal;
// java
// mvn
// own
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Terminal progress renderer contract: draws live progress footer lines
 * to the terminal and commits the final frame when a session ends.
 *
 * <p>Implementations include the interactive and nested-session
 * renderers under {@code tools/progress/}. {@link #isLive()} reports
 * whether the renderer session is still attached to the terminal.
 *
 * @since 2.0.0-beta
 */
public interface LxTerminalProgressRendererInt {

    /**
     * Renders (or updates) the live footer line.
     *
     * @param footerLine the {@link TerminalFooterLine} to draw
     * @return {@code true} when rendered; an error
     *         {@link ProcessingResult} on failure
     */
    public ProcessingResult<Boolean> render(
        TerminalFooterLine footerLine
    );

    /**
     * Commits the final footer line and ends the renderer session.
     *
     * @param footerLine the final {@link TerminalFooterLine}
     * @return {@code true} when committed; an error
     *         {@link ProcessingResult} on failure
     */
    public ProcessingResult<Boolean> commitFinal(
        TerminalFooterLine footerLine
    );

    /**
     * @return {@code true} while the renderer session is live
     */
    public boolean isLive();

    /**
     * @return the detected terminal width in columns
     */
    public int fetchTerminalWidth();

    /**
     * @return the renderer implementation name (for diagnostics)
     */
    public String fetchRendererName();
}
