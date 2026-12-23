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
}
