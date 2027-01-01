package io.github.dp3510.core.setters;
// java
// mvn
// core
import io.github.dp3510.core.interfaces.lifecycle.LxExecutableInt;
import io.github.dp3510.core.interfaces.terminal.LxTerminalInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.terminal.available_commands.modules_secrets_management.*;
import io.github.dp3510.core.terminal.available_commands.main.*;
import io.github.dp3510.core.terminal.available_commands.status.*;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class CommandSetterModule implements LxExecutableInt {

    // CONSTRUCTORS
    public CommandSetterModule(

    ) {
    }

    // VALIDATORS
    private boolean validateInputArgs(
        LxTerminalInt terminal
    ) {
        try {
            if (terminal == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [terminal] is null.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating input arguments.", e);
            return false;
        }
    }

    // OTHER
    @Override
    public ProcessingResult<Boolean> execute() {
        try {
            LxTerminalInt terminal = ModuleManager.getTerminal();

            if (terminal == null) {
                ProcessingResult.error(LogStatus.ERROR, "Cannot place the built-in terminal commands because variable [terminal] is null.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed, the terminal module is not available.");
            }

            return setBuildInCommands(terminal);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while placing the built-in terminal commands.", e);
        }
    }

    public ProcessingResult<Boolean> setBuildInCommands(
        LxTerminalInt terminal
    ) {
        try {
            if (!validateInputArgs(terminal))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            // main
            setMainCommands(terminal);

            // status
            setStatusCommands(terminal);

            // modules & secrets management
            setModulesAndSecretsManagementCommands(terminal);

            return ProcessingResult.success(LogStatus.MESSAGE, "The built-in terminal commands were placed.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while placing the built-in terminal commands.", e);
        }
    }

    // TOOLS
    private void setMainCommands(LxTerminalInt terminal) {
        terminal.placeCommand("$ help", new HelpCommand());
        terminal.placeCommand("$ clear", new ClearCommand());
        terminal.placeCommand("$ gc", new GcCommand());
        terminal.placeCommand("$ start", new StartCommand());
        terminal.placeCommand("$ stop", new StopCommand());
        terminal.placeCommand("$ interrupt", new InterruptCommand(terminal));
        terminal.placeCommand("$ terminate", new TerminateCommand());
    }

    private void setStatusCommands(LxTerminalInt terminal) {
        // all
        terminal.placeCommand("$ all-stats", new AllStatusCommand());

        // main
        terminal.placeCommand("$ main-stats", new MainStatusCommand());

        // runtime
        terminal.placeCommand("$ rtm-stats", new RuntimeStatusCommand());

        // debugging
        terminal.placeCommand("$ dbg-stats", new DebuggingStatusCommand());

        // network
        terminal.placeCommand("$ ntw-stats", new NetworkStatusCommand());

        // vault
        terminal.placeCommand("$ vlt-stats", new VaultStatusCommand());

        // clients
        terminal.placeCommand("$ cli-stats", new ClientsStatusCommand());

        // secrets
        terminal.placeCommand("$ sec-stats", new AllSecretsStatusCommand());

        // performance
        terminal.placeCommand("$ prf-stats", new PerfStatsCommand());

        // modules
        terminal.placeCommand("$ mod-stats", new AdditionalModulesStatsCommand());
        terminal.placeCommand("$ mod-list", new ModuleListCommand());

        // logs audit
        terminal.placeCommand("$ log-sessions", new LogSessionsCommand());
        terminal.placeCommand("$ log-audit", new LogsAuditCommand());

        // execution
        terminal.placeCommand("$ exe-stats", new ExecutionStatsCommand());
        terminal.placeCommand("$ exe-status", new ExecutionStatusCommand());

        // terminal configuration (config-01)
        terminal.placeCommand("$ term-stats", new TerminalStatsCommand());

        // variables/.conf machinery configuration (variables-config
        // standardization) — the var family's stats command
        terminal.placeCommand("$ var-stats", new VariablesStatsCommand());

        // module configuration stats (audit B6b)
        terminal.placeCommand("$ tok-stats", new SecurityStatsCommand());
        terminal.placeCommand("$ root-stats", new RootProtectionStatsCommand());
        terminal.placeCommand("$ filelog-stats", new FileLoggingStatsCommand());
        terminal.placeCommand("$ log-retention", new LogRetentionCommand());

        // runtime resilience (lifecycle-hardening c-01)
        terminal.placeCommand("$ res-stats", new RuntimeResilienceStatsCommand());
    }

    private void setModulesAndSecretsManagementCommands(LxTerminalInt terminal) {
        terminal.placeCommand("$ var", new VarListCommand());
        terminal.placeCommand("$ var-get", new VarGetCommand());
        terminal.placeCommand("$ var-set", new SetVariableCommand());
        terminal.placeCommand("$ var-sync", new VarSyncCommand());
        terminal.placeCommand("$ rb-tools", new RebuildToolsCommand());
        terminal.placeCommand("$ rb-modules", new BuildModulesCommand());
        terminal.placeCommand("$ ld-ntw-sec", new LoadNetworkSecretsCommand());
        terminal.placeCommand("$ rm-sec", new RemoveSecretsCommand());
    }
}
