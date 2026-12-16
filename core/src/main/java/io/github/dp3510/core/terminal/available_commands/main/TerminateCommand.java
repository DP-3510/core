package io.github.dp3510.core.terminal.available_commands.main;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxNonInteractiveCommandInt;
import io.github.dp3510.core.lifecycle.ShutdownControllerModule;

public class TerminateCommand implements LxNonInteractiveCommandInt {
    @Override
    public void processing() {
        ShutdownControllerModule.shutdown(0);
    }
}