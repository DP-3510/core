package core.terminal.available_commands.configurations_secrets_managment;
// java
import java.util.LinkedHashMap;
// mvn
// own
import core.builders.ModuleBuilderController;
import core.interfaces.LxNonInteractiveCommandInt;
import core.tools.Output;
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;

public class RebuildToolsCommand implements LxNonInteractiveCommandInt {
    @Override
    public void processing() {
        try {
            new ModuleBuilderController().buildBasicToolsWithResult();
            new ModuleBuilderController().buildHttpClientsWithResult();

            LinkedHashMap<String, Object> outputRows = new LinkedHashMap<>();
            outputRows.put("CORE_TOOLS", Output.OutputStatus.LOADED);
            Output.printSection("Core tools rebuild", outputRows);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [RebuildToolsCommand].", e);
        }
    }
}
