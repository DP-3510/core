package io.github.dp3510.core.terminal.available_commands.status;
// java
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
import io.github.dp3510.core.modules.MainModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;

public class MainStatusCommandTest {

    private final MainModule originalMainModule = ModuleManager.getMainModule();

    @AfterEach
    public void restoreRuntimeState() {
        ModuleManager.setMainModule(this.originalMainModule);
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

    // TESTS
    @Test
    public void testCommandContractDeclaresNonInteractiveDocs() {
        MainStatusCommand command = new MainStatusCommand();

        assertFalse(command.fetchInteractiveInput());
        assertNotNull(command.fetchCommandDocs());
        assertEquals("outputs main modules.", command.fetchCommandDocs().fetchShortDescription());
        assertEquals("Status", command.fetchCommandDocs().fetchGroup());
        assertTrue(command.fetchCommandDocs().fetchArgs().isEmpty());
    }

    @Test
    public void testMainStatsCommandsAreRegistered() {
        TerminalModule terminal = new TerminalModule();

        assertTrue(terminal.fetchCommand("$ main-stats") instanceof MainStatusCommand);
        assertNull(terminal.fetchCommand("$ stats"));
    }

    @Test
    public void testProcessingPrintsMainModulesSection() {
        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new MainStatusCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains("=== Main modules"));
        assertTrue(output.contains("CORE_VERSION"));
        assertTrue(output.contains("CORE_STATE"));
        assertTrue(output.contains("Module integration"));
        assertTrue(output.contains("Application"));
    }

    @Test
    public void testProcessingPrintsMissingRowWhenModulesAreNotBuilt() {
        ModuleManager.setMainModule(null);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new MainStatusCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains("=== Main modules"));
        assertTrue(output.contains("MAIN_MODULE"));
    }
}
