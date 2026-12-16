package io.github.dp3510.core.interfaces.commands;
// java
import java.io.InputStream;
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public interface LxCommandControllerInt {

    public InputStream fetchCommandInputStream();

    public ProcessingResult<Boolean> startCommand(
        String commandName,
        LxCommandInt command
    );

    public ProcessingResult<Boolean> interruptActiveCommand();

    public ProcessingResult<Boolean> writeCommandInput(
        String input
    );

    public boolean hasActiveInputCommand();

    public String fetchActiveInputCommandName();

    public boolean waitForActiveCommand(
        long timeoutMs
    );
}
