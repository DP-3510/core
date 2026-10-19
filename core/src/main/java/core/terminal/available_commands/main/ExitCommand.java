package core.terminal.available_commands.main;
// java
// mvn
// own
import core.interfaces.LxCommandInt;
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;

public class ExitCommand implements LxCommandInt {
    @Override
    public void processing() {
        try {
            System.exit(0);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while trying to processing [ExitCommand]", e);
        }
    }
}
