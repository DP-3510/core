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
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.environment.LxSecretStoreInt;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;

public class AllSecretsStatusCommandTest {

    private static final String TEST_SECRET_KEY = "TEST_ALL_SECRETS_STATUS_KEY";

    private LxSecretStoreInt originalSecretManager;

    @AfterEach
    public void restoreRuntimeState() {
        if (this.originalSecretManager != null && ModuleManager.getSecretManager() == null)
            ModuleManager.addModule(LxSecretStoreInt.class, this.originalSecretManager);

        this.originalSecretManager = null;

        LxSecretStoreInt secretManager = ModuleManager.getSecretManager();
        if (secretManager != null)
            secretManager.remove(TEST_SECRET_KEY);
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
        AllSecretsStatusCommand command = new AllSecretsStatusCommand();

        assertFalse(command.fetchInteractiveInput());
        assertNotNull(command.fetchCommandDocs());
        assertEquals("outputs secrets status.", command.fetchCommandDocs().fetchShortDescription());
        assertEquals("Status", command.fetchCommandDocs().fetchGroup());
        assertTrue(command.fetchCommandDocs().fetchArgs().isEmpty());
    }

    @Test
    public void testSecretsStatsCommandsAreRegistered() {
        TerminalModule terminal = new TerminalModule();

        assertTrue(terminal.fetchCommand("$ sec-stats") instanceof AllSecretsStatusCommand);
        assertNull(terminal.fetchCommand("$ allsec-stats"));
    }

    @Test
    public void testProcessingPrintsLoadedSecretsSection() {
        LxSecretStoreInt secretManager = ModuleManager.getSecretManager();
        assertNotNull(secretManager);

        secretManager.put(TEST_SECRET_KEY, "test-secret-value".toCharArray());

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new AllSecretsStatusCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains("=== Loaded secrets"));
        assertTrue(output.contains("TOTAL_ELEMENTS"));
        // secret key names are redacted by Output because the row name is sensitive
        assertTrue(output.contains("SECRET_KEYS"));
    }

    @Test
    public void testProcessingPrintsMissingRowWhenSecretManagerIsNotBuilt() {
        this.originalSecretManager = ModuleManager.getSecretManager();
        ModuleManager.removeModule(LxSecretStoreInt.class);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new AllSecretsStatusCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains("=== Loaded secrets"));
        assertTrue(output.contains("SECRET_MANAGER"));
    }
}
