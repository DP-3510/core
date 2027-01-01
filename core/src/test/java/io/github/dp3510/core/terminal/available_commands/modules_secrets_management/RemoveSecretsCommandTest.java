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
import io.github.dp3510.core.interfaces.secrets.LxSecretStoreInt;
import io.github.dp3510.core.modules.TerminalConfigurationsModule;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class RemoveSecretsCommandTest {

    private static final String FIRST_TEST_SECRET_KEY = "TEST_REMOVE_SECRETS_FIRST_KEY";
    private static final String SECOND_TEST_SECRET_KEY = "TEST_REMOVE_SECRETS_SECOND_KEY";

    private ProcessingResult<Boolean> lastResult;
    private Map<String, char[]> originalSecrets;
    private LxSecretStoreInt originalSecretManager;
    private final TerminalConfigurationsModule originalTerminalConfigurations =
        ModuleManager.getModule(TerminalConfigurationsModule.class);

    @AfterEach
    public void restoreRuntimeState() {
        // typed addModule is putIfAbsent and typed replaceModule is
        // update-only, so a faithful restore is remove-then-add
        ModuleManager.removeModule(TerminalConfigurationsModule.class);

        if (this.originalTerminalConfigurations != null)
            ModuleManager.addModule(TerminalConfigurationsModule.class, this.originalTerminalConfigurations);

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

    private void installConfigurationsModule(
        TerminalConfigurationsModule module
    ) {
        ModuleManager.removeModule(TerminalConfigurationsModule.class);
        ModuleManager.addModule(TerminalConfigurationsModule.class, module);
    }

    // the expected decorated header for the section title — the layer
    // overload styles the title through LayerOutput.applyStyle, which
    // stays honest under any TERMINAL_OUTPUT_* config (plain text when
    // styling is disabled)
    private String styledHeader(
        String title
    ) {
        return "=== " + LayerOutput.applyStyle(
            LayerOutput.resolveCommand(new RemoveSecretsCommand()), title);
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

        assertTrue(output.contains(styledHeader("Remove secrets")));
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
                lastResult = new RemoveSecretsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertFalse(output.contains("=== Remove secrets"));
        assertFalse(output.contains("Exception while processing"));
        // the failure MESSAGE is a ProcessingResult log line — it
        // travels the (async) console log channel, not
        // printCommandOutput, so the honest assertion is on the result
        // payload rather than the captured stream
        assertNotNull(this.lastResult);
        assertFalse(this.lastResult.getSuccess());
        assertTrue(this.lastResult.getMessage().contains("SECRET_MANAGER module is null"));
    }

    @Test
    public void testCommandContractDeclaresNonInteractiveDocs() {
        RemoveSecretsCommand command = new RemoveSecretsCommand();

        assertFalse(command.fetchInteractiveInput());

        TerminalCommandDocs docs = command.fetchCommandDocs();
        assertNotNull(docs);
        assertEquals("Secrets", docs.fetchGroup());
        assertEquals("removes secrets from the secret manager.", docs.fetchShortDescription());
        assertTrue(docs.fetchArgs().isEmpty());
    }

    // TESTS — layer-colored-output s12: the "Remove secrets" section
    // title goes through the layer overload with LayerOutput.resolveCommand
    // ("core" -> cyan under the default style map);
    // TERMINAL_OUTPUT_STYLING_ENABLED=false is the plain fallback
    @Test
    public void testSectionTitleCarriesCoreLayerStyle() {
        // explicit default module: styling enabled, "core=cyan" —
        // deterministic regardless of what other test classes latched
        installConfigurationsModule(new TerminalConfigurationsModule());

        snapshotSecrets();

        LxSecretStoreInt secretManager = ModuleManager.getSecretManager();
        secretManager.put(FIRST_TEST_SECRET_KEY, "first-test-secret".toCharArray());

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new RemoveSecretsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        // the command lives in io.github.dp3510.core.* so the expected
        // layer is "core"
        String commandLayer = LayerOutput.resolveCommand(new RemoveSecretsCommand());
        assertEquals("core", commandLayer);
        assertTrue(output.contains("=== "
            + LayerOutput.applyStyle(commandLayer, "Remove secrets")), output);
    }

    @Test
    public void testSectionTitlePlainWhenStylingDisabled() {
        installConfigurationsModule(new TerminalConfigurationsModule(
            100, 8, 64, 100, 16, 64, 3, 300000, 64, 32,
            false, 2000,
            false, "core=cyan", "gray"));

        snapshotSecrets();

        LxSecretStoreInt secretManager = ModuleManager.getSecretManager();
        secretManager.put(FIRST_TEST_SECRET_KEY, "first-test-secret".toCharArray());

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new RemoveSecretsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        // plain fallback intact: the title renders without any layer
        // SGR — OutputStatus row colors are a separate, unchanged path
        assertTrue(output.contains("=== Remove secrets"), output);
        assertFalse(output.contains("\u001B[36mRemove secrets"), output);
    }
}
