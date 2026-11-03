package core.terminal.available_commands.status;
// java
// mvn
// own
import core.interfaces.LxCommandInt;
import core.main.ModuleManager;
import core.configs.ClientsConfigurations;
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;

public class ClientsStatusCommand implements LxCommandInt {
    @Override
    public void processing() {
        try {
            String rowTemplate = "%-40s [%s]\n";
            StringBuilder sb = new StringBuilder();

            ClientsConfigurations clientsConfigurations = ModuleManager.getClientsConfigurations();

            sb.append("\n=== Clients configurations ===\n\n");

            if (clientsConfigurations == null) {
                sb.append("Clients configurations module wasn`t build yet.\n\n");
            }
            else {
                sb.append(String.format(rowTemplate, "CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS:", clientsConfigurations.CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS));
                sb.append(String.format(rowTemplate, "CUSTOM_HTTP_CLIENT_TLS_VERSION:", clientsConfigurations.CUSTOM_HTTP_CLIENT_TLS_VERSION));
                sb.append(String.format(rowTemplate, "BUILD_CUSTOM_HTTP_CLIENT:", clientsConfigurations.BUILD_CUSTOM_HTTP_CLIENT));
                sb.append("\n");

                sb.append(String.format(rowTemplate, "DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS:", clientsConfigurations.DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS));
                sb.append(String.format(rowTemplate, "DEFAULT_HTTP_CLIENT_TLS_VERSION:", clientsConfigurations.DEFAULT_HTTP_CLIENT_TLS_VERSION));
                sb.append(String.format(rowTemplate, "BUILD_DEFAULT_HTTP_CLIENT:", clientsConfigurations.BUILD_DEFAULT_HTTP_CLIENT));
                sb.append("\n");

                sb.append(String.format(rowTemplate, "TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS:", clientsConfigurations.TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS));
                sb.append(String.format(rowTemplate, "TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION:", clientsConfigurations.TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION));
                sb.append(String.format(rowTemplate, "BUILD_TRUST_EVERY_ONE_HTTP_CLIENT:", clientsConfigurations.BUILD_TRUST_EVERY_ONE_HTTP_CLIENT));
                sb.append("\n");

                sb.append(String.format(rowTemplate, "HTTP_REQUESTS_TIME_OUT_MS:", clientsConfigurations.HTTP_REQUESTS_TIME_OUT_MS));
                sb.append("\n");
            }

            System.out.print(sb.toString());
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while trying to processing [ClientsStatusCommand]", e);
        }
    }
}
