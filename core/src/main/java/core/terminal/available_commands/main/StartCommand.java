package core.terminal.available_commands.main;
// java
// mvn
// own
import core.interfaces.LxCommandInt;
import core.main.ModuleManager;
import core.configs.MainConfigurations;

public class StartCommand implements LxCommandInt {
    @Override
    public void processing() {
        MainConfigurations mainConfigurations = ModuleManager.getMainConfigurations();
        mainConfigurations.IS_APP_ACTIVE = true;
    }
}
