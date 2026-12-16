package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.util.LinkedHashMap;
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxNonInteractiveCommandInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.ClientsModule;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class ClientsStatusCommand implements LxNonInteractiveCommandInt {
    @Override
    public void processing() {
        try {
            ClientsModule clientsModule = ModuleManager.getClientsModule();

            if (clientsModule == null) {
                LinkedHashMap<String, Object> missingRows = new LinkedHashMap<>();
                missingRows.put("CLIENTS_MODULE", Output.OutputStatus.MISSING);
                Output.printSection("Clients modules", missingRows);
                return;
            }

            LinkedHashMap<String, Object> customClientRows = new LinkedHashMap<>();
            customClientRows.put("CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS", clientsModule.CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS);
            customClientRows.put("CUSTOM_HTTP_CLIENT_TLS_VERSION", clientsModule.CUSTOM_HTTP_CLIENT_TLS_VERSION);
            customClientRows.put("BUILD_CUSTOM_HTTP_CLIENT", clientsModule.BUILD_CUSTOM_HTTP_CLIENT);

            LinkedHashMap<String, Object> defaultClientRows = new LinkedHashMap<>();
            defaultClientRows.put("DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS", clientsModule.DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS);
            defaultClientRows.put("DEFAULT_HTTP_CLIENT_TLS_VERSION", clientsModule.DEFAULT_HTTP_CLIENT_TLS_VERSION);
            defaultClientRows.put("BUILD_DEFAULT_HTTP_CLIENT", clientsModule.BUILD_DEFAULT_HTTP_CLIENT);

            LinkedHashMap<String, Object> trustEveryOneClientRows = new LinkedHashMap<>();
            trustEveryOneClientRows.put("TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS", clientsModule.TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS);
            trustEveryOneClientRows.put("TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION", clientsModule.TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION);
            trustEveryOneClientRows.put("BUILD_TRUST_EVERY_ONE_HTTP_CLIENT", clientsModule.BUILD_TRUST_EVERY_ONE_HTTP_CLIENT);

            LinkedHashMap<String, Object> requestRows = new LinkedHashMap<>();
            requestRows.put("HTTP_REQUESTS_TIME_OUT_MS", clientsModule.HTTP_REQUESTS_TIME_OUT_MS);

            LinkedHashMap<String, Object> moduleIntegrationRows = new LinkedHashMap<>();
            moduleIntegrationRows.put("CUSTOM_HTTP_CLIENT", fetchClientStatus(
                ModuleManager.getCustomHttpClient() != null,
                clientsModule.BUILD_CUSTOM_HTTP_CLIENT,
                false
            ));
            moduleIntegrationRows.put("DEFAULT_HTTP_CLIENT", fetchClientStatus(
                ModuleManager.getDefaultHttpClient() != null,
                clientsModule.BUILD_DEFAULT_HTTP_CLIENT,
                false
            ));
            moduleIntegrationRows.put("TRUST_EVERY_ONE_HTTP_CLIENT", fetchClientStatus(
                ModuleManager.getTrustEveryOneHttpClient() != null,
                clientsModule.BUILD_TRUST_EVERY_ONE_HTTP_CLIENT,
                true
            ));

            LinkedHashMap<String, Object> outputRows = new LinkedHashMap<>();
            outputRows.put("Module integration", moduleIntegrationRows);
            outputRows.put("Custom HTTP client", customClientRows);
            outputRows.put("Default HTTP client", defaultClientRows);
            outputRows.put("Trust every one HTTP client", trustEveryOneClientRows);
            outputRows.put("Requests", requestRows);

            Output.printSection("Clients modules", outputRows);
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
