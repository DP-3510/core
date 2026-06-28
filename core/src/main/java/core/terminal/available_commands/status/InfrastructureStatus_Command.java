package core.terminal.available_commands.status;
// java
// spring
// own
import core.interfaces.Command_Int;
import core.configs.Infrastructure_Configurations;

public class InfrastructureStatus_Command implements Command_Int {
    @Override
    public void processing() {
        String rowTemplate = "%-40s [%s]\n";
        StringBuilder sb = new StringBuilder();

        if (!Infrastructure_Configurations.WERE_LOADED) {
            sb.append("Infrastructure configurations weren`t load yet.\n");
        }
        else {
            sb.append("Infrastructure configurations:\n");
            
            sb.append(String.format(rowTemplate, "IS_SERVICE:", Infrastructure_Configurations.IS_SERVICE));
            sb.append(String.format(rowTemplate, "IS_CONNECTED_TO_INFRASTRUCTURE:", Infrastructure_Configurations.IS_CONNECTED_TO_INFRASTRUCTURE));
            sb.append("\n");

            sb.append(String.format(rowTemplate, "INFRASTRUCTURE_SERVER_PROTOCOL:", Infrastructure_Configurations.INFRASTRUCTURE_SERVER_PROTOCOL));            
            sb.append(String.format(rowTemplate, "INFRASTRUCTURE_SERVER_HOST:", Infrastructure_Configurations.INFRASTRUCTURE_SERVER_HOST));
            sb.append(String.format(rowTemplate, "INFRASTRUCTURE_SERVER_PORT:", Infrastructure_Configurations.INFRASTRUCTURE_SERVER_PORT));
            sb.append(String.format(rowTemplate, "INFRASTRUCTURE_SERVER_ADDR:", Infrastructure_Configurations.INFRASTRUCTURE_SERVER_ADDR));
            sb.append("\n");

            sb.append(String.format(rowTemplate, "REQUIRES_CREDENTIALS:", Infrastructure_Configurations.REQUIRES_CREDENTIALS));
            sb.append("\n");
            
            sb.append(String.format(rowTemplate, "HAS_REMOTE_CONFIG:", Infrastructure_Configurations.HAS_REMOTE_CONFIG));
            sb.append(String.format(rowTemplate, "REMOTE_CONFIG_AUTO_LOAD:", Infrastructure_Configurations.REMOTE_CONFIG_AUTO_LOAD));
            sb.append(String.format(rowTemplate, "REMOTE_CONFIG_NAME:", Infrastructure_Configurations.REMOTE_CONFIG_NAME));
            sb.append("\n");
            
            sb.append(String.format(rowTemplate, "HAS_REMOTE_SERVICE_REPORT:", Infrastructure_Configurations.HAS_REMOTE_SERVICE_REPORT));
            sb.append(String.format(rowTemplate, "REMOTE_SERVICE_REPORT_NAME:", Infrastructure_Configurations.REMOTE_SERVICE_REPORT_NAME));
        }
        System.out.println();
        System.out.print(sb.toString());
    }
}
