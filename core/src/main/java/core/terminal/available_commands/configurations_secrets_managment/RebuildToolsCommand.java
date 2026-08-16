package core.terminal.available_commands.configurations_secrets_managment;
import core.builders.ModuleBuilderController;
// java
// mvn
// own
import core.interfaces.LxCommandInt;

public class RebuildToolsCommand implements LxCommandInt {
    @Override
    public void processing() {
        new ModuleBuilderController().buildBasicTools();   
        new ModuleBuilderController().buildHttpClients();
    }
}
