package io.github.dp3510.core.tools.debugging;
// java
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Clock;
import java.time.Instant;
import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// core-log-retention S1: stateless-per-call retention engine over the
// level-1 app-session directories of the file-logging tree. A level-1
// entry is a deletion candidate ONLY on a POSITIVE app-session match —
// a parseable trailing -yyyy.MM.dd-HHmmss name suffix (legacy timestamp
// names), a -<yyyy.MM.dd>-<runIndex> index-name suffix, OR at least one
// date-session child directory; foreign dirs, regular files, symlinks
// and the orphaned-flat-layout quarantine are never candidates. The
// pass is strictly best-effort like quarantineOrphanedFlatLayoutRuns:
// it never throws, per-item failures degrade to WARNING + honest
// report counters, and dryRun computes the identical plan with zero
// deletes. No locks and no mutable shared state — concurrent passes
// are idempotent-tolerant (a double-delete surfaces as an honest
// WARNING, never corruption)
public class LogRetentionHousekeeper {

    // literal exclusion belt-and-braces on top of the positive-match
    // rules: the quarantine dir's children DO satisfy the date-session
    // name rule, so it is excluded by name before classification
    private static final String ORPHANED_FLAT_LAYOUT_DIRECTORY_NAME = "orphaned-flat-layout";

    // '-' + yyyy.MM.dd-HHmmss = 1 + 17 chars; the timestamp is always
    // the TRAILING suffix of a canonical app-session name
    private static final int APP_SESSION_TIMESTAMP_SUFFIX_LENGTH = 18;

    private final Clock clock;

    public LogRetentionHousekeeper(

    ) {
        this(Clock.systemDefaultZone());
    }

    public LogRetentionHousekeeper(
        Clock clock
    ) {
        this.clock = clock == null ? Clock.systemDefaultZone() : clock;
    }

    public ProcessingResult<LogRetentionReport> apply(
        Path baseDirectory,
        LogRetentionPolicy policy,
        boolean dryRun
    ) {
        try {
            if (policy == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot apply log retention because the retention policy is null.");
            if (baseDirectory == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot apply log retention because the base directory is null.");

            LogRetentionReport report = new LogRetentionReport(dryRun);

            if (!policy.enabled) {
                report.markSkipped(LogRetentionReport.SKIPPED_DISABLED);
                return ProcessingResult.success(LogStatus.INFO,
                    "Log retention is disabled; nothing was deleted.", report);
            }

            // defensive unsafe-base guard: never scan a filesystem root,
            // and refuse a listing that does not look like a core log
            // tree at all (zero recognized app-session dirs plus at
            // least one foreign entry). A genuinely empty tree proceeds
            // as a no-op
            if (isFilesystemRoot(baseDirectory)) {
                report.markSkipped(LogRetentionReport.SKIPPED_UNSAFE_BASE);
                return ProcessingResult.success(LogStatus.WARNING,
                    "Log retention refused: the base directory [" + baseDirectory + "] is a filesystem root.", report);
            }

            if (!Files.isDirectory(baseDirectory)) {
                report.markSkipped(LogRetentionReport.SKIPPED_NO_BASE_DIR);
                return ProcessingResult.success(LogStatus.INFO,
                    "Log retention skipped: the base directory [" + baseDirectory + "] does not exist or is not a directory.", report);
            }

            ScanOutcome scan = scanLevelOne(baseDirectory, policy, report);
            if (scan == null)
                return ProcessingResult.success(LogStatus.WARNING,
                    "Log retention could not scan the base directory [" + baseDirectory + "]; nothing was deleted.", report);

            if (scan.recognized.isEmpty() && scan.foreignCount > 0) {
                report.markSkipped(LogRetentionReport.SKIPPED_UNSAFE_BASE);
                return ProcessingResult.success(LogStatus.WARNING,
                    "Log retention refused: [" + baseDirectory + "] contains no recognizable app-session directories but has foreign entries; it does not look like a core log tree.", report);
            }

            selectAndApply(policy, report, scan.recognized, dryRun);

            return ProcessingResult.success(LogStatus.MESSAGE,
                "Log retention pass finished" + (dryRun ? " (dry-run)" : "") + ": scanned [" + report.getScanned()
                    + "], recognized [" + report.getRecognized()
                    + "], kept [" + report.getKept()
                    + "], skippedActive [" + report.getSkippedActive()
                    + "], deleted [" + report.getDeletedCount()
                    + "], deferred [" + report.getDeferred()
                    + "], failed [" + report.getFailed()
                    + (report.isScanTruncated() ? ", scanTruncated" : "") + "].", report);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while applying log retention; the pass was aborted.", e);
        }
    }

    // SCAN — level-1 enumeration bounded by policy.scanLimit; every
    // visited entry counts toward scanned so the report is honest about
    // how much of the tree was actually seen
    private ScanOutcome scanLevelOne(
        Path baseDirectory,
        LogRetentionPolicy policy,
        LogRetentionReport report
    ) {
        List<SessionEntry> recognized = new ArrayList<>();
        int foreignCount = 0;

        try (DirectoryStream<Path> stream = Files.newDirectoryStream(baseDirectory)) {
            Iterator<Path> iterator = stream.iterator();
            while (iterator.hasNext() && report.getScanned() < policy.scanLimit) {
                Path entry;
                try {
                    entry = iterator.next();
                }
                catch (Exception e) {
                    ProcessingResult.error(LogStatus.WARNING, "Cannot read a base-directory entry while scanning for log retention; it is skipped.", e);
                    continue;
                }

                report.recordScanned();

                SessionEntry session = classifyEntry(entry);
                if (session == null) {
                    foreignCount++;
                    continue;
                }

                report.recordRecognized();
                recognized.add(session);
            }

            if (iterator.hasNext())
                report.recordScanTruncated();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.WARNING, "Cannot scan the file-logging base directory [" + baseDirectory + "] for log retention; nothing was deleted.", e);
            return null;
        }

        ScanOutcome outcome = new ScanOutcome();
        outcome.recognized = recognized;
        outcome.foreignCount = foreignCount;
        return outcome;
    }

    // POSITIVE classification: null means "not an app-session candidate"
    // (regular file, symlink, foreign dir, quarantine dir, or a
    // directory matching neither the timestamp suffix nor the
    // date-session-child rule)
    private SessionEntry classifyEntry(
        Path entry
    ) {
        try {
            // symlinks are never followed and never deleted — a
            // log-symlink/accidental-target safety rule
            if (Files.isSymbolicLink(entry))
                return null;
            if (!Files.isDirectory(entry))
                return null;

            String name = entry.getFileName().toString();
            if (ORPHANED_FLAT_LAYOUT_DIRECTORY_NAME.equals(name))
                return null;

            Instant timestampInstant = parseAppSessionTimestamp(name);
            ChildScan children = scanChildNames(entry);

            // rule (a): parseable trailing -yyyy.MM.dd-HHmmss suffix on a
            // legacy timestamp name
            // rule (a2): -<yyyy.MM.dd>-<runIndex> suffix on an index-named
            // app-session — carries no time-of-day, so its instant falls
            // back to mtime like rule (b)-only dirs; keeps crashed-before-
            // first-write empty index dirs recognizable and deletable
            // rule (b): at least one date-session child directory —
            // covers hand-named/collided app-session dirs that still
            // hold real run directories
            if (timestampInstant == null
                && !LogSessionDirectoryNaming.hasAppSessionIndexSuffix(name)
                && !children.hasDateSession)
                return null;

            SessionEntry session = new SessionEntry();
            session.path = entry;
            session.active = children.hasActive || children.inspectionFailed;
            session.instant = resolveSessionInstant(entry, timestampInstant);
            return session;
        }
        catch (Exception e) {
            // an unreadable level-1 entry cannot be proven safe — leave
            // it in place like every other non-candidate
            ProcessingResult.error(LogStatus.WARNING, "Cannot classify the base-directory entry [" + entry + "] for log retention; it is left in place.", e);
            return null;
        }
    }

    // timestamp semantics (D3/G4): rule-(a) names carry their instant in
    // the clock zone; rule-(b)-only dirs fall back to mtime; a dir whose
    // instant cannot be determined at all sorts NEWEST (safest — it is
    // never the first deletion candidate)
    private Instant resolveSessionInstant(
        Path entry,
        Instant timestampInstant
    ) {
        if (timestampInstant != null)
            return timestampInstant;

        try {
            return Files.getLastModifiedTime(entry).toInstant();
        }
        catch (Exception e) {
            return null;
        }
    }

    private Instant parseAppSessionTimestamp(
        String name
    ) {
        if (name == null || name.length() < APP_SESSION_TIMESTAMP_SUFFIX_LENGTH)
            return null;

        String suffix = name.substring(name.length() - APP_SESSION_TIMESTAMP_SUFFIX_LENGTH);
        if (suffix.charAt(0) != '-')
            return null;

        try {
            LocalDateTime dateTime = LocalDateTime.parse(suffix.substring(1), LogSessionDirectoryNaming.APP_SESSION_TIMESTAMP_FORMATTER);
            return dateTime.atZone(this.clock.getZone()).toInstant();
        }
        catch (DateTimeException e) {
            return null;
        }
    }

    // one bounded child listing per candidate dir: detects the
    // date-session-child rule AND active-run protection in a single
    // pass, early-exiting once both flags are known. An unreadable
    // child listing marks inspectionFailed — the entry is then treated
    // as protected so retention never deletes what it cannot inspect
    private ChildScan scanChildNames(
        Path directory
    ) {
        ChildScan scan = new ChildScan();

        try (DirectoryStream<Path> stream = Files.newDirectoryStream(directory)) {
            for (Path child : stream) {
                try {
                    if (Files.isSymbolicLink(child) || !Files.isDirectory(child))
                        continue;

                    String childName = child.getFileName().toString();
                    if (LogSessionDirectoryNaming.isActiveDateSessionName(childName))
                        scan.hasActive = true;
                    if (LogSessionDirectoryNaming.isDateSessionDirectoryName(childName))
                        scan.hasDateSession = true;

                    if (scan.hasActive && scan.hasDateSession)
                        break;
                }
                catch (Exception e) {
                    ProcessingResult.error(LogStatus.WARNING, "Cannot inspect a child of [" + directory + "] while scanning for log retention.", e);
                }
            }
        }
        catch (Exception e) {
            scan.inspectionFailed = true;
            ProcessingResult.error(LogStatus.WARNING, "Cannot list the children of [" + directory + "] while scanning for log retention; it is treated as protected.", e);
        }

        return scan;
    }

    // SELECTION — the two bounds are INDEPENDENTLY configurable (user
    // decision): keepRuns is a count floor — the newest keepRuns
    // sessions survive, and keepRuns=0 means NO count floor at all;
    // keepDays is an age bound — sessions not older than the cutoff
    // survive, and keepDays=0 disables the age bound. A session
    // survives when EITHER bound spares it (union semantics), so
    // KEEP_DAYS alone prunes old sessions, KEEP_RUNS alone prunes by
    // count, and only BOTH bounds at 0 keeps everything (the fail-safe
    // default). Protected (active) sessions outside the survivor set
    // are skippedActive, and only unprotected remainder dirs are
    // deleted oldest-first capped by maxDeletePerPass with the rest
    // deferred. Sessions whose instant is unknown sort newest and are
    // therefore always age-survivors — the safest reading
    private void selectAndApply(
        LogRetentionPolicy policy,
        LogRetentionReport report,
        List<SessionEntry> recognized,
        boolean dryRun
    ) {
        recognized.sort(SESSION_COMPARATOR);

        // both bounds disabled -> explicit keep-everything no-op
        if (policy.keepRuns == 0 && policy.keepDays == 0) {
            for (int i = 0; i < recognized.size(); i++)
                report.recordKept();
            return;
        }

        Instant keepDaysCutoff = null;
        if (policy.keepDays > 0)
            keepDaysCutoff = this.clock.instant().minus(policy.keepDays, ChronoUnit.DAYS);

        // keepRuns=0 -> no count floor: floorStart stays 0 and the
        // countSurvivor check below is gated on keepRuns > 0 anyway
        int floorStart = policy.keepRuns > 0
            ? recognized.size() - Math.min(policy.keepRuns, recognized.size())
            : 0;

        List<SessionEntry> deletionCandidates = new ArrayList<>();

        for (int i = 0; i < recognized.size(); i++) {
            SessionEntry session = recognized.get(i);

            boolean countSurvivor = policy.keepRuns > 0 && i >= floorStart;
            boolean ageSurvivor = keepDaysCutoff != null
                && (session.instant == null || !session.instant.isBefore(keepDaysCutoff));

            if (countSurvivor || ageSurvivor) {
                report.recordKept();
                continue;
            }

            if (session.active) {
                report.recordSkippedActive();
                continue;
            }

            deletionCandidates.add(session);
        }

        int deleteBudget = policy.maxDeletePerPass;
        for (SessionEntry candidate : deletionCandidates) {
            if (deleteBudget <= 0) {
                report.recordDeferred();
                continue;
            }
            deleteBudget--;

            if (dryRun) {
                // identical plan, zero deletes — the path is still
                // recorded so the dry-run report shows exactly what a
                // real pass would remove
                report.recordDeleted(candidate.path);
                continue;
            }

            try {
                deleteRecursively(candidate.path);
                report.recordDeleted(candidate.path);
            }
            catch (Exception e) {
                report.recordFailed();
                ProcessingResult.error(LogStatus.WARNING,
                    "Cannot delete the log-session directory [" + candidate.path + "] during log retention; it is left in place.", e);
            }
        }
    }

    private void deleteRecursively(
        Path directory
    ) throws IOException {
        Files.walkFileTree(directory, new SimpleFileVisitor<Path>() {
            @Override
            public FileVisitResult visitFile(
                Path file,
                BasicFileAttributes attrs
            ) throws IOException {
                Files.delete(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(
                Path dir,
                IOException exc
            ) throws IOException {
                if (exc != null)
                    throw exc;
                Files.delete(dir);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private boolean isFilesystemRoot(
        Path path
    ) {
        try {
            return path.toAbsolutePath().normalize().getParent() == null;
        }
        catch (Exception e) {
            return true;
        }
    }

    private static final Comparator<SessionEntry> SESSION_COMPARATOR = (a, b) -> {
        // unknown instants sort NEWEST (last = safest); ties resolve by
        // full path name ascending so the order is deterministic
        if (a.instant == null && b.instant == null)
            return a.path.toString().compareTo(b.path.toString());
        if (a.instant == null)
            return 1;
        if (b.instant == null)
            return -1;

        int byInstant = a.instant.compareTo(b.instant);
        if (byInstant != 0)
            return byInstant;

        return a.path.toString().compareTo(b.path.toString());
    };

    private static final class SessionEntry {
        Path path;
        Instant instant;
        boolean active;
    }

    private static final class ChildScan {
        boolean hasDateSession;
        boolean hasActive;
        boolean inspectionFailed;
    }

    private static final class ScanOutcome {
        List<SessionEntry> recognized;
        int foreignCount;
    }
}
