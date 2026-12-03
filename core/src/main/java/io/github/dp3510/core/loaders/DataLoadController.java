package io.github.dp3510.core.loaders;
// java
// mvn
// own
import io.github.dp3510.core.loaders.env.secrets.*;
import io.github.dp3510.core.loaders.remote.secrets.NetworkSecretsLoader;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class DataLoadController {

    public ProcessingResult<Boolean> loadEnvSecrets() {
        try {
            ProcessingResult<Boolean> networkSecretsResult = new NetworkSecretsEnvLoader().processing();

            if (!networkSecretsResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Failed to load environment network secrets.");

            return ProcessingResult.success(LogStatus.INFO, "Environment secrets were loaded successfully.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while loading environment secrets.", e);
        }
    }

    public ProcessingResult<Boolean> loadRemoteSecrets() {
        try {
            ProcessingResult<Boolean> vaultSecretsResult = new VaultSecretsEnvLoader().processing();
            if (!vaultSecretsResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Failed to load Vault secret coordinates.");

            ProcessingResult<Boolean> networkSecretsResult = new NetworkSecretsLoader().processing();
            if (!networkSecretsResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Failed to load remote network secrets.");

            return ProcessingResult.success(LogStatus.INFO, "Remote secrets were loaded successfully.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while loading remote secrets.", e);
        }
    }
}
