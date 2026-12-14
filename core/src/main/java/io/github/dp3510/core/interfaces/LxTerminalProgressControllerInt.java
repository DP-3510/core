package io.github.dp3510.core.interfaces;
// java
import java.util.List;
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.progress.TerminalProgressState;

public interface LxTerminalProgressControllerInt {

    public ProcessingResult<LxTerminalProgressInt> startProgress(
        String progressName
    );

    public ProcessingResult<LxTerminalProgressInt> startProgress(
        String progressName,
        String progressDescription
    );

    public ProcessingResult<LxTerminalProgressInt> startStepProgress(
        String progressName,
        long totalSteps
    );

    public ProcessingResult<LxTerminalProgressInt> startStepProgress(
        String progressName,
        long totalSteps,
        String progressDescription
    );

    // parentProgress == null attaches the new session to the innermost live session,
    // same implicit rule used by the overloads above
    public ProcessingResult<LxTerminalProgressInt> startProgress(
        String progressName,
        String progressDescription,
        LxTerminalProgressInt parentProgress
    );

    public ProcessingResult<LxTerminalProgressInt> startStepProgress(
        String progressName,
        long totalSteps,
        String progressDescription,
        LxTerminalProgressInt parentProgress
    );

    public boolean hasActiveProgress();

    // innermost (deepest) non-final session state, else null
    public TerminalProgressState fetchActiveState();

    // full session stack snapshot in root -> leaf order; empty list when nothing is live
    public List<TerminalProgressState> fetchActiveStates();
}
