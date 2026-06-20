package core.terminal.available_commands.main;
// java
// spring
// own
import core.interfaces.Command_Int;
import core.configs.Main_Configurations;

public class Start_Command implements Command_Int {
    @Override
    public void processing() {
        Main_Configurations.IS_APP_ACTIVE = true;
    }
}
