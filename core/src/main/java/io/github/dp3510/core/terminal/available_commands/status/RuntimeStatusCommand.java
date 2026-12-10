package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
// mvn
// own
import io.github.dp3510.core.configs.ClientsConfigurations;
import io.github.dp3510.core.configs.FileLoggingConfigurations;
import io.github.dp3510.core.interfaces.LxNonInteractiveCommandInt;
import io.github.dp3510.core.main.CoreRuntimeStatus;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.FileLoggingController;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class RuntimeStatusCommand implements LxNonInteractiveCommandInt {

    @Override
    public void processing() {
        try {
            CoreRuntimeStatus status = CoreRuntimeStatus.capture();

            LinkedHashMap<String, Object> coreRows = new LinkedHashMap<>();
            coreRows.put("CORE_VERSION", status.CORE_VERSION);
            coreRows.put("CORE_AUTO_START", status.CORE_AUTO_START);
            coreRows.put("CORE_STATE", status.CORE_STATE);
            coreRows.put("CORE_STATE_MESSAGE", status.CORE_STATE_MESSAGE);
            coreRows.put("CREATED_AT", status.CREATED_AT);

            LinkedHashMap<String, Object> applicationRows = new LinkedHashMap<>();
            applicationRows.put("IS_APP_ACTIVE", status.IS_APP_ACTIVE);
            applicationRows.put("APP_NAME", status.APP_NAME);
            applicationRows.put("APP_VERSION", status.APP_VERSION);

            LinkedHashMap<String, Object> moduleIntegrationRows = fetchModuleIntegrationRows(status);

            LinkedHashSet<String> typedModuleTypeNames = new LinkedHashSet<>();
            Iterator<Class<?>> typedModuleTypeIterator = status.TYPED_MODULE_TYPES.iterator();
            while (typedModuleTypeIterator.hasNext()) {
                typedModuleTypeNames.add(typedModuleTypeIterator.next().getName());
            }

            LinkedHashMap<String, Object> moduleRows = new LinkedHashMap<>();
            moduleRows.put("ADDITIONAL_MODULE_COUNT", status.ADDITIONAL_MODULE_COUNT);
            moduleRows.put("ADDITIONAL_MODULE_KEYS", status.ADDITIONAL_MODULE_KEYS);
            moduleRows.put("TYPED_MODULE_COUNT", status.TYPED_MODULE_COUNT);
            moduleRows.put("TYPED_MODULE_TYPES", typedModuleTypeNames);

            LinkedHashMap<String, Object> secretRows = new LinkedHashMap<>();
            secretRows.put("SECRET_COUNT", status.SECRET_COUNT);
            secretRows.put("SECRET_KEYS", status.SECRET_KEYS);

            LinkedHashMap<String, Object> outputRows = new LinkedHashMap<>();
            outputRows.put("Core", coreRows);
            outputRows.put("Application", applicationRows);
            outputRows.put("Module integration", moduleIntegrationRows);
            outputRows.put("Modules", moduleRows);
            outputRows.put("Secrets", secretRows);

            Output.printSection("Core runtime status", outputRows);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [RuntimeStatusCommand].", e);
        }
    }

    private LinkedHashMap<String, Object> fetchModuleIntegrationRows(
        CoreRuntimeStatus status
    ) {
        LinkedHashMap<String, Object> moduleIntegrationRows = new LinkedHashMap<>();

        if (status.TERMINAL_ENABLED)
            moduleIntegrationRows.put("TERMINAL", Output.OutputStatus.ACTIVE);
        else if (status.TERMINAL_AVAILABLE)
            moduleIntegrationRows.put("TERMINAL", Output.OutputStatus.INACTIVE);
        else
            moduleIntegrationRows.put("TERMINAL", Output.OutputStatus.MISSING);

        moduleIntegrationRows.put("OBJECT_MAPPER", status.OBJECT_MAPPER_AVAILABLE ? Output.OutputStatus.LOADED : Output.OutputStatus.MISSING);
        moduleIntegrationRows.put("SCANNER", status.SCANNER_AVAILABLE ? Output.OutputStatus.LOADED : Output.OutputStatus.MISSING);
        moduleIntegrationRows.put("FILE_LOGGING", fetchFileLoggingStatus());
        moduleIntegrationRows.put("NETWORK_CONFIGURATIONS", ModuleManager.getNetworkConfigurations() != null ? Output.OutputStatus.LOADED : Output.OutputStatus.MISSING);
        moduleIntegrationRows.put("VAULT_CONFIGURATIONS", ModuleManager.getVaultConfigurations() != null ? Output.OutputStatus.LOADED : Output.OutputStatus.MISSING);

        ClientsConfigurations clientsConfigurations = ModuleManager.getClientsConfigurations();
        moduleIntegrationRows.put("CLIENTS_CONFIGURATIONS", clientsConfigurations != null ? Output.OutputStatus.LOADED : Output.OutputStatus.MISSING);
        moduleIntegrationRows.put("CUSTOM_HTTP_CLIENT", fetchClientStatus(
            status.CUSTOM_HTTP_CLIENT_AVAILABLE,
            clientsConfigurations != null && clientsConfigurations.BUILD_CUSTOM_HTTP_CLIENT,
            false
        ));
        moduleIntegrationRows.put("DEFAULT_HTTP_CLIENT", fetchClientStatus(
            status.DEFAULT_HTTP_CLIENT_AVAILABLE,
            clientsConfigurations != null && clientsConfigurations.BUILD_DEFAULT_HTTP_CLIENT,
            false
        ));
        moduleIntegrationRows.put("TRUST_EVERY_ONE_HTTP_CLIENT", fetchClientStatus(
            status.TRUST_EVERY_ONE_HTTP_CLIENT_AVAILABLE,
            clientsConfigurations != null && clientsConfigurations.BUILD_TRUST_EVERY_ONE_HTTP_CLIENT,
            true
        ));

        return moduleIntegrationRows;
    }

    private Output.OutputStatus fetchFileLoggingStatus() {
        FileLoggingConfigurations fileLoggingConfigurations = ModuleManager.getFileLoggingConfigurations();
        FileLoggingController fileLoggingController = ModuleManager.getFileLoggingController();

        if (fileLoggingController != null && fileLoggingController.isRunning())
            return Output.OutputStatus.ACTIVE;
        if (fileLoggingConfigurations != null && fileLoggingConfigurations.FILE_LOGGING_ENABLED)
            return Output.OutputStatus.MISSING;

        return Output.OutputStatus.DISABLED;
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
