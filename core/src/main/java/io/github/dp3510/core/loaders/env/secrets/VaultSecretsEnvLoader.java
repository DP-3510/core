package io.github.dp3510.core.loaders.env.secrets;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.Parse;
import io.github.dp3510.core.secrets.SecretManager;
import io.github.dp3510.core.main.ModuleManager;

public class VaultSecretsEnvLoader {

    private ProcessingResult<Boolean> tryToLoad() {

        SecretManager secretsManager = ModuleManager.getSecretManager();

        ProcessingResult<char[]> vaultNtwSecretPathResult = Parse.toCharArray("NTW_VAULT_SECRET_PATH", System.getenv("NTW_VAULT_SECRET_PATH"));
        ProcessingResult<char[]> vaultNtwSecretTokenResult = Parse.toCharArray("NTW_VAULT_SECRET_TOKEN", System.getenv("NTW_VAULT_SECRET_TOKEN"));

        if (!vaultNtwSecretPathResult.getSuccess() || !vaultNtwSecretTokenResult.getSuccess())
            return ProcessingResult.error(LogStatus.ERROR, "Failed to load NTW_VAULT_SECRETS.");

        secretsManager.put("NTW_VAULT_SECRET_PATH", vaultNtwSecretPathResult.getData());
        secretsManager.put("NTW_VAULT_SECRET_TOKEN", vaultNtwSecretTokenResult.getData());

        return ProcessingResult.success(LogStatus.INFO, "Vault network secret coordinates were loaded successfully.", true);
    }

    public ProcessingResult<Boolean> processing() {
        try {
            if (ModuleManager.getVaultConfigurations() == null || !ModuleManager.getVaultConfigurations().VAULT_USE)
                return ProcessingResult.success(LogStatus.INFO, "Vault secrets loading was skipped because Vault is disabled.", true);

            if (ModuleManager.getNetworkConfigurations() == null || !ModuleManager.getNetworkConfigurations().SSL_ENABLED)
                return ProcessingResult.success(LogStatus.INFO, "Vault network secrets loading was skipped because SSL is disabled.", true);

            return tryToLoad();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while loading VAULT_SECRETS.", e);
        }
    }
}
