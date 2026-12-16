package io.github.dp3510.core.interfaces.progress;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.progress.TerminalProgressFinalMessageContext;
import io.github.dp3510.core.tools.progress.TerminalProgressState;

/**
 * Contextual completion contract for a progress session: completes the
 * session with a final message whose content is computed from the final
 * {@link TerminalProgressState} via a
 * {@link TerminalProgressFinalMessageContext}.
 *
 * <p>Implemented by the terminal progress session modules under
 * {@code tools/progress/}.
 *
 * @since 2.0.0-beta
 */
public interface LxProgressContextualCompletionInt {

    /**
     * Completes the session successfully with a context-derived final
     * message.
     *
     * @param finalMessageContext the context used to build the final
     *        message
     * @return the resulting {@link TerminalProgressState}; an error
     *         {@link ProcessingResult} on failure
     */
    public ProcessingResult<TerminalProgressState> complete(
        TerminalProgressFinalMessageContext finalMessageContext
    );

    /**
     * Completes the session as interrupted with a context-derived final
     * message.
     *
     * @param finalMessageContext the context used to build the final
     *        message
     * @return the resulting {@link TerminalProgressState}; an error
     *         {@link ProcessingResult} on failure
     */
    public ProcessingResult<TerminalProgressState> completeInterrupted(
        TerminalProgressFinalMessageContext finalMessageContext
    );

    /**
     * Completes the session as failed with a context-derived final
     * message.
     *
     * @param finalMessageContext the context used to build the final
     *        message
     * @return the resulting {@link TerminalProgressState}; an error
     *         {@link ProcessingResult} on failure
     */
    public ProcessingResult<TerminalProgressState> completeFailed(
        TerminalProgressFinalMessageContext finalMessageContext
    );
}
