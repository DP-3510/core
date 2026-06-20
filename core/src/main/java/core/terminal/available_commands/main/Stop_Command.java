package core.terminal.available_commands.main;
// own
import core.interfaces.Command_Int;
import core.configs.Main_Configurations;

public class Stop_Command implements Command_Int {
    @Override
    public void processing() {
        Main_Configurations.IS_APP_ACTIVE = false;
    }
}
