package core.loaders;
// java
// mvn
// own
import core.loaders.env.secrets.*;
import core.loaders.remote.secrets.NetworkSecretsLoader;
import core.tools.Environment;
import core.main.ModuleManager;
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;

public class DataLoadController {

    private final Environment environment;

    public DataLoadController() {
        this.environment = ModuleManager.getEnvironment();
    }

    public DataLoadController(
        Environment environment
    ) {
        this.environment = environment == null ? ModuleManager.getEnvironment() : environment;
    }

    @Deprecated(since = "1.4.5", forRemoval = true)
    public void loadEnvSecrets() {
        loadEnvSecretsWithResult();
    }

    public ProcessingResult<Boolean> loadEnvSecretsWithResult() {
        try {
            ProcessingResult<Boolean> networkSecretsResult = new NetworkSecretsEnvLoader(this.environment).processingWithResult();

            if (!networkSecretsResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Failed to load environment network secrets.");

            return ProcessingResult.success(LogStatus.INFO, "Environment secrets were loaded successfully.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while loading environment secrets.", e);
        }
    }

    @Deprecated(since = "1.4.5", forRemoval = true)
    public void loadRemoteSecrets() {
        loadRemoteSecretsWithResult();
    }

    public ProcessingResult<Boolean> loadRemoteSecretsWithResult() {
        try {
            ProcessingResult<Boolean> vaultSecretsResult = new VaultSecretsEnvLoader(this.environment).processingWithResult();
            if (!vaultSecretsResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Failed to load Vault secret coordinates.");

            ProcessingResult<Boolean> networkSecretsResult = new NetworkSecretsLoader().processingWithResult();
            if (!networkSecretsResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Failed to load remote network secrets.");

            return ProcessingResult.success(LogStatus.INFO, "Remote secrets were loaded successfully.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while loading remote secrets.", e);
        }
    }
}
