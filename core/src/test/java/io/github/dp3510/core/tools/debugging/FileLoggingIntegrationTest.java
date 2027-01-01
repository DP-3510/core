package io.github.dp3510.core.tools.debugging;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.builders.variables.modules.FileLoggingModuleBuilder;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.modules.MainModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.tools.VariablesModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.interfaces.logging.LxLogSinkInt;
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
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@Tag("integration")
public class FileLoggingIntegrationTest {

    private static final DateTimeFormatter RUN_DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy.MM.dd");

    @TempDir
    Path tempDir;

    @AfterEach
    public void cleanUp() {
        FileLoggingControllerModule controller = ModuleManager.getFileLoggingControllerModule();
        if (controller != null)
            controller.close();

        ModuleManager.setFileLoggingModule(new FileLoggingModule());
        ModuleManager.setFileLoggingControllerModule(null);
        ModuleManager.setMainModule(new MainModule());
    }

    @Test
    public void testAllInOneFileLoggingAndGracefulRunFolderRename() throws Exception {
        FileLoggingModule fileLoggingModule = fetchFileLoggingModule(FileLoggingModule.MODE_ALL_IN_ONE);
        ModuleManager.setFileLoggingModule(fileLoggingModule);

        FileLoggingControllerModule controller = new FileLoggingControllerModule(fileLoggingModule);
        ProcessingResult<Boolean> startResult = controller.start();
        ModuleManager.setFileLoggingControllerModule(controller);

        assertTrue(startResult.getSuccess());
        assertNotNull(controller.getRunDirectory());
        assertEquals("current-run", controller.getRunDirectory().getFileName().toString());

        // two-level tree: <base>/<app-session>/current-run
        Path appSessionDirectory = controller.getRunDirectory().getParent();
        assertNotNull(appSessionDirectory);
        assertEquals(tempDir, appSessionDirectory.getParent());
        assertTrue(appSessionDirectory.getFileName().toString().matches("app-\\d{4}\\.\\d{2}\\.\\d{2}-0"));
        assertTrue(Files.isDirectory(appSessionDirectory.resolve("current-run")));

        ProcessingResult.success(LogStatus.MESSAGE, "File logging integration message.");
        ProcessingResult.success(LogStatus.INFO, "This info message must not be written.");

        ProcessingResult<Boolean> stopResult = controller.stop();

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
        FileLoggingModule fileLoggingModule = fetchFileLoggingModule(FileLoggingModule.MODE_PER_TYPE);
        ModuleManager.setFileLoggingModule(fileLoggingModule);

        FileLoggingControllerModule controller = new FileLoggingControllerModule(fileLoggingModule);
        ProcessingResult<Boolean> startResult = controller.start();
        ModuleManager.setFileLoggingControllerModule(controller);

        assertTrue(startResult.getSuccess());

        ProcessingResult.success(LogStatus.MESSAGE, "Per type message entry.");
        ProcessingResult.error(LogStatus.ERROR, "Per type error entry.");
        ProcessingResult.success(LogStatus.INFO, "Per type disabled info entry.");

        controller.stop();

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
        FileLoggingModule fileLoggingModule = new FileLoggingModule(
            true,
            tempDir.toString(),
            FileLoggingModule.MODE_MIXED,
            "core.log",
            true,
            true,
            true,
            true,
            true,
            true,
            true,
            "terminal-session.log",
            "tasks",
            true
        );

        ModuleManager.setFileLoggingModule(fileLoggingModule);

        FileLoggingControllerModule controller = new FileLoggingControllerModule(fileLoggingModule);
        controller.start();
        ModuleManager.setFileLoggingControllerModule(controller);

        ProcessingResult.success(LogStatus.MESSAGE, "Mixed message entry.");
        LogOutputModule.getInstance().print("Mixed null status entry.", false);

        controller.stop();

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
            Path appSessionDirectory = Files.createDirectories(tempDir.resolve("recovered-app-session"));
            Path interruptedDirectory = Files.createDirectories(appSessionDirectory.resolve("current-run"));
            Files.write(interruptedDirectory.resolve("preserved.log"), "preserved".getBytes(StandardCharsets.UTF_8));
            Files.setLastModifiedTime(interruptedDirectory, FileTime.from(Instant.parse("2020-01-02T03:04:05Z")));

            String interruptedStartDate = fetchFolderStartDate(interruptedDirectory);

            FileLoggingModule fileLoggingModule = fetchFileLoggingModule(FileLoggingModule.MODE_ALL_IN_ONE);
            ModuleManager.setFileLoggingModule(fileLoggingModule);

            FileLoggingControllerModule controller = new FileLoggingControllerModule(fileLoggingModule);
            ProcessingResult<Boolean> startResult = controller.start();
            ModuleManager.setFileLoggingControllerModule(controller);

            assertTrue(startResult.getSuccess());
            assertFalse(Files.exists(interruptedDirectory.resolve("preserved.log")));

            // the interrupted date-session is recovered INSIDE its own
            // app-session directory as !yyyy.MM.dd-NN
            Path recoveredDirectory = appSessionDirectory.resolve("!" + interruptedStartDate + "-01");
            assertTrue(Files.exists(recoveredDirectory));
            assertTrue(Files.exists(recoveredDirectory.resolve("preserved.log")));
            assertFalse(Files.exists(tempDir.resolve("!" + interruptedStartDate + "-01")));

            controller.stop();
        }
        catch (Exception e) {
            fail(e);
        }
    }

    @Test
    public void testInterruptedNumberedRunFolderIsRecovered() {
        try {
            Path appSessionDirectory = Files.createDirectories(tempDir.resolve("numbered-app-session"));
            Path interruptedDirectory = Files.createDirectories(appSessionDirectory.resolve("current-run-2"));
            String interruptedStartDate = fetchFolderStartDate(interruptedDirectory);

            FileLoggingModule fileLoggingModule = fetchFileLoggingModule(FileLoggingModule.MODE_ALL_IN_ONE);
            ModuleManager.setFileLoggingModule(fileLoggingModule);

            FileLoggingControllerModule controller = new FileLoggingControllerModule(fileLoggingModule);
            controller.start();
            ModuleManager.setFileLoggingControllerModule(controller);

            assertFalse(Files.exists(interruptedDirectory));
            assertTrue(Files.exists(appSessionDirectory.resolve("!" + interruptedStartDate + "-01")));
            assertEquals("current-run", controller.getRunDirectory().getFileName().toString());

            controller.stop();
        }
        catch (Exception e) {
            fail(e);
        }
    }

    @Test
    public void testLegacyRunFolderIsRecoveredAsInterrupted() {
        try {
            Path appSessionDirectory = Files.createDirectories(tempDir.resolve("legacy-app-session"));
            Path legacyDirectory = Files.createDirectories(appSessionDirectory.resolve("<run>"));
            Files.write(legacyDirectory.resolve("preserved.log"), "preserved".getBytes(StandardCharsets.UTF_8));
            String legacyStartDate = fetchFolderStartDate(legacyDirectory);

            FileLoggingModule fileLoggingModule = fetchFileLoggingModule(FileLoggingModule.MODE_ALL_IN_ONE);
            ModuleManager.setFileLoggingModule(fileLoggingModule);

            FileLoggingControllerModule controller = new FileLoggingControllerModule(fileLoggingModule);
            ProcessingResult<Boolean> startResult = controller.start();
            ModuleManager.setFileLoggingControllerModule(controller);

            assertTrue(startResult.getSuccess());
            assertFalse(Files.exists(legacyDirectory));

            Path recoveredDirectory = appSessionDirectory.resolve("!" + legacyStartDate + "-01");
            assertTrue(Files.exists(recoveredDirectory));
            assertTrue(Files.exists(recoveredDirectory.resolve("preserved.log")));
            assertEquals("current-run", controller.getRunDirectory().getFileName().toString());

            controller.stop();
        }
        catch (Exception e) {
            fail(e);
        }
    }

    @Test
    public void testLegacyNumberedRunFolderIsRecoveredAsInterrupted() {
        try {
            Path appSessionDirectory = Files.createDirectories(tempDir.resolve("legacy-numbered-app-session"));
            Path legacyDirectory = Files.createDirectories(appSessionDirectory.resolve("<run>-3"));
            String legacyStartDate = fetchFolderStartDate(legacyDirectory);

            FileLoggingModule fileLoggingModule = fetchFileLoggingModule(FileLoggingModule.MODE_ALL_IN_ONE);
            ModuleManager.setFileLoggingModule(fileLoggingModule);

            FileLoggingControllerModule controller = new FileLoggingControllerModule(fileLoggingModule);
            controller.start();
            ModuleManager.setFileLoggingControllerModule(controller);

            assertFalse(Files.exists(legacyDirectory));
            assertTrue(Files.exists(appSessionDirectory.resolve("!" + legacyStartDate + "-01")));
            assertEquals("current-run", controller.getRunDirectory().getFileName().toString());

            controller.stop();
        }
        catch (Exception e) {
            fail(e);
        }
    }

    @Test
    public void testFlatLayoutInterruptedRunIsQuarantined() {
        try {
            // pre-change flat layout: a current-run directory directly under the
            // base directory is not an app-session child — the ws-b
            // quarantine pass moves it into orphaned-flat-layout/ (never
            // deletes it, never merges it into the live tree)
            Path flatDirectory = Files.createDirectories(tempDir.resolve("current-run"));
            Files.write(flatDirectory.resolve("preserved.log"), "preserved".getBytes(StandardCharsets.UTF_8));

            FileLoggingModule fileLoggingModule = fetchFileLoggingModule(FileLoggingModule.MODE_ALL_IN_ONE);
            ModuleManager.setFileLoggingModule(fileLoggingModule);

            FileLoggingControllerModule controller = new FileLoggingControllerModule(fileLoggingModule);
            controller.start();
            ModuleManager.setFileLoggingControllerModule(controller);

            Path quarantineDirectory = tempDir.resolve("orphaned-flat-layout");
            Path quarantinedDirectory = quarantineDirectory.resolve("current-run");

            assertFalse(Files.isDirectory(flatDirectory),
                "The flat current-run must be moved out of the base directory.");
            assertTrue(Files.isDirectory(quarantinedDirectory));
            assertTrue(Files.exists(quarantinedDirectory.resolve("preserved.log")),
                "Quarantine must preserve the folder content.");
            assertEquals("current-run", controller.getRunDirectory().getFileName().toString());
            assertNotEquals(tempDir, controller.getRunDirectory().getParent());

            controller.stop();

            assertTrue(Files.isDirectory(quarantinedDirectory),
                "The quarantined folder must survive the run finish.");
        }
        catch (Exception e) {
            fail(e);
        }
    }

    @Test
    public void testArchivedRunIndexesAreSharedWithAbnormalRuns() {
        try {
            Path appSessionDirectory = Files.createDirectories(tempDir.resolve("indexed-app-session"));
            Path interruptedDirectory = Files.createDirectories(appSessionDirectory.resolve("current-run"));
            String interruptedStartDate = fetchFolderStartDate(interruptedDirectory);
            Files.createDirectories(appSessionDirectory.resolve("!" + interruptedStartDate + "-01"));

            FileLoggingModule fileLoggingModule = fetchFileLoggingModule(FileLoggingModule.MODE_ALL_IN_ONE);
            ModuleManager.setFileLoggingModule(fileLoggingModule);

            FileLoggingControllerModule controller = new FileLoggingControllerModule(fileLoggingModule);
            controller.start();
            ModuleManager.setFileLoggingControllerModule(controller);

            // the recovered date-session continues the per-app-session index
            // sequence shared with the abnormal (!-prefixed) runs
            assertTrue(Files.isDirectory(appSessionDirectory.resolve("!" + interruptedStartDate + "-02")));

            controller.stop();
        }
        catch (Exception e) {
            fail(e);
        }
    }

    @Test
    public void testSequentialRunsProduceDistinctAppSessionDirectories() {
        try {
            FileLoggingModule fileLoggingModule = fetchFileLoggingModule(FileLoggingModule.MODE_ALL_IN_ONE);
            ModuleManager.setFileLoggingModule(fileLoggingModule);

            FileLoggingControllerModule firstController = new FileLoggingControllerModule(fileLoggingModule);
            firstController.start();
            ModuleManager.setFileLoggingControllerModule(firstController);
            firstController.stop();

            Path firstAppSessionDirectory = firstController.getRunDirectory().getParent();
            String firstDirectoryName = firstController.getRunDirectory().getFileName().toString();
            assertTrue(firstDirectoryName.matches("\\d{4}\\.\\d{2}\\.\\d{2}-01"));

            FileLoggingControllerModule secondController = new FileLoggingControllerModule(fileLoggingModule);
            secondController.start();
            ModuleManager.setFileLoggingControllerModule(secondController);
            secondController.stop();

            Path secondAppSessionDirectory = secondController.getRunDirectory().getParent();
            String secondDirectoryName = secondController.getRunDirectory().getFileName().toString();

            // each run owns a fresh app-session directory, so the level-2
            // date-session index restarts at -01 inside it
            assertNotEquals(firstAppSessionDirectory, secondAppSessionDirectory);
            assertEquals(tempDir, secondAppSessionDirectory.getParent());
            assertTrue(secondDirectoryName.matches("\\d{4}\\.\\d{2}\\.\\d{2}-01"));
        }
        catch (Exception e) {
            fail(e);
        }
    }

    @Test
    public void testAppSessionDirectoryNameUsesSanitizedAppName() throws Exception {
        ModuleManager.setMainModule(new MainModule(false, false, "My Cool App!"));

        FileLoggingModule fileLoggingModule = fetchFileLoggingModule(FileLoggingModule.MODE_ALL_IN_ONE);
        ModuleManager.setFileLoggingModule(fileLoggingModule);

        FileLoggingControllerModule controller = new FileLoggingControllerModule(fileLoggingModule);
        controller.start();
        ModuleManager.setFileLoggingControllerModule(controller);

        Path appSessionDirectory = controller.getRunDirectory().getParent();
        assertTrue(appSessionDirectory.getFileName().toString().matches("my-cool-app-\\d{4}\\.\\d{2}\\.\\d{2}-0"));

        controller.stop();
    }

    @Test
    public void testAppSessionRunIndexIncrementsPerDate() throws Exception {
        ModuleManager.setMainModule(new MainModule());

        // occupy the first two per-date run indexes; the controller's
        // base-directory scan must pick the next free index 2. Legacy
        // timestamp names for the same date must NOT count as indexes
        String runDate = LogSessionDirectoryNaming.DATE_SESSION_DATE_FORMATTER.format(ZonedDateTime.now());
        Files.createDirectories(tempDir.resolve("app-" + runDate + "-0"));
        Files.createDirectories(tempDir.resolve("app-" + runDate + "-1"));
        Files.createDirectories(tempDir.resolve("app-" + runDate + "-235959"));

        FileLoggingModule fileLoggingModule = fetchFileLoggingModule(FileLoggingModule.MODE_ALL_IN_ONE);
        ModuleManager.setFileLoggingModule(fileLoggingModule);

        FileLoggingControllerModule controller = new FileLoggingControllerModule(fileLoggingModule);
        ProcessingResult<Boolean> startResult = controller.start();
        ModuleManager.setFileLoggingControllerModule(controller);

        assertTrue(startResult.getSuccess());

        Path appSessionDirectory = controller.getRunDirectory().getParent();
        assertEquals("app-" + runDate + "-2", appSessionDirectory.getFileName().toString());

        controller.stop();
    }

    // note: the level-2 current-run-N collision fallback inside fetchUniquePath
    // is unreachable from outside because every run creates a fresh
    // app-session directory; it stays as defensive code only

    @Test
    public void testTasksDirectoryIsCreatedInsideRunDirectory() throws Exception {
        FileLoggingModule fileLoggingModule = fetchFileLoggingModule(FileLoggingModule.MODE_ALL_IN_ONE);
        ModuleManager.setFileLoggingModule(fileLoggingModule);

        FileLoggingControllerModule controller = new FileLoggingControllerModule(fileLoggingModule);
        controller.start();
        ModuleManager.setFileLoggingControllerModule(controller);

        assertTrue(Files.isDirectory(controller.getRunDirectory().resolve("tasks")));

        controller.stop();

        // the tasks directory moves together with the renamed date-session
        assertTrue(Files.isDirectory(controller.getRunDirectory().resolve("tasks")));
    }

    @Test
    public void testCustomTasksDirectoryNameIsUsed() throws Exception {
        FileLoggingModule fileLoggingModule = new FileLoggingModule(
            true,
            tempDir.toString(),
            FileLoggingModule.MODE_ALL_IN_ONE,
            "core.log",
            false,
            true,
            true,
            true,
            true,
            true,
            true,
            "terminal-session.log",
            "task-dumps",
            true
        );
        ModuleManager.setFileLoggingModule(fileLoggingModule);

        FileLoggingControllerModule controller = new FileLoggingControllerModule(fileLoggingModule);
        controller.start();
        ModuleManager.setFileLoggingControllerModule(controller);

        assertTrue(Files.isDirectory(controller.getRunDirectory().resolve("task-dumps")));
        assertFalse(Files.exists(controller.getRunDirectory().resolve("tasks")));

        controller.stop();
    }

    @Test
    public void testDisabledTaskLogsSkipTasksDirectory() throws Exception {
        FileLoggingModule fileLoggingModule = new FileLoggingModule(
            true,
            tempDir.toString(),
            FileLoggingModule.MODE_ALL_IN_ONE,
            "core.log",
            false,
            true,
            true,
            true,
            true,
            true,
            true,
            "terminal-session.log",
            "tasks",
            false
        );
        ModuleManager.setFileLoggingModule(fileLoggingModule);

        FileLoggingControllerModule controller = new FileLoggingControllerModule(fileLoggingModule);
        controller.start();
        ModuleManager.setFileLoggingControllerModule(controller);

        assertFalse(Files.exists(controller.getRunDirectory().resolve("tasks")));

        controller.stop();

        assertFalse(Files.exists(controller.getRunDirectory().resolve("tasks")));
    }

    @Test
    public void testTaskLogSessionControllerWritesTaskFilesThroughLifecycle() throws Exception {
        FileLoggingModule fileLoggingModule = fetchFileLoggingModule(FileLoggingModule.MODE_ALL_IN_ONE);
        ModuleManager.setFileLoggingModule(fileLoggingModule);

        FileLoggingControllerModule controller = new FileLoggingControllerModule(fileLoggingModule);
        ProcessingResult<Boolean> startResult = controller.start();
        ModuleManager.setFileLoggingControllerModule(controller);

        assertTrue(startResult.getSuccess());

        TaskLogSessionControllerModule taskLogController = controller.getTaskLogSessionController();
        assertNotNull(taskLogController);
        assertTrue(taskLogController.isActive());

        TaskLogTaskContext context = new TaskLogTaskContext("task-alpha", "task-alpha", "workload-1", 0, 0, null);
        assertTrue(taskLogController.taskStarted(context).getData());
        assertTrue(taskLogController.recordTaskLog("task-alpha", LogStatus.INFO, "alpha step done.").getData());
        assertTrue(taskLogController.recordTaskPerformance("task-alpha", "phase=load items=10 durationMs=42").getData());
        assertTrue(taskLogController.taskFinished(context, TaskLogFinishStatus.COMPLETED).getData());

        assertTrue(controller.stop().getSuccess());

        // the run directory was renamed on finish and the tasks directory
        // moved with it, which proves the task writers were flushed and
        // closed BEFORE the rename
        Path tasksDirectory = controller.getRunDirectory().resolve("tasks");
        assertTrue(controller.getRunDirectory().getFileName().toString().matches("\\d{4}\\.\\d{2}\\.\\d{2}-01"));

        Path taskLogFile = tasksDirectory.resolve("task-alpha.log");
        Path taskPerfFile = tasksDirectory.resolve("task-alpha.perf.log");
        assertTrue(Files.exists(taskLogFile));
        assertTrue(Files.exists(taskPerfFile));

        String logContent = new String(Files.readAllBytes(taskLogFile), StandardCharsets.UTF_8);
        assertTrue(logContent.contains("[task-run task-alpha #1 started"));
        assertTrue(logContent.contains("[task-run task-alpha #1 finished"));
        assertTrue(logContent.contains("status=COMPLETED"));
        assertTrue(logContent.contains("alpha step done."));
        assertFalse(logContent.contains("\u001B["));

        String perfContent = new String(Files.readAllBytes(taskPerfFile), StandardCharsets.UTF_8);
        assertTrue(perfContent.contains("phase=load items=10 durationMs=42"));

        // after the file-logging stop the task controller is inactive and
        // every record call degrades to a success/false no-op
        assertFalse(taskLogController.isActive());
        assertFalse(taskLogController.recordTaskLog("task-alpha", "late record.").getData());
    }

    @Test
    public void testDisabledTaskLogsLeaveTaskControllerInactiveAndCallsNoOp() throws Exception {
        FileLoggingModule fileLoggingModule = new FileLoggingModule(
            true,
            tempDir.toString(),
            FileLoggingModule.MODE_ALL_IN_ONE,
            "core.log",
            false,
            true,
            true,
            true,
            true,
            true,
            true,
            "terminal-session.log",
            "tasks",
            false
        );
        ModuleManager.setFileLoggingModule(fileLoggingModule);

        FileLoggingControllerModule controller = new FileLoggingControllerModule(fileLoggingModule);
        ProcessingResult<Boolean> startResult = controller.start();
        ModuleManager.setFileLoggingControllerModule(controller);

        assertTrue(startResult.getSuccess());
        assertTrue(controller.isRunning());

        TaskLogSessionControllerModule taskLogController = controller.getTaskLogSessionController();
        assertNotNull(taskLogController);
        assertFalse(taskLogController.isActive());

        TaskLogTaskContext context = new TaskLogTaskContext("task-off", "task-off", "workload-1", 0, 0, null);
        assertFalse(taskLogController.taskStarted(context).getData());
        assertFalse(taskLogController.recordTaskLog("task-off", "hidden record.").getData());
        assertFalse(taskLogController.recordTaskPerformance("task-off", "hidden perf.").getData());
        assertFalse(taskLogController.taskFinished(context, TaskLogFinishStatus.COMPLETED).getData());
        assertFalse(taskLogController.taskClosed("task-off").getData());

        assertTrue(controller.stop().getSuccess());

        assertFalse(Files.exists(controller.getRunDirectory().resolve("tasks")));
        assertFalse(Files.exists(controller.getRunDirectory().resolve("task-off.log")));
    }

    @Test
    public void testTaskLogStartRefusalIsReportedOnceByTheController() throws Exception {
        FileLoggingModule fileLoggingModule = fetchFileLoggingModule(FileLoggingModule.MODE_ALL_IN_ONE);
        ModuleManager.setFileLoggingModule(fileLoggingModule);

        FileLoggingControllerModule controller = new FileLoggingControllerModule(fileLoggingModule);

        // inject a task-log controller whose start() refuses with the D16
        // error(WARNING, ..., false) contract; the file-logging caller must
        // not add a second ERROR line for a failure the controller already
        // reported — the refusal stays single-report
        TaskLogSessionControllerModule refusingController = new TaskLogSessionControllerModule() {
            @Override
            public ProcessingResult<Boolean> start(
                Path tasksDirectory
            ) {
                return ProcessingResult.error(LogStatus.WARNING, "Cannot prepare the task logs directory, task file logging stays inactive.", false);
            }
        };

        java.lang.reflect.Field taskLogControllerField = FileLoggingControllerModule.class.getDeclaredField("taskLogSessionController");
        taskLogControllerField.setAccessible(true);
        taskLogControllerField.set(controller, refusingController);

        final List<String> capturedLines = new CopyOnWriteArrayList<>();
        LxLogSinkInt captureSink = new LxLogSinkInt() {
            @Override
            public void print(
                String output,
                boolean errorStream
            ) {
                capturedLines.add(output);
            }

            @Override
            public void print(
                String output,
                boolean errorStream,
                LogStatus logStatus
            ) {
                capturedLines.add(output);
            }
        };

        LogOutputModule.getInstance().setSink(captureSink);
        try {
            ProcessingResult<Boolean> startResult = controller.start();
            ModuleManager.setFileLoggingControllerModule(controller);

            assertTrue(startResult.getSuccess(), "a task-log start refusal must never fail file logging itself");
        }
        finally {
            LogOutputModule.getInstance().resetSink();
            controller.stop();
        }

        int refusalReports = 0;
        int callerEscalations = 0;
        for (int i = 0; i < capturedLines.size(); i++) {
            String line = capturedLines.get(i);
            if (line.contains("task file logging stays inactive"))
                refusalReports++;
            if (line.contains("Cannot start task file logging"))
                callerEscalations++;
        }

        assertEquals(1, refusalReports, "the controller refusal must be reported exactly once.");
        assertEquals(0, callerEscalations, "the caller must not duplicate the already-reported refusal.");
    }

    @Test
    public void testLegacyRunningFoldersAreNotRecovered() {
        try {
            Path legacyDirectory = tempDir.resolve("running-2026.12.08-10:00:00");
            Files.createDirectories(legacyDirectory);

            FileLoggingModule fileLoggingModule = fetchFileLoggingModule(FileLoggingModule.MODE_ALL_IN_ONE);
            ModuleManager.setFileLoggingModule(fileLoggingModule);

            FileLoggingControllerModule controller = new FileLoggingControllerModule(fileLoggingModule);
            controller.start();
            ModuleManager.setFileLoggingControllerModule(controller);

            assertTrue(Files.isDirectory(legacyDirectory));
            assertEquals("current-run", controller.getRunDirectory().getFileName().toString());

            controller.stop();

            assertTrue(Files.isDirectory(legacyDirectory));
        }
        catch (Exception e) {
            fail(e);
        }
    }

    @Test
    public void testFileLoggingTypeTogglesAreIndependentFromConsoleToggles() throws Exception {
        FileLoggingModule fileLoggingModule = new FileLoggingModule(
            true,
            tempDir.toString(),
            FileLoggingModule.MODE_ALL_IN_ONE,
            "core.log",
            true,
            true,
            true,
            true,
            true,
            true,
            true,
            "terminal-session.log",
            "tasks",
            true
        );
        ModuleManager.setFileLoggingModule(fileLoggingModule);

        FileLoggingControllerModule controller = new FileLoggingControllerModule(fileLoggingModule);
        controller.start();
        ModuleManager.setFileLoggingControllerModule(controller);

        ProcessingResult.success(LogStatus.INFO, "Info entry written only because file output is enabled.");
        controller.stop();

        Path logFile = controller.getRunDirectory().resolve("core.log");
        String content = new String(Files.readAllBytes(logFile), StandardCharsets.UTF_8);

        assertTrue(content.contains("Info entry written only because file output is enabled."));
    }

    @Test
    public void testTerminalSessionCaptureMirrorsConsoleAndInputIntoRunDirectory() throws Exception {
        FileLoggingModule fileLoggingModule = fetchFileLoggingModule(FileLoggingModule.MODE_ALL_IN_ONE);
        ModuleManager.setFileLoggingModule(fileLoggingModule);

        FileLoggingControllerModule controller = new FileLoggingControllerModule(fileLoggingModule);
        ProcessingResult<Boolean> startResult = controller.start();
        ModuleManager.setFileLoggingControllerModule(controller);

        try {
            assertTrue(startResult.getSuccess());

            System.out.println("session-mirror-console-marker");

            ProcessingResult<Boolean> recordResult = controller.recordTerminalSessionInput("$ help", "command");
            assertTrue(recordResult.getSuccess());
            assertTrue(recordResult.getData());

            assertTrue(controller.stop().getSuccess());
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
        FileLoggingModule fileLoggingModule = new FileLoggingModule(
            true,
            tempDir.toString(),
            FileLoggingModule.MODE_ALL_IN_ONE,
            "core.log",
            false,
            true,
            true,
            true,
            true,
            true,
            false,
            "terminal-session.log",
            "tasks",
            true
        );
        ModuleManager.setFileLoggingModule(fileLoggingModule);

        FileLoggingControllerModule controller = new FileLoggingControllerModule(fileLoggingModule);
        controller.start();
        ModuleManager.setFileLoggingControllerModule(controller);

        try {
            System.out.println("disabled-capture-console-marker");

            ProcessingResult<Boolean> recordResult = controller.recordTerminalSessionInput("$ help", "command");
            assertTrue(recordResult.getSuccess());
            assertFalse(recordResult.getData());

            ProcessingResult<Boolean> entryResult = controller.recordTerminalSessionEntry("[perf-stats] 2026-12-14 10:00:00.000 perf [cpu 12%]");
            assertTrue(entryResult.getSuccess());
            assertFalse(entryResult.getData());

            assertTrue(controller.stop().getSuccess());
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
        FileLoggingModule fileLoggingModule = new FileLoggingModule(
            true,
            tempDir.toString(),
            FileLoggingModule.MODE_ALL_IN_ONE,
            "core.log",
            false,
            true,
            true,
            true,
            true,
            true,
            true,
            "missing-dir/terminal-session.log",
            "tasks",
            true
        );
        ModuleManager.setFileLoggingModule(fileLoggingModule);

        FileLoggingControllerModule controller = new FileLoggingControllerModule(fileLoggingModule);
        ProcessingResult<Boolean> startResult = controller.start();
        ModuleManager.setFileLoggingControllerModule(controller);

        try {
            assertTrue(startResult.getSuccess());
            assertTrue(controller.isRunning());

            ProcessingResult.success(LogStatus.MESSAGE, "File logging survived capture failure.");

            assertTrue(controller.stop().getSuccess());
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
        FileLoggingModule fileLoggingModule = fetchFileLoggingModule(FileLoggingModule.MODE_ALL_IN_ONE);
        ModuleManager.setFileLoggingModule(fileLoggingModule);

        FileLoggingControllerModule controller = new FileLoggingControllerModule(fileLoggingModule);
        controller.start();
        ModuleManager.setFileLoggingControllerModule(controller);

        try {
            ProcessingResult<Boolean> recordResult = controller.recordTerminalSessionEntry("[perf-stats] 2026-12-14 10:00:00.000 perf [cpu 12%]");
            assertTrue(recordResult.getSuccess());
            assertTrue(recordResult.getData());

            assertTrue(controller.stop().getSuccess());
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
        FileLoggingControllerModule controller = new FileLoggingControllerModule(new FileLoggingModule());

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

        ProcessingResult<FileLoggingModule> result = new FileLoggingModuleBuilder(VariablesModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testTaskLoggingVariablesAreParsed() {
        HashMap<String, String> values = new HashMap<>();
        values.put("FILE_LOGGING_ENABLED", "true");
        values.put("FILE_LOGGING_BASE_DIRECTORY", tempDir.toString());
        values.put("FILE_LOGGING_TASKS_DIRECTORY_NAME", "task-dumps");
        values.put("FILE_LOGGING_TASK_LOGS_ENABLED", "false");

        ProcessingResult<FileLoggingModule> result = new FileLoggingModuleBuilder(VariablesModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertEquals("task-dumps", result.getData().FILE_LOGGING_TASKS_DIRECTORY_NAME);
        assertFalse(result.getData().FILE_LOGGING_TASK_LOGS_ENABLED);
    }

    @Test
    public void testTaskLoggingDefaultsAreApplied() {
        HashMap<String, String> values = new HashMap<>();
        values.put("FILE_LOGGING_ENABLED", "true");
        values.put("FILE_LOGGING_BASE_DIRECTORY", tempDir.toString());

        ProcessingResult<FileLoggingModule> result = new FileLoggingModuleBuilder(VariablesModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertEquals("tasks", result.getData().FILE_LOGGING_TASKS_DIRECTORY_NAME);
        assertTrue(result.getData().FILE_LOGGING_TASK_LOGS_ENABLED);
    }

    @Test
    public void testNotSetBaseDirectoryRefusesStart() {
        // audit B5: a programmatically built module can bypass the builder's
        // validation and carry the literal "not-set" sentinel; start() must
        // refuse instead of creating a "not-set" directory in the cwd
        FileLoggingModule fileLoggingModule = new FileLoggingModule(
            true,
            "not-set",
            FileLoggingModule.MODE_ALL_IN_ONE,
            "core.log",
            false,
            true,
            true,
            true,
            true,
            true,
            true,
            "terminal-session.log",
            "tasks",
            true
        );

        FileLoggingControllerModule controller = new FileLoggingControllerModule(fileLoggingModule);
        ProcessingResult<Boolean> startResult = controller.start();

        assertFalse(startResult.getSuccess());
        assertNotNull(startResult.getMessage());
        assertTrue(startResult.getMessage().contains("FILE_LOGGING_BASE_DIRECTORY"));
        assertNull(controller.getRunDirectory());
        assertFalse(controller.isRunning());
        // no literal "not-set" directory may have been created
        assertFalse(Files.exists(Path.of("not-set")));
    }

    @Test
    public void testInvalidTasksDirectoryNameFailsValidation() {
        HashMap<String, String> values = new HashMap<>();
        values.put("FILE_LOGGING_ENABLED", "true");
        values.put("FILE_LOGGING_BASE_DIRECTORY", tempDir.toString());
        values.put("FILE_LOGGING_TASKS_DIRECTORY_NAME", "nested/tasks");

        ProcessingResult<FileLoggingModule> result = new FileLoggingModuleBuilder(VariablesModule.of(values)).build();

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

    private FileLoggingModule fetchFileLoggingModule(
        String mode
    ) {
        return new FileLoggingModule(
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
            "terminal-session.log",
            "tasks",
            true
        );
    }
}
