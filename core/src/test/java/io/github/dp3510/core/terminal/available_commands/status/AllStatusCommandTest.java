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
import io.github.dp3510.core.TestSupport;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;

public class AllStatusCommandTest {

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

        // layer-colored-output: section/table titles carry layer SGR —
        // assertions run on the ANSI-stripped text (s07 precedent)
        return TestSupport.stripAnsiSequences(
            outputCapture.toString(StandardCharsets.UTF_8));
    }

    // TESTS
    @Test
    public void testCommandContractDeclaresNonInteractiveDocs() {
        AllStatusCommand command = new AllStatusCommand();

        assertFalse(command.fetchInteractiveInput());
        assertNotNull(command.fetchCommandDocs());
        assertEquals("outputs all modules.", command.fetchCommandDocs().fetchShortDescription());
        assertEquals("Status", command.fetchCommandDocs().fetchGroup());
        assertTrue(command.fetchCommandDocs().fetchArgs().isEmpty());
    }

    @Test
    public void testAllStatsCommandIsRegistered() {
        TerminalModule terminal = new TerminalModule();

        assertTrue(terminal.fetchCommand("$ all-stats") instanceof AllStatusCommand);
    }

    @Test
    public void testProcessingPrintsAllStatusSections() {
        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new AllStatusCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains("=== Main modules"));
        assertTrue(output.contains("=== Core runtime status"));
        assertTrue(output.contains("=== Debugging modules"));
        assertTrue(output.contains("=== Network modules"));
        assertTrue(output.contains("=== Vault modules"));
        assertTrue(output.contains("=== Clients modules"));
        assertTrue(output.contains("=== Loaded secrets"));
        assertTrue(output.contains("=== Additional modules"));
        assertTrue(output.contains("=== Performance"));
    }
}
