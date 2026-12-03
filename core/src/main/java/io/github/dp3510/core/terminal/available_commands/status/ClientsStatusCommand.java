package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.util.LinkedHashMap;
// mvn
// own
import io.github.dp3510.core.interfaces.LxCommandInt;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.configs.ClientsConfigurations;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class ClientsStatusCommand implements LxCommandInt {
    @Override
    public void processing() {
        try {
            ClientsConfigurations clientsConfigurations = ModuleManager.getClientsConfigurations();

            if (clientsConfigurations == null) {
                Output.printSection("Clients configurations", "Clients configurations module was not built yet.");
                return;
            }

            LinkedHashMap<String, Object> customClientRows = new LinkedHashMap<>();
            customClientRows.put("CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS", clientsConfigurations.CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS);
            customClientRows.put("CUSTOM_HTTP_CLIENT_TLS_VERSION", clientsConfigurations.CUSTOM_HTTP_CLIENT_TLS_VERSION);
            customClientRows.put("BUILD_CUSTOM_HTTP_CLIENT", clientsConfigurations.BUILD_CUSTOM_HTTP_CLIENT);

            LinkedHashMap<String, Object> defaultClientRows = new LinkedHashMap<>();
            defaultClientRows.put("DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS", clientsConfigurations.DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS);
            defaultClientRows.put("DEFAULT_HTTP_CLIENT_TLS_VERSION", clientsConfigurations.DEFAULT_HTTP_CLIENT_TLS_VERSION);
            defaultClientRows.put("BUILD_DEFAULT_HTTP_CLIENT", clientsConfigurations.BUILD_DEFAULT_HTTP_CLIENT);

            LinkedHashMap<String, Object> trustEveryOneClientRows = new LinkedHashMap<>();
            trustEveryOneClientRows.put("TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS", clientsConfigurations.TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS);
            trustEveryOneClientRows.put("TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION", clientsConfigurations.TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION);
            trustEveryOneClientRows.put("BUILD_TRUST_EVERY_ONE_HTTP_CLIENT", clientsConfigurations.BUILD_TRUST_EVERY_ONE_HTTP_CLIENT);

            LinkedHashMap<String, Object> requestRows = new LinkedHashMap<>();
            requestRows.put("HTTP_REQUESTS_TIME_OUT_MS", clientsConfigurations.HTTP_REQUESTS_TIME_OUT_MS);

            LinkedHashMap<String, Object> outputRows = new LinkedHashMap<>();
            outputRows.put("Custom HTTP client", customClientRows);
            outputRows.put("Default HTTP client", defaultClientRows);
            outputRows.put("Trust every one HTTP client", trustEveryOneClientRows);
            outputRows.put("Requests", requestRows);

            Output.printSection("Clients configurations", outputRows);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [ClientsStatusCommand].", e);
        }
    }
}
