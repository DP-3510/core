package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.modules.TerminalConfigurationsModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// core-log-retention S5: hermetic @TempDir fixtures — the command runs
// the real LogRetentionHousekeeper against a seeded level-1
// app-session tree; dry-run deletes nothing, apply deletes per policy,
// and every honest state (disabled / unset base / missing base dir /
// bad args / absent module) is asserted on both the result and the
// printed report
public class LogRetentionCommandTest {

    @TempDir
    Path tempDir;

    private final FileLoggingModule originalFileLoggingModule =
        ModuleManager.getModule(FileLoggingModule.class);

    private final TerminalConfigurationsModule originalTerminalConfigurations =
        ModuleManager.getModule(TerminalConfigurationsModule.class);

    private final LogRetentionCommand command = new LogRetentionCommand();

    private ProcessingResult<Boolean> lastResult;

    @AfterEach
    public void restoreRuntimeState() {
        ModuleManager.removeModule(FileLoggingModule.class);

        if (this.originalFileLoggingModule != null)
            ModuleManager.addModule(FileLoggingModule.class, this.originalFileLoggingModule);

        restoreModule(TerminalConfigurationsModule.class, this.originalTerminalConfigurations);
    }

    // SUPPORT
    private void uninstallModule() {
        ModuleManager.removeModule(FileLoggingModule.class);
    }

    private void installModule(
        FileLoggingModule module
    ) {
        uninstallModule();
        ModuleManager.addModule(FileLoggingModule.class, module);
    }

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

    private <T> void installTypedModule(
        Class<T> type,
        T module
    ) {
        ModuleManager.removeModule(type);

        if (module != null)
            ModuleManager.addModule(type, module);
    }

    private FileLoggingModule buildModule(
        String baseDirectory,
        boolean retentionEnabled,
        int keepRuns,
        long keepDays,
        int maxDeletePerPass,
        int scanLimit
    ) {
        return new FileLoggingModule(
            true,
            baseDirectory,
            FileLoggingModule.MODE_ALL_IN_ONE,
            "core.log",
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
            "terminal-session.log",
            "tasks",
            true,
            retentionEnabled,
            keepRuns,
            keepDays,
            maxDeletePerPass,
            scanLimit
        );
    }

    private FileLoggingModule buildModule(
        String baseDirectory,
        boolean retentionEnabled
    ) {
        return buildModule(
            baseDirectory,
            retentionEnabled,
            FileLoggingModule.DEFAULT_RETENTION_KEEP_RUNS,
            FileLoggingModule.DEFAULT_RETENTION_KEEP_DAYS,
            FileLoggingModule.DEFAULT_RETENTION_MAX_DELETE_PER_PASS,
            FileLoggingModule.DEFAULT_RETENTION_SCAN_LIMIT
        );
    }

    private Path createAppSession(
        Path baseDirectory,
        String name
    ) throws Exception {
        Path session = baseDirectory.resolve(name);
        Files.createDirectories(session);
        return session;
    }

    private TerminalCommandInvocation invocationWithArgs(
        Map<String, String> arguments
    ) {
        return new TerminalCommandInvocation(
            "test-invocation",
            "log-retention",
            arguments,
            true,
            "$ log-retention"
        );
    }

    private String runWithCapturedOutput(
        TerminalCommandInvocation invocation
    ) {
        PrintStream realOut = System.out;
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();

        try {
            System.setOut(new PrintStream(outputCapture));
            this.lastResult = this.command.processing(invocation);
        }
        finally {
            System.setOut(realOut);
        }

        return outputCapture.toString(StandardCharsets.UTF_8);
    }

    // TESTS
    @Test
    public void testCommandContractDeclaresStatusDocsAndDryRunArg() {
        assertFalse(this.command.fetchInteractiveInput());

        TerminalCommandDocs docs = this.command.fetchCommandDocs();
        assertNotNull(docs);
        assertEquals("Logging", docs.fetchGroup());
        assertFalse(docs.fetchArgs().isEmpty());
        assertEquals("dry-run", docs.fetchArgs().get(0).fetchName());
        assertFalse(docs.fetchArgs().get(0).fetchRequired());
        assertTrue(docs.fetchArgs().get(0).fetchPositional());
    }

    @Test
    public void testProcessingFailsWhenModuleAbsent() {
        uninstallModule();

                String output = runWithCapturedOutput(TerminalCommandInvocation.EMPTY);

        ProcessingResult<Boolean> result = this.lastResult;
        assertNotNull(result);
        assertFalse(result.getSuccess());
        assertTrue(result.getMessage().contains("FILE_LOGGING_MODULE"));
    }

    @Test
    public void testProcessingReportsDisabledRetentionHonestly() throws Exception {
        Path base = this.tempDir.resolve("logs");
        Files.createDirectories(base);
        Path session = createAppSession(base, "app-2020.01.01-000000");

        installModule(buildModule(base.toString(), false));

                String output = runWithCapturedOutput(TerminalCommandInvocation.EMPTY);

        ProcessingResult<Boolean> result = this.lastResult;
        assertNotNull(result);
        assertTrue(result.getSuccess());

        // the honest DISABLED report echoes the effective knobs and the
        // seeded session survives untouched
        assertTrue(output.contains("DISABLED"));
        assertTrue(output.contains("FILE_LOGGING_RETENTION_ENABLED"));
        assertTrue(output.contains("FILE_LOGGING_RETENTION_KEEP_RUNS"));
        assertTrue(Files.isDirectory(session));
    }

    @Test
    public void testProcessingReportsUnsetBaseDirectoryHonestly() {
        installModule(buildModule("not-set", true));

                String output = runWithCapturedOutput(TerminalCommandInvocation.EMPTY);

        ProcessingResult<Boolean> result = this.lastResult;
        assertNotNull(result);
        assertTrue(result.getSuccess());
        assertTrue(output.contains("NO_BASE_DIR"));
    }

    @Test
    public void testProcessingReportsMissingBaseDirectoryHonestly() {
        installModule(buildModule(this.tempDir.resolve("does-not-exist").toString(), true));

                String output = runWithCapturedOutput(TerminalCommandInvocation.EMPTY);

        ProcessingResult<Boolean> result = this.lastResult;
        assertNotNull(result);
        assertTrue(result.getSuccess());
        assertTrue(output.contains("NO_BASE_DIR"));
    }

    @Test
    public void testDryRunDeletesNothingAndPrintsTheWouldDeletePlan() throws Exception {
        Path base = this.tempDir.resolve("logs");
        Files.createDirectories(base);
        Path oldest = createAppSession(base, "app-2020.01.01-000000");
        Path middle = createAppSession(base, "app-2020.01.02-000000");
        Path newest = createAppSession(base, "app-2020.01.03-000000");

        // keepRuns=1 -> the two oldest sessions are deletion candidates
        installModule(buildModule(base.toString(), true, 1, 0, 100, 1000));

        Map<String, String> arguments = new LinkedHashMap<>();
        arguments.put("dry-run", "dry-run");

                String output = runWithCapturedOutput(invocationWithArgs(arguments));

        ProcessingResult<Boolean> result = this.lastResult;
        assertNotNull(result);
        assertTrue(result.getSuccess());

        // zero deletes: every seeded session still exists
        assertTrue(Files.isDirectory(oldest));
        assertTrue(Files.isDirectory(middle));
        assertTrue(Files.isDirectory(newest));

        // the report shows the identical plan a real pass would run
        assertTrue(output.contains("DRY-RUN"));
        assertTrue(output.contains("would delete"));
        assertTrue(output.contains(oldest.toString()));
        assertTrue(output.contains(middle.toString()));
        assertFalse(output.contains(newest.toString()));
    }

    @Test
    public void testApplyDeletesPerPolicy() throws Exception {
        Path base = this.tempDir.resolve("logs");
        Files.createDirectories(base);
        Path oldest = createAppSession(base, "app-2020.01.01-000000");
        Path middle = createAppSession(base, "app-2020.01.02-000000");
        Path newest = createAppSession(base, "app-2020.01.03-000000");

        installModule(buildModule(base.toString(), true, 1, 0, 100, 1000));

                String output = runWithCapturedOutput(TerminalCommandInvocation.EMPTY);

        ProcessingResult<Boolean> result = this.lastResult;
        assertNotNull(result);
        assertTrue(result.getSuccess());

        // keepRuns=1 keeps the newest session; the two oldest are gone
        assertFalse(Files.exists(oldest));
        assertFalse(Files.exists(middle));
        assertTrue(Files.isDirectory(newest));

        assertTrue(output.contains("APPLY"));
        assertTrue(output.contains("Log retention — deleted"));
    }

    @Test
    public void testExplicitDryRunFalseValueAppliesForReal() throws Exception {
        Path base = this.tempDir.resolve("logs");
        Files.createDirectories(base);
        Path oldest = createAppSession(base, "app-2020.01.01-000000");
        Path newest = createAppSession(base, "app-2020.01.02-000000");

        installModule(buildModule(base.toString(), true, 1, 0, 100, 1000));

        Map<String, String> arguments = new LinkedHashMap<>();
        arguments.put("dry-run", "false");

                String output = runWithCapturedOutput(invocationWithArgs(arguments));

        ProcessingResult<Boolean> result = this.lastResult;
        assertNotNull(result);
        assertTrue(result.getSuccess());
        assertFalse(Files.exists(oldest));
        assertTrue(Files.isDirectory(newest));
    }

    @Test
    public void testForeignDirectoriesSurviveThePass() throws Exception {
        Path base = this.tempDir.resolve("logs");
        Files.createDirectories(base);
        Path foreign = createAppSession(base, "user-notes");
        Path quarantine = createAppSession(base, "orphaned-flat-layout");
        Path session = createAppSession(base, "app-2020.01.01-000000");
        Path kept = createAppSession(base, "app-2020.01.02-000000");

        // keepRuns=1 would delete the older app-session, but foreign
        // dirs and the quarantine dir are never candidates
        installModule(buildModule(base.toString(), true, 1, 0, 100, 1000));

                runWithCapturedOutput(TerminalCommandInvocation.EMPTY);

        ProcessingResult<Boolean> result = this.lastResult;
        assertNotNull(result);
        assertTrue(result.getSuccess());

        assertFalse(Files.exists(session));
        assertTrue(Files.isDirectory(kept));
        assertTrue(Files.isDirectory(foreign));
        assertTrue(Files.isDirectory(quarantine));
    }

    @Test
    public void testProcessingFailsOnUnknownArgumentKey() {
        installModule(buildModule(this.tempDir.toString(), true));

        Map<String, String> arguments = new LinkedHashMap<>();
        arguments.put("bogus", "x");

                runWithCapturedOutput(invocationWithArgs(arguments));

        ProcessingResult<Boolean> result = this.lastResult;
        assertNotNull(result);
        assertFalse(result.getSuccess());
        assertTrue(result.getMessage().contains("Wrong input args"));
    }

    // TESTS — layer-colored-output s10: the "Log retention" section
    // and the "Log retention — deleted"/"— would delete" table titles
    // go through the layer overload with LayerOutput.resolveCommand
    // ("core" -> cyan under the default style map);
    // TERMINAL_OUTPUT_STYLING_ENABLED=false is the plain fallback
    @Test
    public void testSectionAndTableTitlesCarryCoreLayerStyle() throws Exception {
        // explicit default module: styling enabled, "core=cyan" —
        // deterministic regardless of what other test classes latched
        installTypedModule(TerminalConfigurationsModule.class,
            new TerminalConfigurationsModule());

        Path base = this.tempDir.resolve("logs");
        Files.createDirectories(base);
        createAppSession(base, "app-2020.01.01-000000");
        createAppSession(base, "app-2020.01.02-000000");

        installModule(buildModule(base.toString(), true, 1, 0, 100, 1000));

        String output = runWithCapturedOutput(TerminalCommandInvocation.EMPTY);

        ProcessingResult<Boolean> result = this.lastResult;
        assertNotNull(result);
        assertTrue(result.getSuccess());

        // every title carries the resolved command layer style — the
        // command lives in io.github.dp3510.core.* so the expected
        // layer is "core"; applyStyle computes the effective SGR so
        // the assertion stays honest under any TERMINAL_OUTPUT_* config
        String commandLayer =
            LayerOutput.resolveCommand(new LogRetentionCommand());
        assertEquals("core", commandLayer);
        assertTrue(output.contains("=== "
            + LayerOutput.applyStyle(commandLayer, "Log retention")), output);
        assertTrue(output.contains("=== "
            + LayerOutput.applyStyle(commandLayer, "Log retention — deleted")), output);
    }

    @Test
    public void testSectionAndTableTitlesPlainWhenStylingDisabled() throws Exception {
        installTypedModule(TerminalConfigurationsModule.class,
            new TerminalConfigurationsModule(
                100, 8, 64, 100, 16, 64, 3, 300000, 64, 32,
                false, 2000,
                false, "core=cyan", "gray"));

        Path base = this.tempDir.resolve("logs");
        Files.createDirectories(base);
        createAppSession(base, "app-2020.01.01-000000");
        createAppSession(base, "app-2020.01.02-000000");

        installModule(buildModule(base.toString(), true, 1, 0, 100, 1000));

        String output = runWithCapturedOutput(TerminalCommandInvocation.EMPTY);

        ProcessingResult<Boolean> result = this.lastResult;
        assertNotNull(result);
        assertTrue(result.getSuccess());

        // plain fallback intact: the titles render without any layer
        // SGR — OutputStatus row colors are a separate, unchanged path
        assertTrue(output.contains("=== Log retention"), output);
        assertTrue(output.contains("=== Log retention — deleted"), output);
        assertFalse(output.contains("\u001B[36mLog retention"), output);
    }

    @Test
    public void testProcessingFailsOnUnrecognizedDryRunValue() {
        installModule(buildModule(this.tempDir.toString(), true));

        Map<String, String> arguments = new LinkedHashMap<>();
        arguments.put("dry-run", "bogus");

                runWithCapturedOutput(invocationWithArgs(arguments));

        ProcessingResult<Boolean> result = this.lastResult;
        assertNotNull(result);
        assertFalse(result.getSuccess());
        assertTrue(result.getMessage().contains("Wrong input args"));
    }
}
