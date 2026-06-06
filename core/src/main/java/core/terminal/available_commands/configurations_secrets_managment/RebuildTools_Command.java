package core.terminal.available_commands.configurations_secrets_managment;
// own
import core.interfaces.Command_Int;
import core.tools.Main_Tools;

public class RebuildTools_Command implements Command_Int {
    @Override
    public void processing() {
        Main_Tools.tryTobuildBasicTools();
        Main_Tools.tryToBuildHttpClients();
    }
}
