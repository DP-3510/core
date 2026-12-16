package io.github.dp3510.core.terminal.available_commands.main;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxNonInteractiveCommandInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.terminal.tools.ConsoleControllerModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class ClearCommand implements LxNonInteractiveCommandInt {
    @Override
    public void processing() {
        try {
            TerminalModule terminal = ModuleManager.fetchTerminal();
            ConsoleControllerModule consoleController = terminal == null ? null : terminal.fetchConsoleController();

            if (consoleController != null) {
                consoleController.clearConsole();
                return;
            }

            // ANSI clear sequence is terminal control on the stream, not a log event (ur-12 stream-level-only)
            System.out.print("\033[H\033[2J\033[3J");
            System.out.flush();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [ClearCommand].", e);
        }
    }
}
