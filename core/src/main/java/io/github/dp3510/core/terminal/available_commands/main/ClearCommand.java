package io.github.dp3510.core.terminal.available_commands.main;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.LxNonInteractiveCommandInt;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.terminal.Terminal;
import io.github.dp3510.core.terminal.tools.ConsoleController;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class ClearCommand implements LxNonInteractiveCommandInt {
    @Override
    public void processing() {
        try {
            Terminal terminal = ModuleManager.fetchTerminal();
            ConsoleController consoleController = terminal == null ? null : terminal.fetchConsoleController();

            if (consoleController != null) {
                consoleController.clearConsole();
                return;
            }

            System.out.print("\033[H\033[2J\033[3J");
            System.out.flush();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [ClearCommand].", e);
        }
    }
}
