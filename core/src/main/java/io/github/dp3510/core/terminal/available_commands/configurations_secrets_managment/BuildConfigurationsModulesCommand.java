package io.github.dp3510.core.terminal.available_commands.configurations_secrets_managment;
// java
// mvn
// own
import io.github.dp3510.core.builders.ModuleBuilderController;
import io.github.dp3510.core.interfaces.LxCommandInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class BuildConfigurationsModulesCommand implements LxCommandInt {

    @Override
    public void processing() {
        try {
            ModuleBuilderController moduleBuilderController = new ModuleBuilderController();

            moduleBuilderController.buildBasicConfigModules();
            moduleBuilderController.buildAdditionalConfigModules();

            System.out.println("\n=== Configuration modules were rebuilt ===\n");
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [BuildConfigurationsModulesCommand].", e);
        }
    }
}
