package io.github.dp3510.core.terminal.available_commands.main;
// java
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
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
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.terminal.tools.ConsoleControllerModule;

public class ClearCommandTest {

    private static final String ANSI_CLEAR_SEQUENCE = "\u001B[H\u001B[2J\u001B[3J";

    private final TerminalModule originalTerminal = ModuleManager.fetchTerminal();

    @AfterEach
    public void restoreRuntimeState() {
        if (this.originalTerminal != null)
            ModuleManager.setTerminal(this.originalTerminal);
        else
            TestSupport.uninstallFixedRootModule(TerminalModule.class, ModuleManagerModule.TERMINAL_KEY);
    }

    // SUPPORT
    private String runWithCapturedOutput(
        Runnable commandRun
    ) {
        PrintStream realOut = System.out;
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();

        try {
            System.setOut(new PrintStream(outputCapture));
            commandRun.run();
        }
        finally {
            System.setOut(realOut);
        }

        return outputCapture.toString(StandardCharsets.UTF_8);
    }

    private void uninstallTerminal() {
        TestSupport.uninstallFixedRootModule(TerminalModule.class, ModuleManagerModule.TERMINAL_KEY);
    }

    // TESTS
    @Test
    public void testProcessingWithoutTerminalFallsBackToAnsiSequence() {
        uninstallTerminal();

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new ClearCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        // stream-level-only clear: the ANSI sequence is written to
        // System.out directly when no console controller is available
        assertTrue(output.contains(ANSI_CLEAR_SEQUENCE));
    }

    @Test
    public void testProcessingWithTerminalButNoConsoleControllerFallsBackToAnsiSequence() {
        TerminalModule terminal = new TerminalModule();
        ModuleManager.setTerminal(terminal);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new ClearCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertNull(terminal.fetchConsoleController());
        assertTrue(output.contains(ANSI_CLEAR_SEQUENCE));
    }

    @Test
    public void testProcessingDelegatesToConsoleControllerClear() {
        ByteArrayOutputStream consoleCapture = new ByteArrayOutputStream();
        ConsoleControllerModule consoleController = new ConsoleControllerModule(
            new PrintStream(consoleCapture),
            new PrintStream(consoleCapture),
            new ByteArrayInputStream(new byte[0])
        );

        TerminalModule terminal = new TerminalModule();
        TestSupport.installConsoleController(terminal, consoleController);
        ModuleManager.setTerminal(terminal);

        runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new ClearCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        // the enhanced-console path writes the clear sequence into the
        // console controller's own output stream, not System.out
        assertTrue(consoleCapture.toString(StandardCharsets.UTF_8).contains(ANSI_CLEAR_SEQUENCE));
    }

    @Test
    public void testProcessingDoesNotPropagateConsoleControllerFailure() {
        TerminalModule terminal = new TerminalModule() {
            @Override
            public ConsoleControllerModule fetchConsoleController() {
                throw new RuntimeException("Injected console controller failure.");
            }
        };
        ModuleManager.setTerminal(terminal);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new ClearCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        // the delegate failure is caught and logged; the ANSI fallback is
        // skipped because the exception aborts the try block
        assertFalse(output.contains(ANSI_CLEAR_SEQUENCE));
    }

    @Test
    public void testCommandContractDeclaresMainDocs() {
        ClearCommand command = new ClearCommand();

        assertFalse(command.fetchInteractiveInput());
        assertNotNull(command.fetchCommandDocs());
        assertEquals("clears terminal.", command.fetchCommandDocs().fetchShortDescription());
        assertEquals("Main", command.fetchCommandDocs().fetchGroup());
        assertTrue(command.fetchCommandDocs().fetchArgs().isEmpty());
    }
}
