package core.terminal.available_commands.main;
// java
// mvn
// own
import core.interfaces.LxCommandInt;
import core.lifecycle.ShutdownController;

public class TerminateCommand implements LxCommandInt {
    @Override
    public void processing() {
        ShutdownController.shutdown(0);
    }
}