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
import io.github.dp3510.core.modules.RootProtectionModule;
import io.github.dp3510.core.modules.TerminalConfigurationsModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class RootProtectionStatsCommandTest {

    private final RootProtectionModule originalRootProtectionModule =
        ModuleManager.getModule(RootProtectionModule.class);

    private final TerminalConfigurationsModule originalTerminalConfigurations =
        ModuleManager.getModule(TerminalConfigurationsModule.class);

    private ProcessingResult<Boolean> lastResult;

    @AfterEach
    public void restoreRuntimeState() {
        restoreModule(RootProtectionModule.class, this.originalRootProtectionModule);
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

    private void uninstallStatsModule() {
        ModuleManager.removeModule(RootProtectionModule.class);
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
    public void testCommandContractDeclaresStatusDocs() {
        RootProtectionStatsCommand command = new RootProtectionStatsCommand();

        assertFalse(command.fetchInteractiveInput());
        assertNotNull(command.fetchCommandDocs());
        assertEquals("Prints every effective ROOT_PROTECTION_* configuration value.", command.fetchCommandDocs().fetchShortDescription());
        assertEquals("Status", command.fetchCommandDocs().fetchGroup());
        assertTrue(command.fetchCommandDocs().fetchArgs().isEmpty());
    }

    @Test
    public void testProcessingPrintsEveryEffectiveRootProtectionKnobWithAbsentModule() {
        uninstallStatsModule();

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                lastResult = new RootProtectionStatsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        ProcessingResult<Boolean> result = this.lastResult;

        assertNotNull(result);
        assertTrue(result.getSuccess());
        assertEquals(Boolean.TRUE, result.getData());

        // the section prints even with the module absent — the
        // absent-module-defaults pattern falls back to hardcoded values
        assertTrue(output.contains("Root protection"));
        assertTrue(output.contains("[INACTIVE]"));

        // all ROOT_PROTECTION_* knobs owned by RootProtectionModule
        assertTrue(output.contains("ROOT_PROTECTION_MODULE"));
        assertTrue(output.contains("ROOT_PROTECTION_ARE_SET"));
        assertTrue(output.contains("ROOT_PROTECTION_MODE"));
        assertTrue(output.contains("ROOT_PROTECTION_MAX_ACTIVE_TOKENS"));

        // absent-module defaults: STRICT_PROTECTION mode prints; the
        // MAX_ACTIVE_TOKENS row key contains "token" so its value is
        // redacted by Output.isSensitiveName
        assertTrue(output.contains("STRICT_PROTECTION"));
        assertTrue(output.contains("<redacted>"));
        assertFalse(output.contains("8"));
    }

    @Test
    public void testProcessingPrintsInstalledModuleValues() {
        uninstallStatsModule();
        ModuleManager.addModule(RootProtectionModule.class,
            new RootProtectionModule("PERMISSIVE", 3));

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                lastResult = new RootProtectionStatsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        ProcessingResult<Boolean> result = this.lastResult;

        assertNotNull(result);
        assertTrue(result.getSuccess());
        assertEquals(Boolean.TRUE, result.getData());

        assertTrue(output.contains("[ACTIVE]"));
        // var-resolved (ARE_SET) values print for non-sensitive knobs;
        // the token-named knob value stays redacted
        assertTrue(output.contains("PERMISSIVE"));
        assertTrue(output.contains("true"));
        assertTrue(output.contains("<redacted>"));
    }

    // ==================== layer-colored output (s11) ====================

    @Test
    public void testSectionTitleCarriesCommandLayerStyle() {
        // explicit default module: styling enabled, "core=cyan" —
        // deterministic regardless of what other test classes latched
        installModule(TerminalConfigurationsModule.class,
            new TerminalConfigurationsModule());

        RootProtectionStatsCommand command = new RootProtectionStatsCommand();
        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                lastResult = command.processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(this.lastResult.getSuccess());

        // the title resolves through LayerOutput.resolveCommand(this) —
        // the command lives in io.github.dp3510.core.* so the expected
        // layer is "core"; applyStyle computes the effective SGR so the
        // assertion stays honest under any TERMINAL_OUTPUT_* config
        String commandLayer = LayerOutput.resolveCommand(command);
        assertEquals("core", commandLayer);
        assertTrue(output.contains("=== "
            + LayerOutput.applyStyle(commandLayer, "Root protection")), output);
    }

    @Test
    public void testSectionTitlePlainWhenStylingDisabled() {
        installModule(TerminalConfigurationsModule.class,
            new TerminalConfigurationsModule(
                100, 8, 64, 100, 16, 64, 3, 300000, 64, 32,
                false, 2000,
                false, "core=cyan", "gray"));

        RootProtectionStatsCommand command = new RootProtectionStatsCommand();
        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                lastResult = command.processing(TerminalCommandInvocation.EMPTY);
            }
        });

        assertTrue(this.lastResult.getSuccess());

        // plain fallback intact: the title renders without any layer
        // SGR — OutputStatus row colors are a separate, unchanged path
        assertTrue(output.contains("=== Root protection"), output);
        assertFalse(output.contains("\u001B[36mRoot protection"), output);
    }
}
