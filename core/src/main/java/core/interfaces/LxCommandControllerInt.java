package core.interfaces;
// java
import java.io.InputStream;
// mvn
// own
import core.tools.debugging.ProcessingResult;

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
