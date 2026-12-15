package io.github.dp3510.core.setters;
// java
// mvn
// core
import io.github.dp3510.core.terminal.Terminal;
import io.github.dp3510.core.terminal.available_commands.configurations_secrets_managment.*;
import io.github.dp3510.core.terminal.available_commands.main.*;
import io.github.dp3510.core.terminal.available_commands.status.*;

public class CommandSetter {

    public void setBuildInCommands(Terminal terminal) {
        // main
        setMainCommands(terminal);

        // status
        setStatusCommands(terminal);

        // configurations & secrets management
        setConfigurationsAndSecretsManagmentCommands(terminal);
    }

    private void setMainCommands(Terminal terminal) {
        terminal.placeCommand("$ help", new HelpCommand());
        terminal.placeCommand("$ clear", new ClearCommand());
        terminal.placeCommand("$ gc", new GcCommand());
        terminal.placeCommand("$ start", new StartCommand());
        terminal.placeCommand("$ stop", new StopCommand());
        terminal.placeCommand("$ interrupt", new InterruptCommand(terminal));
        terminal.placeCommand("$ terminate", new TerminateCommand());
    }

    private void setStatusCommands(Terminal terminal) {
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
        terminal.placeCommand("$ allsec-stats", new AllSecretsStatusCommand());

        // performance
        terminal.placeCommand("$ prf-stats", new PerfStatsCommand());

        // modules
        terminal.placeCommand("$ mod-stats", new AdditionalModulesStatsCommand());

        // logs audit
        terminal.placeCommand("$ log-audit", new LogsAuditCommand());
    }

    private void setConfigurationsAndSecretsManagmentCommands(Terminal terminal) {
        terminal.placeCommand("$ env", new EnvListCommand());
        terminal.placeCommand("$ env-var", new EnvVarInspectCommand());
        terminal.placeCommand("$ env-edit", new EditEnvironmentVariableCommand());
        terminal.placeCommand("$ rb-tools", new RebuildToolsCommand());
        terminal.placeCommand("$ rb-config", new BuildConfigurationsModulesCommand());
        terminal.placeCommand("$ ld-ntw-sec", new LoadNetworkSecretsCommand());
        terminal.placeCommand("$ rm-sec", new RemoveSecretsCommand());
    }
}
