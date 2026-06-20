package core.terminal.available_commands.status;
// java
// spring
// own
import core.interfaces.Command_Int;
import core.clients.*;
import core.configs.Clients_Configurations;

public class ClientsStatus_Command implements Command_Int {
    @Override
    public void processing() {
        String rowTemplate = "%-20s [%s]\n";
        StringBuilder sb = new StringBuilder();

        if (!Clients_Configurations.WERE_LOADED) {
            sb.append("Clients configurations weren`t load yet.\n");
        }
        else {
            sb.append("Clients configurations:\n");
            
            sb.append(String.format(rowTemplate, "CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS:", Clients_Configurations.CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS));
            sb.append(String.format(rowTemplate, "CUSTOM_HTTP_CLIENT_TLS_VERSION:", Clients_Configurations.CUSTOM_HTTP_CLIENT_TLS_VERSION));
            sb.append(String.format(rowTemplate, "CUSTOM_HTTP_CLIENT_WAS_BUILD:", CustomClient.getWAS_BUILD()));
            sb.append("\n");

            sb.append(String.format(rowTemplate, "DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS:", Clients_Configurations.DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS));            
            sb.append(String.format(rowTemplate, "DEFAULT_HTTP_CLIENT_TLS_VERSION:", Clients_Configurations.DEFAULT_HTTP_CLIENT_TLS_VERSION));
            sb.append(String.format(rowTemplate, "DEFAULT_HTTP_CLIENT_WAS_BUILD:", DefaultClient.getWAS_BUILD()));
            sb.append("\n");
            
            sb.append(String.format(rowTemplate, "TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS:", 
            Clients_Configurations.TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS));
            sb.append(String.format(rowTemplate, "TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION:", Clients_Configurations.TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION));
            sb.append(String.format(rowTemplate, "TRUST_EVERY_ONE_HTTP_CLIENT_WAS_BUILD:", TrustEveryOneClient.getWAS_BUILD()));
            sb.append("\n");
        }
        System.out.println();
        System.out.print(sb.toString());
    }
}
