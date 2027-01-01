package io.github.dp3510.core.tools.debugging.audit;
// java
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.FileTime;
import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
// mvn
// core
// sdk
// own
import io.github.dp3510.core.interfaces.logging.LxLogAuditTargetResolverInt;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.tools.debugging.FileLoggingControllerModule;
import io.github.dp3510.core.tools.debugging.LogSessionDirectoryNaming;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// resolves which app-session/date-session directories and which *.log files
// the $ log-audit command audits on the two-level
// <base>/<app-session>/<date-session> tree; directory-name matching is
// delegated to LogSessionDirectoryNaming, the single owner of the naming
// rules shared with FileLoggingControllerModule
public class LogAuditTargetResolverModule implements LxLogAuditTargetResolverInt {

    // VARIABLES
    private static final int MAX_SESSION_FILE_COUNT = 10000;
    private static final int APP_SESSION_TIMESTAMP_LENGTH = 17;

    // CONSTRUCTORS
    public LogAuditTargetResolverModule(

    ) {

    }

    // READ
    public ProcessingResult<Path> resolveRunDirectory(
        FileLoggingControllerModule fileLoggingController,
        FileLoggingModule module
    ) {
        try {
            if (!validateInputArgs(module))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            // a live controller knows its own date-session directory
            // (current-run or a current-run-N collision sibling); it wins over
            // directory scanning because archived sessions may be newer by
            // mtime rules
            if (fileLoggingController != null
                && fileLoggingController.isRunning()
                && fileLoggingController.getRunDirectory() != null)
                return ProcessingResult.success(LogStatus.INFO, "Run directory resolved from the active file logging controller.", fileLoggingController.getRunDirectory());

            Path baseDirectory = Paths.get(module.FILE_LOGGING_BASE_DIRECTORY);
            if (!Files.isDirectory(baseDirectory))
                return ProcessingResult.error(LogStatus.ERROR, "File logging base directory [" + baseDirectory + "] does not exist or is not a directory.");

            ProcessingResult<List<LogAuditSessionInfo>> sessionsResult = listAuditableSessions(baseDirectory);
            if (!sessionsResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed, failed to list auditable log sessions.");

            List<LogAuditSessionInfo> sessions = sessionsResult.getData();
            if (sessions == null || sessions.isEmpty())
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "No auditable log sessions found in [" + baseDirectory + "].");

            // sessions are listed newest first, so the head is the newest
            // app-session; inside it the newest date-session is audited
            Path appSessionDirectory = sessions.get(0).getAppSessionDir();

            ProcessingResult<Path> dateSessionResult = resolveDateSessionDirectory(appSessionDirectory, fileLoggingController);
            if (!dateSessionResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed, failed to resolve the log date-session directory.");

            return dateSessionResult;
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the log run directory.", e);
        }
    }

    public ProcessingResult<List<Path>> selectLogFiles(
        Path runDirectory,
        FileLoggingModule module
    ) {
        try {
            if (!validateInputArgs(runDirectory, module))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            if (!Files.isDirectory(runDirectory))
                return ProcessingResult.error(LogStatus.ERROR, "Run directory [" + runDirectory + "] does not exist or is not a directory.");

            String sessionFileName = module.FILE_LOGGING_TERMINAL_SESSION_FILE_NAME;
            if (sessionFileName == null || sessionFileName.isEmpty())
                sessionFileName = "terminal-session.log";

            String allInOneFileName = module.FILE_LOGGING_ALL_IN_ONE_FILE_NAME;
            boolean auditAllInOneOnly = FileLoggingModule.MODE_MIXED.equals(module.FILE_LOGGING_MODE)
                || FileLoggingModule.MODE_ALL_IN_ONE.equals(module.FILE_LOGGING_MODE);

            ArrayList<Path> logFiles = new ArrayList<>();

            // level-1 files at the date-session root follow the mode rules:
            // MIXED writes each record twice (per-type + all-in-one), so only
            // the all-in-one file is audited to avoid double counting;
            // ALL_IN_ONE has no per-type files at all
            DirectoryStream<Path> rootStream = Files.newDirectoryStream(runDirectory, "*.log");
            try {
                Iterator<Path> rootIterator = rootStream.iterator();
                while (rootIterator.hasNext()) {
                    Path logFile = rootIterator.next();
                    if (!Files.isRegularFile(logFile))
                        continue;

                    String fileName = logFile.getFileName().toString();
                    if (fileName.equals(sessionFileName))
                        continue;

                    if (auditAllInOneOnly
                        && (allInOneFileName == null || allInOneFileName.isEmpty() || !fileName.equals(allInOneFileName)))
                        continue;

                    logFiles.add(logFile);
                }
            }
            finally {
                rootStream.close();
            }

            // nested *.log files (tasks/<slug>.log, tasks/<slug>.perf.log and
            // any deeper layout) are never double-written, so they are always
            // audited regardless of the mode; the session transcript file is
            // excluded by name at ANY depth; only subdirectories are entered
            // so root-level files are not collected twice
            DirectoryStream<Path> nestedStream = Files.newDirectoryStream(runDirectory);
            try {
                Iterator<Path> nestedIterator = nestedStream.iterator();
                while (nestedIterator.hasNext()) {
                    Path child = nestedIterator.next();
                    if (Files.isDirectory(child))
                        collectNestedLogFiles(child, sessionFileName, logFiles);
                }
            }
            finally {
                nestedStream.close();
            }

            // deterministic order by path relative to the date-session dir so
            // tasks/ entries are distinguishable and stable across runs
            Collections.sort(logFiles, new Comparator<Path>() {
                @Override
                public int compare(
                    Path first,
                    Path second
                ) {
                    return runDirectory.relativize(first).toString().compareTo(runDirectory.relativize(second).toString());
                }
            });

            return ProcessingResult.success(LogStatus.INFO, "Log files selected.", logFiles);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while selecting log files.", e);
        }
    }

    public ProcessingResult<List<LogAuditSessionInfo>> listAuditableSessions(
        Path baseDirectory
    ) {
        try {
            if (!validateInputArgs(baseDirectory))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            if (!Files.isDirectory(baseDirectory))
                return ProcessingResult.error(LogStatus.ERROR, "File logging base directory [" + baseDirectory + "] does not exist or is not a directory.");

            ArrayList<LogAuditSessionInfo> sessions = new ArrayList<>();

            DirectoryStream<Path> stream = Files.newDirectoryStream(baseDirectory);
            try {
                Iterator<Path> iterator = stream.iterator();
                while (iterator.hasNext()) {
                    Path appSessionDirectory = iterator.next();
                    if (!Files.isDirectory(appSessionDirectory))
                        continue;

                    String directoryName = appSessionDirectory.getFileName().toString();
                    if (!LogSessionDirectoryNaming.isAppSessionDirectoryName(directoryName))
                        continue;

                    sessions.add(buildSessionInfo(appSessionDirectory, directoryName));
                }
            }
            finally {
                stream.close();
            }

            // newest first: parsed name timestamp descending, directory name
            // descending as the deterministic tiebreak; unparseable
            // timestamps sort last
            Collections.sort(sessions, new Comparator<LogAuditSessionInfo>() {
                @Override
                public int compare(
                    LogAuditSessionInfo first,
                    LogAuditSessionInfo second
                ) {
                    int byTime = Long.compare(second.getStartedAtMillis(), first.getStartedAtMillis());
                    if (byTime != 0)
                        return byTime;

                    return second.getDisplayName().compareTo(first.getDisplayName());
                }
            });

            return ProcessingResult.success(LogStatus.INFO, "Auditable log sessions listed.", sessions);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while listing auditable log sessions.", e);
        }
    }

    public ProcessingResult<List<Path>> listDateSessionDirectories(
        Path appSessionDir
    ) {
        try {
            if (!validateInputArgs(appSessionDir))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            if (!Files.isDirectory(appSessionDir))
                return ProcessingResult.error(LogStatus.ERROR, "App-session directory [" + appSessionDir + "] does not exist or is not a directory.");

            ArrayList<Path> dateSessions = new ArrayList<>();

            DirectoryStream<Path> stream = Files.newDirectoryStream(appSessionDir);
            try {
                Iterator<Path> iterator = stream.iterator();
                while (iterator.hasNext()) {
                    Path path = iterator.next();
                    if (!Files.isDirectory(path))
                        continue;

                    String directoryName = path.getFileName().toString();
                    if (LogSessionDirectoryNaming.isDateSessionDirectoryName(directoryName))
                        dateSessions.add(path);
                }
            }
            finally {
                stream.close();
            }

            sortByLastModifiedDesc(dateSessions);

            return ProcessingResult.success(LogStatus.INFO, "Date-session directories listed.", dateSessions);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while listing date-session directories.", e);
        }
    }

    public ProcessingResult<Path> resolveDateSessionDirectory(
        Path appSessionDir,
        FileLoggingControllerModule fileLoggingController
    ) {
        try {
            if (!validateInputArgs(appSessionDir))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            if (!Files.isDirectory(appSessionDir))
                return ProcessingResult.error(LogStatus.ERROR, "App-session directory [" + appSessionDir + "] does not exist or is not a directory.");

            // live wins: the running controller's date-session is returned
            // only when it is a child of the SELECTED app-session; a live
            // current-run under another app-session is ignored
            if (fileLoggingController != null
                && fileLoggingController.isRunning()
                && fileLoggingController.getRunDirectory() != null
                && isSamePath(fileLoggingController.getRunDirectory().getParent(), appSessionDir))
                return ProcessingResult.success(LogStatus.INFO, "Date-session resolved from the active file logging controller.", fileLoggingController.getRunDirectory());

            ArrayList<Path> activeDateSessions = new ArrayList<>();
            ArrayList<Path> archivedDateSessions = new ArrayList<>();

            DirectoryStream<Path> stream = Files.newDirectoryStream(appSessionDir);
            try {
                Iterator<Path> iterator = stream.iterator();
                while (iterator.hasNext()) {
                    Path path = iterator.next();
                    if (!Files.isDirectory(path))
                        continue;

                    String directoryName = path.getFileName().toString();
                    if (LogSessionDirectoryNaming.isActiveDateSessionName(directoryName))
                        activeDateSessions.add(path);
                    else if (LogSessionDirectoryNaming.isArchivedDateSessionName(directoryName))
                        archivedDateSessions.add(path);
                }
            }
            finally {
                stream.close();
            }

            // an in-progress date-session (current-run[-N], including a stale
            // one left by a crash before recovery) is preferred over archived
            // sessions, matching the "live wins" rule of the flat layout
            if (!activeDateSessions.isEmpty()) {
                sortByLastModifiedDesc(activeDateSessions);
                return ProcessingResult.success(LogStatus.INFO, "In-progress date-session resolved.", activeDateSessions.get(0));
            }

            if (!archivedDateSessions.isEmpty()) {
                sortByLastModifiedDesc(archivedDateSessions);
                return ProcessingResult.success(LogStatus.INFO, "Newest archived date-session resolved.", archivedDateSessions.get(0));
            }

            return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "No date-session directories found in [" + appSessionDir + "].");
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the date-session directory.", e);
        }
    }

    // TOOLS
    // kept package-visible for tests; the rules themselves live in
    // LogSessionDirectoryNaming: level-2 date-session names (active
    // current-run/current-run-N plus legacy <run>/<run>-N, and archived
    // yyyy.MM.dd-NN/!yyyy.MM.dd-NN)
    static boolean isRunDirectoryName(
        String directoryName
    ) {
        try {
            if (directoryName == null || directoryName.isEmpty())
                return false;

            return LogSessionDirectoryNaming.isDateSessionDirectoryName(directoryName);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while matching run directory name.", e);
            return false;
        }
    }

    private LogAuditSessionInfo buildSessionInfo(
        Path appSessionDirectory,
        String directoryName
    ) {
        try {
            int dateSessionCount = 0;
            boolean activeRun = false;

            DirectoryStream<Path> stream = Files.newDirectoryStream(appSessionDirectory);
            try {
                Iterator<Path> iterator = stream.iterator();
                while (iterator.hasNext()) {
                    Path path = iterator.next();
                    if (!Files.isDirectory(path))
                        continue;

                    String childName = path.getFileName().toString();
                    if (LogSessionDirectoryNaming.isArchivedDateSessionName(childName))
                        dateSessionCount++;
                    else if (LogSessionDirectoryNaming.isActiveDateSessionName(childName))
                        activeRun = true;
                }
            }
            finally {
                stream.close();
            }

            long[] fileStats = new long[]{0, 0};
            collectSessionLogFileStats(appSessionDirectory, fileStats);
            if (fileStats[0] >= MAX_SESSION_FILE_COUNT)
                ProcessingResult.error(LogStatus.WARNING, "Log file statistics for session [" + directoryName + "] were capped at [" + MAX_SESSION_FILE_COUNT + "] files.");

            return new LogAuditSessionInfo(
                appSessionDirectory,
                directoryName,
                parseAppSessionStartedAtMillis(directoryName, appSessionDirectory),
                dateSessionCount,
                activeRun,
                (int) fileStats[0],
                fileStats[1]
            );
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the log session info for [" + directoryName + "].", e);
            return new LogAuditSessionInfo(appSessionDirectory, directoryName, -1, 0, false, 0, 0);
        }
    }

    // bounded recursive count of *.log files and their total size under the
    // app-session directory; traversal stops once the file cap is reached
    private void collectSessionLogFileStats(
        Path directory,
        long[] fileStats
    ) {
        try {
            DirectoryStream<Path> stream = Files.newDirectoryStream(directory);
            try {
                Iterator<Path> iterator = stream.iterator();
                while (iterator.hasNext()) {
                    if (fileStats[0] >= MAX_SESSION_FILE_COUNT)
                        return;

                    Path path = iterator.next();
                    if (Files.isDirectory(path)) {
                        collectSessionLogFileStats(path, fileStats);
                        continue;
                    }

                    if (!Files.isRegularFile(path))
                        continue;

                    String fileName = path.getFileName().toString();
                    if (!fileName.endsWith(".log"))
                        continue;

                    fileStats[0]++;
                    fileStats[1] += fetchFileSizeQuietly(path);
                }
            }
            finally {
                stream.close();
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while collecting log file statistics.", e);
        }
    }

    private void collectNestedLogFiles(
        Path directory,
        String sessionFileName,
        List<Path> logFiles
    ) {
        try {
            DirectoryStream<Path> stream = Files.newDirectoryStream(directory);
            try {
                Iterator<Path> iterator = stream.iterator();
                while (iterator.hasNext()) {
                    Path path = iterator.next();
                    if (Files.isDirectory(path)) {
                        collectNestedLogFiles(path, sessionFileName, logFiles);
                        continue;
                    }

                    if (!Files.isRegularFile(path))
                        continue;

                    String fileName = path.getFileName().toString();
                    if (!fileName.endsWith(".log"))
                        continue;

                    if (fileName.equals(sessionFileName))
                        continue;

                    logFiles.add(path);
                }
            }
            finally {
                stream.close();
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while collecting nested log files.", e);
        }
    }

    // parses the trailing <yyyy.MM.dd-HHmmss> timestamp of a legacy
    // app-session directory name (<slug>-<timestamp>) into epoch millis.
    // Index-named sessions (<slug>-<yyyy.MM.dd>-<runIndex>) carry no
    // time-of-day, so their instant falls back to the directory mtime —
    // the same fallback the retention housekeeper uses for non-timestamp
    // names. Returns -1 when neither applies (unparseable names keep
    // sorting last, as before)
    private long parseAppSessionStartedAtMillis(
        String directoryName,
        Path appSessionDirectory
    ) {
        try {
            if (directoryName == null)
                return -1;

            int timestampStart = directoryName.length() - APP_SESSION_TIMESTAMP_LENGTH;
            if (timestampStart > 0 && directoryName.charAt(timestampStart - 1) == '-') {
                try {
                    String timestamp = directoryName.substring(timestampStart);
                    LocalDateTime startedAt = LocalDateTime.parse(timestamp, LogSessionDirectoryNaming.APP_SESSION_TIMESTAMP_FORMATTER);

                    return startedAt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
                }
                catch (DateTimeException e) {
                    // not a legacy timestamp name — the index-name
                    // mtime fallback below still applies
                }
            }

            if (LogSessionDirectoryNaming.hasAppSessionIndexSuffix(directoryName))
                return Files.getLastModifiedTime(appSessionDirectory).toInstant().toEpochMilli();

            return -1;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while parsing the app-session timestamp.", e);
            return -1;
        }
    }

    private void sortByLastModifiedDesc(
        List<Path> directories
    ) {
        try {
            // newest = greatest last-modified time; name comparison breaks
            // ties so the result stays deterministic on filesystems with
            // coarse timestamps
            Collections.sort(directories, new Comparator<Path>() {
                @Override
                public int compare(
                    Path first,
                    Path second
                ) {
                    int byTime = Long.compare(fetchLastModifiedMillis(second), fetchLastModifiedMillis(first));
                    if (byTime != 0)
                        return byTime;

                    return second.getFileName().toString().compareTo(first.getFileName().toString());
                }
            });
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while sorting date-session directories.", e);
        }
    }

    private static boolean isSamePath(
        Path first,
        Path second
    ) {
        try {
            if (first == null || second == null)
                return false;

            return first.toAbsolutePath().normalize().equals(second.toAbsolutePath().normalize());
        }
        catch (Exception e) {
            return false;
        }
    }

    private static long fetchFileSizeQuietly(
        Path path
    ) {
        try {
            return Files.size(path);
        }
        catch (IOException e) {
            return 0;
        }
    }

    private static long fetchLastModifiedMillis(
        Path path
    ) {
        try {
            FileTime lastModifiedTime = Files.getLastModifiedTime(path);
            if (lastModifiedTime == null)
                return 0;

            return lastModifiedTime.toMillis();
        }
        catch (IOException e) {
            return 0;
        }
    }

    // VALIDATORS
    private boolean validateInputArgs(
        FileLoggingModule module
    ) {
        try {
            if (module == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [module] is null.");
                return false;
            }

            String baseDirectory = module.FILE_LOGGING_BASE_DIRECTORY;
            if (baseDirectory == null || baseDirectory.isEmpty() || "not-set".equals(baseDirectory)) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [FILE_LOGGING_BASE_DIRECTORY] is not set.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating input args.", e);
            return false;
        }
    }

    private boolean validateInputArgs(
        Path directory
    ) {
        try {
            if (directory == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [directory] is null.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating input args.", e);
            return false;
        }
    }

    private boolean validateInputArgs(
        Path runDirectory,
        FileLoggingModule module
    ) {
        try {
            if (runDirectory == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [runDirectory] is null.");
                return false;
            }

            if (module == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [module] is null.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating input args.", e);
            return false;
        }
    }
}
