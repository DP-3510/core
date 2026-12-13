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
import io.github.dp3510.core.configs.DebuggingConfigurations;
import io.github.dp3510.core.configs.FileLoggingConfigurations;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.terminal.Terminal;
import io.github.dp3510.core.tools.debugging.FileLoggingController;

public class DebuggingStatusCommandTest {

    private final DebuggingConfigurations originalDebuggingConfigurations = ModuleManager.getDebuggingConfigurations();
    private final FileLoggingConfigurations originalFileLoggingConfigurations = ModuleManager.getFileLoggingConfigurations();
    private final FileLoggingController originalFileLoggingController = ModuleManager.getFileLoggingController();

    @AfterEach
    public void restoreRuntimeState() {
        ModuleManager.setDebuggingConfigurations(this.originalDebuggingConfigurations);
        ModuleManager.setFileLoggingConfigurations(this.originalFileLoggingConfigurations);
        ModuleManager.setFileLoggingController(this.originalFileLoggingController);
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
    public void testDebuggingStatsCommandsAreRegistered() {
        Terminal terminal = new Terminal();

        assertTrue(terminal.fetchCommand("$ debugging-stats") instanceof DebuggingStatusCommand);
        assertTrue(terminal.fetchCommand("$ dbg-stats") instanceof DebuggingStatusCommand);
    }

    @Test
    public void testProcessingPrintsDebuggingConfigurationsSection() {
        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new DebuggingStatusCommand().processing();
            }
        });

        assertTrue(output.contains("=== Debugging configurations"));
        assertTrue(output.contains("TOGGLE_TIME_HOURS"));
        assertTrue(output.contains("Console output"));
        assertTrue(output.contains("File logging"));
        assertTrue(output.contains("FILE_LOGGING_ENABLED"));
    }

    @Test
    public void testProcessingPrintsLoadedConfigurationsSection() {
        ModuleManager.setDebuggingConfigurations(TestSupport.allOutputEnabledConfigurations());
        ModuleManager.setFileLoggingConfigurations(new FileLoggingConfigurations());

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new DebuggingStatusCommand().processing();
            }
        });

        assertTrue(output.contains("=== Debugging configurations"));
        assertTrue(output.contains("INFO_OUT_PUT"));
        assertTrue(output.contains("FILE_LOGGING"));
    }

    @Test
    public void testProcessingPrintsMissingRowWhenDebuggingConfigurationsAreNotBuilt() {
        // removeModule is used because setDebuggingConfigurations(null) cannot log its own result without the module
        ModuleManager.removeModule(DebuggingConfigurations.class);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new DebuggingStatusCommand().processing();
            }
        });

        assertTrue(output.contains("=== Debugging configurations"));
        assertTrue(output.contains("DEBUGGING_CONFIGURATIONS"));
    }

    @Test
    public void testProcessingPrintsMissingRowWhenFileLoggingConfigurationsAreNotBuilt() {
        ModuleManager.setFileLoggingConfigurations(null);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new DebuggingStatusCommand().processing();
            }
        });

        assertTrue(output.contains("=== Debugging configurations"));
        assertTrue(output.contains("FILE_LOGGING_CONFIGURATIONS"));
    }
}
