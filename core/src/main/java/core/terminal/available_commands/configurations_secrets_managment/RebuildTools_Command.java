package core.terminal.available_commands.configurations_secrets_managment;
// java
// spring
// own
import core.interfaces.Command_Int;
import core.tools.Main_Tool;

public class RebuildTools_Command implements Command_Int {
    @Override
    public void processing() {
        Main_Tool.tryToBuildHttpClients();
    }
}
