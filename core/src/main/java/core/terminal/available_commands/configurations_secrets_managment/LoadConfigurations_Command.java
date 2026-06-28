package core.terminal.available_commands.configurations_secrets_managment;
// java
// spring
// own
import core.interfaces.Command_Int;
import core.loaders.DataLoadController;
import core.tools.Main_Tool;

public class LoadConfigurations_Command implements Command_Int {
    @Override
    public void processing() {
        DataLoadController.tryLoadEnvConfigurations();
        Main_Tool.tryToBuildHttpClients();
    }
}
