package io.github.dp3510.core.loaders.env.secrets;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.interfaces.lifecycle.LxExecutableInt;
import io.github.dp3510.core.interfaces.environment.LxSecretStoreInt;
import io.github.dp3510.core.core.ModuleManager;

public class VaultSecretsEnvLoaderModule implements LxExecutableInt {

    private final LxEnvironmentInt environment;

    public VaultSecretsEnvLoaderModule() {
        this.environment = ModuleManager.getEnvironment();
    }

    public VaultSecretsEnvLoaderModule(
        LxEnvironmentInt environment
    ) {
        this.environment = environment == null ? ModuleManager.getEnvironment() : environment;
    }

    public LxEnvironmentInt getEnvironment() { return this.environment; }

    private ProcessingResult<Boolean> tryToLoad() {

        LxSecretStoreInt secretsManager = ModuleManager.getSecretManager();

        if (secretsManager == null)
            return ProcessingResult.error(LogStatus.ERROR, "Cannot load Vault secret coordinates because the seeded module [LxSecretStoreInt] is not registered.");

        // the ENV names are VAULT_MODULE_-prefixed (2.0.0 env-var namespace
        // cleanup); the SECRET_STORE keys stay NTW_VAULT_SECRET_* — they are
        // internal identifiers consumed by the remote secrets loader, not
        // environment variables
        ProcessingResult<char[]> vaultNtwSecretPathResult = environment.parseCharArray("VAULT_MODULE_SECRET_PATH");
        ProcessingResult<char[]> vaultNtwSecretTokenResult = environment.parseCharArray("VAULT_MODULE_SECRET_TOKEN");

        if (!vaultNtwSecretPathResult.getSuccess() || !vaultNtwSecretTokenResult.getSuccess())
            return ProcessingResult.error(LogStatus.ERROR, "Failed to load VAULT_MODULE_SECRETS.");

        secretsManager.put("NTW_VAULT_SECRET_PATH", vaultNtwSecretPathResult.getData());
        secretsManager.put("NTW_VAULT_SECRET_TOKEN", vaultNtwSecretTokenResult.getData());

        return ProcessingResult.success(LogStatus.INFO, "Vault network secret coordinates were loaded successfully.", true);
    }

    @Override
    public ProcessingResult<Boolean> execute() {
        try {
            if (ModuleManager.getVaultModule() == null || !ModuleManager.getVaultModule().VAULT_USE)
                return ProcessingResult.success(LogStatus.INFO, "Loading Vault secrets was skipped because Vault is disabled.", true);

            if (ModuleManager.getNetworkModule() == null || !ModuleManager.getNetworkModule().SSL_ENABLED)
                return ProcessingResult.success(LogStatus.INFO, "Loading Vault network secrets was skipped because SSL is disabled.", true);

            return tryToLoad();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while loading VAULT_SECRETS.", e);
        }
    }
}
