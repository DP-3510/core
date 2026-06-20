package core.terminal.available_commands.status;
// java
// spring
// own
import core.interfaces.Command_Int;
import core.configs.Network_Configurations;

public class NetworkStatus_Command implements Command_Int {
    @Override
    public void processing() {
        String rowTemplate = "%-40s [%s]\n";
        StringBuilder sb = new StringBuilder();

        if (!Network_Configurations.WERE_LOADED) {
            sb.append("Network configurations weren`t load yet.\n");
        }
        else {
            sb.append("Network configurations:\n");
            
            sb.append(String.format(rowTemplate, "APP_PORT:", Network_Configurations.APP_PORT));
            sb.append("\n");

            sb.append(String.format(rowTemplate, "SSL_ENABLED:", Network_Configurations.SSL_ENABLED));
            sb.append(String.format(rowTemplate, "SSL_CONTEXT_NAME:", Network_Configurations.SSL_CONTEXT_NAME));
            sb.append("\n");
            
            sb.append(String.format(rowTemplate, "TLS_VERSION:", Network_Configurations.TLS_VERSION));
            sb.append(String.format(rowTemplate, "mTLS_ENABLED:", Network_Configurations.mTLS_ENABLED));
            sb.append("\n");
            
            sb.append(String.format(rowTemplate, "KEY_STORE_PATH:", Network_Configurations.KEY_STORE_PATH));
            sb.append(String.format(rowTemplate, "KEY_STORE_TYPE:", Network_Configurations.KEY_STORE_TYPE));
            sb.append("\n");
            
            sb.append(String.format(rowTemplate, "TRUST_STORE_PATH:", Network_Configurations.TRUST_STORE_PATH));
            sb.append(String.format(rowTemplate, "TRUST_STORE_TYPE:", Network_Configurations.TRUST_STORE_TYPE));
            sb.append("\n");

            sb.append(String.format(rowTemplate, "KEY_STORE_ALIAS:", Network_Configurations.TRUST_STORE_TYPE));
        }
        System.out.println();
        System.out.print(sb.toString());
    }
}
