package io.github.dp3510.core.terminal.available_commands.status;
// java
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.debugging.audit.LogAuditSessionInfo;
import io.github.dp3510.core.tools.debugging.audit.LogAuditStatisticsModule;
import io.github.dp3510.core.tools.debugging.audit.LogAuditTargetResolverModule;
import io.github.dp3510.core.tools.debugging.audit.LogEntry;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.tools.debugging.FileLoggingControllerModule;
import io.github.dp3510.core.interfaces.progress.LxProgressControllerInt;
import io.github.dp3510.core.interfaces.progress.LxProgressSessionInt;
import io.github.dp3510.core.TestSupport;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.ModuleManagerModule;
import io.github.dp3510.core.tools.progress.TerminalProgressState;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Scanner;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

public class LogsAuditCommandTest {

    private static final long BASE_MILLIS = LocalDateTime.of(2026, 1, 15, 10, 0, 0)
        .atZone(ZoneId.systemDefault())
        .toInstant()
        .toEpochMilli();

    @TempDir
    Path tempDir;

    private final LogsAuditCommand command = new LogsAuditCommand();
    private final LxProgressControllerInt originalProgressController = ModuleManager.getTerminalProgressController();
    private final FileLoggingModule originalFileLoggingModule = ModuleManager.getFileLoggingModule();
    private final Scanner originalScanner = ModuleManager.getScanner();

    @AfterEach
    public void restoreRuntimeState() {
        if (this.originalProgressController != null)
            ModuleManager.setTerminalProgressController(this.originalProgressController);
        else
            TestSupport.uninstallFixedRootModule(LxProgressControllerInt.class, ModuleManagerModule.TERMINAL_PROGRESS_CONTROLLER_KEY);

        ModuleManager.setFileLoggingModule(this.originalFileLoggingModule);
        ModuleManager.setScanner(this.originalScanner);
    }

    @Test
    public void testBuildLevelsRowsCoversAllStatusesWithShare() {
        LogAuditStatisticsModule statistics = new LogAuditStatisticsModule();
        accumulate(statistics, LogStatus.INFO, BASE_MILLIS, "Info one.");
        accumulate(statistics, LogStatus.INFO, BASE_MILLIS + 1000, "Info two.");
        accumulate(statistics, LogStatus.ERROR, BASE_MILLIS + 2000, "Failure.");

        ArrayList<ArrayList<String>> rows = LogsAuditCommand.buildLevelsRows(statistics);

        assertEquals(LogStatus.values().length, rows.size());
        assertEquals("INFO", rows.get(0).get(0));
        assertEquals("2", rows.get(0).get(1));
        assertEquals("66.7%", rows.get(0).get(2));
        assertEquals("ERROR", rows.get(4).get(0));
        assertEquals("1", rows.get(4).get(1));
        assertEquals("33.3%", rows.get(4).get(2));
        assertEquals("0", rows.get(1).get(1));
        assertEquals("0.0%", rows.get(1).get(2));
    }

    @Test
    public void testBuildErrorIntervalRowsFormatsDurations() {
        LogAuditStatisticsModule statistics = new LogAuditStatisticsModule();
        accumulate(statistics, LogStatus.INFO, BASE_MILLIS, "Quiet.");
        accumulate(statistics, LogStatus.ERROR, BASE_MILLIS + 2000, "First.");
        accumulate(statistics, LogStatus.ERROR, BASE_MILLIS + 5000, "Second.");
        accumulate(statistics, LogStatus.INFO, BASE_MILLIS + 20000, "Recovered.");

        ArrayList<ArrayList<String>> rows = LogsAuditCommand.buildErrorIntervalRows(statistics);

        assertEquals(1, rows.size());
        ArrayList<String> row = rows.get(0);
        assertEquals("2", row.get(0));
        assertEquals("1", row.get(1));
        assertEquals("00:00:03", row.get(2));
        assertEquals("00:00:03", row.get(3));
        assertEquals("00:00:03", row.get(4));
        // the longest error-free window runs from the first record to the
        // first error (2s); the trailing quiet tail after the last error is 0
        assertEquals("00:00:02", row.get(5));
        assertEquals("2", row.get(6));
    }

    @Test
    public void testBuildErrorIntervalRowsWithoutErrorsShowsDashGaps() {
        LogAuditStatisticsModule statistics = new LogAuditStatisticsModule();
        accumulate(statistics, LogStatus.INFO, BASE_MILLIS, "Only info.");

        ArrayList<ArrayList<String>> rows = LogsAuditCommand.buildErrorIntervalRows(statistics);
        ArrayList<String> row = rows.get(0);

        assertEquals("0", row.get(0));
        assertEquals("0", row.get(1));
        assertEquals("-", row.get(2));
        assertEquals("-", row.get(3));
        assertEquals("-", row.get(4));
        assertEquals("00:00:00", row.get(5));
        assertEquals("0", row.get(6));
    }

    @Test
    public void testBuildTimelineRowsScalesBarsToFortyChars() {
        LogAuditStatisticsModule statistics = new LogAuditStatisticsModule();
        accumulate(statistics, LogStatus.INFO, BASE_MILLIS, "Peak hour.");
        accumulate(statistics, LogStatus.INFO, BASE_MILLIS + 1000, "Peak hour two.");
        accumulate(statistics, LogStatus.INFO, BASE_MILLIS + 2 * 3600 * 1000, "Later hour.");

        ArrayList<ArrayList<String>> rows = LogsAuditCommand.buildTimelineRows(statistics);

        assertEquals(24, rows.size());
        // BASE_MILLIS is 10:00 local; two records land in hour 10, one in hour 12
        ArrayList<String> peakRow = rows.get(10);
        assertEquals("10:00", peakRow.get(0));
        assertEquals("2", peakRow.get(1));
        assertEquals(40, peakRow.get(2).length());

        ArrayList<String> laterRow = rows.get(12);
        assertEquals("1", laterRow.get(1));
        assertTrue(laterRow.get(2).length() < 40);
        assertTrue(laterRow.get(2).length() >= 1);

        ArrayList<String> emptyRow = rows.get(0);
        assertEquals("0", emptyRow.get(1));
        assertEquals("", emptyRow.get(2));
    }

    @Test
    public void testBuildTimelineBarEdgeCases() {
        assertEquals("", LogsAuditCommand.buildTimelineBar(0, 10));
        assertEquals("", LogsAuditCommand.buildTimelineBar(5, 0));
        assertEquals(40, LogsAuditCommand.buildTimelineBar(10, 10).length());
        assertEquals(20, LogsAuditCommand.buildTimelineBar(5, 10).length());
        assertEquals(1, LogsAuditCommand.buildTimelineBar(1, 1000).length());
    }

    @Test
    public void testBuildTopMessageRowsTruncatesToSixtyChars() {
        LogAuditStatisticsModule statistics = new LogAuditStatisticsModule();
        StringBuilder longMessage = new StringBuilder();
        for (int i = 0; i < 80; i++)
            longMessage.append('x');

        accumulate(statistics, LogStatus.INFO, BASE_MILLIS, longMessage.toString());
        accumulate(statistics, LogStatus.INFO, BASE_MILLIS + 1, longMessage.toString());
        accumulate(statistics, LogStatus.INFO, BASE_MILLIS + 2, "Short message.");

        ArrayList<ArrayList<String>> rows = LogsAuditCommand.buildTopMessageRows(statistics);

        assertEquals(2, rows.size());
        // the repeated long message ranks first by count
        assertEquals("2", rows.get(0).get(0));
        assertEquals(60, rows.get(0).get(1).length());
        assertEquals("1", rows.get(1).get(0));
        assertEquals("Short message.", rows.get(1).get(1));
    }

    // c-06 — the "Top messages" table renders raw log-file message text
    // through the byte-faithful command-output channel, so secret
    // material recorded in a log line (pre-pipeline history or an
    // unscrubbed channel) must be SecretScrubber-scrubbed at display
    // time; this is the masking-at-source fix for the one audit path
    // that replays stored message text
    @Test
    public void testBuildTopMessageRowsScrubsSecretMaterial() {
        LogAuditStatisticsModule statistics = new LogAuditStatisticsModule();
        accumulate(statistics, LogStatus.ERROR, BASE_MILLIS, "connect failed password=hunter2");
        accumulate(statistics, LogStatus.INFO, BASE_MILLIS + 1, "clean line");

        ArrayList<ArrayList<String>> rows = LogsAuditCommand.buildTopMessageRows(statistics);

        assertEquals(2, rows.size());
        // ranking is by count (both are 1) — locate the secret-bearing
        // row by its surviving prefix instead of assuming order
        String secretRow = null;
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).get(1).contains("connect failed")) {
                secretRow = rows.get(i).get(1);
                break;
            }
        }

        assertNotNull(secretRow, "the secret-bearing message row must be present");
        assertTrue(secretRow.contains("<redacted>"),
            "the top-message cell must be scrubbed; was [" + secretRow + "]");
        assertFalse(secretRow.contains("hunter2"),
            "the raw secret must never be re-displayed; was [" + secretRow + "]");
        assertTrue(rows.get(0).get(1).contains("clean line") || rows.get(1).get(1).contains("clean line"),
            "the clean message must pass through unchanged");
    }

    @Test
    public void testFormatDurationMillis() {
        assertEquals("-", LogsAuditCommand.formatDurationMillis(-1));
        assertEquals("00:00:00", LogsAuditCommand.formatDurationMillis(0));
        assertEquals("00:00:05", LogsAuditCommand.formatDurationMillis(5000));
        assertEquals("00:01:30", LogsAuditCommand.formatDurationMillis(90000));
        assertEquals("01:00:00", LogsAuditCommand.formatDurationMillis(3600000));
        assertEquals("25:00:00", LogsAuditCommand.formatDurationMillis(90000000));
    }

    @Test
    public void testFormatFileSize() {
        assertEquals("-", LogsAuditCommand.formatFileSize(-1));
        assertEquals("512 B", LogsAuditCommand.formatFileSize(512));
        assertEquals("1.0 KB", LogsAuditCommand.formatFileSize(1024));
        assertEquals("1.5 MB", LogsAuditCommand.formatFileSize(1572864));
        assertEquals("2.0 GB", LogsAuditCommand.formatFileSize(2147483648L));
    }

    // SELECTION
    @Test
    public void testPromptSelectionAcceptsValidIndex() {
        Scanner scanner = new Scanner(new ByteArrayInputStream("2\n".getBytes(StandardCharsets.UTF_8)));

        ProcessingResult<Integer> result = this.command.promptSelection("log session", 3, scanner);

        assertTrue(result.getSuccess());
        assertEquals(Integer.valueOf(1), result.getData());
    }

    @Test
    public void testPromptSelectionAbortsOnCancel() {
        Scanner scanner = new Scanner(new ByteArrayInputStream("cancel\n".getBytes(StandardCharsets.UTF_8)));

        ProcessingResult<Integer> result = this.command.promptSelection("log session", 3, scanner);

        assertTrue(result.getSuccess());
        assertNull(result.getData());
    }

    @Test
    public void testPromptSelectionRetriesInvalidInput() {
        Scanner scanner = new Scanner(new ByteArrayInputStream("x\n9\n2\n".getBytes(StandardCharsets.UTF_8)));

        ProcessingResult<Integer> result = this.command.promptSelection("log session", 3, scanner);

        assertTrue(result.getSuccess());
        assertEquals(Integer.valueOf(1), result.getData());
    }

    @Test
    public void testPromptSelectionAbortsAfterMaxAttempts() {
        Scanner scanner = new Scanner(new ByteArrayInputStream("a\nb\nc\n".getBytes(StandardCharsets.UTF_8)));

        ProcessingResult<Integer> result = this.command.promptSelection("log session", 3, scanner);

        assertTrue(result.getSuccess());
        assertNull(result.getData());
    }

    @Test
    public void testPromptSelectionFailsOnClosedInput() {
        Scanner scanner = new Scanner(new ByteArrayInputStream(new byte[0]));

        ProcessingResult<Integer> result = this.command.promptSelection("log session", 3, scanner);

        assertFalse(result.getSuccess());
    }

    @Test
    public void testSelectLogSessionAutoSelectsSingleCandidate() throws Exception {
        Path appSession = Files.createDirectories(this.tempDir.resolve("app-2026.01.15-100000"));
        Files.createDirectories(appSession.resolve("2026.01.15-01"));

        // a flat-layout date-session directory under the base is not an
        // app-session and must not leak into the candidate list
        Files.createDirectories(this.tempDir.resolve("2026.01.20-01"));

        List<LogAuditSessionInfo> sessions = new LogAuditTargetResolverModule().listAuditableSessions(this.tempDir).getData();
        assertEquals(1, sessions.size());

        ProcessingResult<LogAuditSessionInfo> result = this.command.selectLogSession(sessions, null);

        assertTrue(result.getSuccess());
        assertEquals("app-2026.01.15-100000", result.getData().getDisplayName());
    }

    @Test
    public void testSelectDateSessionPrefersInProgressOverArchived() throws Exception {
        Path appSession = Files.createDirectories(this.tempDir.resolve("app-2026.01.15-100000"));
        Path archivedDirectory = Files.createDirectories(appSession.resolve("2026.01.15-01"));
        Path activeDirectory = Files.createDirectories(appSession.resolve("current-run"));
        Files.setLastModifiedTime(archivedDirectory, java.nio.file.attribute.FileTime.from(Instant.ofEpochMilli(5000)));

        ProcessingResult<Path> result = this.command.selectDateSession(appSession, null, new LogAuditTargetResolverModule(), null);

        assertTrue(result.getSuccess());
        assertEquals(activeDirectory, result.getData());
    }

    @Test
    public void testSelectDateSessionPicksSingleArchived() throws Exception {
        Path appSession = Files.createDirectories(this.tempDir.resolve("app-2026.01.15-100000"));
        Path archivedDirectory = Files.createDirectories(appSession.resolve("2026.01.15-01"));

        ProcessingResult<Path> result = this.command.selectDateSession(appSession, null, new LogAuditTargetResolverModule(), null);

        assertTrue(result.getSuccess());
        assertEquals(archivedDirectory, result.getData());
    }

    @Test
    public void testSelectDateSessionPromptsOnMultipleArchived() throws Exception {
        Path appSession = Files.createDirectories(this.tempDir.resolve("app-2026.01.15-100000"));
        Path olderDirectory = Files.createDirectories(appSession.resolve("2026.01.15-01"));
        Path newerDirectory = Files.createDirectories(appSession.resolve("!2026.01.15-02"));

        Files.setLastModifiedTime(olderDirectory, java.nio.file.attribute.FileTime.from(Instant.ofEpochMilli(1000)));
        Files.setLastModifiedTime(newerDirectory, java.nio.file.attribute.FileTime.from(Instant.ofEpochMilli(2000)));

        // newest-first order: "!2026.01.15-02" is #1, "2026.01.15-01" is #2
        Scanner scanner = new Scanner(new ByteArrayInputStream("2\n".getBytes(StandardCharsets.UTF_8)));

        ProcessingResult<Path> result = this.command.selectDateSession(appSession, null, new LogAuditTargetResolverModule(), scanner);

        assertTrue(result.getSuccess());
        assertEquals(olderDirectory, result.getData());
    }

    @Test
    public void testSelectDateSessionAbortsOnCancel() throws Exception {
        Path appSession = Files.createDirectories(this.tempDir.resolve("app-2026.01.15-100000"));
        Files.createDirectories(appSession.resolve("2026.01.15-01"));
        Files.createDirectories(appSession.resolve("2026.01.15-02"));

        Scanner scanner = new Scanner(new ByteArrayInputStream("cancel\n".getBytes(StandardCharsets.UTF_8)));

        ProcessingResult<Path> result = this.command.selectDateSession(appSession, null, new LogAuditTargetResolverModule(), scanner);

        assertTrue(result.getSuccess());
        assertNull(result.getData());
    }

    @Test
    public void testSelectDateSessionPrefersLiveControllerDirectory() throws Exception {
        Path appSession = Files.createDirectories(this.tempDir.resolve("app-2026.01.15-100000"));
        Path liveRunDirectory = Files.createDirectories(appSession.resolve("current-run"));
        Files.createDirectories(appSession.resolve("2026.01.15-01"));

        FileLoggingControllerModule controller = new FileLoggingControllerModule(fetchFileLoggingModule());
        setRunDirectory(controller, liveRunDirectory);

        ProcessingResult<Path> result = this.command.selectDateSession(appSession, controller, new LogAuditTargetResolverModule(), null);

        assertTrue(result.getSuccess());
        assertEquals(liveRunDirectory, result.getData());
    }

    // AUDIT PROGRESS
    @Test
    public void testAuditLogFilesFinalizesProgressExactlyOnce() throws Exception {
        Path dateSessionDir = Files.createDirectories(this.tempDir.resolve("current-run"));
        Files.write(dateSessionDir.resolve("info.log"), new byte[]{1});
        Path tasksDir = Files.createDirectories(dateSessionDir.resolve("tasks"));
        Files.write(tasksDir.resolve("task-one.log"), new byte[]{1});
        Files.write(tasksDir.resolve("task-one.perf.log"), new byte[]{1});

        List<Path> logFiles = new LogAuditTargetResolverModule().selectLogFiles(dateSessionDir, fetchFileLoggingModule()).getData();
        assertEquals(3, logFiles.size());

        FakeProgressSessionInt fakeSession = new FakeProgressSessionInt();
        ModuleManager.setTerminalProgressController(new FakeProgressControllerInt(fakeSession));

        ProcessingResult<Long> result = this.command.auditLogFiles(logFiles, dateSessionDir, "app-2026.01.15-100000");

        assertTrue(result.getSuccess());
        assertEquals(1, fakeSession.getCompleteCount());
        assertEquals(0, fakeSession.getCompleteFailedCount());
        assertEquals(0, fakeSession.getCompleteInterruptedCount());
        assertEquals(3, fakeSession.getAdvanceStepCount());
    }

    @Test
    public void testAuditLogFilesMarksProgressFailedOnReadFailure() throws Exception {
        Path dateSessionDir = Files.createDirectories(this.tempDir.resolve("current-run"));
        Path missingFile = dateSessionDir.resolve("absent.log");

        List<Path> logFiles = new ArrayList<>();
        logFiles.add(missingFile);

        FakeProgressSessionInt fakeSession = new FakeProgressSessionInt();
        ModuleManager.setTerminalProgressController(new FakeProgressControllerInt(fakeSession));

        ProcessingResult<Long> result = this.command.auditLogFiles(logFiles, dateSessionDir, "app-2026.01.15-100000");

        assertTrue(result.getSuccess());
        assertEquals(1, fakeSession.getCompleteFailedCount());
        assertEquals(0, fakeSession.getCompleteCount());
    }

    // PROCESSING (new LxCommandInt contract)
    @Test
    public void testProcessingReturnsWarningFalseOnUserDecline() throws Exception {
        // two app-session candidates force the interactive picker; 'cancel'
        // declines the selection and must surface as WARNING + data=false
        // (user-decline gates the && chain off)
        Path olderAppSession = Files.createDirectories(this.tempDir.resolve("app-2026.01.15-100000"));
        Files.createDirectories(olderAppSession.resolve("2026.01.15-01"));
        Path newerAppSession = Files.createDirectories(this.tempDir.resolve("app-2026.01.16-100000"));
        Files.createDirectories(newerAppSession.resolve("2026.01.16-01"));

        ModuleManager.setFileLoggingModule(fetchFileLoggingModule());
        ModuleManager.setScanner(new Scanner(new ByteArrayInputStream("cancel\n".getBytes(StandardCharsets.UTF_8))));

        ProcessingResult<Boolean> result = this.command.processing(TerminalCommandInvocation.EMPTY);

        assertTrue(result.getSuccess());
        assertEquals(LogStatus.WARNING, result.getLogStatus());
        assertEquals(Boolean.FALSE, result.getData());
    }

    // CONTRACT
    @Test
    public void testContractDeclaresInteractiveSlotAndStatusDocs() {
        // log-audit reads stdin through ModuleManager.getScanner() pickers:
        // the interactive flag is an explicit true (declared, not default)
        assertTrue(this.command.fetchInteractiveInput());

        TerminalCommandDocs docs = this.command.fetchCommandDocs();
        assertNotNull(docs);
        assertEquals("Logging", docs.fetchGroup());
        assertEquals("interactively picks a log session and audits its log files.", docs.fetchShortDescription());
        assertTrue(docs.fetchArgs().isEmpty());
    }

    // SUPPORT
    private FileLoggingModule fetchFileLoggingModule() {
        return new FileLoggingModule(
            true,
            this.tempDir.toString(),
            FileLoggingModule.MODE_PER_TYPE,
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

    private void accumulate(
        LogAuditStatisticsModule statistics,
        LogStatus level,
        long timestampMillis,
        String message
    ) {
        LocalDateTime localDateTime = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(timestampMillis), ZoneId.systemDefault());
        String date = String.format("%04d-%02d-%02d", localDateTime.getYear(), localDateTime.getMonthValue(), localDateTime.getDayOfMonth());
        String time = String.format("%02d:%02d:%02d.%03d", localDateTime.getHour(), localDateTime.getMinute(), localDateTime.getSecond(), localDateTime.getNano() / 1000000);

        LogEntry entry = new LogEntry(date, time, timestampMillis, level, message);
        statistics.accumulate(entry);
    }

    // FAKE PROGRESS (package-private test doubles)
    private static class FakeProgressSessionInt implements LxProgressSessionInt {

        private int advanceStepCount;
        private int completeCount;
        private int completeFailedCount;
        private int completeInterruptedCount;

        FakeProgressSessionInt() {
            this.advanceStepCount = 0;
            this.completeCount = 0;
            this.completeFailedCount = 0;
            this.completeInterruptedCount = 0;
        }

        @Override
        public ProcessingResult<TerminalProgressState> updatePercent(int percent) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "ok.", null);
        }

        @Override
        public ProcessingResult<TerminalProgressState> updateSteps(long completedSteps) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "ok.", null);
        }

        @Override
        public ProcessingResult<TerminalProgressState> advanceStep() {
            this.advanceStepCount++;
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "ok.", null);
        }

        @Override
        public ProcessingResult<TerminalProgressState> advanceSteps(long steps) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "ok.", null);
        }

        @Override
        public ProcessingResult<TerminalProgressState> advanceSkippedSteps(long steps) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "ok.", null);
        }

        @Override
        public ProcessingResult<TerminalProgressState> markInterrupted() {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "ok.", null);
        }

        @Override
        public ProcessingResult<TerminalProgressState> complete() {
            this.completeCount++;
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "ok.", null);
        }

        @Override
        public ProcessingResult<TerminalProgressState> completeInterrupted() {
            this.completeInterruptedCount++;
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "ok.", null);
        }

        @Override
        public ProcessingResult<TerminalProgressState> completeFailed() {
            this.completeFailedCount++;
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "ok.", null);
        }

        @Override
        public TerminalProgressState fetchState() {
            return null;
        }

        int getAdvanceStepCount() { return this.advanceStepCount; }
        int getCompleteCount() { return this.completeCount; }
        int getCompleteFailedCount() { return this.completeFailedCount; }
        int getCompleteInterruptedCount() { return this.completeInterruptedCount; }
    }

    private static class FakeProgressControllerInt implements LxProgressControllerInt {

        private final LxProgressSessionInt session;

        FakeProgressControllerInt(LxProgressSessionInt session) {
            this.session = session;
        }

        @Override
        public ProcessingResult<LxProgressSessionInt> startProgress(String progressName) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "ok.", this.session);
        }

        @Override
        public ProcessingResult<LxProgressSessionInt> startProgress(String progressName, String progressDescription) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "ok.", this.session);
        }

        @Override
        public ProcessingResult<LxProgressSessionInt> startStepProgress(String progressName, long totalSteps) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "ok.", this.session);
        }

        @Override
        public ProcessingResult<LxProgressSessionInt> startStepProgress(String progressName, long totalSteps, String progressDescription) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "ok.", this.session);
        }

        @Override
        public ProcessingResult<LxProgressSessionInt> startProgress(String progressName, String progressDescription, LxProgressSessionInt parentProgress) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "ok.", this.session);
        }

        @Override
        public ProcessingResult<LxProgressSessionInt> startStepProgress(String progressName, long totalSteps, String progressDescription, LxProgressSessionInt parentProgress) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "ok.", this.session);
        }

        @Override
        public boolean hasActiveProgress() {
            return false;
        }

        @Override
        public TerminalProgressState fetchActiveState() {
            return null;
        }

        @Override
        public List<TerminalProgressState> fetchActiveStates() {
            return new ArrayList<>();
        }
    }
}
