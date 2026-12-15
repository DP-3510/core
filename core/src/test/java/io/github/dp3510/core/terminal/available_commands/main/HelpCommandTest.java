package io.github.dp3510.core.terminal.available_commands.main;
// java
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// core
// sdk
// own

public class HelpCommandTest {

    // TESTS
    @Test
    public void testHelpTextListsEveryRegisteredCommand() {
        String[] registeredCommands = {
            "$ help", "$ clear", "$ gc", "$ start", "$ stop", "$ interrupt", "$ terminate",
            "$ all-stats", "$ main-stats", "$ rtm-stats", "$ dbg-stats", "$ ntw-stats",
            "$ vlt-stats", "$ cli-stats", "$ sec-stats", "$ allsec-stats", "$ prf-stats",
            "$ mod-stats", "$ log-sessions", "$ log-audit", "$ exe-stats", "$ exe-status",
            "$ env", "$ env-var", "$ env-edit", "$ rb-tools", "$ rb-modules",
            "$ ld-ntw-sec", "$ rm-sec"
        };

        String commandText = new HelpCommand().fetchCommandText();

        assertNotNull(commandText);
        for (int i = 0; i < registeredCommands.length; i++) {
            assertTrue(commandText.contains("[" + registeredCommands[i] + "]"),
                "Help text misses command [" + registeredCommands[i] + "].");
        }
    }
}
