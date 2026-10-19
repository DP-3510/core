package core.terminal.available_commands.status;
// java
// mvn
// own
import core.interfaces.LxCommandInt;
import core.main.ModuleManager;
import core.configs.NetworkConfigurations;
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;

public class NetworkStatusCommand implements LxCommandInt {
    @Override
    public void processing() {
        try {
            String rowTemplate = "%-40s [%s]\n";
            StringBuilder sb = new StringBuilder();

            NetworkConfigurations networkConfigurations = ModuleManager.getNetworkConfigurations();
            
            if (networkConfigurations == null) {
                sb.append("Network configurations module wasn`t build yet.\n");
            }
            else {
                sb.append("Network configurations:\n");

                sb.append(String.format(rowTemplate, "APP_PORT:", networkConfigurations.APP_PORT));
                sb.append("\n");

                sb.append(String.format(rowTemplate, "SSL_ENABLED:", networkConfigurations.SSL_ENABLED));
                sb.append(String.format(rowTemplate, "SSL_CONTEXT_NAME:", networkConfigurations.SSL_CONTEXT_NAME));
                sb.append("\n");

                sb.append(String.format(rowTemplate, "TLS_VERSION:", networkConfigurations.TLS_VERSION));
                sb.append(String.format(rowTemplate, "mTLS_ENABLED:", networkConfigurations.mTLS_ENABLED));
                sb.append("\n");

                sb.append(String.format(rowTemplate, "KEY_STORE_PATH:", networkConfigurations.KEY_STORE_PATH));
                sb.append(String.format(rowTemplate, "KEY_STORE_TYPE:", networkConfigurations.KEY_STORE_TYPE));
                sb.append("\n");

                sb.append(String.format(rowTemplate, "TRUST_STORE_PATH:", networkConfigurations.TRUST_STORE_PATH));
                sb.append(String.format(rowTemplate, "TRUST_STORE_TYPE:", networkConfigurations.TRUST_STORE_TYPE));
                sb.append("\n");

                sb.append(String.format(rowTemplate, "KEY_STORE_ALIAS:", networkConfigurations.TRUST_STORE_TYPE));
            }
            System.out.println();
            System.out.print(sb.toString());
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while trying to processing [NetworkStatusCommand]", e);
        }
    }
}