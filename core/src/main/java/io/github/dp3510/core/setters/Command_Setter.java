package io.github.dp3510.core.setters;
// java
// mvn
// own
import io.github.dp3510.core.terminal.Terminal;

@Deprecated(since = "1.4.5", forRemoval = true)
public class Command_Setter extends CommandSetter {

    public Command_Setter() {
        super();
    }

    @Override
    public void setBuildInCommands(
        Terminal terminal
    ) {
        super.setBuildInCommands(terminal);
    }
}
