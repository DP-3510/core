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
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.modules.TerminalConfigurationsModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class FileLoggingStatsCommandTest {

    private final FileLoggingModule originalFileLoggingModule =
        ModuleManager.getModule(FileLoggingModule.class);

    private final TerminalConfigurationsModule originalTerminalConfigurations =
        ModuleManager.getModule(TerminalConfigurationsModule.class);

    private ProcessingResult<Boolean> lastResult;

    @AfterEach
    public void restoreRuntimeState() {
        restoreModule(FileLoggingModule.class, this.originalFileLoggingModule);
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

        if (module != null)
            ModuleManager.addModule(type, module);
    }

    private void uninstallStatsModule() {
        ModuleManager.removeModule(FileLoggingModule.class);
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
        FileLoggingStatsCommand command = new FileLoggingStatsCommand();

        assertFalse(command.fetchInteractiveInput());
        assertNotNull(command.fetchCommandDocs());
        assertEquals("Prints every effective FILE_LOGGING_* configuration value.", command.fetchCommandDocs().fetchShortDescription());
        assertEquals("Status", command.fetchCommandDocs().fetchGroup());
        assertTrue(command.fetchCommandDocs().fetchArgs().isEmpty());
    }

    @Test
    public void testProcessingPrintsEveryEffectiveFileLoggingKnobWithAbsentModule() {
        uninstallStatsModule();

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                lastResult = new FileLoggingStatsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        ProcessingResult<Boolean> result = this.lastResult;

        assertNotNull(result);
        assertTrue(result.getSuccess());
        assertEquals(Boolean.TRUE, result.getData());

        // the section prints even with the module absent — the
        // absent-module-defaults pattern falls back to hardcoded values
        assertTrue(output.contains("File logging"));
        assertTrue(output.contains("[INACTIVE]"));

        // the FILE_LOGGING_* knob families owned by FileLoggingModule
        assertTrue(output.contains("FILE_LOGGING_MODULE"));
        assertTrue(output.contains("FILE_LOGGING_ARE_SET"));
        assertTrue(output.contains("FILE_LOGGING_ENABLED"));
        assertTrue(output.contains("FILE_LOGGING_BASE_DIRECTORY"));
        assertTrue(output.contains("FILE_LOGGING_MODE"));
        assertTrue(output.contains("FILE_LOGGING_ALL_IN_ONE_FILE_NAME"));
        assertTrue(output.contains("FILE_LOGGING_CORE_EVENT_FILE_NAME"));
        assertTrue(output.contains("FILE_LOGGING_TERMINAL_CAPTURE"));
        assertTrue(output.contains("FILE_LOGGING_TERMINAL_SESSION_FILE_NAME"));
        assertTrue(output.contains("FILE_LOGGING_TASKS_DIRECTORY_NAME"));
        assertTrue(output.contains("FILE_LOGGING_TASK_LOGS_ENABLED"));
        assertTrue(output.contains("FILE_LOGGING_CORE_OUT_PUT"));
        assertTrue(output.contains("FILE_LOGGING_CORE_EVENT_OUT_PUT"));
        assertTrue(output.contains("FILE_LOGGING_INFO_OUT_PUT"));
        assertTrue(output.contains("FILE_LOGGING_MESSAGE_OUT_PUT"));
        assertTrue(output.contains("FILE_LOGGING_SECURITY_OUT_PUT"));
        assertTrue(output.contains("FILE_LOGGING_WARNING_OUT_PUT"));
        assertTrue(output.contains("FILE_LOGGING_ERROR_OUT_PUT"));
        assertTrue(output.contains("FILE_LOGGING_EXCEPTION_OUT_PUT"));

        // core-log-retention S5: every FILE_LOGGING_RETENTION_* knob is
        // printed with the module's effective values
        assertTrue(output.contains("FILE_LOGGING_RETENTION_ENABLED"));
        assertTrue(output.contains("FILE_LOGGING_RETENTION_KEEP_RUNS"));
        assertTrue(output.contains("FILE_LOGGING_RETENTION_KEEP_DAYS"));
        assertTrue(output.contains("FILE_LOGGING_RETENTION_MAX_DELETE_PER_PASS"));
        assertTrue(output.contains("FILE_LOGGING_RETENTION_SCAN_LIMIT"));
    }

    @Test
    public void testProcessingPrintsInstalledModuleValues() {
        uninstallStatsModule();
        ModuleManager.addModule(FileLoggingModule.class, new FileLoggingModule(
            true,
            "stats-test-base-dir",
            "SEPARATE",
            "all.log",
            "core-events.log",
            true,
            true,
            true,
            true,
            true,
            true,
            true,
            true,
            true,
            "session.log",
            "task-logs",
            true
        ));

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                lastResult = new FileLoggingStatsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        ProcessingResult<Boolean> result = this.lastResult;

        assertNotNull(result);
        assertTrue(result.getSuccess());
        assertEquals(Boolean.TRUE, result.getData());

        assertTrue(output.contains("[ACTIVE]"));
        // var-resolved (ARE_SET) values are printed verbatim
        assertTrue(output.contains("stats-test-base-dir"));
        assertTrue(output.contains("SEPARATE"));
        assertTrue(output.contains("task-logs"));
    }

    // TESTS — layer-colored-output s10: the "File logging" section
    // title goes through the layer overload with
    // LayerOutput.resolveCommand ("core" -> cyan under the default
    // style map); TERMINAL_OUTPUT_STYLING_ENABLED=false is the plain
    // fallback
    @Test
    public void testSectionTitleCarriesCoreLayerStyle() {
        // explicit default module: styling enabled, "core=cyan" —
        // deterministic regardless of what other test classes latched
        installModule(TerminalConfigurationsModule.class,
            new TerminalConfigurationsModule());
        uninstallStatsModule();

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                lastResult = new FileLoggingStatsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        ProcessingResult<Boolean> result = this.lastResult;
        assertNotNull(result);
        assertTrue(result.getSuccess());

        // the title carries the resolved command layer style — the
        // command lives in io.github.dp3510.core.* so the expected
        // layer is "core"; applyStyle computes the effective SGR so
        // the assertion stays honest under any TERMINAL_OUTPUT_* config
        String commandLayer =
            LayerOutput.resolveCommand(new FileLoggingStatsCommand());
        assertEquals("core", commandLayer);
        assertTrue(output.contains("=== "
            + LayerOutput.applyStyle(commandLayer, "File logging")), output);
    }

    @Test
    public void testSectionTitlePlainWhenStylingDisabled() {
        installModule(TerminalConfigurationsModule.class,
            new TerminalConfigurationsModule(
                100, 8, 64, 100, 16, 64, 3, 300000, 64, 32,
                false, 2000,
                false, "core=cyan", "gray"));
        uninstallStatsModule();

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                lastResult = new FileLoggingStatsCommand().processing(TerminalCommandInvocation.EMPTY);
            }
        });

        ProcessingResult<Boolean> result = this.lastResult;
        assertNotNull(result);
        assertTrue(result.getSuccess());

        // plain fallback intact: the title renders without any layer
        // SGR — OutputStatus row colors are a separate, unchanged path
        assertTrue(output.contains("=== File logging"), output);
        assertFalse(output.contains("\u001B[36mFile logging"), output);
    }
}
