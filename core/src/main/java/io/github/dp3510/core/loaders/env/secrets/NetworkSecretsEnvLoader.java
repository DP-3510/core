package io.github.dp3510.core.loaders.env.secrets;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.Parse;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.secrets.SecretManager;
import io.github.dp3510.core.configs.NetworkConfigurations;
import io.github.dp3510.core.configs.VaultConfigurations;

public class NetworkSecretsEnvLoader {

    private ProcessingResult<Boolean> tryToLoad() {
        SecretManager secretsManager = ModuleManager.getSecretManager();
        NetworkConfigurations networkConfigurations = ModuleManager.getNetworkConfigurations();

        if (networkConfigurations == null) {
            return ProcessingResult.error(LogStatus.ERROR, "Cannot load network secrets because NETWORK_CONFIGURATIONS module was not built yet.");
        }

        if (!networkConfigurations.SSL_ENABLED) {
            return ProcessingResult.success(LogStatus.INFO, "Network secrets loading was skipped because SSL is disabled.", true);
        }

        boolean allSecretsWereLoaded = true;

        if (!secretsManager.exist("KEY_STORE_PWD")) {
            ProcessingResult<char[]> keyStorePwdResult = Parse.toCharArray("KEY_STORE_PWD", System.getenv("KEY_STORE_PWD"));

            if (keyStorePwdResult.getSuccess())
                secretsManager.put("KEY_STORE_PWD", keyStorePwdResult.getData());
            else
                allSecretsWereLoaded = false;
        }

        if (!secretsManager.exist("TRUST_STORE_PWD")) {
            ProcessingResult<char[]> trustStorePwdResult = Parse.toCharArray("TRUST_STORE_PWD", System.getenv("TRUST_STORE_PWD"));

            if (trustStorePwdResult.getSuccess())
                secretsManager.put("TRUST_STORE_PWD", trustStorePwdResult.getData());
            else
                allSecretsWereLoaded = false;
        }

        if (!allSecretsWereLoaded)
            return ProcessingResult.error(LogStatus.ERROR, "Failed to load one or more network secrets.");

        return ProcessingResult.success(LogStatus.INFO, "Network secrets were loaded successfully.", true);
    }

    public ProcessingResult<Boolean> processing() {
        try {
            VaultConfigurations vaultConfigurations = ModuleManager.getVaultConfigurations();

            if (vaultConfigurations != null && vaultConfigurations.VAULT_USE)
                return ProcessingResult.success(LogStatus.INFO, "Environment network secrets loading was skipped because Vault is enabled.", true);

            return tryToLoad();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while loading NETWORK_SECRETS.", e);
        }
    }
}
