package io.github.dp3510.core.terminal.available_commands.main;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.LxNonInteractiveCommandInt;
import io.github.dp3510.core.terminal.Terminal;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class InterruptCommand implements LxNonInteractiveCommandInt {

    // VARIABLES
    private final Terminal terminal;

    // CONSTRUCTORS
    public InterruptCommand(
        Terminal terminal
    ) {
        this.terminal = terminal;
    }

    @Override
    public void processing() {
        try {
            if (terminal == null) {
                ProcessingResult.error(LogStatus.ERROR, "Cannot interrupt the active terminal command because variable [terminal] is null.");
                return;
            }

            terminal.interruptActiveCommand();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [InterruptCommand].", e);
        }
    }
}
