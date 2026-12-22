package io.github.dp3510.core.terminal.available_commands.main;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.interfaces.terminal.LxTerminalInt;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// "$ interrupt" — interrupts the currently active interactive terminal
// command through the terminal facade. Arg-less and never reads stdin
// itself, so it explicitly overrides fetchInteractiveInput() to false
// (the LxCommandInt default is true for backward compatibility — see
// contract-01). The delegate's ProcessingResult is returned unchanged:
// its data=true only when an interrupt was actually issued, so the &&
// chain gates on the honest outcome (a WARNING "no active command"
// result stops the chain).
public class InterruptCommand implements LxCommandInt {

    // VARIABLES
    private final LxTerminalInt terminal;

    // CONSTRUCTORS
    public InterruptCommand(
        LxTerminalInt terminal
    ) {
        this.terminal = terminal;
    }

    @Override
    public ProcessingResult<Boolean> processing(
        TerminalCommandInvocation invocation
    ) {
        try {
            if (terminal == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot interrupt the active terminal command because variable [terminal] is null.", false);

            return terminal.interruptActiveCommand();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [InterruptCommand].", e);
        }
    }

    // the single interactive-input slot is for commands that read stdin;
    // interrupt never reads input and must not occupy it
    @Override
    public boolean fetchInteractiveInput() {
        return false;
    }

    @Override
    public TerminalCommandDocs fetchCommandDocs() {
        return TerminalCommandDocs.of(
            "Main",
            "interrupts active terminal command processing.",
            "Requests interruption of the currently active interactive terminal command through the terminal facade; reports a warning when no command is active.",
            null,
            null,
            null
        );
    }
}
