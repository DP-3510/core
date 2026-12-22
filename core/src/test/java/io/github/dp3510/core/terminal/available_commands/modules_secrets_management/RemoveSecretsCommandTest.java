package io.github.dp3510.core.terminal.available_commands.modules_secrets_management;
// java
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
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
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;

public class RemoveSecretsCommandTest {

    private static final String FIRST_TEST_SECRET_KEY = "TEST_REMOVE_SECRETS_FIRST_KEY";
    private static final String SECOND_TEST_SECRET_KEY = "TEST_REMOVE_SECRETS_SECOND_KEY";

    private Map<String, char[]> originalSecrets;
    private LxSecretStoreInt originalSecretManager;

    @AfterEach
    public void restoreRuntimeState() {
        if (this.originalSecretManager != null && ModuleManager.getSecretManager() == null)
            ModuleManager.addModule(LxSecretStoreInt.class, this.originalSecretManager);

        this.originalSecretManager = null;

        LxSecretStoreInt secretManager = ModuleManager.getSecretManager();
        if (secretManager == null)
            return;

        secretManager.clear();

        if (this.originalSecrets != null) {
            for (Map.Entry<String, char[]> secretEntry : this.originalSecrets.entrySet())
                secretManager.put(secretEntry.getKey(), secretEntry.getValue());
        }
    }

    // SUPPORT
    private String runWithCapturedOutput(
        Runnable commandRun
    ) {
        PrintStream realOut = System.out;
        PrintStream realErr = System.err;
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();

        try {
            System.setOut(new PrintStream(outputCapture));
            System.setErr(new PrintStream(outputCapture));
            commandRun.run();
        }
        finally {
            System.setOut(realOut);
            System.setErr(realErr);
        }

        return outputCapture.toString(StandardCharsets.UTF_8);
    }

    private void snapshotSecrets() {
        LxSecretStoreInt secretManager = ModuleManager.getSecretManager();
        assertNotNull(secretManager);

        this.originalSecrets = new LinkedHashMap<>();
        Set<String> secretKeys = secretManager.keySet();
        for (String secretKey : secretKeys)
            this.originalSecrets.put(secretKey, secretManager.get(secretKey).getData());
    }

    // TESTS
    @Test
    public void testRemoveSecretsCommandIsRegistered() {
        TerminalModule terminal = new TerminalModule();

        assertTrue(terminal.fetchCommand("$ rm-sec") instanceof RemoveSecretsCommand);
    }

    @Test
    public void testProcessingRemovesAllSecretsAndPrintsSection() {
        snapshotSecrets();

        LxSecretStoreInt secretManager = ModuleManager.getSecretManager();
        secretManager.put(FIRST_TEST_SECRET_KEY, "first-test-secret".toCharArray());
        secretManager.put(SECOND_TEST_SECRET_KEY, "second-test-secret".toCharArray());

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new RemoveSecretsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains("=== Remove secrets"));
        assertTrue(output.contains("ACTION"));
        assertTrue(output.contains("Removed all secrets from secret manager."));
        // secret key names are redacted by Output because the row names are sensitive
        assertEquals(0, secretManager.keySet().size());
    }

    @Test
    public void testProcessingFailsGracefullyWhenSecretManagerIsNotBuilt() {
        this.originalSecretManager = ModuleManager.getSecretManager();
        ModuleManager.removeModule(LxSecretStoreInt.class);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new RemoveSecretsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertFalse(output.contains("=== Remove secrets"));
        assertFalse(output.contains("Exception while processing"));
        assertTrue(output.contains("SECRET_MANAGER module is null"));
    }

    @Test
    public void testCommandContractDeclaresNonInteractiveDocs() {
        RemoveSecretsCommand command = new RemoveSecretsCommand();

        assertFalse(command.fetchInteractiveInput());

        TerminalCommandDocs docs = command.fetchCommandDocs();
        assertNotNull(docs);
        assertEquals("Modules & secrets management", docs.fetchGroup());
        assertEquals("removes secrets from the secret manager.", docs.fetchShortDescription());
        assertTrue(docs.fetchArgs().isEmpty());
    }
}
