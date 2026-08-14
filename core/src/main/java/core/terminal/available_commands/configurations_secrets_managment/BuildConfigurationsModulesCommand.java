package core.terminal.available_commands.configurations_secrets_managment;
import core.builders.ModuleBuilderController;
// java
// mvn
// own
import core.interfaces.LxCommandInt;

public class BuildConfigurationsModulesCommand implements LxCommandInt {
    @Override
    public void processing() {
        ModuleBuilderController moduleBuilderController = new ModuleBuilderController();
        
        moduleBuilderController.builBasicConfigModules();
        moduleBuilderController.buildAdditionalConfigModules();
    }
}
