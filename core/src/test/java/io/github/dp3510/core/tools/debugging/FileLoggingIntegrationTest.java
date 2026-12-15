package io.github.dp3510.core.tools.debugging;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.builders.env.configurations.FileLoggingConfigurationsBuilder;
import io.github.dp3510.core.configs.FileLoggingConfigurations;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.tools.Environment;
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
import java.util.HashMap;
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
        assertEquals("current-run", controller.getRunDirectory().getFileName().toString());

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
            true,
            true,
            "terminal-session.log"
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
            Path interruptedDirectory = tempDir.resolve("current-run");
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
            Path interruptedDirectory = tempDir.resolve("current-run-2");
            Files.createDirectories(interruptedDirectory);
            String interruptedStartDate = fetchFolderStartDate(interruptedDirectory);

            FileLoggingConfigurations configurations = fetchConfigurations(FileLoggingConfigurations.MODE_ALL_IN_ONE);
            ModuleManager.setFileLoggingConfigurations(configurations);

            FileLoggingController controller = new FileLoggingController(configurations);
            controller.startWithResult();
            ModuleManager.setFileLoggingController(controller);

            assertFalse(Files.exists(interruptedDirectory));
            assertTrue(Files.exists(tempDir.resolve("!" + interruptedStartDate + "-01")));
            assertEquals("current-run", controller.getRunDirectory().getFileName().toString());

            controller.stopWithResult();
        }
        catch (Exception e) {
            fail(e);
        }
    }

    @Test
    public void testLegacyRunFolderIsRecoveredAsInterrupted() {
        try {
            Path legacyDirectory = tempDir.resolve("<run>");
            Files.createDirectories(legacyDirectory);
            Files.write(legacyDirectory.resolve("preserved.log"), "preserved".getBytes(StandardCharsets.UTF_8));
            String legacyStartDate = fetchFolderStartDate(legacyDirectory);

            FileLoggingConfigurations configurations = fetchConfigurations(FileLoggingConfigurations.MODE_ALL_IN_ONE);
            ModuleManager.setFileLoggingConfigurations(configurations);

            FileLoggingController controller = new FileLoggingController(configurations);
            ProcessingResult<Boolean> startResult = controller.startWithResult();
            ModuleManager.setFileLoggingController(controller);

            assertTrue(startResult.getSuccess());
            assertFalse(Files.exists(legacyDirectory));

            Path recoveredDirectory = tempDir.resolve("!" + legacyStartDate + "-01");
            assertTrue(Files.exists(recoveredDirectory));
            assertTrue(Files.exists(recoveredDirectory.resolve("preserved.log")));
            assertEquals("current-run", controller.getRunDirectory().getFileName().toString());

            controller.stopWithResult();
        }
        catch (Exception e) {
            fail(e);
        }
    }

    @Test
    public void testLegacyNumberedRunFolderIsRecoveredAsInterrupted() {
        try {
            Path legacyDirectory = tempDir.resolve("<run>-3");
            Files.createDirectories(legacyDirectory);
            String legacyStartDate = fetchFolderStartDate(legacyDirectory);

            FileLoggingConfigurations configurations = fetchConfigurations(FileLoggingConfigurations.MODE_ALL_IN_ONE);
            ModuleManager.setFileLoggingConfigurations(configurations);

            FileLoggingController controller = new FileLoggingController(configurations);
            controller.startWithResult();
            ModuleManager.setFileLoggingController(controller);

            assertFalse(Files.exists(legacyDirectory));
            assertTrue(Files.exists(tempDir.resolve("!" + legacyStartDate + "-01")));
            assertEquals("current-run", controller.getRunDirectory().getFileName().toString());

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
            Path collisionFile = tempDir.resolve("current-run");
            Files.write(collisionFile, "collision".getBytes(StandardCharsets.UTF_8));

            FileLoggingConfigurations configurations = fetchConfigurations(FileLoggingConfigurations.MODE_ALL_IN_ONE);
            ModuleManager.setFileLoggingConfigurations(configurations);

            FileLoggingController controller = new FileLoggingController(configurations);
            ProcessingResult<Boolean> startResult = controller.startWithResult();
            ModuleManager.setFileLoggingController(controller);

            assertTrue(startResult.getSuccess());
            assertEquals("current-run-2", controller.getRunDirectory().getFileName().toString());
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
            assertEquals("current-run", controller.getRunDirectory().getFileName().toString());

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
            true,
            true,
            "terminal-session.log"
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

    @Test
    public void testTerminalSessionCaptureMirrorsConsoleAndInputIntoRunDirectory() throws Exception {
        FileLoggingConfigurations configurations = fetchConfigurations(FileLoggingConfigurations.MODE_ALL_IN_ONE);
        ModuleManager.setFileLoggingConfigurations(configurations);

        FileLoggingController controller = new FileLoggingController(configurations);
        ProcessingResult<Boolean> startResult = controller.startWithResult();
        ModuleManager.setFileLoggingController(controller);

        try {
            assertTrue(startResult.getSuccess());

            System.out.println("session-mirror-console-marker");

            ProcessingResult<Boolean> recordResult = controller.recordTerminalSessionInput("$ help", "command");
            assertTrue(recordResult.getSuccess());
            assertTrue(recordResult.getData());

            assertTrue(controller.stopWithResult().getSuccess());
        }
        finally {
            controller.close();
        }

        // the run directory was renamed on finish and the session file moved with
        // it, which proves the capture writer was flushed and closed before the rename
        Path sessionFile = controller.getRunDirectory().resolve("terminal-session.log");
        assertTrue(Files.exists(sessionFile));

        String content = new String(Files.readAllBytes(sessionFile), StandardCharsets.UTF_8);
        assertTrue(content.contains("session-mirror-console-marker"));
        assertTrue(content.contains("[user-input:command] $ help"));
        assertFalse(content.contains("\u001B["));
    }

    @Test
    public void testTerminalSessionCaptureDisabledProducesNoSessionFile() throws Exception {
        FileLoggingConfigurations configurations = new FileLoggingConfigurations(
            true,
            tempDir.toString(),
            FileLoggingConfigurations.MODE_ALL_IN_ONE,
            "core.log",
            false,
            true,
            true,
            true,
            true,
            true,
            false,
            "terminal-session.log"
        );
        ModuleManager.setFileLoggingConfigurations(configurations);

        FileLoggingController controller = new FileLoggingController(configurations);
        controller.startWithResult();
        ModuleManager.setFileLoggingController(controller);

        try {
            System.out.println("disabled-capture-console-marker");

            ProcessingResult<Boolean> recordResult = controller.recordTerminalSessionInput("$ help", "command");
            assertTrue(recordResult.getSuccess());
            assertFalse(recordResult.getData());

            ProcessingResult<Boolean> entryResult = controller.recordTerminalSessionEntry("[perf-stats] 2026-12-14 10:00:00.000 perf [cpu 12%]");
            assertTrue(entryResult.getSuccess());
            assertFalse(entryResult.getData());

            assertTrue(controller.stopWithResult().getSuccess());
        }
        finally {
            controller.close();
        }

        assertFalse(Files.exists(controller.getRunDirectory().resolve("terminal-session.log")));
        assertTrue(Files.exists(controller.getRunDirectory().resolve("core.log")));
    }

    @Test
    public void testTerminalSessionCaptureStartFailureDoesNotFailFileLogging() throws Exception {
        // the session file name points into a directory that does not exist, so
        // the capture writer cannot be created; file logging itself must continue
        FileLoggingConfigurations configurations = new FileLoggingConfigurations(
            true,
            tempDir.toString(),
            FileLoggingConfigurations.MODE_ALL_IN_ONE,
            "core.log",
            false,
            true,
            true,
            true,
            true,
            true,
            true,
            "missing-dir/terminal-session.log"
        );
        ModuleManager.setFileLoggingConfigurations(configurations);

        FileLoggingController controller = new FileLoggingController(configurations);
        ProcessingResult<Boolean> startResult = controller.startWithResult();
        ModuleManager.setFileLoggingController(controller);

        try {
            assertTrue(startResult.getSuccess());
            assertTrue(controller.isRunning());

            ProcessingResult.success(LogStatus.MESSAGE, "File logging survived capture failure.");

            assertTrue(controller.stopWithResult().getSuccess());
        }
        finally {
            controller.close();
        }

        Path logFile = controller.getRunDirectory().resolve("core.log");
        assertTrue(Files.exists(logFile));

        String content = new String(Files.readAllBytes(logFile), StandardCharsets.UTF_8);
        assertTrue(content.contains("File logging survived capture failure."));
        assertFalse(Files.exists(controller.getRunDirectory().resolve("missing-dir")));
    }

    @Test
    public void testRecordTerminalSessionEntryWritesIntoSessionFile() throws Exception {
        FileLoggingConfigurations configurations = fetchConfigurations(FileLoggingConfigurations.MODE_ALL_IN_ONE);
        ModuleManager.setFileLoggingConfigurations(configurations);

        FileLoggingController controller = new FileLoggingController(configurations);
        controller.startWithResult();
        ModuleManager.setFileLoggingController(controller);

        try {
            ProcessingResult<Boolean> recordResult = controller.recordTerminalSessionEntry("[perf-stats] 2026-12-14 10:00:00.000 perf [cpu 12%]");
            assertTrue(recordResult.getSuccess());
            assertTrue(recordResult.getData());

            assertTrue(controller.stopWithResult().getSuccess());
        }
        finally {
            controller.close();
        }

        Path sessionFile = controller.getRunDirectory().resolve("terminal-session.log");
        assertTrue(Files.exists(sessionFile));

        String content = new String(Files.readAllBytes(sessionFile), StandardCharsets.UTF_8);
        assertTrue(content.contains("[perf-stats] 2026-12-14 10:00:00.000 perf [cpu 12%]"));
    }

    @Test
    public void testRecordTerminalSessionEntryOnInactiveControllerIsNoOp() {
        FileLoggingController controller = new FileLoggingController(new FileLoggingConfigurations());

        // a controller that never started reports the capture as inactive
        ProcessingResult<Boolean> inactiveResult = controller.recordTerminalSessionEntry("[perf-stats] entry");
        assertTrue(inactiveResult.getSuccess());
        assertFalse(inactiveResult.getData());

        assertFalse(controller.recordTerminalSessionEntry(null).getSuccess());
        assertFalse(controller.recordTerminalSessionEntry("").getSuccess());
    }

    @Test
    public void testSessionFileNameEqualToAllInOneFileNameFailsValidation() {
        HashMap<String, String> values = new HashMap<>();
        values.put("FILE_LOGGING_ENABLED", "true");
        values.put("FILE_LOGGING_BASE_DIRECTORY", tempDir.toString());
        values.put("FILE_LOGGING_ALL_IN_ONE_FILE_NAME", "shared.log");
        values.put("FILE_LOGGING_TERMINAL_SESSION_FILE_NAME", "shared.log");

        ProcessingResult<FileLoggingConfigurations> result = FileLoggingConfigurationsBuilder.processing(Environment.of(values));

        assertFalse(result.getSuccess());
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
            true,
            true,
            "terminal-session.log"
        );
    }
}
