package io.github.dp3510.core.tools.debugging.audit;
// java
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.tools.debugging.FileLoggingControllerModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

public class LogAuditTargetResolverModuleTest {

    @TempDir
    Path tempDir;

    private final LogAuditTargetResolverModule resolver = new LogAuditTargetResolverModule();

    @Test
    public void testIsRunDirectoryNameMatchesActiveAndArchivedNames() {
        assertTrue(LogAuditTargetResolverModule.isRunDirectoryName("current-run"));
        assertTrue(LogAuditTargetResolverModule.isRunDirectoryName("current-run-2"));
        assertTrue(LogAuditTargetResolverModule.isRunDirectoryName("current-run-10"));
        assertTrue(LogAuditTargetResolverModule.isRunDirectoryName("<run>"));
        assertTrue(LogAuditTargetResolverModule.isRunDirectoryName("<run>-3"));
        assertTrue(LogAuditTargetResolverModule.isRunDirectoryName("2026.01.15-01"));
        assertTrue(LogAuditTargetResolverModule.isRunDirectoryName("2026.12.31-12"));
        assertTrue(LogAuditTargetResolverModule.isRunDirectoryName("!2026.01.15-01"));
        assertTrue(LogAuditTargetResolverModule.isRunDirectoryName("!2026.01.15-99"));

        assertFalse(LogAuditTargetResolverModule.isRunDirectoryName(null));
        assertFalse(LogAuditTargetResolverModule.isRunDirectoryName(""));
        assertFalse(LogAuditTargetResolverModule.isRunDirectoryName("current-run-1"));
        assertFalse(LogAuditTargetResolverModule.isRunDirectoryName("current-run-02"));
        assertFalse(LogAuditTargetResolverModule.isRunDirectoryName("current-run-2-extra"));
        assertFalse(LogAuditTargetResolverModule.isRunDirectoryName("<run>-1"));
        assertFalse(LogAuditTargetResolverModule.isRunDirectoryName("2026.01.15-1"));
        assertFalse(LogAuditTargetResolverModule.isRunDirectoryName("2026.01.15-00"));
        assertFalse(LogAuditTargetResolverModule.isRunDirectoryName("2026.13.15-01"));
        assertFalse(LogAuditTargetResolverModule.isRunDirectoryName("2026.01.32-01"));
        assertFalse(LogAuditTargetResolverModule.isRunDirectoryName("random-dir"));
        assertFalse(LogAuditTargetResolverModule.isRunDirectoryName("core.log"));
    }

    @Test
    public void testListAuditableSessionsListsAppSessionDirectoriesOnly() throws Exception {
        // two-level fixtures: <base>/<app-session>/<date-session>/...
        Path appSession = Files.createDirectories(tempDir.resolve("my-app-2026.01.15-120000"));
        Files.createDirectories(appSession.resolve("current-run"));
        Files.createDirectories(appSession.resolve("2026.01.15-01"));
        Files.write(appSession.resolve("current-run").resolve("info.log"), new byte[]{1, 2, 3});
        Files.createDirectories(appSession.resolve("2026.01.15-01").resolve("tasks"));
        Files.write(appSession.resolve("2026.01.15-01").resolve("tasks").resolve("fetch.log"), new byte[]{1});

        // flat-layout leftovers directly under the base are not app sessions
        Files.createDirectories(tempDir.resolve("2026.01.14-01"));
        Files.createDirectories(tempDir.resolve("current-run"));
        Files.createDirectories(tempDir.resolve("not-a-session"));

        ProcessingResult<List<LogAuditSessionInfo>> result = this.resolver.listAuditableSessions(tempDir);

        assertTrue(result.getSuccess());
        List<LogAuditSessionInfo> sessions = result.getData();
        // "not-a-session" is an app-session dir by exclusion semantics; the
        // flat date-session names are not
        assertEquals(2, sessions.size());

        LogAuditSessionInfo appInfo = sessions.get(0).getDisplayName().equals("my-app-2026.01.15-120000")
            ? sessions.get(0)
            : sessions.get(1);
        assertEquals(appSession, appInfo.getAppSessionDir());
        assertEquals("my-app-2026.01.15-120000", appInfo.getDisplayName());
        assertEquals(1, appInfo.getDateSessionCount());
        assertTrue(appInfo.isActiveRun());
        assertEquals(2, appInfo.getFileCount());
        assertEquals(4, appInfo.getTotalSizeBytes());
        assertTrue(appInfo.getStartedAtMillis() > 0);
    }

    @Test
    public void testListAuditableSessionsSortsNewestFirst() throws Exception {
        Files.createDirectories(tempDir.resolve("app-2026.01.15-100000").resolve("2026.01.15-01"));
        Files.createDirectories(tempDir.resolve("app-2026.01.16-100000").resolve("2026.01.16-01"));
        // same timestamp, different slug: name descending is the tiebreak
        Files.createDirectories(tempDir.resolve("bbb-2026.01.17-100000").resolve("2026.01.17-01"));
        Files.createDirectories(tempDir.resolve("aaa-2026.01.17-100000").resolve("2026.01.17-01"));

        ProcessingResult<List<LogAuditSessionInfo>> result = this.resolver.listAuditableSessions(tempDir);

        assertTrue(result.getSuccess());
        List<LogAuditSessionInfo> sessions = result.getData();
        assertEquals(4, sessions.size());
        assertEquals("bbb-2026.01.17-100000", sessions.get(0).getDisplayName());
        assertEquals("aaa-2026.01.17-100000", sessions.get(1).getDisplayName());
        assertEquals("app-2026.01.16-100000", sessions.get(2).getDisplayName());
        assertEquals("app-2026.01.15-100000", sessions.get(3).getDisplayName());
    }

    @Test
    public void testListAuditableSessionsSortsIndexNamedSessionByMtime() throws Exception {
        // legacy timestamp names keep their parsed instant; index-named
        // sessions (<slug>-<date>-<runIndex>) carry no time-of-day and
        // fall back to the directory mtime — a freshly created index dir
        // must sort newest, never last
        Files.createDirectories(tempDir.resolve("app-2020.01.01-000000").resolve("2020.01.01-01"));
        Files.createDirectories(tempDir.resolve("app-2026.01.15-0").resolve("2026.01.15-01"));

        ProcessingResult<List<LogAuditSessionInfo>> result = this.resolver.listAuditableSessions(tempDir);

        assertTrue(result.getSuccess());
        List<LogAuditSessionInfo> sessions = result.getData();
        assertEquals(2, sessions.size());
        assertEquals("app-2026.01.15-0", sessions.get(0).getDisplayName());
        assertTrue(sessions.get(0).getStartedAtMillis() > 0);
        assertEquals("app-2020.01.01-000000", sessions.get(1).getDisplayName());
    }

    @Test
    public void testListAuditableSessionsReturnsEmptyOnMissingDirectory() {
        ProcessingResult<List<LogAuditSessionInfo>> result = this.resolver.listAuditableSessions(tempDir.resolve("absent"));

        assertFalse(result.getSuccess());
    }

    @Test
    public void testResolveDateSessionDirectoryPrefersLiveControllerDirectory() throws Exception {
        Path appSession = Files.createDirectories(tempDir.resolve("my-app-2026.01.15-120000"));
        Path liveRunDirectory = Files.createDirectories(appSession.resolve("current-run"));
        Files.createDirectories(appSession.resolve("2026.01.15-01"));

        FileLoggingControllerModule controller = new FileLoggingControllerModule(fetchFileLoggingModule(FileLoggingModule.MODE_PER_TYPE));
        setRunDirectory(controller, liveRunDirectory);

        ProcessingResult<Path> result = this.resolver.resolveDateSessionDirectory(appSession, controller);

        assertTrue(result.getSuccess());
        assertEquals(liveRunDirectory, result.getData());
    }

    @Test
    public void testResolveDateSessionDirectoryIgnoresLiveControllerOfOtherAppSession() throws Exception {
        Path selectedAppSession = Files.createDirectories(tempDir.resolve("old-app-2026.01.15-100000"));
        Path selectedRun = Files.createDirectories(selectedAppSession.resolve("2026.01.15-01"));
        Files.setLastModifiedTime(selectedRun, FileTime.from(Instant.ofEpochMilli(1000)));

        Path otherAppSession = Files.createDirectories(tempDir.resolve("new-app-2026.01.16-100000"));
        Path otherRunDirectory = Files.createDirectories(otherAppSession.resolve("current-run"));

        FileLoggingControllerModule controller = new FileLoggingControllerModule(fetchFileLoggingModule(FileLoggingModule.MODE_PER_TYPE));
        setRunDirectory(controller, otherRunDirectory);

        ProcessingResult<Path> result = this.resolver.resolveDateSessionDirectory(selectedAppSession, controller);

        assertTrue(result.getSuccess());
        assertEquals(selectedRun, result.getData());
    }

    @Test
    public void testResolveDateSessionDirectoryPrefersInProgressOverArchived() throws Exception {
        Path appSession = Files.createDirectories(tempDir.resolve("my-app-2026.01.15-120000"));
        Path archivedDirectory = Files.createDirectories(appSession.resolve("2026.01.15-01"));
        Path activeDirectory = Files.createDirectories(appSession.resolve("current-run"));
        Files.setLastModifiedTime(archivedDirectory, FileTime.from(Instant.ofEpochMilli(5000)));

        ProcessingResult<Path> result = this.resolver.resolveDateSessionDirectory(appSession, null);

        assertTrue(result.getSuccess());
        assertEquals(activeDirectory, result.getData());
    }

    @Test
    public void testResolveDateSessionDirectoryPicksNewestArchived() throws Exception {
        Path appSession = Files.createDirectories(tempDir.resolve("my-app-2026.01.15-120000"));
        Path olderDirectory = Files.createDirectories(appSession.resolve("2026.01.15-01"));
        Path newerDirectory = Files.createDirectories(appSession.resolve("!2026.01.15-02"));
        Files.createDirectories(appSession.resolve("unrelated-dir"));

        Files.setLastModifiedTime(olderDirectory, FileTime.from(Instant.ofEpochMilli(1000)));
        Files.setLastModifiedTime(newerDirectory, FileTime.from(Instant.ofEpochMilli(2000)));

        ProcessingResult<Path> result = this.resolver.resolveDateSessionDirectory(appSession, null);

        assertTrue(result.getSuccess());
        assertEquals(newerDirectory, result.getData());
    }

    @Test
    public void testResolveDateSessionDirectoryFailsOnEmptyAppSession() throws Exception {
        Path appSession = Files.createDirectories(tempDir.resolve("my-app-2026.01.15-120000"));
        Files.createDirectories(appSession.resolve("unrelated-dir"));

        ProcessingResult<Path> result = this.resolver.resolveDateSessionDirectory(appSession, null);

        assertFalse(result.getSuccess());
    }

    @Test
    public void testListDateSessionDirectoriesReturnsActiveAndArchived() throws Exception {
        Path appSession = Files.createDirectories(tempDir.resolve("my-app-2026.01.15-120000"));
        Path activeDirectory = Files.createDirectories(appSession.resolve("current-run"));
        Path archivedDirectory = Files.createDirectories(appSession.resolve("2026.01.15-01"));
        Files.createDirectories(appSession.resolve("unrelated-dir"));

        ProcessingResult<List<Path>> result = this.resolver.listDateSessionDirectories(appSession);

        assertTrue(result.getSuccess());
        assertEquals(2, result.getData().size());
        assertTrue(result.getData().contains(activeDirectory));
        assertTrue(result.getData().contains(archivedDirectory));
    }

    @Test
    public void testResolveRunDirectoryPrefersActiveControllerDirectory() throws Exception {
        Path appSession = Files.createDirectories(tempDir.resolve("my-app-2026.01.15-120000"));
        Path controllerRunDirectory = Files.createDirectories(appSession.resolve("current-run"));
        Files.createDirectories(appSession.resolve("2026.01.15-01"));

        FileLoggingControllerModule controller = new FileLoggingControllerModule(fetchFileLoggingModule(FileLoggingModule.MODE_PER_TYPE));
        setRunDirectory(controller, controllerRunDirectory);

        ProcessingResult<Path> result = this.resolver.resolveRunDirectory(controller, fetchFileLoggingModule(FileLoggingModule.MODE_PER_TYPE));

        assertTrue(result.getSuccess());
        assertEquals(controllerRunDirectory, result.getData());
    }

    @Test
    public void testResolveRunDirectoryResolvesNewestAppSessionDateSession() throws Exception {
        Path olderAppSession = Files.createDirectories(tempDir.resolve("app-2026.01.15-100000"));
        Files.createDirectories(olderAppSession.resolve("2026.01.15-01"));

        Path newerAppSession = Files.createDirectories(tempDir.resolve("app-2026.01.16-100000"));
        Path newerRunDirectory = Files.createDirectories(newerAppSession.resolve("2026.01.16-01"));

        // flat-layout leftovers under the base are ignored
        Files.createDirectories(tempDir.resolve("current-run"));
        Files.createDirectories(tempDir.resolve("2026.01.20-01"));

        ProcessingResult<Path> result = this.resolver.resolveRunDirectory(null, fetchFileLoggingModule(FileLoggingModule.MODE_PER_TYPE));

        assertTrue(result.getSuccess());
        assertEquals(newerRunDirectory, result.getData());
    }

    @Test
    public void testResolveRunDirectoryFailsWithoutAppSessions() throws Exception {
        // only flat-layout directories exist: nothing auditable on the new tree
        Files.createDirectories(tempDir.resolve("current-run"));

        ProcessingResult<Path> result = this.resolver.resolveRunDirectory(null, fetchFileLoggingModule(FileLoggingModule.MODE_PER_TYPE));

        assertFalse(result.getSuccess());
    }

    @Test
    public void testSelectLogFilesPerTypeIncludesTasksRecursively() throws Exception {
        Path runDirectory = Files.createDirectories(tempDir.resolve("current-run"));
        Files.write(runDirectory.resolve("info.log"), new byte[]{1});
        Files.write(runDirectory.resolve("error.log"), new byte[]{1});
        Files.write(runDirectory.resolve("terminal-session.log"), new byte[]{1});
        Files.write(runDirectory.resolve("notes.txt"), new byte[]{1});

        Path tasksDirectory = Files.createDirectories(runDirectory.resolve("tasks"));
        Files.write(tasksDirectory.resolve("fetch-klines.log"), new byte[]{1});
        Files.write(tasksDirectory.resolve("fetch-klines.perf.log"), new byte[]{1});
        // the session transcript name is excluded at ANY depth
        Files.write(tasksDirectory.resolve("terminal-session.log"), new byte[]{1});
        Files.write(tasksDirectory.resolve("notes.txt"), new byte[]{1});

        Path nestedDirectory = Files.createDirectories(tasksDirectory.resolve("nested"));
        Files.write(nestedDirectory.resolve("deep.log"), new byte[]{1});

        ProcessingResult<List<Path>> result = this.resolver.selectLogFiles(runDirectory, fetchFileLoggingModule(FileLoggingModule.MODE_PER_TYPE));

        assertTrue(result.getSuccess());
        List<Path> logFiles = result.getData();
        assertEquals(5, logFiles.size());

        // deterministic order by path relative to the date-session dir
        assertEquals("error.log", runDirectory.relativize(logFiles.get(0)).toString());
        assertEquals("info.log", runDirectory.relativize(logFiles.get(1)).toString());
        assertEquals("tasks/fetch-klines.log", runDirectory.relativize(logFiles.get(2)).toString());
        assertEquals("tasks/fetch-klines.perf.log", runDirectory.relativize(logFiles.get(3)).toString());
        assertEquals("tasks/nested/deep.log", runDirectory.relativize(logFiles.get(4)).toString());
    }

    @Test
    public void testSelectLogFilesMixedModeAuditsAllInOnePlusTasks() throws Exception {
        Path runDirectory = Files.createDirectories(tempDir.resolve("current-run"));
        Files.write(runDirectory.resolve("core.log"), new byte[]{1});
        Files.write(runDirectory.resolve("error.log"), new byte[]{1});
        Files.write(runDirectory.resolve("terminal-session.log"), new byte[]{1});

        Path tasksDirectory = Files.createDirectories(runDirectory.resolve("tasks"));
        Files.write(tasksDirectory.resolve("task-one.log"), new byte[]{1});
        Files.write(tasksDirectory.resolve("task-one.perf.log"), new byte[]{1});

        ProcessingResult<List<Path>> result = this.resolver.selectLogFiles(runDirectory, fetchFileLoggingModule(FileLoggingModule.MODE_MIXED));

        assertTrue(result.getSuccess());
        List<Path> logFiles = result.getData();
        assertEquals(3, logFiles.size());
        assertEquals("core.log", runDirectory.relativize(logFiles.get(0)).toString());
        assertEquals("tasks/task-one.log", runDirectory.relativize(logFiles.get(1)).toString());
        assertEquals("tasks/task-one.perf.log", runDirectory.relativize(logFiles.get(2)).toString());
    }

    @Test
    public void testSelectLogFilesAllInOneModeAuditsAllInOnePlusTasks() throws Exception {
        Path runDirectory = Files.createDirectories(tempDir.resolve("current-run"));
        Files.write(runDirectory.resolve("core.log"), new byte[]{1});
        Files.write(runDirectory.resolve("warning.log"), new byte[]{1});

        Path tasksDirectory = Files.createDirectories(runDirectory.resolve("tasks"));
        Files.write(tasksDirectory.resolve("task-two.log"), new byte[]{1});

        ProcessingResult<List<Path>> result = this.resolver.selectLogFiles(runDirectory, fetchFileLoggingModule(FileLoggingModule.MODE_ALL_IN_ONE));

        assertTrue(result.getSuccess());
        List<Path> logFiles = result.getData();
        assertEquals(2, logFiles.size());
        assertEquals("core.log", runDirectory.relativize(logFiles.get(0)).toString());
        assertEquals("tasks/task-two.log", runDirectory.relativize(logFiles.get(1)).toString());
    }

    @Test
    public void testSelectLogFilesReturnsEmptyWhenChosenFileIsMissing() throws Exception {
        Path runDirectory = Files.createDirectories(tempDir.resolve("current-run"));
        Files.write(runDirectory.resolve("error.log"), new byte[]{1});

        ProcessingResult<List<Path>> result = this.resolver.selectLogFiles(runDirectory, fetchFileLoggingModule(FileLoggingModule.MODE_ALL_IN_ONE));

        assertTrue(result.getSuccess());
        assertTrue(result.getData().isEmpty());
    }

    private FileLoggingModule fetchFileLoggingModule(
        String mode
    ) {
        return new FileLoggingModule(
            true,
            tempDir.toString(),
            mode,
            "core.log",
            true,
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
    }

    private void setRunDirectory(
        FileLoggingControllerModule controller,
        Path runDirectory
    ) throws Exception {
        java.lang.reflect.Field runDirectoryField = FileLoggingControllerModule.class.getDeclaredField("runDirectory");
        runDirectoryField.setAccessible(true);
        runDirectoryField.set(controller, runDirectory);

        java.lang.reflect.Field runningField = FileLoggingControllerModule.class.getDeclaredField("running");
        runningField.setAccessible(true);
        runningField.setBoolean(controller, true);
    }
}
