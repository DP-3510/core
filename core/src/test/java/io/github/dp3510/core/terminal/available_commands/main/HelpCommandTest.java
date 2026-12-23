package io.github.dp3510.core.terminal.available_commands.main;
// java
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// core
// sdk
// own
import io.github.dp3510.core.TestSupport;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.ModuleManagerModule;
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandArgSpec;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class HelpCommandTest {

    private final TerminalModule originalTerminal = ModuleManager.fetchTerminal();

    @AfterEach
    public void restoreRuntimeState() {
        if (this.originalTerminal != null)
            ModuleManager.setTerminal(this.originalTerminal);
        else
            TestSupport.uninstallFixedRootModule(TerminalModule.class, ModuleManagerModule.TERMINAL_KEY);
    }

    // SUPPORT
    private String captureListingOutput(
        TerminalCommandInvocation invocation
    ) {
        PrintStream realOut = System.out;
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();

        try {
            System.setOut(new PrintStream(outputCapture));
            new HelpCommand().processing(invocation);
        }
        finally {
            System.setOut(realOut);
        }

        return outputCapture.toString(StandardCharsets.UTF_8);
    }

    private TerminalCommandInvocation invocationWithArgs(
        Map<String, String> arguments
    ) {
        return new TerminalCommandInvocation(
            "test-invocation",
            "help",
            arguments,
            true,
            "$ help"
        );
    }

    // TESTS
    @Test
    public void testHelpListsEveryRegisteredCommand() {
        TerminalModule terminal = new TerminalModule();
        ModuleManager.setTerminal(terminal);

        // a test-registered upper-layer command must appear automatically
        // (registry-driven listing, spec §4)
        terminal.placeCommand("$ fake-app-command", new LxCommandInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                TerminalCommandInvocation invocation
            ) {
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Done.", true);
            }

            @Override
            public TerminalCommandDocs fetchCommandDocs() {
                return TerminalCommandDocs.of(
                    "Application",
                    "fake upper-layer command for the help listing test.",
                    null, null, null, null);
            }
        });

        String commandText = captureListingOutput(TerminalCommandInvocation.EMPTY);

        assertNotNull(commandText);
        String[] registeredCommands = {
            "help", "clear", "gc", "start", "stop", "interrupt", "terminate",
            "all-stats", "main-stats", "rtm-stats", "dbg-stats", "ntw-stats",
            "vlt-stats", "cli-stats", "sec-stats", "prf-stats",
            "mod-stats", "log-sessions", "log-audit", "exe-stats", "exe-status",
            "env", "env-var", "env-edit", "rb-tools", "rb-modules",
            "ld-ntw-sec", "rm-sec", "fake-app-command"
        };

        for (int i = 0; i < registeredCommands.length; i++) {
            assertTrue(commandText.contains("[$ " + registeredCommands[i] + "]"),
                "Help text misses command [" + registeredCommands[i] + "].");
        }

        // group headers and the fake command's docs group/description
        assertTrue(commandText.contains("Main"));
        assertTrue(commandText.contains("Status"));
        assertTrue(commandText.contains("Modules & secrets management"));
        assertTrue(commandText.contains("Application"));
        assertTrue(commandText.contains("fake upper-layer command for the help listing test."));
    }

    @Test
    public void testHelpWithCommandArgumentRendersFullDocs() {
        TerminalModule terminal = new TerminalModule();
        ModuleManager.setTerminal(terminal);

        Map<String, String> arguments = new LinkedHashMap<>();
        arguments.put("command", "env-var");

        String commandText = captureListingOutput(invocationWithArgs(arguments));

        // rendered through the shared CommandDocsFormatterModule —
        // same output shape as the "--help" meta flag
        assertTrue(commandText.contains("=== env-var ==="));
        assertTrue(commandText.contains("Usage: $ env-var"));
        assertTrue(commandText.contains("inspects one environment variable in detail."));
    }

    @Test
    public void testHelpWithUnknownCommandReportsError() {
        TerminalModule terminal = new TerminalModule();
        ModuleManager.setTerminal(terminal);

        Map<String, String> arguments = new LinkedHashMap<>();
        arguments.put("command", "no-such-command");

        ProcessingResult<Boolean> result =
            new HelpCommand().processing(invocationWithArgs(arguments));

        assertNotNull(result);
        assertFalse(result.getSuccess());
    }

    @Test
    public void testFetchCommandDocsDeclaresMainGroupAndCommandArg() {
        TerminalCommandDocs docs = new HelpCommand().fetchCommandDocs();

        assertNotNull(docs);
        assertEquals("Main", docs.fetchGroup());
        assertEquals("outputs all available commands.", docs.fetchShortDescription());
        assertEquals(1, docs.fetchArgs().size());

        TerminalCommandArgSpec arg = docs.fetchArgs().get(0);
        assertEquals("command", arg.fetchName());
        assertTrue(arg.fetchPositional());
        assertFalse(arg.fetchRequired());
    }

    @Test
    public void testAllMainCommandsExplicitlyDisableInteractiveInput() {
        LxCommandInt[] commands = {
            new HelpCommand(),
            new ClearCommand(),
            new GcCommand(),
            new StartCommand(),
            new StopCommand(),
            new InterruptCommand(null),
            new TerminateCommand()
        };

        for (int i = 0; i < commands.length; i++) {
            assertFalse(commands[i].fetchInteractiveInput(),
                commands[i].getClass().getSimpleName()
                    + " must explicitly override fetchInteractiveInput() to false.");
        }
    }
}
