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
import io.github.dp3510.core.interfaces.secrets.LxSecretStoreInt;
import io.github.dp3510.core.modules.TerminalConfigurationsModule;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.LayerOutput;

public class AllSecretsStatusCommandTest {

    private static final String TEST_SECRET_KEY = "TEST_ALL_SECRETS_STATUS_KEY";

    private LxSecretStoreInt originalSecretManager;

    private final TerminalConfigurationsModule originalTerminalConfigurations =
        ModuleManager.getModule(TerminalConfigurationsModule.class);

    @AfterEach
    public void restoreRuntimeState() {
        restoreModule(TerminalConfigurationsModule.class, this.originalTerminalConfigurations);

        if (this.originalSecretManager != null && ModuleManager.getSecretManager() == null)
            ModuleManager.addModule(LxSecretStoreInt.class, this.originalSecretManager);

        this.originalSecretManager = null;

        LxSecretStoreInt secretManager = ModuleManager.getSecretManager();
        if (secretManager != null)
            secretManager.remove(TEST_SECRET_KEY);
    }

    // SUPPORT
    private <T> void restoreModule(
        Class<T> type,
        T module
    ) {
        // typed addModule is putIfAbsent and typed replaceModule is
        // update-only, so a faithful restore is remove-then-add
        ModuleManager.removeModule(type);

        if (module != null)
            ModuleManager.addModule(type, module);
    }

    private <T> void installModule(
        Class<T> type,
        T module
    ) {
        ModuleManager.removeModule(type);
        ModuleManager.addModule(type, module);
    }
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

        assertTrue(output.contains("=== " + LayerOutput.applyStyle("core", "Loaded secrets")));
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

        assertTrue(output.contains("=== " + LayerOutput.applyStyle("core", "Loaded secrets")));
        assertTrue(output.contains("SECRET_MANAGER"));
    }

    // ==================== layer-colored output (s11) ====================

    @Test
    public void testSectionTitleCarriesCommandLayerStyle() {
        // explicit default module: styling enabled, "core=cyan" —
        // deterministic regardless of what other test classes latched
        installModule(TerminalConfigurationsModule.class,
            new TerminalConfigurationsModule());

        AllSecretsStatusCommand command = new AllSecretsStatusCommand();
        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                command.processing(TerminalCommandInvocation.EMPTY);
            }
        });

        // the title resolves through LayerOutput.resolveCommand(this) —
        // the command lives in io.github.dp3510.core.* so the expected
        // layer is "core"; applyStyle computes the effective SGR so the
        // assertion stays honest under any TERMINAL_OUTPUT_* config
        String commandLayer = LayerOutput.resolveCommand(command);
        assertEquals("core", commandLayer);
        assertTrue(output.contains("=== "
            + LayerOutput.applyStyle(commandLayer, "Loaded secrets")), output);
    }

    @Test
    public void testSectionTitlePlainWhenStylingDisabled() {
        installModule(TerminalConfigurationsModule.class,
            new TerminalConfigurationsModule(
                100, 8, 64, 100, 16, 64, 3, 300000, 64, 32,
                false, 2000,
                false, "core=cyan", "gray"));

        AllSecretsStatusCommand command = new AllSecretsStatusCommand();
        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                command.processing(TerminalCommandInvocation.EMPTY);
            }
        });

        // plain fallback intact: the title renders without any layer
        // SGR — OutputStatus row colors are a separate, unchanged path
        assertTrue(output.contains("=== Loaded secrets"), output);
        assertFalse(output.contains("\u001B[36mLoaded secrets"), output);
    }
}
