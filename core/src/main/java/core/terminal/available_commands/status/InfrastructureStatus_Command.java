package core.terminal.available_commands.status;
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
            
            sb.append(String.format(rowTemplate, "INFRASTRUCTURE_SERVER_PROTOCOL:", Infrastructure_Configurations.INFRASTRUCTURE_SERVER_PROTOCOL));            
            sb.append(String.format(rowTemplate, "INFRASTRUCTURE_SERVER_HOST:", Infrastructure_Configurations.INFRASTRUCTURE_SERVER_HOST));
            sb.append(String.format(rowTemplate, "INFRASTRUCTURE_SERVER_PORT:", Infrastructure_Configurations.INFRASTRUCTURE_SERVER_PORT));
            sb.append(String.format(rowTemplate, "INFRASTRUCTURE_SERVER_ADDR:", Infrastructure_Configurations.INFRASTRUCTURE_SERVER_ADDR));
            
            sb.append(String.format(rowTemplate, "REQUIRES_CREDENTIALS:", Infrastructure_Configurations.REQUIRES_CREDENTIALS));
            sb.append(String.format(rowTemplate, "CREDENTIALS_LOAD_VIA_VAULT:", Infrastructure_Configurations.CREDENTIALS_LOAD_VIA_VAULT));
            
            sb.append(String.format(rowTemplate, "CONFIG_AUTO_LOAD:", Infrastructure_Configurations.CONFIG_AUTO_LOAD));
            sb.append(String.format(rowTemplate, "CONFIG_NAME:", Infrastructure_Configurations.CONFIG_NAME));
        }
        System.out.println();
        System.out.print(sb.toString());
    }
}
