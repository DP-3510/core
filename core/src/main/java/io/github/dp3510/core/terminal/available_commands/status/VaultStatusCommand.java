package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.util.LinkedHashMap;
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxNonInteractiveCommandInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.VaultModule;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class VaultStatusCommand implements LxNonInteractiveCommandInt {
    @Override
    public void processing() {
        try {
            VaultModule vaultModule = ModuleManager.getVaultModule();

            if (vaultModule == null) {
                LinkedHashMap<String, Object> missingRows = new LinkedHashMap<>();
                missingRows.put("VAULT_MODULE", Output.OutputStatus.MISSING);
                Output.printSection("Vault modules", missingRows);
                return;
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

            Output.printSection("Vault modules", outputRows);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [VaultStatusCommand].", e);
        }
    }
}
