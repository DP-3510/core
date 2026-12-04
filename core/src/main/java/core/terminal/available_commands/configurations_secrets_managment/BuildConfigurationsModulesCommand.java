package core.terminal.available_commands.configurations_secrets_managment;
// java
// mvn
// own
import core.builders.ModuleBuilderController;
import core.interfaces.LxCommandInt;
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;

public class BuildConfigurationsModulesCommand implements LxCommandInt {

    @Override
    public void processing() {
        try {
            ModuleBuilderController moduleBuilderController = new ModuleBuilderController();

            moduleBuilderController.buildBasicConfigModulesWithResult();
            moduleBuilderController.buildAdditionalConfigModulesWithResult();

            System.out.println("\n=== Configuration modules were rebuilt ===\n");
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [BuildConfigurationsModulesCommand].", e);
        }
    }
}
