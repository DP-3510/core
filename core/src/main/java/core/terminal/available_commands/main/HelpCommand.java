package core.terminal.available_commands.main;
// java
// mvn
// own
import core.interfaces.LxCommandInt;
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;

public class HelpCommand implements LxCommandInt {
    
    private String commandText;

    public HelpCommand() {
        try {
            String rowTemplate = "Command: %-30s %s\n";

            StringBuilder sb = new StringBuilder();
            
            sb.append("CORE commands:\n");

            // main commands
            sb.append(String.format(rowTemplate, "[$ help]", "output all available commands."));
            sb.append(String.format(rowTemplate, "[$ clear]", "clear terminal."));
            sb.append(String.format(rowTemplate, "[$ start]", "sets business activity of application to true."));
            sb.append(String.format(rowTemplate, "[$ stop]", "sets business activity of application to false."));
            sb.append(String.format(rowTemplate, "[$ terminate]", "stops application."));
            sb.append("\n");

            // stats
            sb.append(String.format(rowTemplate, "[$ all-stats]", "output all configurations."));
            sb.append("\n");
            // main
            sb.append(String.format(rowTemplate, "[$ main-stats]", "output main configurations."));
            sb.append(String.format(rowTemplate, "[$ stats]", "output main configurations."));
            sb.append("\n");
            // debugg        
            sb.append(String.format(rowTemplate, "[$ debugging-stats]", "output debugging configurations."));
            sb.append(String.format(rowTemplate, "[$ dbg-stats]", "output debugging configurations."));
            sb.append("\n");
            // network
            sb.append(String.format(rowTemplate, "[$ network-stats]", "output network configurations."));
            sb.append(String.format(rowTemplate, "[$ ntw-stats]", "output network configurations."));
            sb.append("\n");
            
            sb.append(String.format(rowTemplate, "[$ vault-stats]", "output vault configurations."));
            sb.append(String.format(rowTemplate, "[$ vlt-stats]", "output vault configurations."));
            sb.append("\n");
            
            sb.append(String.format(rowTemplate, "[$ clients-stats]", "output clients configurations."));
            sb.append(String.format(rowTemplate, "[$ clnts-stats]", "output clients configurations."));
            sb.append(String.format(rowTemplate, "[$ clnt-stats]", "output clients configurations."));
            sb.append("\n");
            
            sb.append(String.format(rowTemplate, "[$ all-secrets-stats]", "output secrets status."));
            sb.append(String.format(rowTemplate, "[$ secrets-stats]", "output secrets status."));
            sb.append(String.format(rowTemplate, "[$ src-stats]", "output secrets status."));
            sb.append("\n");
            
            // configaruations & secrets
            sb.append(String.format(rowTemplate, "[$ rebuild-tools]", "rebuilds tools, that uses core and application."));
            sb.append(String.format(rowTemplate, "[$ rebuild-conf]", "builds all needed configurations from env of container."));
            sb.append(String.format(rowTemplate, "[$ add-modules-stats]", "Shows all keys in HashMap of additional modules."));
            sb.append("\n");
            
            sb.append(String.format(rowTemplate, "[$ load-ntw-secrets]", "loads network secrets from env or vault, depends on confiurations."));
            sb.append(String.format(rowTemplate, "[$ remove-secrets]", "removes secrets from secret manager from module manager."));        

            commandText = sb.toString();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while trying to processing [HelpCommand]", e);
        }
    }

    @Override
    public void processing() {
        System.out.print(commandText);
    }

    public String fetchCommandText() {
        return commandText;
    }
}