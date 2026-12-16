package io.github.dp3510.core.loaders;
// java
// mvn
// own
import io.github.dp3510.core.loaders.env.secrets.*;
import io.github.dp3510.core.loaders.remote.secrets.NetworkSecretsLoaderModule;
import io.github.dp3510.core.interfaces.environment.LxDataLoadControllerInt;
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class DataLoadControllerModule implements LxDataLoadControllerInt {

    private final LxEnvironmentInt environment;

    public DataLoadControllerModule() {
        this.environment = ModuleManager.getEnvironment();
    }

    public DataLoadControllerModule(
        LxEnvironmentInt environment
    ) {
        this.environment = environment == null ? ModuleManager.getEnvironment() : environment;
    }

    public LxEnvironmentInt getEnvironment() { return this.environment; }

    @Override
    public ProcessingResult<Boolean> loadEnvData() {
        return ProcessingResult.success(LogStatus.INFO, "There is no environment data to load at the core level.", true);
    }

    @Override
    public ProcessingResult<Boolean> loadRemoteData() {
        return ProcessingResult.success(LogStatus.INFO, "There is no remote data to load at the core level.", true);
    }

    @Override
    public ProcessingResult<Boolean> loadEnvSecrets() {
        try {
            ProcessingResult<Boolean> networkSecretsResult = new NetworkSecretsEnvLoaderModule(this.environment).execute();

            if (!networkSecretsResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Failed to load environment network secrets.");

            return ProcessingResult.success(LogStatus.INFO, "Environment secrets were loaded successfully.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while loading environment secrets.", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> loadRemoteSecrets() {
        try {
            ProcessingResult<Boolean> vaultSecretsResult = new VaultSecretsEnvLoaderModule(this.environment).execute();
            if (!vaultSecretsResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Failed to load Vault secret coordinates.");

            ProcessingResult<Boolean> networkSecretsResult = new NetworkSecretsLoaderModule().execute();
            if (!networkSecretsResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Failed to load remote network secrets.");

            return ProcessingResult.success(LogStatus.INFO, "Remote secrets were loaded successfully.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while loading remote secrets.", e);
        }
    }
}
