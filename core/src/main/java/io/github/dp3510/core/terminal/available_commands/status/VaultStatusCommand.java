package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.util.LinkedHashMap;
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.VaultModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// "$ vlt-stats" — prints the "Vault modules" section. Pure arg-map stats
// dump: no declared args, never reads stdin, so it explicitly overrides
// fetchInteractiveInput() to false (the LxCommandInt default is false since 2.0.0).
public class VaultStatusCommand implements LxCommandInt {
    @Override
    public ProcessingResult<Boolean> processing(
        TerminalCommandInvocation invocation
    ) {
        try {
            VaultModule vaultModule = ModuleManager.getVaultModule();

            if (vaultModule == null) {
                LinkedHashMap<String, Object> missingRows = new LinkedHashMap<>();
                missingRows.put("VAULT_MODULE", Output.OutputStatus.MISSING);
                Output.printSection(LayerOutput.resolveCommand(this), "Vault modules", missingRows);
                return fetchPrintedResult();
            }

            LinkedHashMap<String, Object> usageRows = new LinkedHashMap<>();
            usageRows.put("VAULT_USE", vaultModule.VAULT_USE);

            LinkedHashMap<String, Object> connectionRows = new LinkedHashMap<>();
            connectionRows.put("VAULT_PROTOCOL", vaultModule.VAULT_PROTOCOL);
            connectionRows.put("VAULT_HOST", vaultModule.VAULT_HOST);
            connectionRows.put("VAULT_PORT", vaultModule.VAULT_PORT);
            connectionRows.put("VAULT_ADDR", vaultModule.VAULT_ADDR);

            LinkedHashMap<String, Object> moduleIntegrationRows = new LinkedHashMap<>();
            moduleIntegrationRows.put("VAULT_MODULE", Output.OutputStatus.LOADED);
            moduleIntegrationRows.put("VAULT", vaultModule.VAULT_USE ? Output.OutputStatus.ACTIVE : Output.OutputStatus.DISABLED);

            LinkedHashMap<String, Object> outputRows = new LinkedHashMap<>();
            outputRows.put("Module integration", moduleIntegrationRows);
            outputRows.put("Usage", usageRows);
            outputRows.put("Connection", connectionRows);

            Output.printSection(LayerOutput.resolveCommand(this), "Vault modules", outputRows);

            return fetchPrintedResult();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [VaultStatusCommand].", e);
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
            "outputs vault modules.",
            "Prints the \"Vault modules\" section: vault usage flag, connection parameters (protocol/host/port/addr) and module-integration status. Every section and table title is styled by the owning layer.",
            null,
            null,
            null
        );
    }

    private ProcessingResult<Boolean> fetchPrintedResult() {
        return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The vault modules stats were printed.", true);
    }
}
