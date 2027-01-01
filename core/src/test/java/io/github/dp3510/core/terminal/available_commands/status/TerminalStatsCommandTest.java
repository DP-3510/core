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
import io.github.dp3510.core.modules.ProgressModule;
import io.github.dp3510.core.modules.TerminalConfigurationsModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class TerminalStatsCommandTest {

    private final TerminalConfigurationsModule originalTerminalConfigurations =
        ModuleManager.getModule(TerminalConfigurationsModule.class);
    private final ProgressModule originalProgressModule =
        ModuleManager.getModule(ProgressModule.class);

    private ProcessingResult<Boolean> lastResult;

    @AfterEach
    public void restoreRuntimeState() {
        restoreModule(TerminalConfigurationsModule.class, this.originalTerminalConfigurations);
        restoreModule(ProgressModule.class, this.originalProgressModule);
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

    private void uninstallStatsModules() {
        ModuleManager.removeModule(TerminalConfigurationsModule.class);
        ModuleManager.removeModule(ProgressModule.class);
    }

    // TESTS
    @Test
    public void testCommandContractDeclaresStatusDocs() {
        TerminalStatsCommand command = new TerminalStatsCommand();

        assertFalse(command.fetchInteractiveInput());
        assertNotNull(command.fetchCommandDocs());
        assertEquals("Prints every effective TERMINAL_* configuration value.", command.fetchCommandDocs().fetchShortDescription());
        assertEquals("Status", command.fetchCommandDocs().fetchGroup());
        assertTrue(command.fetchCommandDocs().fetchArgs().isEmpty());
    }

    @Test
    public void testProcessingPrintsEveryEffectiveTerminalKnob() {
        uninstallStatsModules();

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                lastResult = new TerminalStatsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        ProcessingResult<Boolean> result = this.lastResult;

        assertNotNull(result);
        assertTrue(result.getSuccess());
        assertEquals(Boolean.TRUE, result.getData());

        // both sections print even with the modules absent — the
        // absent-module-defaults pattern falls back to hardcoded values
        assertTrue(output.contains("Terminal configuration"));
        assertTrue(output.contains("Terminal progress"));
        assertTrue(output.contains("[INACTIVE]"));

        // all 9 TERMINAL_* knobs owned by TerminalConfigurationsModule
        assertTrue(output.contains("TERMINAL_CONFIGURATIONS_MODULE"));
        assertTrue(output.contains("TERMINAL_CONFIGURATIONS_ARE_SET"));
        assertTrue(output.contains("TERMINAL_HISTORY_MAX_SIZE"));
        assertTrue(output.contains("TERMINAL_COMPLETION_MAX_ROWS"));
        assertTrue(output.contains("TERMINAL_COMPLETION_MAX_CANDIDATES"));
        assertTrue(output.contains("TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS"));
        assertTrue(output.contains("TERMINAL_MAX_CHAIN_SEGMENTS"));
        assertTrue(output.contains("TERMINAL_MAX_SEGMENT_TOKENS"));
        assertTrue(output.contains("TERMINAL_APPROVAL_MAX_ATTEMPTS"));
        assertTrue(output.contains("TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS"));
        assertTrue(output.contains("TERMINAL_COMMAND_TRACKER_MAX_ENTRIES"));

        // the three TERMINAL_OUTPUT_* style knobs (layer-colored-output
        // s02) print their effective values — absent-module defaults
        assertTrue(output.contains("TERMINAL_OUTPUT_STYLING_ENABLED"));
        assertTrue(output.contains("TERMINAL_OUTPUT_LAYER_STYLES"));
        assertTrue(output.contains("TERMINAL_OUTPUT_UNCLAIMED_STYLE"));
        assertTrue(output.contains("core=cyan"));
        assertTrue(output.contains("gray"));

        // all 8 TERMINAL_PROGRESS_* knobs owned by ProgressModule
        assertTrue(output.contains("TERMINAL_PROGRESS_MODULE"));
        assertTrue(output.contains("TERMINAL_PROGRESS_ARE_SET"));
        assertTrue(output.contains("TERMINAL_PROGRESS_DEFAULT_WIDTH"));
        assertTrue(output.contains("TERMINAL_PROGRESS_MIN_WIDTH"));
        assertTrue(output.contains("TERMINAL_PROGRESS_MIN_LINE_WIDTH"));
        assertTrue(output.contains("TERMINAL_PROGRESS_MAX_LINE_WIDTH"));
        assertTrue(output.contains("TERMINAL_PROGRESS_NAME_MAX_LENGTH"));
        assertTrue(output.contains("TERMINAL_PROGRESS_DESCRIPTION_MAX_LENGTH"));
        assertTrue(output.contains("TERMINAL_PROGRESS_BLINK_PERIOD_MS"));
        assertTrue(output.contains("TERMINAL_PROGRESS_MAX_VISIBLE_ROWS"));

        // absent-module defaults: 300000 ms chain timeout,
        // 240/360 progress width defaults (prog-02/03 values)
        assertTrue(output.contains("300000"));
        assertTrue(output.contains("240"));
        assertTrue(output.contains("360"));
    }

    @Test
    public void testProcessingReportsActiveModuleAndConfiguredValues() {
        ModuleManager.removeModule(ProgressModule.class);
        installModule(TerminalConfigurationsModule.class,
            new TerminalConfigurationsModule(101, 202, 303, 404, 505, 606, 707, 808080, 909));

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                lastResult = new TerminalStatsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        ProcessingResult<Boolean> result = this.lastResult;

        assertNotNull(result);
        assertTrue(result.getSuccess());
        assertEquals(Boolean.TRUE, result.getData());

        // the latched module reports ACTIVE and its configured values
        // win over the absent-module defaults
        assertTrue(output.contains("[ACTIVE]"));
        assertTrue(output.contains("808080"));
        assertTrue(output.contains("909"));
        assertFalse(output.contains("300000"));
    }

    @Test
    public void testProcessingPrintsConfiguredOutputStyleValues() {
        ModuleManager.removeModule(ProgressModule.class);
        installModule(TerminalConfigurationsModule.class,
            new TerminalConfigurationsModule(101, 202, 303, 404, 505, 606, 707, 808080, 909,
                10, false, 2000, false, "anylayer=green+bold", "yellow+dim"));

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                lastResult = new TerminalStatsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        ProcessingResult<Boolean> result = this.lastResult;

        assertNotNull(result);
        assertTrue(result.getSuccess());
        assertEquals(Boolean.TRUE, result.getData());

        // the latched module's configured style values win over the
        // absent-module defaults ("core=cyan" / "gray" / enabled)
        assertTrue(output.contains("TERMINAL_OUTPUT_STYLING_ENABLED"));
        assertTrue(output.contains("false"));
        assertTrue(output.contains("anylayer=green+bold"));
        assertTrue(output.contains("yellow+dim"));
        assertFalse(output.contains("core=cyan"));
    }

    // TESTS — layer-colored-output s12: both section titles go through
    // the layer overload with LayerOutput.resolveCommand ("core" -> cyan
    // under the default style map);
    // TERMINAL_OUTPUT_STYLING_ENABLED=false is the plain fallback
    @Test
    public void testSectionTitlesCarryCoreLayerStyle() {
        // explicit default module: styling enabled, "core=cyan" —
        // deterministic regardless of what other test classes latched
        installModule(TerminalConfigurationsModule.class,
            new TerminalConfigurationsModule());
        ModuleManager.removeModule(ProgressModule.class);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                lastResult = new TerminalStatsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        ProcessingResult<Boolean> result = this.lastResult;
        assertNotNull(result);
        assertTrue(result.getSuccess());

        // the command lives in io.github.dp3510.core.* so the expected
        // layer is "core"; applyStyle computes the effective SGR so the
        // assertion stays honest under any TERMINAL_OUTPUT_* config
        String commandLayer =
            LayerOutput.resolveCommand(new TerminalStatsCommand());
        assertEquals("core", commandLayer);
        assertTrue(output.contains("=== "
            + LayerOutput.applyStyle(commandLayer, "Terminal configuration")), output);
        assertTrue(output.contains("=== "
            + LayerOutput.applyStyle(commandLayer, "Terminal progress")), output);
    }

    @Test
    public void testSectionTitlesPlainWhenStylingDisabled() {
        installModule(TerminalConfigurationsModule.class,
            new TerminalConfigurationsModule(
                100, 8, 64, 100, 16, 64, 3, 300000, 64, 32,
                false, 2000,
                false, "core=cyan", "gray"));
        ModuleManager.removeModule(ProgressModule.class);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                lastResult = new TerminalStatsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        ProcessingResult<Boolean> result = this.lastResult;
        assertNotNull(result);
        assertTrue(result.getSuccess());

        // plain fallback intact: the titles render without any layer
        // SGR — OutputStatus row colors are a separate, unchanged path
        assertTrue(output.contains("=== Terminal configuration"), output);
        assertTrue(output.contains("=== Terminal progress"), output);
        assertFalse(output.contains("\u001B[36mTerminal configuration"), output);
        assertFalse(output.contains("\u001B[36mTerminal progress"), output);
    }
}
