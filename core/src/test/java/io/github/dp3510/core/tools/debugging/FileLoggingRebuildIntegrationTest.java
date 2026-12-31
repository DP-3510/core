package io.github.dp3510.core.tools.debugging;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.modules.DebuggingModule;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.core.CoreStarterModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.lifecycle.CoreLifecycleStatus;
import io.github.dp3510.core.terminal.available_commands.modules_secrets_management.BuildModulesCommand;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.interfaces.performance.LxAdaptivePolicyInt;
import io.github.dp3510.core.interfaces.variables.LxVariablesInt;
import io.github.dp3510.core.interfaces.performance.LxGcMonitoringInt;
import io.github.dp3510.core.interfaces.performance.LxMemoryManagementInt;
import io.github.dp3510.core.interfaces.performance.LxPerfMetricsInt;
import io.github.dp3510.core.interfaces.performance.LxPerfModuleInt;
import io.github.dp3510.core.interfaces.performance.LxPerformanceConstraintsInt;
import io.github.dp3510.core.tools.VariablesModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@Tag("integration")
public class FileLoggingRebuildIntegrationTest {

    @TempDir
    Path tempDir;

    private final LxPerformanceConstraintsInt originalPerformanceConstraints = ModuleManager.getModule(LxPerformanceConstraintsInt.class);
    private final LxPerfMetricsInt originalPerfMetrics = ModuleManager.getModule(LxPerfMetricsInt.class);
    private final LxMemoryManagementInt originalMemoryManagement = ModuleManager.getModule(LxMemoryManagementInt.class);
    private final LxGcMonitoringInt originalGcMonitoring = ModuleManager.getModule(LxGcMonitoringInt.class);
    private final LxAdaptivePolicyInt originalAdaptivePolicy = ModuleManager.getModule(LxAdaptivePolicyInt.class);
    private final LxPerfModuleInt originalPerfModule = ModuleManager.getModule(LxPerfModuleInt.class);

    // each startCore() run writes STARTED into the shared lifecycle
    // status — capture and restore it so later classes see the state
    // they found (audit F45 transition validation makes dirty lifecycle
    // state observable)
    private final CoreLifecycleStatus originalLifecycleStatus = ModuleManager.getCoreLifecycleStatus();

    @AfterEach
    public void cleanUp() {
        FileLoggingControllerModule controller = ModuleManager.getFileLoggingControllerModule();
        if (controller != null)
            controller.close();

        restoreTyped(LxPerformanceConstraintsInt.class, this.originalPerformanceConstraints);
        restoreTyped(LxPerfMetricsInt.class, this.originalPerfMetrics);
        restoreTyped(LxMemoryManagementInt.class, this.originalMemoryManagement);
        restoreTyped(LxGcMonitoringInt.class, this.originalGcMonitoring);
        restoreTyped(LxAdaptivePolicyInt.class, this.originalAdaptivePolicy);
        restoreTyped(LxPerfModuleInt.class, this.originalPerfModule);

        ModuleManager.setFileLoggingModule(new FileLoggingModule());
        ModuleManager.setFileLoggingControllerModule(null);
        ModuleManager.setDebuggingModule(new DebuggingModule());
        ModuleManager.setVariables(VariablesModule.system());

        if (this.originalLifecycleStatus != null)
            ModuleManager.setCoreLifecycleStatusForTests(this.originalLifecycleStatus.getState(), this.originalLifecycleStatus.getMessage());
        else
            ModuleManager.removeModule(CoreLifecycleStatus.class);
    }

    @Test
    public void testRebuildActivatesFileInfoOutputInPlace() throws Exception {
        LxVariablesInt variables = fetchBaseVariables();
        FileLoggingControllerModule controller = startCore(variables);
        Path runDirectoryBeforeRebuild = controller.getRunDirectory();

        ModuleManager.setVariable("FILE_LOGGING_INFO_OUT_PUT", "true");
        new BuildModulesCommand().processing(TerminalCommandInvocation.EMPTY);

        assertTrue(ModuleManager.getFileLoggingModule().FILE_LOGGING_INFO_OUT_PUT);
        assertSame(controller, ModuleManager.getFileLoggingControllerModule());
        assertEquals(runDirectoryBeforeRebuild, controller.getRunDirectory());

        ProcessingResult.success(LogStatus.INFO, "Rebuild activated file info output.");
        controller.stop();

        Path infoFile = controller.getRunDirectory().resolve("info.log");
        assertTrue(Files.exists(infoFile));

        String content = new String(Files.readAllBytes(infoFile), StandardCharsets.UTF_8);
        assertTrue(content.contains("Rebuild activated file info output."));
    }

    @Test
    public void testFileLoggingUpdateAppliesWhenAdditionalModulesRebuildFails() throws Exception {
        LxVariablesInt variables = fetchBaseVariables();
        FileLoggingControllerModule controller = startCore(variables);

        ModuleManager.setVariable("FILE_LOGGING_INFO_OUT_PUT", "true");
        ModuleManager.setVariable("MAIN_MODULE_APP_PORT", "wrong");
        new BuildModulesCommand().processing(TerminalCommandInvocation.EMPTY);

        assertTrue(ModuleManager.getFileLoggingModule().FILE_LOGGING_INFO_OUT_PUT);
        assertSame(controller, ModuleManager.getFileLoggingControllerModule());

        ProcessingResult.success(LogStatus.INFO, "File logging update survived partial rebuild failure.");
        controller.stop();

        Path infoFile = controller.getRunDirectory().resolve("info.log");
        assertTrue(Files.exists(infoFile));

        String content = new String(Files.readAllBytes(infoFile), StandardCharsets.UTF_8);
        assertTrue(content.contains("File logging update survived partial rebuild failure."));
    }

    @Test
    public void testConsoleInfoToggleDoesNotActivateFileInfoOutput() throws Exception {
        LxVariablesInt variables = fetchBaseVariables();
        FileLoggingControllerModule controller = startCore(variables);

        ModuleManager.setVariable("DEBUGGING_MODULE_INFO_OUT_PUT", "true");
        new BuildModulesCommand().processing(TerminalCommandInvocation.EMPTY);

        assertTrue(ModuleManager.getDebuggingModule().INFO_OUT_PUT);
        assertFalse(ModuleManager.getFileLoggingModule().FILE_LOGGING_INFO_OUT_PUT);

        ProcessingResult.success(LogStatus.INFO, "Console only rebuild info entry.");
        controller.stop();

        Path infoFile = controller.getRunDirectory().resolve("info.log");
        assertFalse(Files.exists(infoFile));
    }

    @Test
    public void testRebuildDoesNotInterruptEnabledFileOutput() throws Exception {
        LxVariablesInt variables = fetchBaseVariables();
        FileLoggingControllerModule controller = startCore(variables);

        ModuleManager.setVariable("REBUILD_CONTINUITY_TEST", "changed");
        new BuildModulesCommand().processing(TerminalCommandInvocation.EMPTY);

        assertSame(controller, ModuleManager.getFileLoggingControllerModule());

        ProcessingResult.success(LogStatus.MESSAGE, "Message output continued after rebuild.");
        controller.stop();

        Path messageFile = controller.getRunDirectory().resolve("message.log");
        assertTrue(Files.exists(messageFile));

        String content = new String(Files.readAllBytes(messageFile), StandardCharsets.UTF_8);
        assertTrue(content.contains("Message output continued after rebuild."));
    }

    @Test
    public void testLifecycleChangeRestartsFileLoggingWithNewSettings() throws Exception {
        LxVariablesInt variables = fetchBaseVariables();
        FileLoggingControllerModule controller = startCore(variables);

        ModuleManager.setVariable("FILE_LOGGING_MODE", FileLoggingModule.MODE_ALL_IN_ONE);
        new BuildModulesCommand().processing(TerminalCommandInvocation.EMPTY);

        FileLoggingControllerModule replacementController = ModuleManager.getFileLoggingControllerModule();
        assertNotSame(controller, replacementController);
        assertFalse(controller.isRunning());
        assertTrue(replacementController.isRunning());
        assertEquals(FileLoggingModule.MODE_ALL_IN_ONE, ModuleManager.getFileLoggingModule().FILE_LOGGING_MODE);

        ProcessingResult.success(LogStatus.MESSAGE, "Restarted file logging accepted new settings.");
        replacementController.stop();

        Path logFile = replacementController.getRunDirectory().resolve("core.log");
        assertTrue(Files.exists(logFile));

        String content = new String(Files.readAllBytes(logFile), StandardCharsets.UTF_8);
        assertTrue(content.contains("Restarted file logging accepted new settings."));
    }

    // core-log-retention S6a: end-to-end reload verification — a
    // FILE_LOGGING_RETENTION_* var delta picked up by "$ rb-modules"
    // must ride the hasSameLifecycleSettings hot-update path: the
    // running controller is NOT restarted (same instance, same run
    // folder) and the new retention policy is applied immediately by
    // updateModule
    @Test
    public void testRebuildRetentionDeltaHotUpdatesPolicyWithoutControllerRestart() throws Exception {
        LxVariablesInt variables = fetchBaseVariables();
        FileLoggingControllerModule controller = startCore(variables);
        Path liveAppSessionBefore = controller.getRunDirectory().getParent();

        // three old app-session dirs seeded after start (the
        // start-time pass ran with retention disabled); the live
        // session created by start() is the newest and stays inside
        // the keepRuns=1 floor
        Path oldest = Files.createDirectories(tempDir.resolve("legacy-run-2020.01.01-000000"));
        Path middle = Files.createDirectories(tempDir.resolve("legacy-run-2020.01.02-000000"));
        Path newest = Files.createDirectories(tempDir.resolve("legacy-run-2020.01.03-000000"));

        ModuleManager.setVariable("FILE_LOGGING_RETENTION_ENABLED", "true");
        ModuleManager.setVariable("FILE_LOGGING_RETENTION_KEEP_RUNS", "1");
        new BuildModulesCommand().processing(TerminalCommandInvocation.EMPTY);

        assertTrue(ModuleManager.getFileLoggingModule().FILE_LOGGING_RETENTION_ENABLED);
        assertEquals(1, ModuleManager.getFileLoggingModule().FILE_LOGGING_RETENTION_KEEP_RUNS);
        assertSame(controller, ModuleManager.getFileLoggingControllerModule());
        assertTrue(controller.isRunning());
        assertEquals(liveAppSessionBefore, controller.getRunDirectory().getParent());

        assertFalse(Files.exists(oldest), "the retention delta must prune the oldest session immediately.");
        assertFalse(Files.exists(middle), "the retention delta must prune the middle session immediately.");
        assertFalse(Files.exists(newest), "only the newest keepRuns session may survive.");
        assertTrue(Files.isDirectory(liveAppSessionBefore), "the live app-session must survive.");

        ProcessingResult.success(LogStatus.MESSAGE, "Retention rebuild kept the controller and pruned old sessions.");
        controller.stop();
    }

    private FileLoggingControllerModule startCore(
        LxVariablesInt variables
    ) {
        CoreStarterModule coreStarter = new CoreStarterModule("file-logging-rebuild-test", variables);
        ProcessingResult<Boolean> startResult = coreStarter.processing(variables);

        assertTrue(startResult.getSuccess());

        FileLoggingControllerModule controller = ModuleManager.getFileLoggingControllerModule();
        assertNotNull(controller);
        assertTrue(controller.isRunning());

        return controller;
    }

    private LxVariablesInt fetchBaseVariables() {
        return VariablesModule.of(new HashMap<String, String>())
            .with("FILE_LOGGING_ENABLED", "true")
            .with("FILE_LOGGING_BASE_DIRECTORY", tempDir.toString())
            .with("FILE_LOGGING_MODE", FileLoggingModule.MODE_PER_TYPE)
            .with("FILE_LOGGING_INFO_OUT_PUT", "false")
            .with("DEBUGGING_MODULE_INFO_OUT_PUT", "false");
    }

    private <T> void restoreTyped(
        Class<T> type,
        T module
    ) {
        if (module == null)
            ModuleManager.removeModule(type);
        else
            ModuleManager.getModuleRegistry().storeModule(type, module);
    }
}
