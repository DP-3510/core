package core.terminal.available_commands.configurations_secrets_managment;
// java
// mvn
// own
import core.interfaces.LxCommandInt;
import core.module_builders.ModuleBuilderController;

public class LoadConfigurationsCommand implements LxCommandInt {
    @Override
    public void processing() {
        ModuleBuilderController moduleBuilderController = new ModuleBuilderController();
        
        moduleBuilderController.builBasicConfigModules();
        moduleBuilderController.buildAdditionalConfigModules();
    }
}
