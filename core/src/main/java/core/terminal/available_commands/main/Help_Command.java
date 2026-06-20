package core.terminal.available_commands.main;
// java
// spring
// own
import core.interfaces.Command_Int;

public class Help_Command implements Command_Int {
    
    private String commandText;

    public Help_Command() {
        String rowTemplate = "Command: %-30s %s\n";

        StringBuilder sb = new StringBuilder();
        
        // main commands
        sb.append(String.format(rowTemplate, "[$ help]", "output all available commands."));
        sb.append(String.format(rowTemplate, "[$ clear]", "clear terminal."));
        sb.append(String.format(rowTemplate, "[$ start]", "sets business activity of application to true."));
        sb.append(String.format(rowTemplate, "[$ stop]", "sets business activity of application to false."));
        sb.append(String.format(rowTemplate, "[$ exit]", "stops application."));
        sb.append("\n");

        // stats
        sb.append(String.format(rowTemplate, "[$ all-status]", "output all configurations."));
        sb.append("\n");
        // main
        sb.append(String.format(rowTemplate, "[$ main-status]", "output main configurations."));
        sb.append(String.format(rowTemplate, "[$ status]", "output main configurations."));
        sb.append("\n");
        // debugg        
        sb.append(String.format(rowTemplate, "[$ debugging-status]", "output debugging configurations."));
        sb.append(String.format(rowTemplate, "[$ dbg-status]", "output debugging configurations."));
        sb.append("\n");
        // network
        sb.append(String.format(rowTemplate, "[$ network-status]", "output network configurations."));
        sb.append(String.format(rowTemplate, "[$ ntw-status]", "output network configurations."));
        sb.append("\n");
        
        sb.append(String.format(rowTemplate, "[$ infrastructure-status]", "output infrastructure configurations."));
        sb.append(String.format(rowTemplate, "[$ infr-status]", "output infrastructure configurations."));
        sb.append("\n");
        
        sb.append(String.format(rowTemplate, "[$ vault-status]", "output vault configurations."));
        sb.append(String.format(rowTemplate, "[$ vlt-status]", "output vault configurations."));
        sb.append("\n");
        
        sb.append(String.format(rowTemplate, "[$ clients-status]", "output clients configurations."));
        sb.append(String.format(rowTemplate, "[$ clnts-status]", "output clients configurations."));
        sb.append(String.format(rowTemplate, "[$ clnt-status]", "output clients configurations."));
        sb.append("\n");
        
        sb.append(String.format(rowTemplate, "[$ endpoints-status]", "output endpoints configurations."));
        sb.append("\n");
        
        sb.append(String.format(rowTemplate, "[$ all-secrets-status]", "output secrets status."));
        sb.append(String.format(rowTemplate, "[$ secrets-status]", "output secrets status."));
        sb.append(String.format(rowTemplate, "[$ src-status]", "output secrets status."));
        sb.append("\n");
        
        // configaruations & secrets
        sb.append(String.format(rowTemplate, "[$ rebuild-tools]", "rebuilds tools, that uses core and application."));
        sb.append(String.format(rowTemplate, "[$ load-conf]", "loads all possible configurations from .env files of container."));
        sb.append(String.format(rowTemplate, "[$ load-db-conf]", "loads additional config from infrastructure framework / server."));
        sb.append(String.format(rowTemplate, "[$ load-secrets]", "loads secrets from env files or from vault, depends on configurations."));

        commandText = sb.toString();
    }

    @Override
    public void processing() {
        System.out.print(commandText);
    }

    public String fetchCommandText() {
        return commandText;
    }
}