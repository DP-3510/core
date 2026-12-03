package io.github.dp3510.core.terminal.available_commands.configurations_secrets_managment;
// java
// mvn
// own
import io.github.dp3510.core.builders.ModuleBuilderController;
import io.github.dp3510.core.interfaces.LxCommandInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class RebuildToolsCommand implements LxCommandInt {
    @Override
    public void processing() {
        try {
            new ModuleBuilderController().buildBasicTools();
            new ModuleBuilderController().buildHttpClients();

            System.out.println("\n=== Core tools were rebuilt ===\n");
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [RebuildToolsCommand].", e);
        }
    }
}
