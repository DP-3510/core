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
        terminal.placeCommand("$ gc-collect", new GcCommand()); // hidden alias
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
        terminal.placeCommand("$ stats", new MainStatusCommand()); // hidden alias

        // runtime
        terminal.placeCommand("$ runtime-stats", new RuntimeStatusCommand());

        // debugging
        terminal.placeCommand("$ debugging-stats", new DebuggingStatusCommand());
        terminal.placeCommand("$ dbg-stats", new DebuggingStatusCommand()); // hidden alias

        // network
        terminal.placeCommand("$ network-stats", new NetworkStatusCommand());
        terminal.placeCommand("$ ntw-stats", new NetworkStatusCommand()); // hidden alias

        // vault
        terminal.placeCommand("$ vault-stats", new VaultStatusCommand());
        terminal.placeCommand("$ vlt-stats", new VaultStatusCommand()); // hidden alias

        // clients
        terminal.placeCommand("$ clients-stats", new ClientsStatusCommand());
        terminal.placeCommand("$ clnts-stats", new ClientsStatusCommand()); // hidden alias
        terminal.placeCommand("$ clnt-stats", new ClientsStatusCommand()); // hidden alias

        // secrets
        terminal.placeCommand("$ secrets-stats", new AllSecretsStatusCommand());
        terminal.placeCommand("$ all-secrets-stats", new AllSecretsStatusCommand()); // hidden alias

        // performance
        terminal.placeCommand("$ perf-stats", new PerfStatsCommand());
        terminal.placeCommand("$ prf-stats", new PerfStatsCommand()); // hidden alias
    }

    private void setConfigurationsAndSecretsManagmentCommands(Terminal terminal) {
        terminal.placeCommand("$ edit-env-var", new EditEnvironmentVariableCommand());
        terminal.placeCommand("$ edit-env", new EditEnvironmentVariableCommand()); // hidden alias
        terminal.placeCommand("$ rebuild-tools", new RebuildToolsCommand());
        terminal.placeCommand("$ rebuild-config", new BuildConfigurationsModulesCommand());
        terminal.placeCommand("$ rebuild-conf", new BuildConfigurationsModulesCommand()); // hidden alias
        terminal.placeCommand("$ modules-stats", new AdditionalModulesStatsCommand());
        terminal.placeCommand("$ add-modules-stats", new AdditionalModulesStatsCommand()); // hidden alias
        terminal.placeCommand("$ load-network-secrets", new LoadNetworkSecretsCommand());
        terminal.placeCommand("$ load-ntw-secrets", new LoadNetworkSecretsCommand()); // hidden alias
        terminal.placeCommand("$ remove-secrets", new RemoveSecretsCommand());
    }
}
