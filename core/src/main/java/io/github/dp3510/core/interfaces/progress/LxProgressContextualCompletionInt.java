package io.github.dp3510.core.interfaces.progress;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.progress.TerminalProgressFinalMessageContext;
import io.github.dp3510.core.tools.progress.TerminalProgressState;

public interface LxProgressContextualCompletionInt {

    public ProcessingResult<TerminalProgressState> complete(
        TerminalProgressFinalMessageContext finalMessageContext
    );

    public ProcessingResult<TerminalProgressState> completeInterrupted(
        TerminalProgressFinalMessageContext finalMessageContext
    );

    public ProcessingResult<TerminalProgressState> completeFailed(
        TerminalProgressFinalMessageContext finalMessageContext
    );
}
