package core.terminal.available_commands.configurations_secrets_managment;
// java
// mvn
// own
import core.interfaces.LxCommandInt;
import core.loaders.DataLoadController;
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;

public class LoadNetworkSecretsCommand implements LxCommandInt {
    
    @Override
    public void processing() {
        try {
            new DataLoadController().loadEnvSecrets();
            new DataLoadController().loadRemoteSecrets();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while trying to processing [LoadNetworkSecretsCommand]", e);
        }
    }
}
