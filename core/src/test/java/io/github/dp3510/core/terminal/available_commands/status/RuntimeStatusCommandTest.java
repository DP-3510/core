package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// core
// sdk
// own
import io.github.dp3510.core.terminal.TerminalModule;

public class RuntimeStatusCommandTest {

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
    public void testRuntimeStatsCommandIsRegistered() {
        TerminalModule terminal = new TerminalModule();

        assertTrue(terminal.fetchCommand("$ rtm-stats") instanceof RuntimeStatusCommand);
    }

    @Test
    public void testProcessingPrintsCoreRuntimeStatusSection() {
        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new RuntimeStatusCommand().processing();
            }
        });

        assertTrue(output.contains("=== Core runtime status"));
        assertTrue(output.contains("CORE_VERSION"));
        assertTrue(output.contains("CREATED_AT"));
        assertTrue(output.contains("Module integration"));
        assertTrue(output.contains("Modules"));
        assertTrue(output.contains("Secrets"));
    }
}
