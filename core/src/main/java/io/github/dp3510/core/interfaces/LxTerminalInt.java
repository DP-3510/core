package io.github.dp3510.core.interfaces;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public interface LxTerminalInt {

    public LxCommandInt fetchCommand(
        String commandName
    );

    public ProcessingResult<Boolean> placeCommand(
        String commandName,
        LxCommandInt implementation
    );

    public ProcessingResult<Boolean> replaceCommand(
        String commandName,
        LxCommandInt implementation
    );

    public ProcessingResult<Boolean> removeCommand(
        String commandName
    );

    public ProcessingResult<Boolean> invokeCommand(
        String commandName
    );

    public ProcessingResult<Boolean> interruptActiveCommand();

    public boolean hasActiveInputCommand();

    public boolean fetchTerminalEnabled();
}
