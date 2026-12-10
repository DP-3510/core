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
        terminal.placeCommand("$ stats", new MainStatusCommand());

        // runtime
        terminal.placeCommand("$ runtime-stats", new RuntimeStatusCommand());
        terminal.placeCommand("$ run-stats", new RuntimeStatusCommand());

        // debugging
        terminal.placeCommand("$ debugging-stats", new DebuggingStatusCommand());
        terminal.placeCommand("$ dbg-stats", new DebuggingStatusCommand());

        // network
        terminal.placeCommand("$ network-stats", new NetworkStatusCommand());
        terminal.placeCommand("$ ntw-stats", new NetworkStatusCommand());

        // vault
        terminal.placeCommand("$ vault-stats", new VaultStatusCommand());
        terminal.placeCommand("$ vlt-stats", new VaultStatusCommand());

        // clients
        terminal.placeCommand("$ clients-stats", new ClientsStatusCommand());
        terminal.placeCommand("$ clnts-stats", new ClientsStatusCommand());
        terminal.placeCommand("$ clnt-stats", new ClientsStatusCommand());

        // secrets
        terminal.placeCommand("$ all-secrets-stats", new AllSecretsStatusCommand());
        terminal.placeCommand("$ secrets-stats", new AllSecretsStatusCommand());
        terminal.placeCommand("$ src-stats", new AllSecretsStatusCommand());
    }

    private void setConfigurationsAndSecretsManagmentCommands(Terminal terminal) {
        terminal.placeCommand("$ edit-env", new EditEnvironmentVariableCommand());
        terminal.placeCommand("$ edit-env-var", new EditEnvironmentVariableCommand());
        terminal.placeCommand("$ rebuild-tools", new RebuildToolsCommand());
        terminal.placeCommand("$ rebuild-conf", new BuildConfigurationsModulesCommand());
        terminal.placeCommand("$ add-modules-stats", new AdditionalModulesStatsCommand());
        terminal.placeCommand("$ load-ntw-secrets", new LoadNetworkSecretsCommand());
        terminal.placeCommand("$ remove-secrets", new RemoveSecretsCommand());
    }
}
