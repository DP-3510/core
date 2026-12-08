package core.tools.debugging;

import static org.junit.jupiter.api.Assertions.*;

import core.configs.FileLoggingConfigurations;
import core.main.ModuleManager;
import core.tools.debugging.ProcessingResult.LogStatus;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public class FileLoggingIntegrationTest {

    @TempDir
    Path tempDir;

    @AfterEach
    public void cleanUp() {
        FileLoggingController controller = ModuleManager.getFileLoggingController();
        if (controller != null)
            controller.close();

        ModuleManager.setFileLoggingConfigurations(new FileLoggingConfigurations());
        ModuleManager.setFileLoggingController(null);
    }

    @Test
    public void testAllInOneFileLoggingAndGracefulRunFolderRename() throws Exception {
        FileLoggingConfigurations configurations = fetchConfigurations(FileLoggingConfigurations.MODE_ALL_IN_ONE);
        ModuleManager.setFileLoggingConfigurations(configurations);

        FileLoggingController controller = new FileLoggingController(configurations);
        ProcessingResult<Boolean> startResult = controller.startWithResult();
        ModuleManager.setFileLoggingController(controller);

        assertTrue(startResult.getSuccess());
        assertNotNull(controller.getRunDirectory());
        assertTrue(controller.getRunDirectory().getFileName().toString().startsWith("running-"));

        String runningDirectoryName = controller.getRunDirectory().getFileName().toString();
        String startTime = runningDirectoryName.substring("running-".length());

        ProcessingResult.success(LogStatus.MESSAGE, "File logging integration message.");
        ProcessingResult.success(LogStatus.INFO, "This info message must not be written.");

        ProcessingResult<Boolean> stopResult = controller.stopWithResult();

        assertTrue(stopResult.getSuccess());
        assertTrue(controller.getRunDirectory().getFileName().toString().startsWith(startTime + "-"));

        Path logFile = controller.getRunDirectory().resolve("core.log");
        assertTrue(Files.exists(logFile));

        String content = new String(Files.readAllBytes(logFile), StandardCharsets.UTF_8);
        assertTrue(content.contains("File logging integration message."));
        assertFalse(content.contains("This info message must not be written."));
        assertFalse(content.contains("\u001B["));
    }

    @Test
    public void testPerTypeFileLoggingWritesStatusesIntoSeparateFiles() throws Exception {
        FileLoggingConfigurations configurations = fetchConfigurations(FileLoggingConfigurations.MODE_PER_TYPE);
        ModuleManager.setFileLoggingConfigurations(configurations);

        FileLoggingController controller = new FileLoggingController(configurations);
        ProcessingResult<Boolean> startResult = controller.startWithResult();
        ModuleManager.setFileLoggingController(controller);

        assertTrue(startResult.getSuccess());

        ProcessingResult.success(LogStatus.MESSAGE, "Per type message entry.");
        ProcessingResult.error(LogStatus.ERROR, "Per type error entry.");
        ProcessingResult.success(LogStatus.INFO, "Per type disabled info entry.");

        controller.stopWithResult();

        Path messageFile = controller.getRunDirectory().resolve("message.log");
        Path errorFile = controller.getRunDirectory().resolve("error.log");
        Path infoFile = controller.getRunDirectory().resolve("info.log");

        assertTrue(Files.exists(messageFile));
        assertTrue(Files.exists(errorFile));
        assertFalse(Files.exists(infoFile));

        String messageContent = new String(Files.readAllBytes(messageFile), StandardCharsets.UTF_8);
        String errorContent = new String(Files.readAllBytes(errorFile), StandardCharsets.UTF_8);

        assertTrue(messageContent.contains("Per type message entry."));
        assertFalse(messageContent.contains("Per type error entry."));
        assertTrue(errorContent.contains("Per type error entry."));
    }

    @Test
    public void testInterruptedRunFolderIsMarkedWithUnknownEndTime() {
        try {
            Path interruptedDirectory = tempDir.resolve("running-2026.12.08-10:00:00");
            Files.createDirectories(interruptedDirectory);

            FileLoggingConfigurations configurations = fetchConfigurations(FileLoggingConfigurations.MODE_ALL_IN_ONE);
            ModuleManager.setFileLoggingConfigurations(configurations);

            FileLoggingController controller = new FileLoggingController(configurations);
            ProcessingResult<Boolean> startResult = controller.startWithResult();
            ModuleManager.setFileLoggingController(controller);

            assertTrue(startResult.getSuccess());
            assertFalse(Files.exists(interruptedDirectory));
            assertTrue(Files.exists(tempDir.resolve("!2026.12.08-10:00:00-unknown")));

            controller.stopWithResult();
        }
        catch (Exception e) {
            fail(e);
        }
    }

    @Test
    public void testFileLoggingTypeTogglesAreIndependentFromConsoleToggles() throws Exception {
        FileLoggingConfigurations configurations = new FileLoggingConfigurations(
            true,
            tempDir.toString(),
            FileLoggingConfigurations.MODE_ALL_IN_ONE,
            "core.log",
            true,
            true,
            true,
            true,
            true,
            true
        );
        ModuleManager.setFileLoggingConfigurations(configurations);

        FileLoggingController controller = new FileLoggingController(configurations);
        controller.startWithResult();
        ModuleManager.setFileLoggingController(controller);

        ProcessingResult.success(LogStatus.INFO, "Info entry written only because file output is enabled.");
        controller.stopWithResult();

        Path logFile = controller.getRunDirectory().resolve("core.log");
        String content = new String(Files.readAllBytes(logFile), StandardCharsets.UTF_8);

        assertTrue(content.contains("Info entry written only because file output is enabled."));
    }

    private FileLoggingConfigurations fetchConfigurations(
        String mode
    ) {
        return new FileLoggingConfigurations(
            true,
            tempDir.toString(),
            mode,
            "core.log",
            false,
            true,
            true,
            true,
            true,
            true
        );
    }
}
