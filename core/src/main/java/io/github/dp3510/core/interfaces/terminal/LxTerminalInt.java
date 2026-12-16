package io.github.dp3510.core.interfaces.terminal;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.interfaces.commands.LxCommandInt;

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
