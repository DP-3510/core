package io.github.dp3510.core.interfaces.progress;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.progress.TerminalProgressState;

/**
 * Progress session contract: one live progress bar/session returned by
 * {@link LxProgressControllerInt}. All update and completion methods
 * return the resulting {@link TerminalProgressState}; completion methods
 * are terminal — the session cannot be updated afterwards.
 *
 * <p>Implemented by the terminal progress session modules under
 * {@code tools/progress/}.
 *
 * @since 2.0.0-beta
 */
public interface LxProgressSessionInt {

    /**
     * Sets the percent-complete of a percent-based session.
     *
     * @param percent the percent value (0-100)
     * @return the updated {@link TerminalProgressState}; an error
     *         {@link ProcessingResult} on failure or after completion
     */
    public ProcessingResult<TerminalProgressState> updatePercent(
        int percent
    );

    /**
     * Sets the completed-steps count of a step-based session.
     *
     * @param completedSteps the absolute completed-step count
     * @return the updated {@link TerminalProgressState}; an error
     *         {@link ProcessingResult} on failure or after completion
     */
    public ProcessingResult<TerminalProgressState> updateSteps(
        long completedSteps
    );

    /**
     * Advances a step-based session by one step.
     *
     * @return the updated {@link TerminalProgressState}; an error
     *         {@link ProcessingResult} on failure or after completion
     */
    public ProcessingResult<TerminalProgressState> advanceStep();

    /**
     * Advances a step-based session by {@code steps} steps.
     *
     * @param steps the number of steps to advance
     * @return the updated {@link TerminalProgressState}; an error
     *         {@link ProcessingResult} on failure or after completion
     */
    public ProcessingResult<TerminalProgressState> advanceSteps(
        long steps
    );

    /**
     * Advances the session counting steps as skipped (still progress,
     * visually distinct from completed work).
     *
     * @param steps the number of skipped steps
     * @return the updated {@link TerminalProgressState}; an error
     *         {@link ProcessingResult} on failure or after completion
     */
    public ProcessingResult<TerminalProgressState> advanceSkippedSteps(
        long steps
    );

    /**
     * Marks the session interrupted (terminal state, distinct from
     * {@link #complete()}).
     *
     * @return the resulting {@link TerminalProgressState}; an error
     *         {@link ProcessingResult} on failure
     */
    public ProcessingResult<TerminalProgressState> markInterrupted();

    /**
     * Completes the session successfully (terminal).
     *
     * @return the resulting {@link TerminalProgressState}; an error
     *         {@link ProcessingResult} on failure
     */
    public ProcessingResult<TerminalProgressState> complete();

    /**
     * Completes the session as interrupted (terminal).
     *
     * @return the resulting {@link TerminalProgressState}; an error
     *         {@link ProcessingResult} on failure
     */
    public ProcessingResult<TerminalProgressState> completeInterrupted();

    /**
     * Completes the session as failed (terminal).
     *
     * @return the resulting {@link TerminalProgressState}; an error
     *         {@link ProcessingResult} on failure
     */
    public ProcessingResult<TerminalProgressState> completeFailed();

    /**
     * @return a snapshot of the current {@link TerminalProgressState}
     */
    public TerminalProgressState fetchState();
}
