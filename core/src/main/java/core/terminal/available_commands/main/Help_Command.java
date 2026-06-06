package core.terminal.available_commands.main;
// own
import core.interfaces.Command_Int;

public class Help_Command implements Command_Int {
    @Override
    public void processing() {
        // %-20s означает: выделить под строку ровно 20 символов и выровнять по левому краю
        String rowTemplate = "Command:    %-20s %s\n";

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
        sb.append(String.format(rowTemplate, "[$ main-status]", "output main configurations."));
        sb.append(String.format(rowTemplate, "[$ dbg-status]", "output debugging configurations."));
        sb.append(String.format(rowTemplate, "[$ ntw-status]", "output network configurations."));
        sb.append(String.format(rowTemplate, "[$ infr-status]", "output infrastructure configurations."));
        sb.append(String.format(rowTemplate, "[$ vlt-status]", "output vault configurations."));
        sb.append(String.format(rowTemplate, "[$ clnts-status]", "output clients configurations."));
        sb.append("\n");

        // configaruations & secrets
        sb.append(String.format(rowTemplate, "[$ rebuild-tools]", "rebuilds tools, that uses core and application."));
        sb.append(String.format(rowTemplate, "[$ load-conf]", "loads all possible configurations from .env files of container."));
        sb.append(String.format(rowTemplate, "[$ load-db-conf]", "loads additional config from infrastructure framework / server."));
        sb.append(String.format(rowTemplate, "[$ load-secrets]", "loads secrets from env files or from vault, depends on configurations."));

        System.out.print(sb.toString());
    }
}