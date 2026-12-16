package io.github.dp3510.core.interfaces.progress;
// java
import java.util.List;
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.progress.TerminalProgressState;

public interface LxProgressControllerInt {

    public ProcessingResult<LxProgressSessionInt> startProgress(
        String progressName
    );

    public ProcessingResult<LxProgressSessionInt> startProgress(
        String progressName,
        String progressDescription
    );

    public ProcessingResult<LxProgressSessionInt> startStepProgress(
        String progressName,
        long totalSteps
    );

    public ProcessingResult<LxProgressSessionInt> startStepProgress(
        String progressName,
        long totalSteps,
        String progressDescription
    );

    // parentProgress == null attaches the new session to the innermost live session,
    // same implicit rule used by the overloads above
    public ProcessingResult<LxProgressSessionInt> startProgress(
        String progressName,
        String progressDescription,
        LxProgressSessionInt parentProgress
    );

    public ProcessingResult<LxProgressSessionInt> startStepProgress(
        String progressName,
        long totalSteps,
        String progressDescription,
        LxProgressSessionInt parentProgress
    );

    public boolean hasActiveProgress();

    // innermost (deepest) non-final session state, else null
    public TerminalProgressState fetchActiveState();

    // full session stack snapshot in root -> leaf order; empty list when nothing is live
    public List<TerminalProgressState> fetchActiveStates();
}
