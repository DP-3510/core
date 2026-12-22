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
import io.github.dp3510.core.TestSupport;
// sdk
// own
import io.github.dp3510.core.modules.DebuggingModule;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.debugging.FileLoggingControllerModule;

public class DebuggingStatusCommandTest {

    private final DebuggingModule originalDebuggingModule = ModuleManager.getDebuggingModule();
    private final FileLoggingModule originalFileLoggingModule = ModuleManager.getFileLoggingModule();
    private final FileLoggingControllerModule originalFileLoggingControllerModule = ModuleManager.getFileLoggingControllerModule();

    @AfterEach
    public void restoreRuntimeState() {
        ModuleManager.setDebuggingModule(this.originalDebuggingModule);
        ModuleManager.setFileLoggingModule(this.originalFileLoggingModule);
        ModuleManager.setFileLoggingControllerModule(this.originalFileLoggingControllerModule);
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
        DebuggingStatusCommand command = new DebuggingStatusCommand();

        assertFalse(command.fetchInteractiveInput());
        assertNotNull(command.fetchCommandDocs());
        assertEquals("outputs debugging modules.", command.fetchCommandDocs().fetchShortDescription());
        assertEquals("Status", command.fetchCommandDocs().fetchGroup());
        assertTrue(command.fetchCommandDocs().fetchArgs().isEmpty());
    }

    @Test
    public void testDebuggingStatsCommandsAreRegistered() {
        TerminalModule terminal = new TerminalModule();

        assertNull(terminal.fetchCommand("$ debugging-stats"));
        assertTrue(terminal.fetchCommand("$ dbg-stats") instanceof DebuggingStatusCommand);
    }

    @Test
    public void testProcessingPrintsDebuggingModulesSection() {
        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new DebuggingStatusCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains("=== Debugging modules"));
        assertTrue(output.contains("DEBUGGING_MODULE_TOGGLE_TIME_HOURS"));
        assertTrue(output.contains("Console output"));
        assertTrue(output.contains("File logging"));
        assertTrue(output.contains("FILE_LOGGING_ENABLED"));
    }

    @Test
    public void testProcessingPrintsLoadedModulesSection() {
        ModuleManager.setDebuggingModule(TestSupport.allOutputEnabledModule());
        ModuleManager.setFileLoggingModule(new FileLoggingModule());

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new DebuggingStatusCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains("=== Debugging modules"));
        assertTrue(output.contains("DEBUGGING_MODULE_INFO_OUT_PUT"));
        assertTrue(output.contains("FILE_LOGGING"));
    }

    @Test
    public void testProcessingPrintsMissingRowWhenDebuggingModuleIsNotBuilt() {
        // removeModule is used because setDebuggingModule(null) cannot log its own result without the module
        ModuleManager.removeModule(DebuggingModule.class);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new DebuggingStatusCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains("=== Debugging modules"));
        assertTrue(output.contains("DEBUGGING_MODULE"));
    }

    @Test
    public void testProcessingPrintsMissingRowWhenFileLoggingModuleIsNotBuilt() {
        ModuleManager.setFileLoggingModule(null);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new DebuggingStatusCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains("=== Debugging modules"));
        assertTrue(output.contains("FILE_LOGGING_MODULE"));
    }
}
