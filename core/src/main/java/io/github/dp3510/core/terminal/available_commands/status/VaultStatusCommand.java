package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.util.LinkedHashMap;
// mvn
// own
import io.github.dp3510.core.interfaces.LxNonInteractiveCommandInt;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.configs.VaultConfigurations;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class VaultStatusCommand implements LxNonInteractiveCommandInt {
    @Override
    public void processing() {
        try {
            VaultConfigurations vaultConfigurations = ModuleManager.getVaultConfigurations();

            if (vaultConfigurations == null) {
                LinkedHashMap<String, Object> missingRows = new LinkedHashMap<>();
                missingRows.put("VAULT_CONFIGURATIONS", Output.OutputStatus.MISSING);
                Output.printSection("Vault configurations", missingRows);
                return;
            }

            LinkedHashMap<String, Object> usageRows = new LinkedHashMap<>();
            usageRows.put("VAULT_USE", vaultConfigurations.VAULT_USE);

            LinkedHashMap<String, Object> connectionRows = new LinkedHashMap<>();
            connectionRows.put("VAULT_PROTOCOL", vaultConfigurations.VAULT_PROTOCOL);
            connectionRows.put("VAULT_HOST", vaultConfigurations.VAULT_HOST);
            connectionRows.put("VAULT_PORT", vaultConfigurations.VAULT_PORT);
            connectionRows.put("VAULT_ADDR", vaultConfigurations.VAULT_ADDR);

            LinkedHashMap<String, Object> moduleIntegrationRows = new LinkedHashMap<>();
            moduleIntegrationRows.put("VAULT_CONFIGURATIONS", Output.OutputStatus.LOADED);
            moduleIntegrationRows.put("VAULT", vaultConfigurations.VAULT_USE ? Output.OutputStatus.ACTIVE : Output.OutputStatus.DISABLED);

            LinkedHashMap<String, Object> outputRows = new LinkedHashMap<>();
            outputRows.put("Module integration", moduleIntegrationRows);
            outputRows.put("Usage", usageRows);
            outputRows.put("Connection", connectionRows);

            Output.printSection("Vault configurations", outputRows);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [VaultStatusCommand].", e);
        }
    }
}
