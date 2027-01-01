package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
// mvn
// own
import io.github.dp3510.core.modules.ClientsModule;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.core.CoreRuntimeStatus;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.FileLoggingControllerModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// "$ rtm-stats" — prints the "Core runtime status" section. Pure arg-map
// stats dump: no declared args, never reads stdin, so it explicitly
// overrides fetchInteractiveInput() to false (the LxCommandInt default is
// false since 2.0.0).
public class RuntimeStatusCommand implements LxCommandInt {

    @Override
    public ProcessingResult<Boolean> processing(
        TerminalCommandInvocation invocation
    ) {
        try {
            CoreRuntimeStatus status = CoreRuntimeStatus.capture();

            LinkedHashMap<String, Object> coreRows = new LinkedHashMap<>();
            coreRows.put("CORE_VERSION", status.CORE_VERSION);
            coreRows.put("MAIN_MODULE_CORE_AUTO_START", status.CORE_AUTO_START);
            coreRows.put("CORE_STATE", status.CORE_STATE);
            coreRows.put("CORE_STATE_MESSAGE", status.CORE_STATE_MESSAGE);
            coreRows.put("OUT_OF_MEMORY_DETECTED", status.OUT_OF_MEMORY_DETECTED);
            coreRows.put("CREATED_AT", status.CREATED_AT);

            LinkedHashMap<String, Object> applicationRows = new LinkedHashMap<>();
            applicationRows.put("MAIN_MODULE_IS_APP_ACTIVE", status.IS_APP_ACTIVE);
            applicationRows.put("MAIN_MODULE_APP_NAME", status.APP_NAME);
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

            Output.printSection(LayerOutput.resolveCommand(this), "Core runtime status", outputRows);

            return fetchPrintedResult();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [RuntimeStatusCommand].", e);
        }
    }

    // the single interactive-input slot is for commands that read stdin;
    // a stats dump must not occupy it
    @Override
    public boolean fetchInteractiveInput() {
        return false;
    }

    @Override
    public TerminalCommandDocs fetchCommandDocs() {
        return TerminalCommandDocs.of(
            "Status",
            "outputs live core runtime status.",
            "Prints the \"Core runtime status\" section: core/application state, module-integration status, module registry counts and secret counts. Every section and table title is styled by the owning layer.",
            null,
            null,
            null
        );
    }

    private ProcessingResult<Boolean> fetchPrintedResult() {
        return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The core runtime status was printed.", true);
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
        moduleIntegrationRows.put("NETWORK_MODULE", ModuleManager.getNetworkModule() != null ? Output.OutputStatus.LOADED : Output.OutputStatus.MISSING);
        moduleIntegrationRows.put("VAULT_MODULE", ModuleManager.getVaultModule() != null ? Output.OutputStatus.LOADED : Output.OutputStatus.MISSING);

        ClientsModule clientsModule = ModuleManager.getClientsModule();
        moduleIntegrationRows.put("CLIENTS_MODULE", clientsModule != null ? Output.OutputStatus.LOADED : Output.OutputStatus.MISSING);
        moduleIntegrationRows.put("CUSTOM_HTTP_CLIENT", fetchClientStatus(
            status.CUSTOM_HTTP_CLIENT_AVAILABLE,
            clientsModule != null && clientsModule.BUILD_CUSTOM_HTTP_CLIENT,
            false
        ));
        moduleIntegrationRows.put("DEFAULT_HTTP_CLIENT", fetchClientStatus(
            status.DEFAULT_HTTP_CLIENT_AVAILABLE,
            clientsModule != null && clientsModule.BUILD_DEFAULT_HTTP_CLIENT,
            false
        ));
        moduleIntegrationRows.put("TRUST_EVERY_ONE_HTTP_CLIENT", fetchClientStatus(
            status.TRUST_EVERY_ONE_HTTP_CLIENT_AVAILABLE,
            clientsModule != null && clientsModule.BUILD_TRUST_EVERY_ONE_HTTP_CLIENT,
            true
        ));

        return moduleIntegrationRows;
    }

    private Output.OutputStatus fetchFileLoggingStatus() {
        FileLoggingModule fileLoggingModule = ModuleManager.getFileLoggingModule();
        FileLoggingControllerModule fileLoggingController = ModuleManager.getFileLoggingControllerModule();

        if (fileLoggingController != null && fileLoggingController.isRunning())
            return Output.OutputStatus.ACTIVE;
        if (fileLoggingModule != null && fileLoggingModule.FILE_LOGGING_ENABLED)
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
