package io.github.dp3510.core.interfaces.progress;
// java
import java.util.List;
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.progress.TerminalProgressState;

/**
 * Progress controller contract: starts progress sessions and exposes the
 * live session stack. Sessions NEST — while a parent session is live,
 * {@code startProgress}/{@code startStepProgress} without an explicit
 * parent attach to the innermost live session automatically.
 *
 * <p>Implemented by {@code TerminalProgressControllerModule} (and the
 * underlying {@code TerminalProgressModule}).
 *
 * @since 2.0.0-beta
 */
public interface LxProgressControllerInt {

    /**
     * Starts a percent-based progress session attached to the innermost
     * live session.
     *
     * @param progressName the session name
     * @return the started {@link LxProgressSessionInt}; an error
     *         {@link ProcessingResult} on failure
     */
    public ProcessingResult<LxProgressSessionInt> startProgress(
        String progressName
    );

    /**
     * Starts a percent-based progress session with a description,
     * attached to the innermost live session.
     *
     * @param progressName the session name
     * @param progressDescription human-readable description
     * @return the started {@link LxProgressSessionInt}; an error
     *         {@link ProcessingResult} on failure
     */
    public ProcessingResult<LxProgressSessionInt> startProgress(
        String progressName,
        String progressDescription
    );

    /**
     * Starts a step-based progress session with {@code totalSteps}
     * steps, attached to the innermost live session.
     *
     * @param progressName the session name
     * @param totalSteps the total number of steps
     * @return the started {@link LxProgressSessionInt}; an error
     *         {@link ProcessingResult} on failure
     */
    public ProcessingResult<LxProgressSessionInt> startStepProgress(
        String progressName,
        long totalSteps
    );

    /**
     * Starts a step-based progress session with description, attached to
     * the innermost live session.
     *
     * @param progressName the session name
     * @param totalSteps the total number of steps
     * @param progressDescription human-readable description
     * @return the started {@link LxProgressSessionInt}; an error
     *         {@link ProcessingResult} on failure
     */
    public ProcessingResult<LxProgressSessionInt> startStepProgress(
        String progressName,
        long totalSteps,
        String progressDescription
    );

    /**
     * Starts a percent-based session under an explicit parent.
     *
     * @param progressName the session name
     * @param progressDescription human-readable description
     * @param parentProgress the parent session; {@code null} attaches to
     *        the innermost live session (same implicit rule as the
     *        overloads above)
     * @return the started {@link LxProgressSessionInt}; an error
     *         {@link ProcessingResult} on failure
     */
    public ProcessingResult<LxProgressSessionInt> startProgress(
        String progressName,
        String progressDescription,
        LxProgressSessionInt parentProgress
    );

    /**
     * Starts a step-based session under an explicit parent.
     *
     * @param progressName the session name
     * @param totalSteps the total number of steps
     * @param progressDescription human-readable description
     * @param parentProgress the parent session; {@code null} attaches to
     *        the innermost live session (same implicit rule as the
     *        overloads above)
     * @return the started {@link LxProgressSessionInt}; an error
     *         {@link ProcessingResult} on failure
     */
    public ProcessingResult<LxProgressSessionInt> startStepProgress(
        String progressName,
        long totalSteps,
        String progressDescription,
        LxProgressSessionInt parentProgress
    );

    /**
     * @return {@code true} when at least one non-final session is live
     */
    public boolean hasActiveProgress();

    /**
     * @return the innermost (deepest) non-final session state, or
     *         {@code null} when nothing is live
     */
    public TerminalProgressState fetchActiveState();

    /**
     * @return full session stack snapshot in root -&gt; leaf order; empty
     *         list when nothing is live
     */
    public List<TerminalProgressState> fetchActiveStates();
}
