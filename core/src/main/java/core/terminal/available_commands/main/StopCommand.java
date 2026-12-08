package core.terminal.available_commands.main;
// java
import java.util.LinkedHashMap;
// mvn
// own
import core.interfaces.LxNonInteractiveCommandInt;
import core.main.ModuleManager;
import core.configs.MainConfigurations;
import core.tools.Output;
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;

public class StopCommand implements LxNonInteractiveCommandInt {
    @Override
    public void processing() {
        try {
            MainConfigurations mainConfigurations = ModuleManager.getMainConfigurations();
            mainConfigurations.IS_APP_ACTIVE = false;

            LinkedHashMap<String, Object> outputRows = new LinkedHashMap<>();
            outputRows.put("APPLICATION", Output.OutputStatus.INACTIVE);
            Output.printSection("Business activity", outputRows);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [StopCommand].", e);
        }
    }
}
