package io.github.dp3510.core.loaders.env.secrets;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.interfaces.lifecycle.LxExecutableInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.environment.LxSecretStoreInt;
import io.github.dp3510.core.modules.NetworkModule;
import io.github.dp3510.core.modules.VaultModule;

public class NetworkSecretsEnvLoaderModule implements LxExecutableInt {

    private final LxEnvironmentInt environment;

    public NetworkSecretsEnvLoaderModule() {
        this.environment = ModuleManager.getEnvironment();
    }

    public NetworkSecretsEnvLoaderModule(
        LxEnvironmentInt environment
    ) {
        this.environment = environment == null ? ModuleManager.getEnvironment() : environment;
    }

    public LxEnvironmentInt getEnvironment() { return this.environment; }

    private ProcessingResult<Boolean> tryToLoad() {
        LxSecretStoreInt secretsManager = ModuleManager.getSecretManager();
        NetworkModule networkModule = ModuleManager.getNetworkModule();

        if (networkModule == null) {
            return ProcessingResult.error(LogStatus.ERROR, "Cannot load network secrets because the NETWORK_MODULE module has not been built yet.");
        }

        if (!networkModule.SSL_ENABLED) {
            return ProcessingResult.success(LogStatus.INFO, "Loading network secrets was skipped because SSL is disabled.", true);
        }

        if (secretsManager == null)
            return ProcessingResult.error(LogStatus.ERROR, "Cannot load network secrets because the seeded module [LxSecretStoreInt] is not registered.");

        boolean allSecretsWereLoaded = true;

        // the ENV names are NETWORK_MODULE_-prefixed (2.0.0 env-var namespace
        // cleanup); the SECRET_STORE keys stay KEY_STORE_PWD/TRUST_STORE_PWD —
        // they are internal identifiers shared with the Vault loader and the
        // SSL setters, not environment variables
        if (!secretsManager.exist("KEY_STORE_PWD")) {
            ProcessingResult<char[]> keyStorePwdResult = environment.parseCharArray("NETWORK_MODULE_KEY_STORE_PWD");

            if (keyStorePwdResult.getSuccess())
                secretsManager.put("KEY_STORE_PWD", keyStorePwdResult.getData());
            else
                allSecretsWereLoaded = false;
        }

        if (!secretsManager.exist("TRUST_STORE_PWD")) {
            ProcessingResult<char[]> trustStorePwdResult = environment.parseCharArray("NETWORK_MODULE_TRUST_STORE_PWD");

            if (trustStorePwdResult.getSuccess())
                secretsManager.put("TRUST_STORE_PWD", trustStorePwdResult.getData());
            else
                allSecretsWereLoaded = false;
        }

        if (!allSecretsWereLoaded)
            return ProcessingResult.error(LogStatus.ERROR, "Failed to load one or more network secrets.");

        return ProcessingResult.success(LogStatus.INFO, "Network secrets were loaded successfully.", true);
    }

    @Override
    public ProcessingResult<Boolean> execute() {
        try {
            VaultModule vaultModule = ModuleManager.getVaultModule();

            if (vaultModule != null && vaultModule.VAULT_USE)
                return ProcessingResult.success(LogStatus.INFO, "Loading environment network secrets was skipped because Vault is enabled.", true);

            return tryToLoad();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while loading NETWORK_SECRETS.", e);
        }
    }
}
