package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.util.LinkedHashMap;
// mvn
// own
import io.github.dp3510.core.interfaces.LxNonInteractiveCommandInt;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.configs.ClientsConfigurations;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class ClientsStatusCommand implements LxNonInteractiveCommandInt {
    @Override
    public void processing() {
        try {
            ClientsConfigurations clientsConfigurations = ModuleManager.getClientsConfigurations();

            if (clientsConfigurations == null) {
                LinkedHashMap<String, Object> missingRows = new LinkedHashMap<>();
                missingRows.put("CLIENTS_CONFIGURATIONS", Output.OutputStatus.MISSING);
                Output.printSection("Clients configurations", missingRows);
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

            LinkedHashMap<String, Object> moduleIntegrationRows = new LinkedHashMap<>();
            moduleIntegrationRows.put("CUSTOM_HTTP_CLIENT", fetchClientStatus(
                ModuleManager.getCustomHttpClient() != null,
                clientsConfigurations.BUILD_CUSTOM_HTTP_CLIENT,
                false
            ));
            moduleIntegrationRows.put("DEFAULT_HTTP_CLIENT", fetchClientStatus(
                ModuleManager.getDefaultHttpClient() != null,
                clientsConfigurations.BUILD_DEFAULT_HTTP_CLIENT,
                false
            ));
            moduleIntegrationRows.put("TRUST_EVERY_ONE_HTTP_CLIENT", fetchClientStatus(
                ModuleManager.getTrustEveryOneHttpClient() != null,
                clientsConfigurations.BUILD_TRUST_EVERY_ONE_HTTP_CLIENT,
                true
            ));

            LinkedHashMap<String, Object> outputRows = new LinkedHashMap<>();
            outputRows.put("Module integration", moduleIntegrationRows);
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

    private Output.OutputStatus fetchClientStatus(
        boolean available,
        boolean configured,
        boolean fallbackClient
    ) {
        if (!configured)
            return Output.OutputStatus.DISABLED;
        if (!available)
            return Output.OutputStatus.MISSING;
        if (fallbackClient)
            return Output.OutputStatus.FALLBACK;

        return Output.OutputStatus.LOADED;
    }
}
