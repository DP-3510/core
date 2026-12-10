package io.github.dp3510.core.tools.debugging;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.configs.DebuggingConfigurations;
import io.github.dp3510.core.configs.FileLoggingConfigurations;
import io.github.dp3510.core.main.CoreStarter;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.terminal.available_commands.configurations_secrets_managment.BuildConfigurationsModulesCommand;
import io.github.dp3510.core.tools.Environment;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public class FileLoggingRebuildIntegrationTest {

    @TempDir
    Path tempDir;

    @AfterEach
    public void cleanUp() {
        FileLoggingController controller = ModuleManager.getFileLoggingController();
        if (controller != null)
            controller.close();

        ModuleManager.setFileLoggingConfigurations(new FileLoggingConfigurations());
        ModuleManager.setFileLoggingController(null);
        ModuleManager.setDebuggingConfigurations(new DebuggingConfigurations());
        ModuleManager.setEnvironment(Environment.system());
    }

    @Test
    public void testRebuildActivatesFileInfoOutputInPlace() throws Exception {
        Environment environment = fetchBaseEnvironment();
        FileLoggingController controller = startCore(environment);
        Path runDirectoryBeforeRebuild = controller.getRunDirectory();

        ModuleManager.setEnvironmentVariable("FILE_LOGGING_INFO_OUT_PUT", "true");
        new BuildConfigurationsModulesCommand().processing();

        assertTrue(ModuleManager.getFileLoggingConfigurations().FILE_LOGGING_INFO_OUT_PUT);
        assertSame(controller, ModuleManager.getFileLoggingController());
        assertEquals(runDirectoryBeforeRebuild, controller.getRunDirectory());

        ProcessingResult.success(LogStatus.INFO, "Rebuild activated file info output.");
        controller.stopWithResult();

        Path infoFile = controller.getRunDirectory().resolve("info.log");
        assertTrue(Files.exists(infoFile));

        String content = new String(Files.readAllBytes(infoFile), StandardCharsets.UTF_8);
        assertTrue(content.contains("Rebuild activated file info output."));
    }

    @Test
    public void testFileLoggingUpdateAppliesWhenAdditionalConfigurationRebuildFails() throws Exception {
        Environment environment = fetchBaseEnvironment();
        FileLoggingController controller = startCore(environment);

        ModuleManager.setEnvironmentVariable("FILE_LOGGING_INFO_OUT_PUT", "true");
        ModuleManager.setEnvironmentVariable("APP_PORT", "wrong");
        new BuildConfigurationsModulesCommand().processing();

        assertTrue(ModuleManager.getFileLoggingConfigurations().FILE_LOGGING_INFO_OUT_PUT);
        assertSame(controller, ModuleManager.getFileLoggingController());

        ProcessingResult.success(LogStatus.INFO, "File logging update survived partial rebuild failure.");
        controller.stopWithResult();

        Path infoFile = controller.getRunDirectory().resolve("info.log");
        assertTrue(Files.exists(infoFile));

        String content = new String(Files.readAllBytes(infoFile), StandardCharsets.UTF_8);
        assertTrue(content.contains("File logging update survived partial rebuild failure."));
    }

    @Test
    public void testConsoleInfoToggleDoesNotActivateFileInfoOutput() throws Exception {
        Environment environment = fetchBaseEnvironment();
        FileLoggingController controller = startCore(environment);

        ModuleManager.setEnvironmentVariable("INFO_OUT_PUT", "true");
        new BuildConfigurationsModulesCommand().processing();

        assertTrue(ModuleManager.getDebuggingConfigurations().INFO_OUT_PUT);
        assertFalse(ModuleManager.getFileLoggingConfigurations().FILE_LOGGING_INFO_OUT_PUT);

        ProcessingResult.success(LogStatus.INFO, "Console only rebuild info entry.");
        controller.stopWithResult();

        Path infoFile = controller.getRunDirectory().resolve("info.log");
        assertFalse(Files.exists(infoFile));
    }

    @Test
    public void testRebuildDoesNotInterruptEnabledFileOutput() throws Exception {
        Environment environment = fetchBaseEnvironment();
        FileLoggingController controller = startCore(environment);

        ModuleManager.setEnvironmentVariable("REBUILD_CONTINUITY_TEST", "changed");
        new BuildConfigurationsModulesCommand().processing();

        assertSame(controller, ModuleManager.getFileLoggingController());

        ProcessingResult.success(LogStatus.MESSAGE, "Message output continued after rebuild.");
        controller.stopWithResult();

        Path messageFile = controller.getRunDirectory().resolve("message.log");
        assertTrue(Files.exists(messageFile));

        String content = new String(Files.readAllBytes(messageFile), StandardCharsets.UTF_8);
        assertTrue(content.contains("Message output continued after rebuild."));
    }

    @Test
    public void testLifecycleChangeRestartsFileLoggingWithNewSettings() throws Exception {
        Environment environment = fetchBaseEnvironment();
        FileLoggingController controller = startCore(environment);

        ModuleManager.setEnvironmentVariable("FILE_LOGGING_MODE", FileLoggingConfigurations.MODE_ALL_IN_ONE);
        new BuildConfigurationsModulesCommand().processing();

        FileLoggingController replacementController = ModuleManager.getFileLoggingController();
        assertNotSame(controller, replacementController);
        assertFalse(controller.isRunning());
        assertTrue(replacementController.isRunning());
        assertEquals(FileLoggingConfigurations.MODE_ALL_IN_ONE, ModuleManager.getFileLoggingConfigurations().FILE_LOGGING_MODE);

        ProcessingResult.success(LogStatus.MESSAGE, "Restarted file logging accepted new settings.");
        replacementController.stopWithResult();

        Path logFile = replacementController.getRunDirectory().resolve("core.log");
        assertTrue(Files.exists(logFile));

        String content = new String(Files.readAllBytes(logFile), StandardCharsets.UTF_8);
        assertTrue(content.contains("Restarted file logging accepted new settings."));
    }

    private FileLoggingController startCore(
        Environment environment
    ) {
        CoreStarter coreStarter = new CoreStarter("file-logging-rebuild-test", environment);
        ProcessingResult<Boolean> startResult = coreStarter.processing(environment);

        assertTrue(startResult.getSuccess());

        FileLoggingController controller = ModuleManager.getFileLoggingController();
        assertNotNull(controller);
        assertTrue(controller.isRunning());

        return controller;
    }

    private Environment fetchBaseEnvironment() {
        return Environment.of(new HashMap<String, String>())
            .with("FILE_LOGGING_ENABLED", "true")
            .with("FILE_LOGGING_BASE_DIRECTORY", tempDir.toString())
            .with("FILE_LOGGING_MODE", FileLoggingConfigurations.MODE_PER_TYPE)
            .with("FILE_LOGGING_INFO_OUT_PUT", "false")
            .with("INFO_OUT_PUT", "false");
    }
}
