package core.terminal.available_commands.main;
// java
// mvn
// own
import core.interfaces.LxCommandInt;

public class TerminateCommand implements LxCommandInt {
    @Override
    public void processing() {
        System.exit(0);
    }
}