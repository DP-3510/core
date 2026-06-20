package core.terminal.available_commands.main;
// java
// spring
// own
import core.interfaces.Command_Int;

public class Exit_Command implements Command_Int {
    @Override
    public void processing() {
        System.exit(0);
    }
}
