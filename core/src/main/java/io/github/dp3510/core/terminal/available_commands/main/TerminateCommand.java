package io.github.dp3510.core.terminal.available_commands.main;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxNonInteractiveCommandInt;
import io.github.dp3510.core.lifecycle.ShutdownControllerModule;

public class TerminateCommand implements LxNonInteractiveCommandInt {
    @Override
    public void processing() {
        // $ terminate is the explicit intentional-terminate path: it
        // routes through the named bypass so survivable-mode flags can
        // never suppress it (core-survivable-liveness)
        ShutdownControllerModule.terminate();
    }
}