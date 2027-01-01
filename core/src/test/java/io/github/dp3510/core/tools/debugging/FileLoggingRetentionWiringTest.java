package io.github.dp3510.core.tools.debugging;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.modules.MainModule;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

// core-log-retention S4: controller-wiring coverage for the retention
// pass — hermetic like FileLoggingControllerModuleTest (real dirs
// under @TempDir, no display, no timing sleeps). Covers the
// architecture.md S4 matrix: the start()-time pass under
// LIFECYCLE_LOCK, the updateModule delta re-apply (KEEP_RUNS tightening
// deletes the excess immediately), the no-rerun-on-unchanged-policy
// guarantee proven by a spy housekeeper injected through the
// package-private setter, and the never-throw contract when the
// housekeeper itself fails
public class FileLoggingRetentionWiringTest {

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

    // TESTS — start() runs one bounded pass inside LIFECYCLE_LOCK
    @Test
    public void testStartAppliesRetentionPolicyAndDeletesExcessSessions() throws Exception {
        // three old app-session dirs far below the keepRuns floor; the
        // app-session created by start() itself is the newest and the
        // only survivor of keepRuns=1
        Path oldest = timestampedSession("app", "2020.01.01-000000");
        Path middle = timestampedSession("app", "2020.01.02-000000");
        Path newest = timestampedSession("app", "2020.01.03-000000");

        FileLoggingModule module = fetchModule(tempDir.toString(), true, 1, 0);
        FileLoggingControllerModule controller = new FileLoggingControllerModule(module);
        ModuleManager.setFileLoggingControllerModule(controller);

        ProcessingResult<Boolean> startResult = controller.start();
        assertTrue(startResult.getSuccess());
        assertTrue(controller.isRunning());

        assertFalse(Files.exists(oldest), "the oldest session must be deleted by the start-time pass.");
        assertFalse(Files.exists(middle), "the middle session must be deleted by the start-time pass.");
        assertFalse(Files.exists(newest), "only the newest keepRuns session may survive.");
        assertNotNull(controller.getRunDirectory());
        assertTrue(Files.isDirectory(controller.getRunDirectory().getParent()));

        assertTrue(controller.stop().getSuccess());
    }

    @Test
    public void testStartWithDisabledRetentionDeletesNothing() throws Exception {
        Path old = timestampedSession("app", "2020.01.01-000000");

        // retention disabled (the default) -> the start pass is the
        // housekeeper's honest DISABLED no-op
        FileLoggingModule module = fetchModule(tempDir.toString(), false, 0, 0);
        FileLoggingControllerModule controller = new FileLoggingControllerModule(module);
        ModuleManager.setFileLoggingControllerModule(controller);

        assertTrue(controller.start().getSuccess());
        assertTrue(Files.isDirectory(old), "a disabled retention policy must never delete.");

        assertTrue(controller.stop().getSuccess());
    }

    // TESTS — updateModule re-applies ONLY on a policy delta
    @Test
    public void testUpdateModulePolicyDeltaDeletesExcessImmediately() throws Exception {
        // five old sessions; start with retention disabled so nothing
        // is pruned yet, then hot-swap to keepRuns=2 — the pass must
        // fire NOW, not at next boot
        Path[] fixtures = new Path[5];
        for (int i = 0; i < fixtures.length; i++)
            fixtures[i] = timestampedSession("app", "2020.01.0" + (i + 1) + "-000000");

        FileLoggingModule disabledModule = fetchModule(tempDir.toString(), false, 0, 0);
        FileLoggingControllerModule controller = new FileLoggingControllerModule(disabledModule);
        ModuleManager.setFileLoggingControllerModule(controller);

        assertTrue(controller.start().getSuccess());
        for (Path fixture : fixtures)
            assertTrue(Files.isDirectory(fixture));

        // same lifecycle settings, retention delta only — the
        // hot-update path (BuildModulesCommand.updateModule) relies on
        // hasSameLifecycleSettings staying true for this swap
        FileLoggingModule tightenedModule = fetchModule(tempDir.toString(), true, 2, 0);
        assertTrue(disabledModule.hasSameLifecycleSettings(tightenedModule));
        assertFalse(disabledModule.hasSameSettings(tightenedModule));

        controller.updateModule(tightenedModule);

        // recognized = 5 fixtures + the live app-session; keepRuns=2
        // keeps the two NEWEST (the live session + the 2020.01.05
        // fixture) and deletes the other four immediately
        assertFalse(Files.exists(fixtures[0]));
        assertFalse(Files.exists(fixtures[1]));
        assertFalse(Files.exists(fixtures[2]));
        assertFalse(Files.exists(fixtures[3]));
        assertTrue(Files.isDirectory(fixtures[4]),
            "the newest fixture must survive inside the keepRuns=2 floor.");
        assertNotNull(controller.getRunDirectory());
        assertTrue(Files.isDirectory(controller.getRunDirectory().getParent()));

        assertEquals(2, countLevelOneDirectories(),
            "exactly the live app-session and the newest fixture may remain.");

        assertTrue(controller.stop().getSuccess());
    }

    @Test
    public void testUpdateModuleUnchangedPolicyDoesNotReRunPass() throws Exception {
        SpyLogRetentionHousekeeper spy = new SpyLogRetentionHousekeeper();

        FileLoggingModule module = fetchModule(tempDir.toString(), true, 3, 0);
        FileLoggingControllerModule controller = new FileLoggingControllerModule(module);
        controller.setLogRetentionHousekeeper(spy);
        ModuleManager.setFileLoggingControllerModule(controller);

        assertTrue(controller.start().getSuccess());
        assertEquals(1, spy.applyCalls, "start() must run exactly one retention pass.");

        // identical retention values in a fresh module instance: the
        // policy equals() check must suppress a second pass
        FileLoggingModule samePolicyModule = fetchModule(tempDir.toString(), true, 3, 0);
        controller.updateModule(samePolicyModule);
        assertEquals(1, spy.applyCalls, "an unchanged retention policy must NOT re-run the pass.");

        // a real delta (keepRuns 3 -> 4) re-applies immediately
        FileLoggingModule deltaModule = fetchModule(tempDir.toString(), true, 4, 0);
        controller.updateModule(deltaModule);
        assertEquals(2, spy.applyCalls, "a retention policy delta must re-run the pass.");

        assertTrue(controller.stop().getSuccess());
    }

    // TESTS — the pass never fails file logging itself
    @Test
    public void testFailingHousekeeperNeverFailsStartOrUpdateModule() throws Exception {
        FailingLogRetentionHousekeeper failing = new FailingLogRetentionHousekeeper();

        FileLoggingModule module = fetchModule(tempDir.toString(), true, 2, 0);
        FileLoggingControllerModule controller = new FileLoggingControllerModule(module);
        controller.setLogRetentionHousekeeper(failing);
        ModuleManager.setFileLoggingControllerModule(controller);

        ProcessingResult<Boolean> startResult = controller.start();
        assertTrue(startResult.getSuccess(), "a throwing housekeeper must not fail start().");
        assertTrue(controller.isRunning());
        assertNotNull(controller.getRunDirectory());
        assertEquals(1, failing.applyCalls);

        // the updateModule re-apply path must swallow the failure too
        FileLoggingModule deltaModule = fetchModule(tempDir.toString(), true, 5, 0);
        assertDoesNotThrow(() -> controller.updateModule(deltaModule));
        assertEquals(2, failing.applyCalls);

        assertTrue(controller.stop().getSuccess());
    }

    @Test
    public void testUpdateModuleWithUnconfiguredBaseDirectoryIsSafeNoOp() throws Exception {
        SpyLogRetentionHousekeeper spy = new SpyLogRetentionHousekeeper();

        FileLoggingModule module = fetchModule(tempDir.toString(), true, 2, 0);
        FileLoggingControllerModule controller = new FileLoggingControllerModule(module);
        controller.setLogRetentionHousekeeper(spy);
        ModuleManager.setFileLoggingControllerModule(controller);

        assertTrue(controller.start().getSuccess());
        int callsAfterStart = spy.applyCalls;

        // retention delta + unconfigured base directory: fetchRetentionBaseDirectory
        // resolves null and the pass is skipped without touching the housekeeper
        FileLoggingModule unconfiguredModule = fetchModule("not-set", true, 9, 0);
        assertDoesNotThrow(() -> controller.updateModule(unconfiguredModule));
        assertEquals(callsAfterStart, spy.applyCalls,
            "an unresolvable base directory must skip the pass, not call the housekeeper.");

        assertTrue(controller.stop().getSuccess());
    }

    @Test
    public void testUpdateModuleWithOutOfRangeRetentionKnobsDoesNotThrow() throws Exception {
        SpyLogRetentionHousekeeper spy = new SpyLogRetentionHousekeeper();

        FileLoggingModule module = fetchModule(tempDir.toString(), true, 2, 0);
        FileLoggingControllerModule controller = new FileLoggingControllerModule(module);
        controller.setLogRetentionHousekeeper(spy);
        ModuleManager.setFileLoggingControllerModule(controller);

        assertTrue(controller.start().getSuccess());
        int callsAfterStart = spy.applyCalls;

        // hand-built module bypassing FileLoggingModuleBuilder's
        // retention validation: keepRuns=-1 makes
        // LogRetentionPolicy.fromModule throw IllegalArgumentException —
        // updateModule must degrade to a logged WARNING and never let
        // the exception escape this public method
        FileLoggingModule malformedModule = fetchModule(tempDir.toString(), true, -1, 0);
        assertDoesNotThrow(() -> controller.updateModule(malformedModule));
        assertEquals(callsAfterStart, spy.applyCalls,
            "an unresolvable retention policy must skip the re-apply, not call the housekeeper.");

        assertTrue(controller.stop().getSuccess());
    }

    // SUPPORT
    private Path timestampedSession(
        String slug,
        String timestamp
    ) throws IOException {
        return Files.createDirectories(tempDir.resolve(slug + "-" + timestamp));
    }

    private int countLevelOneDirectories() throws IOException {
        int count = 0;
        try (Stream<Path> children = Files.list(tempDir)) {
            for (Path child : (Iterable<Path>) children::iterator) {
                if (Files.isDirectory(child))
                    count++;
            }
        }
        return count;
    }

    // widest (22-arg) ctor with terminal capture and task logs off —
    // the lightest deterministic start; retention knobs are the only
    // varying inputs
    private FileLoggingModule fetchModule(
        String baseDirectory,
        boolean retentionEnabled,
        int retentionKeepRuns,
        long retentionKeepDays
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
            false,
            "terminal-session.log",
            "tasks",
            false,
            retentionEnabled,
            retentionKeepRuns,
            retentionKeepDays,
            FileLoggingModule.DEFAULT_RETENTION_MAX_DELETE_PER_PASS,
            FileLoggingModule.DEFAULT_RETENTION_SCAN_LIMIT
        );
    }

    // spy seam: counts apply() invocations and delegates to the real
    // engine so pass behavior stays honest
    private static final class SpyLogRetentionHousekeeper extends LogRetentionHousekeeper {
        int applyCalls;

        @Override
        public ProcessingResult<LogRetentionReport> apply(
            Path baseDirectory,
            LogRetentionPolicy policy,
            boolean dryRun
        ) {
            this.applyCalls++;
            return super.apply(baseDirectory, policy, dryRun);
        }
    }

    // failure seam: apply() throws — applyRetentionPolicy must convert
    // it to a WARNING and never let it escape into start()/updateModule()
    private static final class FailingLogRetentionHousekeeper extends LogRetentionHousekeeper {
        int applyCalls;

        @Override
        public ProcessingResult<LogRetentionReport> apply(
            Path baseDirectory,
            LogRetentionPolicy policy,
            boolean dryRun
        ) {
            this.applyCalls++;
            throw new RuntimeException("injected housekeeper failure");
        }
    }
}
