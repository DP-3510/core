package io.github.dp3510.core.tools.debugging;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.configs.FileLoggingConfigurations;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public class FileLoggingIntegrationTest {

    private static final DateTimeFormatter RUN_DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy.MM.dd");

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
        assertEquals("<run>", controller.getRunDirectory().getFileName().toString());

        ProcessingResult.success(LogStatus.MESSAGE, "File logging integration message.");
        ProcessingResult.success(LogStatus.INFO, "This info message must not be written.");

        ProcessingResult<Boolean> stopResult = controller.stopWithResult();

        assertTrue(stopResult.getSuccess());
        assertTrue(controller.getRunDirectory().getFileName().toString().matches("\\d{4}\\.\\d{2}\\.\\d{2}-01"));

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
    public void testMixedFileLoggingWritesEnabledStatusesIntoBothFiles() throws Exception {
        FileLoggingConfigurations configurations = new FileLoggingConfigurations(
            true,
            tempDir.toString(),
            FileLoggingConfigurations.MODE_MIXED,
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

        ProcessingResult.success(LogStatus.MESSAGE, "Mixed message entry.");
        LogOutput.print("Mixed null status entry.", false);

        controller.stopWithResult();

        Path messageFile = controller.getRunDirectory().resolve("message.log");
        Path allInOneFile = controller.getRunDirectory().resolve("core.log");

        assertTrue(Files.exists(messageFile));
        assertTrue(Files.exists(allInOneFile));

        String messageContent = new String(Files.readAllBytes(messageFile), StandardCharsets.UTF_8);
        String allInOneContent = new String(Files.readAllBytes(allInOneFile), StandardCharsets.UTF_8);

        assertTrue(messageContent.contains("Mixed message entry."));
        assertFalse(messageContent.contains("Mixed null status entry."));
        assertTrue(allInOneContent.contains("Mixed message entry."));
        assertTrue(allInOneContent.contains("Mixed null status entry."));
    }

    @Test
    public void testInterruptedRunFolderIsRecoveredWithCreationDateAndIndex() {
        try {
            Path interruptedDirectory = tempDir.resolve("<run>");
            Files.createDirectories(interruptedDirectory);
            Files.write(interruptedDirectory.resolve("preserved.log"), "preserved".getBytes(StandardCharsets.UTF_8));
            Files.setLastModifiedTime(interruptedDirectory, FileTime.from(Instant.parse("2020-01-02T03:04:05Z")));

            String interruptedStartDate = fetchFolderStartDate(interruptedDirectory);

            FileLoggingConfigurations configurations = fetchConfigurations(FileLoggingConfigurations.MODE_ALL_IN_ONE);
            ModuleManager.setFileLoggingConfigurations(configurations);

            FileLoggingController controller = new FileLoggingController(configurations);
            ProcessingResult<Boolean> startResult = controller.startWithResult();
            ModuleManager.setFileLoggingController(controller);

            assertTrue(startResult.getSuccess());
            assertFalse(Files.exists(interruptedDirectory.resolve("preserved.log")));

            Path recoveredDirectory = tempDir.resolve("!" + interruptedStartDate + "-01");
            assertTrue(Files.exists(recoveredDirectory));
            assertTrue(Files.exists(recoveredDirectory.resolve("preserved.log")));

            controller.stopWithResult();
        }
        catch (Exception e) {
            fail(e);
        }
    }

    @Test
    public void testInterruptedNumberedRunFolderIsRecovered() {
        try {
            Path interruptedDirectory = tempDir.resolve("<run>-2");
            Files.createDirectories(interruptedDirectory);
            String interruptedStartDate = fetchFolderStartDate(interruptedDirectory);

            FileLoggingConfigurations configurations = fetchConfigurations(FileLoggingConfigurations.MODE_ALL_IN_ONE);
            ModuleManager.setFileLoggingConfigurations(configurations);

            FileLoggingController controller = new FileLoggingController(configurations);
            controller.startWithResult();
            ModuleManager.setFileLoggingController(controller);

            assertFalse(Files.exists(interruptedDirectory));
            assertTrue(Files.exists(tempDir.resolve("!" + interruptedStartDate + "-01")));
            assertEquals("<run>", controller.getRunDirectory().getFileName().toString());

            controller.stopWithResult();
        }
        catch (Exception e) {
            fail(e);
        }
    }

    @Test
    public void testArchivedRunIndexesAreSharedWithAbnormalRuns() {
        try {
            String currentDate = RUN_DATE_FORMATTER.format(ZonedDateTime.now());
            Files.createDirectories(tempDir.resolve("!" + currentDate + "-01"));

            FileLoggingConfigurations configurations = fetchConfigurations(FileLoggingConfigurations.MODE_ALL_IN_ONE);
            ModuleManager.setFileLoggingConfigurations(configurations);

            FileLoggingController controller = new FileLoggingController(configurations);
            controller.startWithResult();
            ModuleManager.setFileLoggingController(controller);
            controller.stopWithResult();

            assertEquals(currentDate + "-02", controller.getRunDirectory().getFileName().toString());
        }
        catch (Exception e) {
            fail(e);
        }
    }

    @Test
    public void testArchivedRunIndexesIncrementWithinOneDay() {
        try {
            FileLoggingConfigurations configurations = fetchConfigurations(FileLoggingConfigurations.MODE_ALL_IN_ONE);
            ModuleManager.setFileLoggingConfigurations(configurations);

            FileLoggingController firstController = new FileLoggingController(configurations);
            firstController.startWithResult();
            ModuleManager.setFileLoggingController(firstController);
            firstController.stopWithResult();

            String firstDirectoryName = firstController.getRunDirectory().getFileName().toString();
            assertTrue(firstDirectoryName.matches("\\d{4}\\.\\d{2}\\.\\d{2}-01"));

            FileLoggingController secondController = new FileLoggingController(configurations);
            secondController.startWithResult();
            ModuleManager.setFileLoggingController(secondController);
            secondController.stopWithResult();

            String secondDirectoryName = secondController.getRunDirectory().getFileName().toString();
            String firstStartDate = firstDirectoryName.substring(0, firstDirectoryName.length() - 3);
            assertEquals(firstStartDate + "-02", secondDirectoryName);
        }
        catch (Exception e) {
            fail(e);
        }
    }

    @Test
    public void testActiveRunFolderCollisionUsesNumberedFallback() {
        try {
            Path collisionFile = tempDir.resolve("<run>");
            Files.write(collisionFile, "collision".getBytes(StandardCharsets.UTF_8));

            FileLoggingConfigurations configurations = fetchConfigurations(FileLoggingConfigurations.MODE_ALL_IN_ONE);
            ModuleManager.setFileLoggingConfigurations(configurations);

            FileLoggingController controller = new FileLoggingController(configurations);
            ProcessingResult<Boolean> startResult = controller.startWithResult();
            ModuleManager.setFileLoggingController(controller);

            assertTrue(startResult.getSuccess());
            assertEquals("<run>-2", controller.getRunDirectory().getFileName().toString());
            assertTrue(Files.isRegularFile(collisionFile));

            controller.stopWithResult();
        }
        catch (Exception e) {
            fail(e);
        }
    }

    @Test
    public void testLegacyRunningFoldersAreNotRecovered() {
        try {
            Path legacyDirectory = tempDir.resolve("running-2026.12.08-10:00:00");
            Files.createDirectories(legacyDirectory);

            FileLoggingConfigurations configurations = fetchConfigurations(FileLoggingConfigurations.MODE_ALL_IN_ONE);
            ModuleManager.setFileLoggingConfigurations(configurations);

            FileLoggingController controller = new FileLoggingController(configurations);
            controller.startWithResult();
            ModuleManager.setFileLoggingController(controller);

            assertTrue(Files.isDirectory(legacyDirectory));
            assertEquals("<run>", controller.getRunDirectory().getFileName().toString());

            controller.stopWithResult();

            assertTrue(Files.isDirectory(legacyDirectory));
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

    private String fetchFolderStartDate(
        Path directory
    ) throws IOException {
        BasicFileAttributes attributes = Files.readAttributes(directory, BasicFileAttributes.class);
        FileTime creationTime = attributes.creationTime();
        if (creationTime == null || creationTime.toMillis() == 0)
            creationTime = attributes.lastModifiedTime();

        return RUN_DATE_FORMATTER.format(ZonedDateTime.ofInstant(creationTime.toInstant(), ZoneId.systemDefault()));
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
