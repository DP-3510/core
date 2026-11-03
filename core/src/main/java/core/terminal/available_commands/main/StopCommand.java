package core.terminal.available_commands.main;
// java
// mvn
// own
import core.interfaces.LxCommandInt;
import core.main.ModuleManager;
import core.configs.MainConfigurations;
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;

public class StopCommand implements LxCommandInt {
    @Override
    public void processing() {
        try {
            MainConfigurations mainConfigurations = ModuleManager.getMainConfigurations();
            mainConfigurations.IS_APP_ACTIVE = false;

            System.out.println("\n=== Business activity was set to [false] ===\n");
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while trying to processing [StopCommand]", e);
        }
    }
}
