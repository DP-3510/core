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
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.terminal.Terminal;

public class AdditionalModulesStatsCommandTest {

    private static final String TEST_ADDITIONAL_MODULE_KEY = "test-additional-modules-stats";

    @AfterEach
    public void restoreRuntimeState() {
        ModuleManager.removeAdditionalModule(TEST_ADDITIONAL_MODULE_KEY);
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
    public void testModulesStatsCommandsAreRegistered() {
        Terminal terminal = new Terminal();

        assertTrue(terminal.fetchCommand("$ modules-stats") instanceof AdditionalModulesStatsCommand);
        assertTrue(terminal.fetchCommand("$ add-modules-stats") instanceof AdditionalModulesStatsCommand);
    }

    @Test
    public void testProcessingPrintsAdditionalModulesSection() {
        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new AdditionalModulesStatsCommand().processing();
            }
        });

        assertTrue(output.contains("=== Additional modules"));
        assertTrue(output.contains("TOTAL_ELEMENTS"));
        assertTrue(output.contains("TOTAL_TYPED_ELEMENTS"));
        assertTrue(output.contains("Additional modules"));
        assertTrue(output.contains("Typed modules"));
    }

    @Test
    public void testProcessingListsRegisteredAdditionalModule() {
        ModuleManager.addAdditionalModule(TEST_ADDITIONAL_MODULE_KEY, "test-module-value");

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new AdditionalModulesStatsCommand().processing();
            }
        });

        assertTrue(output.contains("=== Additional modules"));
        assertTrue(output.contains(TEST_ADDITIONAL_MODULE_KEY));
    }
}
