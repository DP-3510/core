package io.github.dp3510.core.terminal.available_commands.modules_secrets_management;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.loaders.DataLoadControllerModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class LoadNetworkSecretsCommand implements LxCommandInt {

    @Override
    public void processing() {
        try {
            new DataLoadControllerModule().loadEnvSecrets();
            new DataLoadControllerModule().loadRemoteSecrets();

            // command banner stays on the stream (ur-12 stream-level-only)
            System.out.println("\n=== Network secret loading was invoked ===\n");
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [LoadNetworkSecretsCommand].", e);
        }
    }
}
