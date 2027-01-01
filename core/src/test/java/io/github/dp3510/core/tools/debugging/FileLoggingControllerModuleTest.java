package io.github.dp3510.core.tools.debugging;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.modules.MainModule;
import io.github.dp3510.core.core.ModuleManager;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

// untagged unit coverage for FileLoggingControllerModule: the lifecycle
// integration tests (FileLoggingIntegrationTest,
// FileLoggingRebuildIntegrationTest, FileLoggingOrphanedLayoutTest) are
// @Tag("integration") and excluded from the default surefire run. every
// path exercised here is deterministic — real directories under @TempDir,
// no concurrency timing and no wall-clock sleeps; the async sink's close
// join is the only wait and it is bounded by construction.
public class FileLoggingControllerModuleTest {

    @TempDir
    Path tempDir;

    @AfterEach
    public void cleanUp() {
        FileLoggingControllerModule controller = ModuleManager.getFileLoggingControllerModule();
        if (controller != null)
            controller.close();

        LogOutputModule.getInstance().setFileSink(null);
        ModuleManager.setFileLoggingModule(new FileLoggingModule());
        ModuleManager.setFileLoggingControllerModule(null);
        ModuleManager.setMainModule(new MainModule());
    }

    // TESTS — start/stop guards that never touch the filesystem
    @Test
    public void testLifecycleGuardsBeforeStart() {
        // null module: start must refuse instead of creating a
        // literal "not-set" directory in the working directory
        FileLoggingControllerModule nullModuleController = new FileLoggingControllerModule(null);
        ProcessingResult<Boolean> nullStart = nullModuleController.start();
        assertFalse(nullStart.getSuccess());

        // disabled module: start reports success with data=false
        FileLoggingControllerModule disabledController = new FileLoggingControllerModule(new FileLoggingModule());
        ProcessingResult<Boolean> disabledStart = disabledController.start();
        assertTrue(disabledStart.getSuccess());
        assertEquals(Boolean.FALSE, disabledStart.getData());
        assertFalse(disabledController.isRunning());

        // enabled but unconfigured base directory: hard error
        FileLoggingControllerModule unsetBaseController = new FileLoggingControllerModule(
            fetchFileLoggingModule("not-set", false, false));
        assertFalse(unsetBaseController.start().getSuccess());

        FileLoggingControllerModule emptyBaseController = new FileLoggingControllerModule(
            fetchFileLoggingModule("", false, false));
        assertFalse(emptyBaseController.start().getSuccess());

        // stop/record calls before start are honest no-ops/errors
        FileLoggingControllerModule idleController = new FileLoggingControllerModule(
            fetchFileLoggingModule(tempDir.toString(), false, false));
        assertFalse(idleController.isRunning());
        assertNull(idleController.getRunDirectory());
        assertNotNull(idleController.getTaskLogSessionController());

        ProcessingResult<Boolean> idleStop = idleController.stop();
        assertTrue(idleStop.getSuccess());
        assertEquals(Boolean.FALSE, idleStop.getData());

        ProcessingResult<Boolean> idleInput = idleController.recordTerminalSessionInput("probe", "test-kind");
        assertTrue(idleInput.getSuccess());
        assertEquals(Boolean.FALSE, idleInput.getData());

        assertFalse(idleController.recordTerminalSessionEntry(null).getSuccess());
        assertFalse(idleController.recordTerminalSessionEntry("").getSuccess());
        ProcessingResult<Boolean> idleEntry = idleController.recordTerminalSessionEntry("probe entry");
        assertTrue(idleEntry.getSuccess());
        assertEquals(Boolean.FALSE, idleEntry.getData());

        // updateModule tolerates null and propagates a real module
        idleController.updateModule(null);
        idleController.updateModule(fetchFileLoggingModule(tempDir.toString(), false, false));
        assertFalse(idleController.isRunning());
    }

    // TESTS — full deterministic lifecycle against @TempDir
    @Test
    public void testStartStopLifecycleAndDirectoryTree() throws Exception {
        ModuleManager.setMainModule(new MainModule(true, true, "test-app"));

        FileLoggingModule module = fetchFileLoggingModule(tempDir.toString(), false, false);
        ModuleManager.setFileLoggingModule(module);

        FileLoggingControllerModule controller = new FileLoggingControllerModule(module);
        ModuleManager.setFileLoggingControllerModule(controller);

        ProcessingResult<Boolean> startResult = controller.start();
        assertTrue(startResult.getSuccess());
        assertTrue(controller.isRunning());
        assertNotNull(controller.getRunDirectory());
        assertEquals("current-run", controller.getRunDirectory().getFileName().toString());

        // two-level tree: <base>/<app-session>/current-run with the
        // sanitized APP_NAME slug and the first per-date run index 0
        Path appSessionDirectory = controller.getRunDirectory().getParent();
        assertNotNull(appSessionDirectory);
        assertEquals(tempDir, appSessionDirectory.getParent());
        assertTrue(appSessionDirectory.getFileName().toString()
            .matches("test-app-\\d{4}\\.\\d{2}\\.\\d{2}-0"),
            "unexpected app-session name: " + appSessionDirectory.getFileName());

        // second start while running reports already-active
        ProcessingResult<Boolean> secondStart = controller.start();
        assertTrue(secondStart.getSuccess());
        assertEquals(Boolean.TRUE, secondStart.getData());

        // capture disabled: session entry recording stays a counted no-op
        ProcessingResult<Boolean> entryResult = controller.recordTerminalSessionEntry("probe");
        assertTrue(entryResult.getSuccess());
        assertEquals(Boolean.FALSE, entryResult.getData());

        ProcessingResult<Boolean> stopResult = controller.stop();
        assertTrue(stopResult.getSuccess());
        assertFalse(controller.isRunning());

        // finish rename: current-run -> <date>-01 inside the app session
        String finishedName = controller.getRunDirectory().getFileName().toString();
        assertTrue(finishedName.matches("\\d{4}\\.\\d{2}\\.\\d{2}-01"),
            "unexpected finished directory name: " + finishedName);
        assertTrue(Files.isDirectory(controller.getRunDirectory()));

        // a fresh start after stop works (new app-session on collision)
        ProcessingResult<Boolean> restartResult = controller.start();
        assertTrue(restartResult.getSuccess());
        assertTrue(controller.isRunning());
        assertTrue(controller.stop().getSuccess());
    }

    @Test
    public void testStartFailureOnUncreatableBaseDirectory() throws Exception {
        // a regular FILE where the base directory must be created makes
        // Files.createDirectories throw; the catch must run
        // closePartiallyStartedResources and report an exception result
        Path blocker = tempDir.resolve("blocker");
        Files.writeString(blocker, "not a directory");

        FileLoggingControllerModule controller = new FileLoggingControllerModule(
            fetchFileLoggingModule(blocker.toString(), false, false));

        ProcessingResult<Boolean> startResult = controller.start();
        assertFalse(startResult.getSuccess());
        assertFalse(controller.isRunning());
        assertNull(controller.getRunDirectory());
    }

    @Test
    public void testTerminalCaptureAndTaskLogsEnabled() throws Exception {
        FileLoggingModule module = fetchFileLoggingModule(tempDir.toString(), true, true);
        ModuleManager.setFileLoggingModule(module);

        FileLoggingControllerModule controller = new FileLoggingControllerModule(module);
        ModuleManager.setFileLoggingControllerModule(controller);

        assertTrue(controller.start().getSuccess());

        // with capture active the session entry is really written
        ProcessingResult<Boolean> entryResult = controller.recordTerminalSessionEntry("capture probe entry");
        assertTrue(entryResult.getSuccess());
        assertEquals(Boolean.TRUE, entryResult.getData());

        ProcessingResult<Boolean> inputResult = controller.recordTerminalSessionInput("typed probe", "test-kind");
        assertTrue(inputResult.getSuccess());
        assertEquals(Boolean.TRUE, inputResult.getData());

        Path runDirectory = controller.getRunDirectory();
        assertNotNull(runDirectory);
        assertTrue(Files.isDirectory(runDirectory.resolve("tasks")),
            "the tasks directory must be created eagerly when task logging is enabled.");

        assertTrue(controller.stop().getSuccess());

        Path sessionFile = controller.getRunDirectory().resolve("terminal-session.log");
        assertTrue(Files.exists(sessionFile), "the terminal session file must exist after a captured run.");
    }

    @Test
    public void testInterruptedRunRecoveryRenamesStaleCurrentRun() throws Exception {
        // a pre-existing app-session holding an in-progress current-run
        // must be recovered (renamed to !yyyy.MM.dd-NN) during start
        Path staleAppSession = Files.createDirectories(tempDir.resolve("stale-app-2020.01.01-000000"));
        Path staleRun = Files.createDirectories(staleAppSession.resolve("current-run"));
        Files.writeString(staleRun.resolve("core.log"), "stale content");

        // a regular file inside the app session is ignored by recovery
        Files.writeString(staleAppSession.resolve("readme.txt"), "not a directory");

        FileLoggingModule module = fetchFileLoggingModule(tempDir.toString(), false, false);
        FileLoggingControllerModule controller = new FileLoggingControllerModule(module);

        assertTrue(controller.start().getSuccess());

        assertFalse(Files.isDirectory(staleRun),
            "the interrupted current-run must be renamed away.");

        boolean archivedFound = false;
        try (Stream<Path> children = Files.list(staleAppSession)) {
            for (Path child : (Iterable<Path>) children::iterator) {
                String name = child.getFileName().toString();
                if (name.startsWith("!") && name.endsWith("-01"))
                    archivedFound = true;
            }
        }
        assertTrue(archivedFound,
            "the interrupted run must be archived under a !-prefixed date-session name.");
        assertTrue(Files.exists(staleAppSession.resolve("readme.txt")));

        assertTrue(controller.stop().getSuccess());
    }

    @Test
    public void testOrphanedFlatLayoutRunIsQuarantined() throws Exception {
        // a date-session-named directory DIRECTLY below the base is an
        // orphaned pre-2.0.0 flat-layout run: it must be moved into
        // <base>/orphaned-flat-layout/, never deleted
        Path orphan = Files.createDirectories(tempDir.resolve("current-run"));
        Files.writeString(orphan.resolve("core.log"), "orphaned content");

        FileLoggingModule module = fetchFileLoggingModule(tempDir.toString(), false, false);
        FileLoggingControllerModule controller = new FileLoggingControllerModule(module);

        assertTrue(controller.start().getSuccess());

        Path quarantine = tempDir.resolve("orphaned-flat-layout");
        assertTrue(Files.isDirectory(quarantine.resolve("current-run")),
            "the flat-layout orphan must be moved into the quarantine directory.");
        assertTrue(Files.exists(quarantine.resolve("current-run").resolve("core.log")),
            "quarantine must preserve the folder content.");

        // the new run tree is unaffected
        assertNotNull(controller.getRunDirectory());
        assertEquals("current-run", controller.getRunDirectory().getFileName().toString());

        assertTrue(controller.stop().getSuccess());
    }

    @Test
    public void testCloseStopsARunningController() throws Exception {
        FileLoggingModule module = fetchFileLoggingModule(tempDir.toString(), false, false);
        FileLoggingControllerModule controller = new FileLoggingControllerModule(module);
        ModuleManager.setFileLoggingControllerModule(controller);

        assertTrue(controller.start().getSuccess());

        // close() routes through the shutdown-hook path
        controller.close();
        assertFalse(controller.isRunning());
    }

    // SUPPORT
    private FileLoggingModule fetchFileLoggingModule(
        String baseDirectory,
        boolean terminalCapture,
        boolean taskLogsEnabled
    ) {
        return new FileLoggingModule(
            true,
            baseDirectory,
            FileLoggingModule.MODE_ALL_IN_ONE,
            "core.log",
            true,
            true,
            true,
            true,
            true,
            true,
            terminalCapture,
            "terminal-session.log",
            "tasks",
            taskLogsEnabled
        );
    }
}
