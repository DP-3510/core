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
import io.github.dp3510.core.configs.MainConfigurations;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.terminal.Terminal;

public class MainStatusCommandTest {

    private final MainConfigurations originalMainConfigurations = ModuleManager.getMainConfigurations();

    @AfterEach
    public void restoreRuntimeState() {
        ModuleManager.setMainConfigurations(this.originalMainConfigurations);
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
    public void testMainStatsCommandsAreRegistered() {
        Terminal terminal = new Terminal();

        assertTrue(terminal.fetchCommand("$ main-stats") instanceof MainStatusCommand);
        assertTrue(terminal.fetchCommand("$ stats") instanceof MainStatusCommand);
    }

    @Test
    public void testProcessingPrintsMainConfigurationsSection() {
        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new MainStatusCommand().processing();
            }
        });

        assertTrue(output.contains("=== Main configurations"));
        assertTrue(output.contains("CORE_VERSION"));
        assertTrue(output.contains("CORE_STATE"));
        assertTrue(output.contains("Module integration"));
        assertTrue(output.contains("Application"));
    }

    @Test
    public void testProcessingPrintsMissingRowWhenConfigurationsAreNotBuilt() {
        ModuleManager.setMainConfigurations(null);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new MainStatusCommand().processing();
            }
        });

        assertTrue(output.contains("=== Main configurations"));
        assertTrue(output.contains("MAIN_CONFIGURATIONS"));
    }
}
