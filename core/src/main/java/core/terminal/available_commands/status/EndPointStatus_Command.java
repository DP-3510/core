package core.terminal.available_commands.status;
// java
// spring
// own
import core.interfaces.Command_Int;
import core.configs.EndPoint_Configurations;

public class EndPointStatus_Command implements Command_Int {
    @Override
    public void processing() {
        String rowTemplate = "%-40s [%s]\n";
        StringBuilder sb = new StringBuilder();

        if (!EndPoint_Configurations.WERE_LOADED) {
            sb.append("Endpoint configurations weren`t load yet.\n");
        }
        else {
            sb.append("Endpoint configurations:\n");
            
            sb.append(String.format(rowTemplate, "INFRASTRUCTURE_ROOT_END_POINT:", EndPoint_Configurations.INFRASTRUCTURE_ROOT_END_POINT));
            sb.append("\n");

            sb.append(String.format(rowTemplate, "CONFIGS_ROOT_END_POINT:", EndPoint_Configurations.CONFIGS_ROOT_END_POINT));
            
            sb.append(String.format(rowTemplate, "GET_OWNED_CONFIG_BY_ID_END_POINT:", EndPoint_Configurations.GET_OWNED_CONFIG_BY_ID_END_POINT));
            sb.append(String.format(rowTemplate, "GET_OWNED_CONFIGS_LIST_END_POINT:", EndPoint_Configurations.GET_OWNED_CONFIGS_LIST_END_POINT));
            sb.append("\n");

            sb.append(String.format(rowTemplate, "TOKENS_ROOT_END_POINT:", EndPoint_Configurations.TOKENS_ROOT_END_POINT));
            
            sb.append(String.format(rowTemplate, "APPROVE_ACCESS_TO_END_POINT_END_POINT:", EndPoint_Configurations.APPROVE_ACCESS_TO_END_POINT_END_POINT));
            sb.append("\n");
            
            sb.append(String.format(rowTemplate, "UNIVERSAL_ROOT_END_POINT:", EndPoint_Configurations.UNIVERSAL_ROOT_END_POINT));
            
            sb.append(String.format(rowTemplate, "UNIVERSAL_EXIST_DATA_BY_ID_END_POINT:", EndPoint_Configurations.UNIVERSAL_EXIST_DATA_BY_ID_END_POINT));
            sb.append(String.format(rowTemplate, "UNIVERSAL_GET_DATA_BY_ID_END_POINT:", EndPoint_Configurations.UNIVERSAL_GET_DATA_BY_ID_END_POINT));
            sb.append(String.format(rowTemplate, "UNIVERSAL_GET_ALL_DATA_END_POINT:", EndPoint_Configurations.UNIVERSAL_GET_ALL_DATA_END_POINT));
            
            sb.append(String.format(rowTemplate, "UNIVERSAL_SAVE_DATA_END_POINT:", EndPoint_Configurations.UNIVERSAL_SAVE_DATA_END_POINT));
            sb.append(String.format(rowTemplate, "UNIVERSAL_UPDATE_DATA_BY_ID_END_POINT:", EndPoint_Configurations.UNIVERSAL_UPDATE_DATA_BY_ID_END_POINT));
            
            sb.append(String.format(rowTemplate, "UNIVERSAL_DELETE_DATA_BY_ID_END_POINT:", EndPoint_Configurations.UNIVERSAL_DELETE_DATA_BY_ID_END_POINT));            
            sb.append("\n");            
        }
        System.out.println();
        System.out.print(sb.toString());
    }    
}
