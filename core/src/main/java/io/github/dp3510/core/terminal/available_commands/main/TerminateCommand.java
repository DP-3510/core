package io.github.dp3510.core.terminal.available_commands.main;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.lifecycle.ShutdownControllerModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// "$ terminate" — stops the application. Routes through the named
// bypass so survivable-mode flags can never suppress it
// (core-survivable-liveness); the shutdown controller's own
// ProcessingResult is returned unchanged so the && chain sees the
// honest outcome. Arg-less and never reads stdin, so it explicitly
// overrides fetchInteractiveInput() to false (the LxCommandInt default
// is true for backward compatibility — see contract-01).
public class TerminateCommand implements LxCommandInt {

    @Override
    public ProcessingResult<Boolean> processing(
        TerminalCommandInvocation invocation
    ) {
        try {
            // $ terminate is the explicit intentional-terminate path: it
            // routes through the named bypass so survivable-mode flags can
            // never suppress it (core-survivable-liveness)
            return ShutdownControllerModule.terminate();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while processing [TerminateCommand].", e);
        }
    }

    // the single interactive-input slot is for commands that read stdin;
    // terminate never reads input and must not occupy it
    @Override
    public boolean fetchInteractiveInput() {
        return false;
    }

    @Override
    public TerminalCommandDocs fetchCommandDocs() {
        return TerminalCommandDocs.of(
            "Main",
            "stops application.",
            "Terminates the application through the shutdown controller's intentional-terminate bypass; survivable-mode shutdown suppression never applies to this command.",
            null,
            null,
            null
        );
    }
}
