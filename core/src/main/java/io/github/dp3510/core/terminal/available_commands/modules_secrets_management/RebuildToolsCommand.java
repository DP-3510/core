package io.github.dp3510.core.terminal.available_commands.modules_secrets_management;
// java
import java.util.LinkedHashMap;
// mvn
// own
import io.github.dp3510.core.builders.ModuleBuilderControllerModule;
import io.github.dp3510.core.interfaces.commands.LxNonInteractiveCommandInt;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class RebuildToolsCommand implements LxNonInteractiveCommandInt {
    @Override
    public void processing() {
        try {
            new ModuleBuilderControllerModule().buildBasicToolsWithResult();
            new ModuleBuilderControllerModule().buildHttpClientsWithResult();

            LinkedHashMap<String, Object> outputRows = new LinkedHashMap<>();
            outputRows.put("CORE_TOOLS", Output.OutputStatus.LOADED);
            Output.printSection("Core tools rebuild", outputRows);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [RebuildToolsCommand].", e);
        }
    }
}
