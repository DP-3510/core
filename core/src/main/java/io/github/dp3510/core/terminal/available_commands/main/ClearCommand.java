package io.github.dp3510.core.terminal.available_commands.main;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.terminal.tools.ConsoleControllerModule;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// "$ clear" — clears the terminal through the console controller when
// one is installed, else falls back to the raw ANSI clear sequence
// through the console command-output channel (stream-level-only, ur-12).
// Arg-less and never reads
// stdin, so it explicitly overrides fetchInteractiveInput() to false
// (the LxCommandInt default is true for backward compatibility — see
// contract-01). The printed/streamed clear IS the command output, so
// the returned result is a quiet success that only feeds the && chain
// gate.
public class ClearCommand implements LxCommandInt {

    @Override
    public ProcessingResult<Boolean> processing(
        TerminalCommandInvocation invocation
    ) {
        try {
            TerminalModule terminal = ModuleManager.fetchTerminal();
            ConsoleControllerModule consoleController = terminal == null ? null : terminal.fetchConsoleController();

            if (consoleController != null) {
                consoleController.clearConsole();
                return fetchClearedResult();
            }

            // ANSI clear sequence is terminal control on the stream, not a
            // log event (ur-12); printCommandOutput writes it straight to
            // the console stream, and the flush is unnecessary —
            // PrintStream charOut.flushBuffer() already pushes every
            // print() to the underlying FileOutputStream whose own
            // flush() is a no-op
            LogOutputModule.getInstance().printCommandOutput("\033[H\033[2J\033[3J");

            return fetchClearedResult();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [ClearCommand].", e);
        }
    }

    // the single interactive-input slot is for commands that read stdin;
    // clear is a pure arg-map command and must not occupy it
    @Override
    public boolean fetchInteractiveInput() {
        return false;
    }

    @Override
    public TerminalCommandDocs fetchCommandDocs() {
        return TerminalCommandDocs.of(
            "Main",
            "clears terminal.",
            "Clears the terminal through the console controller when one is installed; otherwise writes the ANSI clear sequence directly to the output stream.",
            null,
            null,
            null
        );
    }

    private ProcessingResult<Boolean> fetchClearedResult() {
        return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The terminal was cleared.", true);
    }
}
