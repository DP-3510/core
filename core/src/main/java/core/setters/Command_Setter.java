package core.setters;
// java
// mvn
// core
import core.terminal.Terminal;
import core.terminal.available_commands.configurations_secrets_managment.*;
import core.terminal.available_commands.main.*;
import core.terminal.available_commands.status.*;

public class Command_Setter {
    
    public void setBuildInCommands(Terminal terminal) {
        // main
        terminal.placeCommand("$ help", new HelpCommand());
        terminal.placeCommand("$ start", new StartCommand());
        terminal.placeCommand("$ stop", new StopCommand());
        terminal.placeCommand("$ clear", new ClearCommand());
        terminal.placeCommand("$ terminate", new TerminateCommand());
        // status
        terminal.placeCommand("$ all-stats", new AllStatusCommand());
        // main
        terminal.placeCommand("$ main-stats", new MainStatusCommand());
        terminal.placeCommand("$ stats", new MainStatusCommand());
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
        // configurations & secrets managment
        terminal.placeCommand("$ rebuild-tools", new RebuildToolsCommand());
        terminal.placeCommand("$ rebuild-conf", new BuildConfigurationsModulesCommand());
        terminal.placeCommand("$ add-modules-stats", new AdditionalModulesStatsCommand());

        terminal.placeCommand("$ load-ntw-secrets", new LoadNetworkSecretsCommand());        
        terminal.placeCommand("$ remove-secrets", new RemoveSecretsCommand());
    }
}
