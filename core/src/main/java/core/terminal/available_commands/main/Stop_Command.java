package core.terminal.available_commands.main;
import core.configs.Main_Configurations;
// own
import core.interfaces.Command_Int;

public class Stop_Command implements Command_Int {
    @Override
    public void processing() {
        Main_Configurations.IS_APP_ACTIVE = false;
    }
}
