package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.util.LinkedHashMap;
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.NetworkModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// "$ ntw-stats" — prints the "Network modules" section. Pure arg-map
// stats dump: no declared args, never reads stdin, so it explicitly
// overrides fetchInteractiveInput() to false (the LxCommandInt default is
// false since 2.0.0).
public class NetworkStatusCommand implements LxCommandInt {
    @Override
    public ProcessingResult<Boolean> processing(
        TerminalCommandInvocation invocation
    ) {
        try {
            NetworkModule networkModule = ModuleManager.getNetworkModule();

            if (networkModule == null) {
                LinkedHashMap<String, Object> missingRows = new LinkedHashMap<>();
                missingRows.put("NETWORK_MODULE", Output.OutputStatus.MISSING);
                Output.printSection(LayerOutput.resolveCommand(this), "Network modules", missingRows);
                return fetchPrintedResult();
            }

            LinkedHashMap<String, Object> applicationRows = new LinkedHashMap<>();
            applicationRows.put("MAIN_MODULE_APP_PORT", networkModule.APP_PORT);

            LinkedHashMap<String, Object> sslRows = new LinkedHashMap<>();
            sslRows.put("SSL_ENABLED", networkModule.SSL_ENABLED);
            sslRows.put("SSL_CONTEXT_NAME", networkModule.SSL_CONTEXT_NAME);
            sslRows.put("TLS_VERSION", networkModule.TLS_VERSION);
            sslRows.put("mTLS_ENABLED", networkModule.mTLS_ENABLED);

            LinkedHashMap<String, Object> keyStoreRows = new LinkedHashMap<>();
            keyStoreRows.put("KEY_STORE_PATH", networkModule.KEY_STORE_PATH);
            keyStoreRows.put("KEY_STORE_TYPE", networkModule.KEY_STORE_TYPE);
            keyStoreRows.put("KEY_STORE_ALIAS", networkModule.KEY_STORE_ALIAS);

            LinkedHashMap<String, Object> trustStoreRows = new LinkedHashMap<>();
            trustStoreRows.put("TRUST_STORE_PATH", networkModule.TRUST_STORE_PATH);
            trustStoreRows.put("TRUST_STORE_TYPE", networkModule.TRUST_STORE_TYPE);

            LinkedHashMap<String, Object> moduleIntegrationRows = new LinkedHashMap<>();
            moduleIntegrationRows.put("NETWORK_MODULE", Output.OutputStatus.LOADED);
            moduleIntegrationRows.put("SSL", networkModule.SSL_ENABLED ? Output.OutputStatus.ACTIVE : Output.OutputStatus.DISABLED);
            moduleIntegrationRows.put("mTLS", networkModule.mTLS_ENABLED ? Output.OutputStatus.ACTIVE : Output.OutputStatus.DISABLED);

            LinkedHashMap<String, Object> outputRows = new LinkedHashMap<>();
            outputRows.put("Module integration", moduleIntegrationRows);
            outputRows.put("Application", applicationRows);
            outputRows.put("SSL", sslRows);
            outputRows.put("Key store", keyStoreRows);
            outputRows.put("Trust store", trustStoreRows);

            Output.printSection(LayerOutput.resolveCommand(this), "Network modules", outputRows);

            return fetchPrintedResult();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [NetworkStatusCommand].", e);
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
            "outputs network modules.",
            "Prints the \"Network modules\" section: application port, SSL/mTLS flags and key-store/trust-store configuration. Every section and table title is styled by the owning layer.",
            null,
            null,
            null
        );
    }

    private ProcessingResult<Boolean> fetchPrintedResult() {
        return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The network modules stats were printed.", true);
    }
}
