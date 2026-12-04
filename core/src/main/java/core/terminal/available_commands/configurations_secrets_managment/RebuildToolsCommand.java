package core.terminal.available_commands.configurations_secrets_managment;
// java
// mvn
// own
import core.builders.ModuleBuilderController;
import core.interfaces.LxCommandInt;
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;

public class RebuildToolsCommand implements LxCommandInt {
    @Override
    public void processing() {
        try {
            new ModuleBuilderController().buildBasicToolsWithResult();
            new ModuleBuilderController().buildHttpClientsWithResult();

            System.out.println("\n=== Core tools were rebuilt ===\n");
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [RebuildToolsCommand].", e);
        }
    }
}
