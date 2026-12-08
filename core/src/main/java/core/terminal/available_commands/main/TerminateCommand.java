package core.terminal.available_commands.main;
// java
// mvn
// own
import core.interfaces.LxNonInteractiveCommandInt;
import core.lifecycle.ShutdownController;

public class TerminateCommand implements LxNonInteractiveCommandInt {
    @Override
    public void processing() {
        ShutdownController.shutdown(0);
    }
}