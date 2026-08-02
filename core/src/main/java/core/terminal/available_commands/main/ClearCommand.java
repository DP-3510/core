package core.terminal.available_commands.main;
// java
// mvn
// own
import core.interfaces.LxCommandInt;

public class ClearCommand implements LxCommandInt {
    @Override
    public void processing() {
        System.out.print("\033[H\033[2J");
        System.out.flush();
    }
}
