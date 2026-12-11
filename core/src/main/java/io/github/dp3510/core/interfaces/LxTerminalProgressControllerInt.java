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

    public ProcessingResult<LxTerminalProgressInt> startStepProgress(
        String progressName,
        long totalSteps
    );

    public boolean hasActiveProgress();

    public TerminalProgressState fetchActiveState();
}
