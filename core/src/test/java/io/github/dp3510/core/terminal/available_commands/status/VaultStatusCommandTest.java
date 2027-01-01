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
import io.github.dp3510.core.modules.VaultModule;
import io.github.dp3510.core.modules.TerminalConfigurationsModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.LayerOutput;

public class VaultStatusCommandTest {

    private final VaultModule originalVaultModule = ModuleManager.getVaultModule();

    private final TerminalConfigurationsModule originalTerminalConfigurations =
        ModuleManager.getModule(TerminalConfigurationsModule.class);

    @AfterEach
    public void restoreRuntimeState() {
        ModuleManager.setVaultModule(this.originalVaultModule);
        restoreModule(TerminalConfigurationsModule.class, this.originalTerminalConfigurations);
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
        VaultStatusCommand command = new VaultStatusCommand();

        assertFalse(command.fetchInteractiveInput());
        assertNotNull(command.fetchCommandDocs());
        assertEquals("outputs vault modules.", command.fetchCommandDocs().fetchShortDescription());
        assertEquals("Status", command.fetchCommandDocs().fetchGroup());
        assertTrue(command.fetchCommandDocs().fetchArgs().isEmpty());
    }

    @Test
    public void testVaultStatsCommandsAreRegistered() {
        TerminalModule terminal = new TerminalModule();

        assertNull(terminal.fetchCommand("$ vault-stats"));
        assertTrue(terminal.fetchCommand("$ vlt-stats") instanceof VaultStatusCommand);
    }

    @Test
    public void testProcessingPrintsMissingRowWhenModulesAreNotBuilt() {
        ModuleManager.setVaultModule(null);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new VaultStatusCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains("=== " + LayerOutput.applyStyle("core", "Vault modules")));
        assertTrue(output.contains("VAULT_MODULE"));
    }

    @Test
    public void testProcessingPrintsLoadedModulesSection() {
        ModuleManager.setVaultModule(new VaultModule(
            true,
            "https",
            "vault-host",
            8200
        ));

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                new VaultStatusCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(output.contains("=== " + LayerOutput.applyStyle("core", "Vault modules")));
        assertTrue(output.contains("VAULT_USE"));
        assertTrue(output.contains("VAULT_HOST"));
        assertTrue(output.contains("VAULT_ADDR"));
        assertTrue(output.contains("Module integration"));
    }

    // ==================== layer-colored output (s11) ====================

    @Test
    public void testSectionTitleCarriesCommandLayerStyle() {
        // explicit default module: styling enabled, "core=cyan" —
        // deterministic regardless of what other test classes latched
        installModule(TerminalConfigurationsModule.class,
            new TerminalConfigurationsModule());

        VaultStatusCommand command = new VaultStatusCommand();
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
            + LayerOutput.applyStyle(commandLayer, "Vault modules")), output);
    }

    @Test
    public void testSectionTitlePlainWhenStylingDisabled() {
        installModule(TerminalConfigurationsModule.class,
            new TerminalConfigurationsModule(
                100, 8, 64, 100, 16, 64, 3, 300000, 64, 32,
                false, 2000,
                false, "core=cyan", "gray"));

        VaultStatusCommand command = new VaultStatusCommand();
        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                command.processing(TerminalCommandInvocation.EMPTY);
            }
        });

        // plain fallback intact: the title renders without any layer
        // SGR — OutputStatus row colors are a separate, unchanged path
        assertTrue(output.contains("=== Vault modules"), output);
        assertFalse(output.contains("\u001B[36mVault modules"), output);
    }
}
