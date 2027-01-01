package io.github.dp3510.core.tools.debugging;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

// core-log-retention S1: hermetic retention-pass matrix — @TempDir
// filesystem fixtures + injected fixed Clock, no display, no window.
// Covers the architecture.md test matrix: disabled/unlimited no-ops,
// keepRuns floor + keepDays union semantics, positive-match
// classification (foreign dirs/files/symlinks/quarantine survive),
// active-session protection and slot consumption, scan/delete bounds
// with honesty flags, dry-run, per-item failure, mtime fallback,
// tie-break determinism, and the unsafe-base guard
public class LogRetentionHousekeeperTest {

    private static final ZoneId ZONE = ZoneId.of("UTC");
    private static final Instant NOW = Instant.parse("2024-06-15T12:00:00Z");

    @TempDir
    Path tempDir;

    private final Clock clock = Clock.fixed(NOW, ZONE);
    private final LogRetentionHousekeeper housekeeper = new LogRetentionHousekeeper(clock);

    // SUPPORT
    private LogRetentionPolicy policy(
        boolean enabled,
        int keepRuns,
        long keepDays,
        int maxDeletePerPass,
        int scanLimit
    ) {
        return new LogRetentionPolicy(enabled, keepRuns, keepDays, maxDeletePerPass, scanLimit);
    }

    private LogRetentionPolicy enabledPolicy(
        int keepRuns,
        long keepDays
    ) {
        return policy(true, keepRuns, keepDays, 1000, 10000);
    }

    private Path session(
        String name
    ) throws IOException {
        return Files.createDirectories(tempDir.resolve(name));
    }

    private Path timestampedSession(
        String slug,
        String timestamp
    ) throws IOException {
        return session(slug + "-" + timestamp);
    }

    private void writeMarker(
        Path dir
    ) throws IOException {
        Files.writeString(dir.resolve("core.log"), "log content");
    }

    // TESTS — no-op states
    @Test
    public void testDisabledPolicyDeletesNothing() throws Exception {
        Path old = timestampedSession("app", "2020.01.01-000000");
        writeMarker(old);

        ProcessingResult<LogRetentionReport> result = housekeeper.apply(tempDir, LogRetentionPolicy.disabled(), false);

        assertTrue(result.getSuccess());
        LogRetentionReport report = result.getData();
        assertEquals(LogRetentionReport.SKIPPED_DISABLED, report.getSkippedReason());
        assertEquals(0, report.getDeletedCount());
        assertTrue(Files.isDirectory(old), "A disabled pass must never delete.");
    }

    @Test
    public void testEnabledWithUnlimitedBoundsKeepsEverything() throws Exception {
        Path s1 = timestampedSession("app", "2020.01.01-000000");
        Path s2 = timestampedSession("app", "2021.01.01-000000");
        Path s3 = timestampedSession("app", "2022.01.01-000000");

        ProcessingResult<LogRetentionReport> result = housekeeper.apply(tempDir, enabledPolicy(0, 0), false);

        assertTrue(result.getSuccess());
        LogRetentionReport report = result.getData();
        assertNull(report.getSkippedReason());
        assertEquals(3, report.getRecognized());
        assertEquals(3, report.getKept());
        assertEquals(0, report.getDeletedCount());
        assertTrue(Files.isDirectory(s1) && Files.isDirectory(s2) && Files.isDirectory(s3));
    }

    // TESTS — keepRuns floor
    @Test
    public void testKeepRunsDeletesOldestBeyondFloor() throws Exception {
        Path t1 = timestampedSession("app", "2024.06.01-000000");
        Path t2 = timestampedSession("app", "2024.06.02-000000");
        Path t3 = timestampedSession("app", "2024.06.03-000000");
        Path t4 = timestampedSession("app", "2024.06.04-000000");
        Path t5 = timestampedSession("app", "2024.06.05-000000");

        ProcessingResult<LogRetentionReport> result = housekeeper.apply(tempDir, enabledPolicy(2, 0), false);

        assertTrue(result.getSuccess());
        LogRetentionReport report = result.getData();
        assertEquals(5, report.getRecognized());
        assertEquals(2, report.getKept());
        assertEquals(3, report.getDeletedCount());
        assertFalse(Files.exists(t1), "The oldest session must be deleted.");
        assertFalse(Files.exists(t2));
        assertFalse(Files.exists(t3));
        assertTrue(Files.isDirectory(t4), "The newest-but-one session must survive the floor.");
        assertTrue(Files.isDirectory(t5), "The newest session must survive the floor.");
    }

    // TESTS — keepDays union semantics
    @Test
    public void testKeepDaysAddsYoungSurvivorsInsideAndOutsideFloor() throws Exception {
        // cutoff = NOW - 10d = 2024-06-05T12:00:00Z; keepRuns=1 keeps only
        // the newest by floor, keepDays=10 spares everything not older
        // than the cutoff — including a session exactly AT the cutoff
        Path ancient = timestampedSession("app", "2024.05.20-000000");
        Path atCutoff = timestampedSession("app", "2024.06.05-120000");
        Path young = timestampedSession("app", "2024.06.14-000000");
        Path newest = timestampedSession("app", "2024.06.15-110000");

        ProcessingResult<LogRetentionReport> result = housekeeper.apply(tempDir, enabledPolicy(1, 10), false);

        assertTrue(result.getSuccess());
        LogRetentionReport report = result.getData();
        assertEquals(4, report.getRecognized());
        assertEquals(3, report.getKept(), "floor + two age survivors (at-cutoff and young)");
        assertEquals(1, report.getDeletedCount());
        assertFalse(Files.exists(ancient), "A session older than keepDays and outside the floor must be deleted.");
        assertTrue(Files.isDirectory(atCutoff), "Exactly-at-cutoff must survive (strictly-older deletes).");
        assertTrue(Files.isDirectory(young));
        assertTrue(Files.isDirectory(newest));
    }

    @Test
    public void testKeepDaysNeverDeletesInsideKeepRunsFloor() throws Exception {
        // every session is older than keepDays, but the newest keepRuns
        // floor still survives unconditionally — age can only ADD
        // survivors, never delete inside the floor
        Path t1 = timestampedSession("app", "2020.01.01-000000");
        Path t2 = timestampedSession("app", "2020.01.02-000000");
        Path t3 = timestampedSession("app", "2020.01.03-000000");

        ProcessingResult<LogRetentionReport> result = housekeeper.apply(tempDir, enabledPolicy(2, 1), false);

        assertTrue(result.getSuccess());
        LogRetentionReport report = result.getData();
        assertEquals(2, report.getKept());
        assertEquals(1, report.getDeletedCount());
        assertFalse(Files.exists(t1));
        assertTrue(Files.isDirectory(t2));
        assertTrue(Files.isDirectory(t3));
    }

    @Test
    public void testKeepDaysAlonePrunesWhenKeepRunsIsZero() throws Exception {
        // independent bounds (user decision): keepRuns=0 means NO count
        // floor — KEEP_DAYS alone must prune sessions older than the
        // cutoff while younger ones survive regardless of rank
        Path ancient = timestampedSession("app", "2024.05.01-000000");
        Path young = timestampedSession("app", "2024.06.10-000000");
        Path newest = timestampedSession("app", "2024.06.15-110000");

        ProcessingResult<LogRetentionReport> result = housekeeper.apply(tempDir, enabledPolicy(0, 10), false);

        assertTrue(result.getSuccess());
        LogRetentionReport report = result.getData();
        assertEquals(3, report.getRecognized());
        assertEquals(2, report.getKept(), "Only the two sessions younger than the 10-day cutoff survive.");
        assertEquals(1, report.getDeletedCount());
        assertFalse(Files.exists(ancient), "keepDays=10 with keepRuns=0 must delete sessions older than 10 days.");
        assertTrue(Files.isDirectory(young));
        assertTrue(Files.isDirectory(newest));
    }

    @Test
    public void testKeepRunsAloneIsCountOnlyWhenKeepDaysIsZero() throws Exception {
        // the mirror boundary: keepDays=0 disables the age bound, so
        // keepRuns=N prunes purely by rank even though every session
        // here is far older than any plausible age cutoff
        Path t1 = timestampedSession("app", "2020.01.01-000000");
        Path t2 = timestampedSession("app", "2020.01.02-000000");
        Path t3 = timestampedSession("app", "2020.01.03-000000");

        ProcessingResult<LogRetentionReport> result = housekeeper.apply(tempDir, enabledPolicy(2, 0), false);

        assertTrue(result.getSuccess());
        LogRetentionReport report = result.getData();
        assertEquals(2, report.getKept());
        assertEquals(1, report.getDeletedCount());
        assertFalse(Files.exists(t1));
        assertTrue(Files.isDirectory(t2));
        assertTrue(Files.isDirectory(t3));
    }

    // TESTS — positive-match classification
    @Test
    public void testForeignEntriesSurviveEvenWhenOldest() throws Exception {
        Path s1 = timestampedSession("app", "2024.06.14-000000");
        Path s2 = timestampedSession("app", "2024.06.15-000000");

        // foreign user-placed entries: a plain dir, a regular file, and
        // the quarantine dir carrying a date-session child (which the
        // child rule alone would match — the literal-name exclusion is
        // what saves it)
        Path foreignDir = Files.createDirectories(tempDir.resolve("Downloads"));
        Files.writeString(foreignDir.resolve("keep.txt"), "user data");
        Path foreignFile = tempDir.resolve("notes.txt");
        Files.writeString(foreignFile, "not a log");
        Path quarantine = Files.createDirectories(tempDir.resolve("orphaned-flat-layout"));
        Files.createDirectories(quarantine.resolve("2020.01.01-01"));
        Files.setLastModifiedTime(foreignDir, java.nio.file.attribute.FileTime.from(Instant.parse("2001-01-01T00:00:00Z")));
        Files.setLastModifiedTime(quarantine, java.nio.file.attribute.FileTime.from(Instant.parse("2001-01-01T00:00:00Z")));

        ProcessingResult<LogRetentionReport> result = housekeeper.apply(tempDir, enabledPolicy(1, 0), false);

        assertTrue(result.getSuccess());
        LogRetentionReport report = result.getData();
        assertEquals(2, report.getRecognized(), "Only the two timestamped sessions are candidates.");
        assertEquals(1, report.getDeletedCount());
        assertFalse(Files.exists(s1), "The older session is beyond the keepRuns=1 floor.");
        assertTrue(Files.isDirectory(s2));
        assertTrue(Files.isDirectory(foreignDir), "A foreign user dir must never be a deletion candidate.");
        assertTrue(Files.isRegularFile(foreignFile));
        assertTrue(Files.isDirectory(quarantine.resolve("2020.01.01-01")),
            "The quarantine dir is excluded by literal name even though its children match the date-session rule.");
    }

    @Test
    public void testQuarantineDirSurvivesEvenWhenItWouldBeOldest() throws Exception {
        // quarantine is the ONLY foreign-ish dir plus one deletable
        // session; keepRuns=0 is unlimited so use keepRuns on a single
        // session pair where the quarantine would sort oldest by mtime
        Path session = timestampedSession("app", "2024.06.15-000000");
        Path other = timestampedSession("app", "2024.06.14-000000");
        Path quarantine = Files.createDirectories(tempDir.resolve("orphaned-flat-layout"));
        Files.createDirectories(quarantine.resolve("current-run"));
        Files.setLastModifiedTime(quarantine, java.nio.file.attribute.FileTime.from(Instant.parse("1999-01-01T00:00:00Z")));

        ProcessingResult<LogRetentionReport> result = housekeeper.apply(tempDir, enabledPolicy(1, 0), false);

        assertTrue(result.getSuccess());
        LogRetentionReport report = result.getData();
        assertEquals(2, report.getRecognized());
        assertEquals(1, report.getDeletedCount());
        assertFalse(Files.exists(other));
        assertTrue(Files.isDirectory(session));
        assertTrue(Files.isDirectory(quarantine.resolve("current-run")),
            "orphaned-flat-layout must never be deleted regardless of age or position.");
    }

    @Test
    public void testDateSessionChildAloneMakesDirectoryACandidate() throws Exception {
        // rule (b): a hand-named dir with NO parseable timestamp suffix
        // still counts as an app-session when it holds a date-session
        // child; with an old mtime it sorts as the oldest candidate
        Path ruleB = Files.createDirectories(tempDir.resolve("custom-app-dir"));
        Files.createDirectories(ruleB.resolve("2024.01.01-01"));
        writeMarker(ruleB.resolve("2024.01.01-01"));
        Files.setLastModifiedTime(ruleB, java.nio.file.attribute.FileTime.from(Instant.parse("2020-01-01T00:00:00Z")));

        Path timestamped = timestampedSession("app", "2024.06.15-000000");
        Path plainForeign = Files.createDirectories(tempDir.resolve("plain-foreign"));
        Files.writeString(plainForeign.resolve("data.txt"), "x");

        ProcessingResult<LogRetentionReport> result = housekeeper.apply(tempDir, enabledPolicy(1, 0), false);

        assertTrue(result.getSuccess());
        LogRetentionReport report = result.getData();
        assertEquals(2, report.getRecognized(), "The timestamped session and the rule-(b) dir are candidates; plain-foreign is not.");
        assertEquals(1, report.getDeletedCount());
        assertFalse(Files.exists(ruleB), "The rule-(b) dir must be deleted — proof it was positively recognized.");
        assertTrue(Files.isDirectory(timestamped));
        assertTrue(Files.isDirectory(plainForeign), "A dir with no timestamp and no date-session child survives.");
    }

    @Test
    public void testSymlinkedLevelOneEntryIsSkipped() throws Exception {
        Assumptions.assumeFalse(System.getProperty("os.name").toLowerCase().contains("win"),
            "Symlink creation needs privileges on Windows; the CI lane is Linux.");

        Path realSession = timestampedSession("app", "2024.06.15-000000");
        Path linkTarget = timestampedSession("app", "2024.06.14-000000");
        Path symlink = tempDir.resolve("linked-session");
        Files.createSymbolicLink(symlink, linkTarget);

        ProcessingResult<LogRetentionReport> result = housekeeper.apply(tempDir, enabledPolicy(1, 0), false);

        assertTrue(result.getSuccess());
        LogRetentionReport report = result.getData();
        assertEquals(2, report.getRecognized(), "The symlink must not count as a recognized session.");
        assertEquals(1, report.getDeletedCount());
        assertFalse(Files.exists(linkTarget), "The real older session is deleted.");
        assertTrue(Files.isSymbolicLink(symlink), "The symlink itself must survive untouched.");
        assertTrue(Files.isDirectory(realSession));
    }

    // TESTS — active-session protection and slot consumption
    @Test
    public void testActiveSessionIsProtectedAndReportedSkippedActive() throws Exception {
        Path active = timestampedSession("app", "2024.06.01-000000");
        Files.createDirectories(active.resolve("current-run"));
        writeMarker(active.resolve("current-run"));
        Path s2 = timestampedSession("app", "2024.06.02-000000");
        Path s3 = timestampedSession("app", "2024.06.03-000000");

        ProcessingResult<LogRetentionReport> result = housekeeper.apply(tempDir, enabledPolicy(2, 0), false);

        assertTrue(result.getSuccess());
        LogRetentionReport report = result.getData();
        assertEquals(3, report.getRecognized());
        assertEquals(2, report.getKept());
        assertEquals(1, report.getSkippedActive(), "The active session outside the floor is protected, not deleted.");
        assertEquals(0, report.getDeletedCount());
        assertTrue(Files.isDirectory(active.resolve("current-run")), "An active run must never be deleted.");
        assertTrue(Files.isDirectory(s2));
        assertTrue(Files.isDirectory(s3));
    }

    @Test
    public void testProtectedSessionConsumesKeepRunsSlot() throws Exception {
        // the active dir ranks INSIDE the newest-N floor: it occupies a
        // slot, so the unprotected dir ranked just outside is deleted —
        // protection does not extend the floor
        Path old = timestampedSession("app", "2024.06.01-000000");
        Path middle = timestampedSession("app", "2024.06.02-000000");
        Path active = timestampedSession("app", "2024.06.03-000000");
        Files.createDirectories(active.resolve("current-run-2"));
        Path newest = timestampedSession("app", "2024.06.04-000000");

        ProcessingResult<LogRetentionReport> result = housekeeper.apply(tempDir, enabledPolicy(2, 0), false);

        assertTrue(result.getSuccess());
        LogRetentionReport report = result.getData();
        assertEquals(4, report.getRecognized());
        assertEquals(2, report.getKept(), "active + newest occupy the two floor slots");
        assertEquals(2, report.getDeletedCount());
        assertFalse(Files.exists(old));
        assertFalse(Files.exists(middle), "The slot the active dir consumed pushes middle out of the floor.");
        assertTrue(Files.isDirectory(active.resolve("current-run-2")));
        assertTrue(Files.isDirectory(newest));
    }

    // TESTS — bounds and honesty
    @Test
    public void testScanLimitTruncatesAndReportsHonestly() throws Exception {
        for (int i = 1; i <= 5; i++)
            timestampedSession("app", "2024.06.0" + i + "-000000");

        ProcessingResult<LogRetentionReport> result = housekeeper.apply(
            tempDir, policy(true, 1, 0, 1000, 2), false);

        assertTrue(result.getSuccess());
        LogRetentionReport report = result.getData();
        assertEquals(2, report.getScanned(), "The scan must stop at scanLimit.");
        assertTrue(report.isScanTruncated(), "A truncated scan must be reported honestly.");
    }

    @Test
    public void testMaxDeletePerPassDefersTheRemainder() throws Exception {
        Path t1 = timestampedSession("app", "2024.06.01-000000");
        Path t2 = timestampedSession("app", "2024.06.02-000000");
        Path t3 = timestampedSession("app", "2024.06.03-000000");
        Path t4 = timestampedSession("app", "2024.06.04-000000");
        Path t5 = timestampedSession("app", "2024.06.05-000000");

        ProcessingResult<LogRetentionReport> result = housekeeper.apply(
            tempDir, policy(true, 1, 0, 2, 10000), false);

        assertTrue(result.getSuccess());
        LogRetentionReport report = result.getData();
        assertEquals(1, report.getKept());
        assertEquals(2, report.getDeletedCount(), "Only maxDeletePerPass deletions run.");
        assertEquals(2, report.getDeferred(), "The remaining candidates are deferred, not silently dropped.");
        assertFalse(Files.exists(t1), "Deletion is oldest-first.");
        assertFalse(Files.exists(t2));
        assertTrue(Files.isDirectory(t3), "Deferred candidates survive this pass.");
        assertTrue(Files.isDirectory(t4));
        assertTrue(Files.isDirectory(t5));
    }

    @Test
    public void testDryRunComputesIdenticalPlanWithZeroDeletes() throws Exception {
        Path t1 = timestampedSession("app", "2024.06.01-000000");
        Path t2 = timestampedSession("app", "2024.06.02-000000");
        Path t3 = timestampedSession("app", "2024.06.03-000000");

        ProcessingResult<LogRetentionReport> result = housekeeper.apply(tempDir, enabledPolicy(1, 0), true);

        assertTrue(result.getSuccess());
        LogRetentionReport report = result.getData();
        assertTrue(report.isDryRun());
        assertEquals(2, report.getDeletedCount(), "The would-delete plan is fully populated.");
        assertEquals(2, report.getDeletedPaths().size());
        assertTrue(Files.isDirectory(t1) && Files.isDirectory(t2) && Files.isDirectory(t3),
            "Dry-run must delete nothing.");
    }

    @Test
    public void testPerItemDeleteFailureWarnsAndContinues() throws Exception {
        Assumptions.assumeTrue(Files.getFileStore(tempDir).supportsFileAttributeView("posix"),
            "Read-only fixtures need POSIX permissions; skipped off-POSIX.");

        // candidate whose contents cannot be removed: the session dir
        // itself loses write permission so its child file cannot be
        // deleted and the recursive delete fails honestly
        Path failing = timestampedSession("app", "2024.06.01-000000");
        writeMarker(failing);
        Set<PosixFilePermission> noWrite = new HashSet<>(PosixFilePermissions.fromString("r-xr-xr-x"));
        Files.setPosixFilePermissions(failing, noWrite);

        Path healthy = timestampedSession("app", "2024.06.02-000000");
        Path newest = timestampedSession("app", "2024.06.03-000000");

        try {
            ProcessingResult<LogRetentionReport> result = housekeeper.apply(tempDir, enabledPolicy(1, 0), false);

            assertTrue(result.getSuccess());
            LogRetentionReport report = result.getData();
            assertEquals(1, report.getKept());
            assertEquals(1, report.getFailed(), "The undeletable session must be counted as failed.");
            assertEquals(1, report.getDeletedCount(), "The healthy candidate is still deleted — the pass continues.");
            assertTrue(Files.isDirectory(failing), "The failed session is left in place.");
            assertFalse(Files.exists(healthy));
            assertTrue(Files.isDirectory(newest));
        }
        finally {
            Files.setPosixFilePermissions(failing, PosixFilePermissions.fromString("rwxr-xr-x"));
        }
    }

    // TESTS — ordering determinism
    @Test
    public void testMtimeFallbackOrdersRuleBOnlyCandidates() throws Exception {
        Path older = Files.createDirectories(tempDir.resolve("rule-b-older"));
        Files.createDirectories(older.resolve("2024.01.01-01"));
        Files.setLastModifiedTime(older, java.nio.file.attribute.FileTime.from(Instant.parse("2020-01-01T00:00:00Z")));

        Path newer = Files.createDirectories(tempDir.resolve("rule-b-newer"));
        Files.createDirectories(newer.resolve("2024.01.01-02"));
        Files.setLastModifiedTime(newer, java.nio.file.attribute.FileTime.from(Instant.parse("2021-01-01T00:00:00Z")));

        Path newest = timestampedSession("app", "2024.06.15-000000");

        ProcessingResult<LogRetentionReport> result = housekeeper.apply(
            tempDir, policy(true, 1, 0, 1, 10000), false);

        assertTrue(result.getSuccess());
        LogRetentionReport report = result.getData();
        assertEquals(3, report.getRecognized());
        assertEquals(1, report.getDeletedCount(), "maxDeletePerPass=1 deletes only the single oldest candidate.");
        assertEquals(1, report.getDeferred());
        assertFalse(Files.exists(older), "The mtime-oldest rule-(b) dir is deleted first.");
        assertTrue(Files.isDirectory(newer), "The mtime-newer rule-(b) dir is deferred.");
        assertTrue(Files.isDirectory(newest));
    }

    @Test
    public void testTimestampTieBreaksByNameAscending() throws Exception {
        // identical trailing timestamps -> deterministic name order:
        // "aaa" sorts before "bbb" and is deleted first under a budget of 1
        Path aaa = timestampedSession("aaa", "2024.06.01-000000");
        Path bbb = timestampedSession("bbb", "2024.06.01-000000");
        Path newest = timestampedSession("app", "2024.06.15-000000");

        ProcessingResult<LogRetentionReport> result = housekeeper.apply(
            tempDir, policy(true, 1, 0, 1, 10000), false);

        assertTrue(result.getSuccess());
        LogRetentionReport report = result.getData();
        assertEquals(1, report.getDeletedCount());
        assertEquals(1, report.getDeferred());
        assertFalse(Files.exists(aaa), "Name-ascending tie-break deletes aaa first.");
        assertTrue(Files.isDirectory(bbb), "bbb is deferred behind aaa.");
        assertTrue(Files.isDirectory(newest));
    }

    // TESTS — unsafe-base guard
    @Test
    public void testFilesystemRootBaseIsRefused() {
        Path root = tempDir.toAbsolutePath().getRoot();
        assertNotNull(root);

        ProcessingResult<LogRetentionReport> result = housekeeper.apply(root, enabledPolicy(1, 0), false);

        assertTrue(result.getSuccess());
        assertEquals(LogRetentionReport.SKIPPED_UNSAFE_BASE, result.getData().getSkippedReason());
        assertEquals(0, result.getData().getDeletedCount());
    }

    @Test
    public void testListingWithoutAppSessionsButWithForeignEntriesIsRefused() throws Exception {
        Files.createDirectories(tempDir.resolve("some-user-dir"));
        Files.writeString(tempDir.resolve("readme.txt"), "not a log tree");

        ProcessingResult<LogRetentionReport> result = housekeeper.apply(tempDir, enabledPolicy(1, 0), false);

        assertTrue(result.getSuccess());
        assertEquals(LogRetentionReport.SKIPPED_UNSAFE_BASE, result.getData().getSkippedReason());
        assertTrue(Files.isDirectory(tempDir.resolve("some-user-dir")));
    }

    @Test
    public void testGenuinelyEmptyTreeIsAllowedNoOp() throws Exception {
        ProcessingResult<LogRetentionReport> result = housekeeper.apply(tempDir, enabledPolicy(1, 0), false);

        assertTrue(result.getSuccess());
        LogRetentionReport report = result.getData();
        assertNull(report.getSkippedReason(), "An empty log tree is not unsafe — it is simply empty.");
        assertEquals(0, report.getScanned());
        assertEquals(0, report.getRecognized());
        assertEquals(0, report.getDeletedCount());
    }

    @Test
    public void testMissingBaseDirectorySkipsHonestly() {
        Path missing = tempDir.resolve("does-not-exist");

        ProcessingResult<LogRetentionReport> result = housekeeper.apply(missing, enabledPolicy(1, 0), false);

        assertTrue(result.getSuccess());
        assertEquals(LogRetentionReport.SKIPPED_NO_BASE_DIR, result.getData().getSkippedReason());
    }

    // TESTS — boundary honesty
    @Test
    public void testNullInputsFailHonestly() {
        assertFalse(housekeeper.apply(null, enabledPolicy(1, 0), false).getSuccess());
        assertFalse(housekeeper.apply(tempDir, null, false).getSuccess());
    }

    @Test
    public void testDeletedPathsRecordingIsBounded() throws Exception {
        // 105 deletable sessions with UNIQUE trailing timestamps
        // (HH=00, mm=i/60, ss=i%60 stays a valid time and never repeats
        // for i < 120) -> deletedCount is exact while the recorded
        // paths cap at MAX_RECORDED_DELETED_PATHS
        for (int i = 1; i <= 105; i++)
            timestampedSession("app", String.format("2024.01.15-%02d%02d%02d", 0, i / 60, i % 60));

        // keepRuns=0 is unlimited — force deletion via keepDays? age only
        // adds survivors, so use keepRuns=1 to delete all but newest
        ProcessingResult<LogRetentionReport> result = housekeeper.apply(tempDir, enabledPolicy(1, 0), false);

        assertTrue(result.getSuccess());
        LogRetentionReport report = result.getData();
        assertEquals(105, report.getRecognized());
        assertEquals(1, report.getKept());
        assertEquals(104, report.getDeletedCount());
        assertEquals(LogRetentionReport.MAX_RECORDED_DELETED_PATHS, report.getDeletedPaths().size());
    }

    // TESTS — index-named app-session recognition
    @Test
    public void testIndexNamedSessionIsRecognizedWithoutChildren() throws Exception {
        // an index-named app-session (<slug>-<yyyy.MM.dd>-<runIndex>)
        // carries no parseable timestamp and may have zero children
        // (crash between the level-1 and level-2 createDirectories);
        // the index-suffix rule still recognizes it so retention can
        // delete it instead of leaking it as a foreign dir
        Path indexed = session("app-2024.06.15-0");
        Path timestamped = timestampedSession("app", "2024.06.14-000000");
        Path foreign = session("random-dir");

        ProcessingResult<LogRetentionReport> result = housekeeper.apply(tempDir, enabledPolicy(0, 0), false);

        assertTrue(result.getSuccess());
        assertEquals(2, result.getData().getRecognized());
        assertTrue(Files.exists(indexed));
        assertTrue(Files.exists(timestamped));
        assertTrue(Files.exists(foreign));
    }
}
