package io.github.dp3510.core.tools.debugging;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.modules.MainModule;
import io.github.dp3510.core.core.ModuleManager;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

// known-issues ws-b: one-shot quarantine of orphaned pre-2.0.0
// flat-layout run directories. Orphans are date-session-named
// directories DIRECTLY below the base directory; the pass must move
// them into <base>/orphaned-flat-layout/ (never delete), leave
// app-session directories and regular files alone, and stay
// best-effort. Tagged integration like the sibling file-logging tests
// because it drives the real controller lifecycle against ModuleManager
@Tag("integration")
public class FileLoggingOrphanedLayoutTest {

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

    // SUPPORT
    private FileLoggingModule fetchFileLoggingModule() {
        return new FileLoggingModule(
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
            true
        );
    }

    private ProcessingResult<Boolean> startFileLogging() {
        FileLoggingModule fileLoggingModule = fetchFileLoggingModule();
        ModuleManager.setFileLoggingModule(fileLoggingModule);

        FileLoggingControllerModule controller = new FileLoggingControllerModule(fileLoggingModule);
        ProcessingResult<Boolean> startResult = controller.start();
        ModuleManager.setFileLoggingControllerModule(controller);

        return startResult;
    }

    // TESTS
    @Test
    public void testFlatLayoutOrphansAreQuarantinedNotDeleted() throws Exception {
        // orphan shapes: active current-run, collision sibling,
        // legacy <run>, and an archived date-session name — all flat
        // (directly below the base directory)
        Path currentRun = Files.createDirectories(tempDir.resolve("current-run"));
        Files.writeString(currentRun.resolve("core.log"), "orphaned active run");
        Files.createDirectories(tempDir.resolve("current-run-2"));
        Files.createDirectories(tempDir.resolve("<run>"));
        Files.createDirectories(tempDir.resolve("2020.01.02-03"));
        Files.createDirectories(tempDir.resolve("!2020.01.02-04"));

        // a regular FILE with a date-session name is not a directory and
        // must be left in place untouched
        Path flatFile = tempDir.resolve("2020.05.06-07");
        Files.writeString(flatFile, "not a directory");

        // a valid level-1 app-session directory is NOT an orphan: its
        // own current-run child follows the regular interrupted-run
        // recovery (renamed to !yyyy.MM.dd-NN inside the app session)
        Path appSession = Files.createDirectories(tempDir.resolve("myapp-2020.01.01-000000"));
        Files.createDirectories(appSession.resolve("current-run"));

        ProcessingResult<Boolean> startResult = startFileLogging();

        assertTrue(startResult.getSuccess());

        Path quarantine = tempDir.resolve("orphaned-flat-layout");
        assertTrue(Files.isDirectory(quarantine),
            "The quarantine directory must be created when orphans exist.");

        assertTrue(Files.isDirectory(quarantine.resolve("current-run")),
            "The flat current-run must be moved into the quarantine directory.");
        assertTrue(Files.exists(quarantine.resolve("current-run").resolve("core.log")),
            "Quarantine must preserve the folder content.");
        assertTrue(Files.isDirectory(quarantine.resolve("current-run-2")));
        assertTrue(Files.isDirectory(quarantine.resolve("<run>")));
        assertTrue(Files.isDirectory(quarantine.resolve("2020.01.02-03")));
        assertTrue(Files.isDirectory(quarantine.resolve("!2020.01.02-04")));

        assertFalse(Files.exists(tempDir.resolve("current-run")),
            "The flat current-run must no longer sit below the base directory.");

        assertTrue(Files.isRegularFile(flatFile),
            "A regular file with a date-session name must be left in place.");

        // the app-session directory stays at level 1 and its interrupted
        // current-run is recovered by the pre-existing rename path
        assertTrue(Files.isDirectory(appSession));
        assertFalse(Files.isDirectory(appSession.resolve("current-run")),
            "The app-session's own current-run must be archived by the regular recovery, not quarantined.");
        try (var children = Files.newDirectoryStream(appSession)) {
            boolean archivedFound = false;
            for (Path child : children) {
                if (child.getFileName().toString().startsWith("!"))
                    archivedFound = true;
            }
            assertTrue(archivedFound,
                "The app-session's interrupted run must be renamed to an archived !-prefixed name.");
        }

        // the new run tree is unaffected: <base>/<app-session>/current-run
        FileLoggingControllerModule controller = ModuleManager.getFileLoggingControllerModule();
        assertNotNull(controller.getRunDirectory());
        assertEquals("current-run", controller.getRunDirectory().getFileName().toString());
        assertEquals(tempDir, controller.getRunDirectory().getParent().getParent());
    }

    @Test
    public void testNoOrphansLeavesNoQuarantineDirectory() throws Exception {
        // only a valid app-session-shaped directory exists
        Path appSession = Files.createDirectories(tempDir.resolve("app-2020.01.01-000000"));
        Files.createDirectories(appSession.resolve("current-run"));

        ProcessingResult<Boolean> startResult = startFileLogging();

        assertTrue(startResult.getSuccess());
        assertFalse(Files.exists(tempDir.resolve("orphaned-flat-layout")),
            "The quarantine directory must be created lazily — never when no orphans exist.");
        assertTrue(Files.isDirectory(appSession));
    }

    @Test
    public void testQuarantineCollisionKeepsBothCopies() throws Exception {
        // a previous quarantine already holds an archived folder with
        // the same name; a new flat orphan must not overwrite it.
        // (an archived name is used because a quarantined `current-run`
        // would legitimately be re-archived by the regular
        // interrupted-run scan, which treats the quarantine directory
        // as an app-session — documented behavior)
        Path quarantine = Files.createDirectories(tempDir.resolve("orphaned-flat-layout"));
        Path existing = Files.createDirectories(quarantine.resolve("2020.01.02-03"));
        Files.writeString(existing.resolve("marker.txt"), "previous");

        Path orphan = Files.createDirectories(tempDir.resolve("2020.01.02-03"));
        Files.writeString(orphan.resolve("marker.txt"), "new");

        ProcessingResult<Boolean> startResult = startFileLogging();

        assertTrue(startResult.getSuccess());

        assertTrue(Files.exists(quarantine.resolve("2020.01.02-03").resolve("marker.txt")),
            "The pre-existing quarantined folder must be preserved.");
        assertTrue(Files.exists(quarantine.resolve("2020.01.02-03-2").resolve("marker.txt")),
            "The colliding orphan must be moved under a unique name.");
        assertFalse(Files.exists(tempDir.resolve("2020.01.02-03")));
    }
}
