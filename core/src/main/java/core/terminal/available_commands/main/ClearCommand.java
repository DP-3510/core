package core.terminal.available_commands.main;
// java
// mvn
// own
import core.interfaces.LxNonInteractiveCommandInt;
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;

public class ClearCommand implements LxNonInteractiveCommandInt {
    @Override
    public void processing() {
        try {
            System.out.print("\033[H\033[2J");
            System.out.flush();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [ClearCommand].", e);
        }
    }
}
