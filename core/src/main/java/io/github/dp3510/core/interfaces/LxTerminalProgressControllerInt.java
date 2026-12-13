package io.github.dp3510.core.interfaces;
// java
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

    public boolean hasActiveProgress();

    public TerminalProgressState fetchActiveState();
}
