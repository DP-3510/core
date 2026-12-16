package io.github.dp3510.core.interfaces.progress;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.progress.TerminalProgressState;

public interface LxProgressSessionInt {

    public ProcessingResult<TerminalProgressState> updatePercent(
        int percent
    );

    public ProcessingResult<TerminalProgressState> updateSteps(
        long completedSteps
    );

    public ProcessingResult<TerminalProgressState> advanceStep();

    public ProcessingResult<TerminalProgressState> advanceSteps(
        long steps
    );

    public ProcessingResult<TerminalProgressState> advanceSkippedSteps(
        long steps
    );

    public ProcessingResult<TerminalProgressState> markInterrupted();

    public ProcessingResult<TerminalProgressState> complete();

    public ProcessingResult<TerminalProgressState> completeInterrupted();

    public ProcessingResult<TerminalProgressState> completeFailed();

    public TerminalProgressState fetchState();
}
