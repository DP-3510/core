package io.github.dp3510.core.terminal.available_commands.configurations_secrets_managment;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.LxCommandInt;
import io.github.dp3510.core.loaders.DataLoadController;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class LoadNetworkSecretsCommand implements LxCommandInt {

    @Override
    public void processing() {
        try {
            new DataLoadController().loadEnvSecrets();
            new DataLoadController().loadRemoteSecrets();

            System.out.println("\n=== Network secrets load was invoked ===\n");
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [LoadNetworkSecretsCommand].", e);
        }
    }
}
