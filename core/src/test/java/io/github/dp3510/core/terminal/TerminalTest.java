package io.github.dp3510.core.terminal;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.interfaces.LxCommandInt;
import org.junit.jupiter.api.Test;

public class TerminalTest {

    @Test
    public void testBuiltInCommandsAreRegistered() {
        Terminal terminal = new Terminal();

        assertNotNull(terminal.fetchCommand("$ help"));
        assertNotNull(terminal.fetchCommand("$ all-stats"));
        assertNotNull(terminal.fetchCommand("$ runtime-stats"));
        assertNotNull(terminal.fetchCommand("$ run-stats"));
    }

    @Test
    public void testPlaceCommandDoesNotReplaceExistingCommand() {
        Terminal terminal = new Terminal();
        LxCommandInt firstCommand = new LxCommandInt() {
            @Override
            public void processing() {

            }
        };
        LxCommandInt secondCommand = new LxCommandInt() {
            @Override
            public void processing() {

            }
        };

        terminal.placeCommand("$ test-command", firstCommand);
        terminal.placeCommand("$ test-command", secondCommand);

        assertSame(firstCommand, terminal.fetchCommand("$ test-command"));
    }

    @Test
    public void testReplaceCommandReplacesExistingCommand() {
        Terminal terminal = new Terminal();
        LxCommandInt firstCommand = new LxCommandInt() {
            @Override
            public void processing() {

            }
        };
        LxCommandInt secondCommand = new LxCommandInt() {
            @Override
            public void processing() {

            }
        };

        terminal.placeCommand("$ test-command", firstCommand);
        terminal.replaceCommand("$ test-command", secondCommand);

        assertSame(secondCommand, terminal.fetchCommand("$ test-command"));
    }
    @Test
    public void testCommandNamesAreNormalized() {
        Terminal terminal = new Terminal();
        LxCommandInt command = new LxCommandInt() {
            @Override
            public void processing() {

            }
        };

        terminal.placeCommand("$ Mixed-Case-Command ", command);

        assertSame(command, terminal.fetchCommand("$ mixed-case-command"));
        assertSame(command, terminal.fetchCommand("$ MIXED-CASE-COMMAND"));
    }

}
