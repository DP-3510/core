package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
// mvn
// core
// sdk
// own
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.interfaces.commands.LxNonInteractiveCommandInt;
import io.github.dp3510.core.interfaces.progress.LxProgressControllerInt;
import io.github.dp3510.core.interfaces.progress.LxProgressSessionInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.LogSessionDirectoryNaming;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.debugging.audit.LogAuditSessionInfo;
import io.github.dp3510.core.tools.debugging.audit.LogAuditTargetResolverModule;
import io.github.dp3510.core.tools.progress.TerminalProgressState;

// lists the auditable level-1 app-session directories under the file logging
// base directory; the actual audit of one selected session lives in
// LogsAuditCommand ($ log-audit)
public class LogSessionsCommand implements LxNonInteractiveCommandInt {

    // CONSTRUCTORS
    public LogSessionsCommand(

    ) {

    }

    // OTHER
    @Override
    public void processing() {
        try {
            FileLoggingModule module = ModuleManager.getFileLoggingModule();

            if (module == null) {
                ProcessingResult.error(LogStatus.ERROR, "The FILE_LOGGING_MODULE module is not registered.");
                return;
            }

            String baseDirectoryName = module.FILE_LOGGING_BASE_DIRECTORY;
            if (baseDirectoryName == null || baseDirectoryName.isEmpty() || "not-set".equals(baseDirectoryName)) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [FILE_LOGGING_BASE_DIRECTORY] is not set.");
                return;
            }

            Path baseDirectory = Paths.get(baseDirectoryName);
            LogAuditTargetResolverModule targetResolver = new LogAuditTargetResolverModule();

            // the session scan is a single bounded traversal, but on huge
            // trees it can still take noticeable time, so it reports one
            // indeterminate progress session like every other long action
            LxProgressSessionInt progress = startScanProgress(baseDirectory);
            boolean scanFailed = false;

            try {
                ProcessingResult<List<LogAuditSessionInfo>> sessionsResult = targetResolver.listAuditableSessions(baseDirectory);
                if (!sessionsResult.getSuccess()) {
                    scanFailed = true;
                    ProcessingResult.error(LogStatus.ERROR, "Cannot proceed, failed to list auditable log sessions.");
                    return;
                }

                List<LogAuditSessionInfo> sessions = sessionsResult.getData();
                if (sessions == null || sessions.isEmpty()) {
                    Output.printSection("Log sessions", "No auditable log sessions found in [" + baseDirectory + "].");
                    ProcessingResult.success(LogStatus.INFO, "No auditable log sessions found in [" + baseDirectory + "].", 0);
                    return;
                }

                Output.printTable("Log sessions", buildSessionHeaders(false), buildSessionRows(sessions, false));
                ProcessingResult.success(LogStatus.INFO, "Auditable log sessions listed.", sessions.size());
            }
            catch (Exception e) {
                scanFailed = true;
                ProcessingResult.error(LogStatus.EXCEPTION, "Exception while listing auditable log sessions.", e);
            }
            finally {
                finalizeScanProgress(progress, scanFailed);
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [LogSessionsCommand].", e);
        }
    }

    // TOOLS
    // package-private for tests; shared with the $ log-audit session picker
    // which prints the same columns plus a leading "#" selection index
    static ArrayList<String> buildSessionHeaders(
        boolean numbered
    ) {
        try {
            ArrayList<String> headers = new ArrayList<>();
            if (numbered)
                headers.add("#");

            headers.add("NAME");
            headers.add("STARTED");
            headers.add("SESSIONS");
            headers.add("ACTIVE");
            headers.add("FILES");
            headers.add("SIZE");

            return headers;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the log session headers.", e);
            return new ArrayList<>();
        }
    }

    static ArrayList<ArrayList<String>> buildSessionRows(
        List<LogAuditSessionInfo> sessions,
        boolean numbered
    ) {
        ArrayList<ArrayList<String>> rows = new ArrayList<>();

        try {
            for (int i = 0; i < sessions.size(); i++) {
                LogAuditSessionInfo session = sessions.get(i);

                ArrayList<String> row = new ArrayList<>();
                if (numbered)
                    row.add(String.valueOf(i + 1));

                row.add(session.getDisplayName());
                row.add(formatSessionStartedAt(session.getStartedAtMillis()));
                row.add(String.valueOf(session.getDateSessionCount()));
                row.add(session.isActiveRun() ? "yes" : "no");
                row.add(String.valueOf(session.getFileCount()));
                row.add(LogsAuditCommand.formatFileSize(session.getTotalSizeBytes()));
                rows.add(row);
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the log session rows.", e);
        }

        return rows;
    }

    // formats the parsed app-session start timestamp back into the
    // <yyyy.MM.dd-HHmmss> shape used by the directory names; "-" when the
    // name carried no parseable timestamp
    static String formatSessionStartedAt(
        long startedAtMillis
    ) {
        try {
            if (startedAtMillis < 0)
                return "-";

            LocalDateTime startedAt = LocalDateTime.ofInstant(Instant.ofEpochMilli(startedAtMillis), ZoneId.systemDefault());
            return LogSessionDirectoryNaming.APP_SESSION_TIMESTAMP_FORMATTER.format(startedAt);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while formatting the session start timestamp.", e);
            return "-";
        }
    }

    private LxProgressSessionInt startScanProgress(
        Path baseDirectory
    ) {
        try {
            ModuleManager.initTerminalProgressController();
            LxProgressControllerInt progressController = ModuleManager.getTerminalProgressController();
            if (progressController == null)
                return null;

            ProcessingResult<LxProgressSessionInt> progressStartResult = progressController.startProgress(
                "log-sessions-scan",
                "Scanning [" + baseDirectory + "]");
            if (!progressStartResult.getSuccess() || progressStartResult.getData() == null)
                return null;

            return progressStartResult.getData();
        }
        catch (RuntimeException e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while starting the log sessions scan progress.", e);
            return null;
        }
    }

    private void finalizeScanProgress(
        LxProgressSessionInt progress,
        boolean scanFailed
    ) {
        try {
            if (progress == null)
                return;

            TerminalProgressState currentState = progress.fetchState();
            boolean interruptionWasRequested = Thread.currentThread().isInterrupted();
            if (currentState != null && currentState.getInterrupted())
                interruptionWasRequested = true;

            if (interruptionWasRequested)
                progress.completeInterrupted();
            else if (scanFailed)
                progress.completeFailed();
            else
                progress.complete();
        }
        catch (RuntimeException e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while finalizing the log sessions scan progress.", e);
        }
    }
}
