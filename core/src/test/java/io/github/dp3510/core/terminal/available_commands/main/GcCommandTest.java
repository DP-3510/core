package io.github.dp3510.core.terminal.available_commands.main;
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
import io.github.dp3510.core.terminal.Terminal;

public class GcCommandTest {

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
    public void testGcCommandsAreRegistered() {
        Terminal terminal = new Terminal();

        assertTrue(terminal.fetchCommand("$ gc") instanceof GcCommand);
        assertTrue(terminal.fetchCommand("$ gc-collect") instanceof GcCommand);
    }

    @Test
    public void testProcessingInvokesGcAndPrintsHeapSection() {
        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new GcCommand().processing();
            }
        });

        assertTrue(output.contains("=== Garbage collection"));
        assertTrue(output.contains("HEAP_USED_BEFORE"));
        assertTrue(output.contains("HEAP_USED_AFTER"));
        assertTrue(output.contains("HEAP_FREED"));
        assertTrue(output.contains("GC_COLLECTION_COUNT"));
        assertTrue(output.contains("Garbage collection invoked"));
    }
}
