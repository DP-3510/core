package core.terminal.available_commands.main;
// own
import core.interfaces.Command_Int;

public class Exit_Command implements Command_Int {
    @Override
    public void processing() {
        System.exit(0);
    }
}
