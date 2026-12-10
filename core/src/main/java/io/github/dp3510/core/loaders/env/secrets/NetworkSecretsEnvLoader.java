package io.github.dp3510.core.loaders.env.secrets;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.Environment;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.secrets.SecretManager;
import io.github.dp3510.core.configs.NetworkConfigurations;
import io.github.dp3510.core.configs.VaultConfigurations;

public class NetworkSecretsEnvLoader {

    private final Environment environment;

    public NetworkSecretsEnvLoader() {
        this.environment = ModuleManager.getEnvironment();
    }

    public NetworkSecretsEnvLoader(
        Environment environment
    ) {
        this.environment = environment == null ? ModuleManager.getEnvironment() : environment;
    }

    private ProcessingResult<Boolean> tryToLoad() {
        SecretManager secretsManager = ModuleManager.getSecretManager();
        NetworkConfigurations networkConfigurations = ModuleManager.getNetworkConfigurations();

        if (networkConfigurations == null) {
            return ProcessingResult.error(LogStatus.ERROR, "Cannot load network secrets because the NETWORK_CONFIGURATIONS module has not been built yet.");
        }

        if (!networkConfigurations.SSL_ENABLED) {
            return ProcessingResult.success(LogStatus.INFO, "Loading network secrets was skipped because SSL is disabled.", true);
        }

        boolean allSecretsWereLoaded = true;

        if (!secretsManager.exist("KEY_STORE_PWD")) {
            ProcessingResult<char[]> keyStorePwdResult = environment.parseCharArray("KEY_STORE_PWD");

            if (keyStorePwdResult.getSuccess())
                secretsManager.put("KEY_STORE_PWD", keyStorePwdResult.getData());
            else
                allSecretsWereLoaded = false;
        }

        if (!secretsManager.exist("TRUST_STORE_PWD")) {
            ProcessingResult<char[]> trustStorePwdResult = environment.parseCharArray("TRUST_STORE_PWD");

            if (trustStorePwdResult.getSuccess())
                secretsManager.put("TRUST_STORE_PWD", trustStorePwdResult.getData());
            else
                allSecretsWereLoaded = false;
        }

        if (!allSecretsWereLoaded)
            return ProcessingResult.error(LogStatus.ERROR, "Failed to load one or more network secrets.");

        return ProcessingResult.success(LogStatus.INFO, "Network secrets were loaded successfully.", true);
    }

    @Deprecated(since = "1.4.5", forRemoval = true)
    public void processing() {
        processingWithResult();
    }

    public ProcessingResult<Boolean> processingWithResult() {
        try {
            VaultConfigurations vaultConfigurations = ModuleManager.getVaultConfigurations();

            if (vaultConfigurations != null && vaultConfigurations.VAULT_USE)
                return ProcessingResult.success(LogStatus.INFO, "Loading environment network secrets was skipped because Vault is enabled.", true);

            return tryToLoad();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while loading NETWORK_SECRETS.", e);
        }
    }
}
