package io.github.dp3510.core.loaders;
// java
// mvn
// own
import io.github.dp3510.core.loaders.variables.secrets.*;
import io.github.dp3510.core.loaders.remote.secrets.NetworkSecretsLoaderModule;
import io.github.dp3510.core.interfaces.secrets.LxDataLoadControllerInt;
import io.github.dp3510.core.interfaces.variables.LxVariablesInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class DataLoadControllerModule implements LxDataLoadControllerInt {

    private final LxVariablesInt variables;

    public DataLoadControllerModule() {
        this.variables = ModuleManager.getVariables();
    }

    public DataLoadControllerModule(
        LxVariablesInt variables
    ) {
        this.variables = variables == null ? ModuleManager.getVariables() : variables;
    }

    public LxVariablesInt getVariables() { return this.variables; }

    @Override
    public ProcessingResult<Boolean> loadVarData() {
        return ProcessingResult.success(LogStatus.INFO, "There is no variables data to load at the core level.", true);
    }

    @Override
    public ProcessingResult<Boolean> loadRemoteData() {
        return ProcessingResult.success(LogStatus.INFO, "There is no remote data to load at the core level.", true);
    }

    @Override
    public ProcessingResult<Boolean> loadVarSecrets() {
        try {
            ProcessingResult<Boolean> networkSecretsResult = new NetworkSecretsVarLoaderModule(this.variables).execute();

            if (!networkSecretsResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Failed to load variables network secrets.");

            return ProcessingResult.success(LogStatus.INFO, "Variables secrets were loaded successfully.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while loading variable secrets.", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> loadRemoteSecrets() {
        try {
            ProcessingResult<Boolean> vaultSecretsResult = new VaultSecretsVarLoaderModule(this.variables).execute();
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
