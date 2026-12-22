package io.github.dp3510.core.terminal.available_commands.status;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// "$ all-stats" — prints EVERY status section by delegating to the
// per-section status commands. Delegated invocations run on
// TerminalCommandInvocation.EMPTY (they declare no args). PerfStatsCommand
// is invoked through printStatsSection() — NOT processing() — because its
// processing() toggles the live performance monitor when an interactive
// console is installed, while all-stats must always print. Every section
// still prints even when a sibling fails (same as before); the returned
// result is the honest aggregate for the && chain gate.
public class AllStatusCommand implements LxCommandInt {
    @Override
    public ProcessingResult<Boolean> processing(
        TerminalCommandInvocation invocation
    ) {
        try {
            boolean allSucceeded = true;

            allSucceeded &= isSuccessful(new MainStatusCommand().processing(TerminalCommandInvocation.EMPTY));
            allSucceeded &= isSuccessful(new RuntimeStatusCommand().processing(TerminalCommandInvocation.EMPTY));
            allSucceeded &= isSuccessful(new DebuggingStatusCommand().processing(TerminalCommandInvocation.EMPTY));

            allSucceeded &= isSuccessful(new NetworkStatusCommand().processing(TerminalCommandInvocation.EMPTY));

            allSucceeded &= isSuccessful(new VaultStatusCommand().processing(TerminalCommandInvocation.EMPTY));
            allSucceeded &= isSuccessful(new ClientsStatusCommand().processing(TerminalCommandInvocation.EMPTY));
            allSucceeded &= isSuccessful(new AllSecretsStatusCommand().processing(TerminalCommandInvocation.EMPTY));
            allSucceeded &= isSuccessful(new AdditionalModulesStatsCommand().processing(TerminalCommandInvocation.EMPTY));
            new PerfStatsCommand().printStatsSection();
            allSucceeded &= isSuccessful(new ExecutionStatsCommand().processing(TerminalCommandInvocation.EMPTY));
            allSucceeded &= isSuccessful(new ExecutionStatusCommand().processing(TerminalCommandInvocation.EMPTY));
            allSucceeded &= isSuccessful(new TerminalStatsCommand().processing(TerminalCommandInvocation.EMPTY));
            allSucceeded &= isSuccessful(new SecurityStatsCommand().processing(TerminalCommandInvocation.EMPTY));
            allSucceeded &= isSuccessful(new RootProtectionStatsCommand().processing(TerminalCommandInvocation.EMPTY));
            allSucceeded &= isSuccessful(new FileLoggingStatsCommand().processing(TerminalCommandInvocation.EMPTY));

            if (!allSucceeded)
                return ProcessingResult.error(LogStatus.ERROR, "One or more status sections failed.");

            return fetchPrintedResult();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [AllStatusCommand].", e);
        }
    }

    // the single interactive-input slot is for commands that read stdin;
    // an aggregated stats dump must not occupy it
    @Override
    public boolean fetchInteractiveInput() {
        return false;
    }

    @Override
    public TerminalCommandDocs fetchCommandDocs() {
        return TerminalCommandDocs.of(
            "Status",
            "outputs all modules.",
            "Prints every status section by delegating to the per-section status commands (main, runtime, debugging, network, vault, clients, secrets, additional modules, performance, execution stats and execution status, terminal, security, root protection and file logging).",
            null,
            null,
            null
        );
    }

    private boolean isSuccessful(
        ProcessingResult<Boolean> result
    ) {
        return result != null
            && Boolean.TRUE.equals(result.getSuccess())
            && Boolean.TRUE.equals(result.getData());
    }

    private ProcessingResult<Boolean> fetchPrintedResult() {
        return ProcessingResult.successWithoutOutput(LogStatus.INFO, "All status sections were printed.", true);
    }
}
