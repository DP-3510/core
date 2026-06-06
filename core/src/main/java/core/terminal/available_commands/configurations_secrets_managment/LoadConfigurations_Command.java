package core.terminal.available_commands.configurations_secrets_managment;
// own
import core.interfaces.Command_Int;
import core.loaders.DataLoadController;

public class LoadConfigurations_Command implements Command_Int {
    @Override
    public void processing() {
        DataLoadController.tryLoadEnvConfigurations();
    }
}
