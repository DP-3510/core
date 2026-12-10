package io.github.dp3510.core.terminal.available_commands.main;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.LxNonInteractiveCommandInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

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
