package io.github.dp3510.core.terminal.available_commands.main;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.LxCommandInt;
import io.github.dp3510.core.lifecycle.ShutdownController;

public class TerminateCommand implements LxCommandInt {
    @Override
    public void processing() {
        ShutdownController.shutdown(0);
    }
}