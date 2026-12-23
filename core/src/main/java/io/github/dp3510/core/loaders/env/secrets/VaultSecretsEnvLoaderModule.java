package io.github.dp3510.core.loaders.env.secrets;
// java
import java.util.Arrays;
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
        //
        // lifecycle-hardening c-07 / secret-zero s4: every
        // readSecretCharArray intermediate is wiped in finally on ALL
        // paths (success, parse failure, and any throwable). Declared
        // secret keys resolve through the live probe — no retained
        // String copy exists for them. LxSecretStoreInt.put stores a
        // DEFENSIVE COPY (SecretManagerModule), so zeroing the caller's
        // array after put never touches the stored secret.
        char[] vaultPath = null;
        char[] vaultToken = null;

        try {
            ProcessingResult<char[]> vaultNtwSecretPathResult = environment.readSecretCharArray("VAULT_MODULE_SECRET_PATH");
            ProcessingResult<char[]> vaultNtwSecretTokenResult = environment.readSecretCharArray("VAULT_MODULE_SECRET_TOKEN");

            // the data is captured BEFORE the success check so a failure
            // result that still carries a buffer is wiped too
            vaultPath = vaultNtwSecretPathResult.getData();
            vaultToken = vaultNtwSecretTokenResult.getData();

            if (!vaultNtwSecretPathResult.getSuccess() || !vaultNtwSecretTokenResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Failed to load VAULT_MODULE_SECRETS.");

            secretsManager.put("NTW_VAULT_SECRET_PATH", vaultPath);
            secretsManager.put("NTW_VAULT_SECRET_TOKEN", vaultToken);

            return ProcessingResult.success(LogStatus.INFO, "Vault network secret coordinates were loaded successfully.", true);
        }
        finally {
            if (vaultPath != null)
                Arrays.fill(vaultPath, '\0');
            if (vaultToken != null)
                Arrays.fill(vaultToken, '\0');
        }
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
