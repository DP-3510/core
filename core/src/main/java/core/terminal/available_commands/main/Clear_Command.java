package core.terminal.available_commands.main;
// own
import core.interfaces.Command_Int;

public class Clear_Command implements Command_Int {
    @Override
    public void processing() {
        System.out.print("\033[H\033[2J");
        System.out.flush();
    }
}
