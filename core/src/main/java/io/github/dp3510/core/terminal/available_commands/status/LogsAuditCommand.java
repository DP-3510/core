package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Scanner;
// mvn
// core
// sdk
// own
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.interfaces.logging.LxLogAuditVisitorInt;
import io.github.dp3510.core.interfaces.progress.LxProgressControllerInt;
import io.github.dp3510.core.interfaces.progress.LxProgressSessionInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.terminal.tools.AnsiText;
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.FileLoggingControllerModule;
import io.github.dp3510.core.tools.debugging.LogSessionDirectoryNaming;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.debugging.audit.LogAuditSessionInfo;
import io.github.dp3510.core.tools.debugging.audit.LogAuditStatisticsModule;
import io.github.dp3510.core.tools.debugging.audit.LogAuditTargetResolverModule;
import io.github.dp3510.core.tools.debugging.audit.LogEntry;
import io.github.dp3510.core.tools.debugging.audit.LogFileReaderModule;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.security.SecretScrubber;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.progress.TerminalProgressState;

// interactive audit of one selected log session: lists the auditable
// app-session directories under the file logging base directory, lets the
// operator pick one (auto-selects when there is a single candidate),
// resolves the date-session inside it (live run wins, in-progress
// date-session preferred, multiple archived date-sessions get a second
// picker), then runs the audit pipeline with a per-file progress bar.
// Declares fetchInteractiveInput()=true explicitly: it reads stdin through
// ModuleManager.getScanner() pickers inside processing(invocation), so it
// occupies the single interactive-input slot (interactive commands MUST
// opt in explicitly — the LxCommandInt default is false since 2.0.0).
public class LogsAuditCommand implements LxCommandInt {

    // VARIABLES
    private static final int MAX_SELECTION_ATTEMPTS = 3;
    private static final int TIMELINE_BAR_MAX_LENGTH = 40;
    private static final int TIMELINE_HOUR_COUNT = 24;
    private static final int TOP_MESSAGE_MAX_LENGTH = 60;
    private static final char TIMELINE_BAR_CHAR = '#';

    // CONSTRUCTORS
    public LogsAuditCommand(

    ) {

    }

    // OTHER
    @Override
    public ProcessingResult<Boolean> processing(
        TerminalCommandInvocation invocation
    ) {
        try {
            FileLoggingControllerModule fileLoggingController = ModuleManager.getFileLoggingControllerModule();
            FileLoggingModule module = ModuleManager.getFileLoggingModule();

            if (module == null) {
                return ProcessingResult.error(LogStatus.ERROR, "The FILE_LOGGING_MODULE module is not registered.", false);
            }

            String baseDirectoryName = module.FILE_LOGGING_BASE_DIRECTORY;
            if (baseDirectoryName == null || baseDirectoryName.isEmpty() || "not-set".equals(baseDirectoryName)) {
                return ProcessingResult.error(LogStatus.ERROR, "Variable [FILE_LOGGING_BASE_DIRECTORY] is not set.", false);
            }

            Path baseDirectory = Paths.get(baseDirectoryName);
            LogAuditTargetResolverModule targetResolver = new LogAuditTargetResolverModule();

            ProcessingResult<List<LogAuditSessionInfo>> sessionsResult = targetResolver.listAuditableSessions(baseDirectory);
            if (!sessionsResult.getSuccess()) {
                return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed, failed to list auditable log sessions.", false);
            }

            List<LogAuditSessionInfo> sessions = sessionsResult.getData();
            if (sessions == null || sessions.isEmpty()) {
                Output.printSection(LayerOutput.resolveCommand(this), "Log sessions", "No auditable log sessions found in [" + baseDirectory + "].");
                return ProcessingResult.success(LogStatus.INFO, "Log audit skipped, no auditable log sessions found.", true);
            }

            Scanner scanner = ModuleManager.getScanner();

            ProcessingResult<LogAuditSessionInfo> sessionResult = selectLogSession(sessions, scanner);
            if (!sessionResult.getSuccess()) {
                return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed, failed to select the log session.", false);
            }

            LogAuditSessionInfo session = sessionResult.getData();
            if (session == null) {
                // user-decline: WARNING status with data=false so the &&
                // chain gate treats the segment as not-run
                return ProcessingResult.success(LogStatus.WARNING, "Log audit aborted by the user.", false);
            }

            Output.printSection(LayerOutput.resolveCommand(this), "Log audit", "Auditing session [" + session.getDisplayName() + "].");

            ProcessingResult<Path> dateSessionResult = selectDateSession(session.getAppSessionDir(), fileLoggingController, targetResolver, scanner);
            if (!dateSessionResult.getSuccess()) {
                return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed, failed to resolve the log date-session directory.", false);
            }

            Path dateSessionDir = dateSessionResult.getData();
            if (dateSessionDir == null) {
                return ProcessingResult.success(LogStatus.WARNING, "Log audit aborted by the user.", false);
            }

            ProcessingResult<List<Path>> logFilesResult = targetResolver.selectLogFiles(dateSessionDir, module);
            if (!logFilesResult.getSuccess()) {
                return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed, failed to select log files.", false);
            }

            List<Path> logFiles = logFilesResult.getData();
            if (logFiles == null || logFiles.isEmpty()) {
                Output.printSection(LayerOutput.resolveCommand(this), "Log audit — " + session.getDisplayName() + "/" + dateSessionDir.getFileName().toString(), "No log files to audit in [" + dateSessionDir + "] for mode [" + module.FILE_LOGGING_MODE + "].");
                return ProcessingResult.success(LogStatus.INFO, "Log audit skipped, no log files selected.", true);
            }

            ProcessingResult<Long> auditResult = auditLogFiles(logFiles, dateSessionDir, session.getDisplayName());
            if (!auditResult.getSuccess()) {
                return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed, log audit failed.", false);
            }

            // the audit already emitted its own result and printed the
            // sections; the returned outcome only feeds the && chain gate
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Log audit completed successfully.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [LogsAuditCommand].", e, false);
        }
    }

    // this command reads stdin through ModuleManager.getScanner() pickers
    // inside processing(invocation); declared explicitly — interactive
    // commands MUST opt in since the LxCommandInt default is false (2.0.0)
    @Override
    public boolean fetchInteractiveInput() {
        return true;
    }

    @Override
    public TerminalCommandDocs fetchCommandDocs() {
        return TerminalCommandDocs.of(
            "Logging",
            "interactively picks a log session and audits its log files.",
            "Interactively lists the auditable log sessions under the file logging base directory, lets the operator pick one (a single candidate is auto-selected), resolves the date-session inside it (live run wins, in-progress date-session preferred), then audits every selected log file and prints per-file and aggregate statistics. Declares no arguments; the interactive pickers are the interface. Every section and table title is styled by the owning layer.",
            null,
            null,
            null
        );
    }

    // SELECTION
    // returns success with the picked session, success with null data when the
    // user aborted the selection, or an error result on failure; a single
    // candidate is auto-selected without prompting
    // package-private for tests
    ProcessingResult<LogAuditSessionInfo> selectLogSession(
        List<LogAuditSessionInfo> sessions,
        Scanner scanner
    ) {
        try {
            if (sessions == null || sessions.isEmpty())
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "No auditable log sessions to select.");

            if (sessions.size() == 1)
                return ProcessingResult.success(LogStatus.INFO, "The single auditable log session was auto-selected.", sessions.get(0));

            if (scanner == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [scanner] is null.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed, terminal input is not available for the log session selection.");
            }

            Output.printTable(LayerOutput.resolveCommand(this), "Log sessions", LogSessionsCommand.buildSessionHeaders(true), LogSessionsCommand.buildSessionRows(sessions, true));

            ProcessingResult<Integer> selectionResult = promptSelection("log session", sessions.size(), scanner);
            if (!selectionResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed, failed to read the log session selection.");

            Integer selection = selectionResult.getData();
            if (selection == null)
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Log session selection was aborted by the user.", null);

            LogAuditSessionInfo selectedSession = sessions.get(selection);
            return ProcessingResult.success(LogStatus.INFO, "Log session [" + selectedSession.getDisplayName() + "] was selected.", selectedSession);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while selecting the log session.", e);
        }
    }

    // resolves the date-session directory to audit inside the selected
    // app-session: the live controller's run directory wins when it is a
    // child of the app-session, an in-progress date-session is preferred over
    // archived ones, a single archived date-session is auto-selected, and
    // multiple archived date-sessions (crash-recovery edge) get one numbered
    // picker; returns success with null data when the user aborted
    // package-private for tests
    ProcessingResult<Path> selectDateSession(
        Path appSessionDir,
        FileLoggingControllerModule fileLoggingController,
        LogAuditTargetResolverModule targetResolver,
        Scanner scanner
    ) {
        try {
            if (fileLoggingController != null
                && fileLoggingController.isRunning()
                && fileLoggingController.getRunDirectory() != null
                && isSamePath(fileLoggingController.getRunDirectory().getParent(), appSessionDir))
                return ProcessingResult.success(LogStatus.INFO, "Date-session resolved from the active file logging controller.", fileLoggingController.getRunDirectory());

            ProcessingResult<List<Path>> dateSessionsResult = targetResolver.listDateSessionDirectories(appSessionDir);
            if (!dateSessionsResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed, failed to list the date-session directories.");

            List<Path> dateSessions = dateSessionsResult.getData();
            if (dateSessions == null || dateSessions.isEmpty())
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "No date-session directories found in [" + appSessionDir + "].");

            ArrayList<Path> activeDateSessions = new ArrayList<>();
            ArrayList<Path> archivedDateSessions = new ArrayList<>();

            for (int i = 0; i < dateSessions.size(); i++) {
                Path dateSession = dateSessions.get(i);
                String directoryName = dateSession.getFileName().toString();

                if (LogSessionDirectoryNaming.isActiveDateSessionName(directoryName))
                    activeDateSessions.add(dateSession);
                else if (LogSessionDirectoryNaming.isArchivedDateSessionName(directoryName))
                    archivedDateSessions.add(dateSession);
            }

            // an in-progress date-session (current-run[-N]) is preferred over
            // archived sessions, matching the "live wins" rule of the resolver
            if (!activeDateSessions.isEmpty())
                return ProcessingResult.success(LogStatus.INFO, "In-progress date-session [" + activeDateSessions.get(0).getFileName().toString() + "] was selected.", activeDateSessions.get(0));

            if (archivedDateSessions.size() == 1)
                return ProcessingResult.success(LogStatus.INFO, "The single archived date-session was auto-selected.", archivedDateSessions.get(0));

            if (scanner == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [scanner] is null.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed, terminal input is not available for the date-session selection.");
            }

            ArrayList<String> headers = new ArrayList<>();
            headers.add("#");
            headers.add("NAME");

            ArrayList<ArrayList<String>> rows = new ArrayList<>();
            for (int i = 0; i < archivedDateSessions.size(); i++) {
                ArrayList<String> row = new ArrayList<>();
                row.add(String.valueOf(i + 1));
                row.add(archivedDateSessions.get(i).getFileName().toString());
                rows.add(row);
            }

            Output.printTable(LayerOutput.resolveCommand(this), "Log date-sessions", headers, rows);

            ProcessingResult<Integer> selectionResult = promptSelection("log date-session", archivedDateSessions.size(), scanner);
            if (!selectionResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed, failed to read the log date-session selection.");

            Integer selection = selectionResult.getData();
            if (selection == null)
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Log date-session selection was aborted by the user.", null);

            Path selectedDateSession = archivedDateSessions.get(selection);
            return ProcessingResult.success(LogStatus.INFO, "Log date-session [" + selectedDateSession.getFileName().toString() + "] was selected.", selectedDateSession);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while selecting the log date-session.", e);
        }
    }

    // numbered picker shared by both selection levels: prints nothing itself
    // (the caller prints the candidate table), prompts up to
    // MAX_SELECTION_ATTEMPTS times, accepts 'cancel'/'quit' to abort; returns
    // the 0-based index on success, null data on abort, or an error result
    // when terminal input cannot be read
    // package-private for tests
    ProcessingResult<Integer> promptSelection(
        String selectionLabel,
        int optionCount,
        Scanner scanner
    ) {
        try {
            if (scanner == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [scanner] is null.");
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");
            }

            for (int attempt = 1; attempt <= MAX_SELECTION_ATTEMPTS; attempt++) {
                // the selection prompt is a newline-terminated command-output
                // line (ur-12): the user hits Enter on a fresh line
                LogOutputModule.getInstance().printCommandOutput("Select " + selectionLabel + " [1-" + optionCount + "] or 'cancel': \n");

                ProcessingResult<String> inputResult = readSelectionInput(scanner);
                if (!inputResult.getSuccess())
                    return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed, terminal input could not be read.");

                String input = inputResult.getData().trim();
                if ("cancel".equalsIgnoreCase(input) || "quit".equalsIgnoreCase(input))
                    return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Selection was cancelled by the user.", null);

                int selection = parseSelectionIndex(input);
                if (selection >= 1 && selection <= optionCount)
                    return ProcessingResult.success(LogStatus.INFO, "Selection [" + selection + "] was accepted.", selection - 1);

                LogOutputModule.getInstance().printCommandOutput("Invalid selection [" + input + "]. Enter a number between 1 and " + optionCount + " or 'cancel'.\n");
            }

            ProcessingResult.error(LogStatus.WARNING, "Selection was aborted after [" + MAX_SELECTION_ATTEMPTS + "] invalid attempts.");
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Selection was aborted after too many invalid attempts.", null);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while reading the selection input.", e);
        }
    }

    // AUDIT
    // runs the existing audit pipeline on the resolved date-session
    // directory; one step-progress session "log-audit" tracks the per-file
    // scan and is finalized exactly once as complete/failed/interrupted
    // package-private for tests
    ProcessingResult<Long> auditLogFiles(
        List<Path> logFiles,
        Path dateSessionDir,
        String appSessionName
    ) {
        LxProgressSessionInt progress = startAuditProgress(logFiles.size(), appSessionName + "/" + dateSessionDir.getFileName().toString());
        boolean auditFailed = false;
        boolean auditInterrupted = false;

        try {
            String dateSessionName = dateSessionDir.getFileName().toString();
            Output.printSection(LayerOutput.resolveCommand(this), "Log audit — " + appSessionName + "/" + dateSessionName, "Auditing [" + logFiles.size() + "] log file(s) in [" + dateSessionDir + "].");

            // every parsed entry feeds both the per-file statistics (Files table)
            // and the shared statistics (all aggregate sections)
            LogAuditStatisticsModule totalStatistics = new LogAuditStatisticsModule();
            LogFileReaderModule logFileReader = new LogFileReaderModule();
            ArrayList<ArrayList<String>> fileRows = new ArrayList<>();

            for (int i = 0; i < logFiles.size(); i++) {
                if (Thread.currentThread().isInterrupted()) {
                    auditInterrupted = true;
                    if (progress != null)
                        progress.markInterrupted();
                    break;
                }

                Path logFile = logFiles.get(i);

                LogAuditStatisticsModule fileStatistics = new LogAuditStatisticsModule();
                LxLogAuditVisitorInt fileVisitor = createSharedVisitor(fileStatistics, totalStatistics);
                if (fileVisitor == null) {
                    auditFailed = true;
                    ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Cannot proceed, failed to create the audit visitor for [" + logFile + "].");
                    advanceAuditProgress(progress);
                    continue;
                }

                ProcessingResult<Integer> readResult = logFileReader.processing(logFile, fileVisitor);
                if (!readResult.getSuccess()) {
                    auditFailed = true;
                    ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Cannot proceed, failed to read log file [" + logFile + "].");
                    advanceAuditProgress(progress);
                    continue;
                }

                ArrayList<String> fileRow = new ArrayList<>();
                // NAME holds the path relative to the date-session dir so
                // tasks/<slug>.log and tasks/<slug>.perf.log stay
                // distinguishable from the root-level per-type files
                fileRow.add(dateSessionDir.relativize(logFile).toString());
                fileRow.add(formatFileSize(fetchFileSize(logFile)));
                fileRow.add(String.valueOf(fileStatistics.getTotalRecords()));
                fileRow.add(String.valueOf(fileStatistics.getUnparsableLines()));
                fileRows.add(fileRow);

                advanceAuditProgress(progress);
            }

            if (auditInterrupted) {
                Output.printSection(LayerOutput.resolveCommand(this), "Log audit — " + appSessionName + "/" + dateSessionName, "Audit was interrupted after [" + fileRows.size() + "] of [" + logFiles.size() + "] file(s).");
                return ProcessingResult.success(LogStatus.WARNING, "Log audit for session [" + appSessionName + "]/[" + dateSessionName + "] was interrupted.", totalStatistics.getTotalRecords());
            }

            printFilesSection(fileRows);
            printLevelsSection(totalStatistics);
            printErrorIntervalsSection(totalStatistics);
            printTimelineSection(totalStatistics);
            printTopMessagesSection(totalStatistics);

            return ProcessingResult.success(LogStatus.MESSAGE, "Log audit finished for session [" + appSessionName + "]/[" + dateSessionName + "] with [" + logFiles.size() + "] file(s).", totalStatistics.getTotalRecords());
        }
        catch (Exception e) {
            auditFailed = true;
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while auditing the log files.", e);
        }
        finally {
            finalizeAuditProgress(progress, auditFailed);
        }
    }

    private LxProgressSessionInt startAuditProgress(
        int fileCount,
        String auditTarget
    ) {
        try {
            ModuleManager.initTerminalProgressController();
            LxProgressControllerInt progressController = ModuleManager.getTerminalProgressController();
            if (progressController == null)
                return null;

            ProcessingResult<LxProgressSessionInt> progressStartResult = progressController.startStepProgress(
                "log-audit",
                fileCount,
                "Auditing [" + auditTarget + "]");
            if (!progressStartResult.getSuccess() || progressStartResult.getData() == null)
                return null;

            return progressStartResult.getData();
        }
        catch (RuntimeException e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while starting the log audit progress.", e);
            return null;
        }
    }

    private void advanceAuditProgress(
        LxProgressSessionInt progress
    ) {
        try {
            if (progress == null)
                return;

            progress.advanceStep();
        }
        catch (RuntimeException e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while advancing the log audit progress.", e);
        }
    }

    private void finalizeAuditProgress(
        LxProgressSessionInt progress,
        boolean auditFailed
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
            else if (auditFailed)
                progress.completeFailed();
            else
                progress.complete();
        }
        catch (RuntimeException e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while finalizing the log audit progress.", e);
        }
    }

    // TOOLS
    private LxLogAuditVisitorInt createSharedVisitor(
        LogAuditStatisticsModule fileStatistics,
        LogAuditStatisticsModule totalStatistics
    ) {
        try {
            return new LxLogAuditVisitorInt() {
                @Override
                public ProcessingResult<Boolean> visit(
                    LogEntry entry
                ) {
                    try {
                        ProcessingResult<Boolean> fileResult = fileStatistics.visit(entry);
                        if (!fileResult.getSuccess())
                            return fileResult;

                        return totalStatistics.visit(entry);
                    }
                    catch (Exception e) {
                        return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while visiting log entry.", e);
                    }
                }

                @Override
                public ProcessingResult<Boolean> visitUnparsable(
                    String line
                ) {
                    try {
                        ProcessingResult<Boolean> fileResult = fileStatistics.visitUnparsable(line);
                        if (!fileResult.getSuccess())
                            return fileResult;

                        return totalStatistics.visitUnparsable(line);
                    }
                    catch (Exception e) {
                        return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while visiting unparsable line.", e);
                    }
                }
            };
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while creating the shared audit visitor.", e);
            return null;
        }
    }

    private long fetchFileSize(
        Path logFile
    ) {
        try {
            return Files.size(logFile);
        }
        catch (IOException e) {
            ProcessingResult.error(LogStatus.WARNING, "Cannot read size of log file [" + logFile.getFileName() + "].");
            return -1;
        }
    }

    private void printFilesSection(
        ArrayList<ArrayList<String>> fileRows
    ) {
        try {
            ArrayList<String> headers = new ArrayList<>();
            headers.add("NAME");
            headers.add("SIZE");
            headers.add("RECORDS");
            headers.add("UNPARSABLE");

            Output.printTable(LayerOutput.resolveCommand(this), "Files", headers, fileRows);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while printing the files section.", e);
        }
    }

    private void printLevelsSection(
        LogAuditStatisticsModule statistics
    ) {
        try {
            ArrayList<String> headers = new ArrayList<>();
            headers.add("LEVEL");
            headers.add("COUNT");
            headers.add("SHARE");

            Output.printTable(LayerOutput.resolveCommand(this), "Levels", headers, buildLevelsRows(statistics));
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while printing the levels section.", e);
        }
    }

    private void printErrorIntervalsSection(
        LogAuditStatisticsModule statistics
    ) {
        try {
            ArrayList<String> headers = new ArrayList<>();
            headers.add("EVENTS");
            headers.add("GAPS");
            headers.add("MIN_GAP");
            headers.add("AVG_GAP");
            headers.add("MAX_GAP");
            headers.add("LONGEST_QUIET");
            headers.add("LONGEST_BURST");

            Output.printTable(LayerOutput.resolveCommand(this), "Error intervals", headers, buildErrorIntervalRows(statistics));
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while printing the error intervals section.", e);
        }
    }

    private void printTimelineSection(
        LogAuditStatisticsModule statistics
    ) {
        try {
            ArrayList<String> headers = new ArrayList<>();
            headers.add("HOUR");
            headers.add("COUNT");
            headers.add("BAR");

            Output.printTable(LayerOutput.resolveCommand(this), "Timeline", headers, buildTimelineRows(statistics));
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while printing the timeline section.", e);
        }
    }

    private void printTopMessagesSection(
        LogAuditStatisticsModule statistics
    ) {
        try {
            ArrayList<String> headers = new ArrayList<>();
            headers.add("COUNT");
            headers.add("MESSAGE");

            // cell redaction is disabled because MESSAGE legitimately holds
            // arbitrary log text which may contain sensitive-looking words
            Output.printTable(LayerOutput.resolveCommand(this), "Top messages", headers, buildTopMessageRows(statistics), false);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while printing the top messages section.", e);
        }
    }

    // FORMATTERS (package-private for tests)
    static ArrayList<ArrayList<String>> buildLevelsRows(
        LogAuditStatisticsModule statistics
    ) {
        ArrayList<ArrayList<String>> rows = new ArrayList<>();

        try {
            Map<LogStatus, Integer> levelCounts = statistics.getLevelCounts();
            long totalRecords = statistics.getTotalRecords();
            LogStatus[] levels = LogStatus.values();

            for (int i = 0; i < levels.length; i++) {
                LogStatus level = levels[i];
                Integer levelCount = levelCounts.get(level);
                long count = levelCount == null ? 0 : levelCount.longValue();

                ArrayList<String> row = new ArrayList<>();
                row.add(level.name());
                row.add(String.valueOf(count));
                row.add(formatSharePercent(count, totalRecords));
                rows.add(row);
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the levels rows.", e);
        }

        return rows;
    }

    static ArrayList<ArrayList<String>> buildErrorIntervalRows(
        LogAuditStatisticsModule statistics
    ) {
        ArrayList<ArrayList<String>> rows = new ArrayList<>();

        try {
            ArrayList<String> row = new ArrayList<>();
            row.add(String.valueOf(statistics.getErrorEventCount()));
            row.add(String.valueOf(statistics.getErrorGapCount()));
            row.add(formatGap(statistics.getMinErrorGapMillis()));
            // the average gap is fractional, so it is rounded to whole
            // milliseconds before the shared HH:MM:SS duration formatting;
            // a negative average (no gaps) formats as "-"
            row.add(formatDurationMillis(Math.round(statistics.getAvgErrorGapMillis())));
            row.add(formatGap(statistics.getMaxErrorGapMillis()));
            row.add(formatDurationMillis(statistics.getLongestErrorFreeGapMillis()));
            row.add(String.valueOf(statistics.getLongestErrorBurst()));
            rows.add(row);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the error interval rows.", e);
        }

        return rows;
    }

    static ArrayList<ArrayList<String>> buildTimelineRows(
        LogAuditStatisticsModule statistics
    ) {
        ArrayList<ArrayList<String>> rows = new ArrayList<>();

        try {
            long[] hourlyHistogram = statistics.getHourlyHistogram();
            long maxCount = fetchMaxHistogramCount(hourlyHistogram);
            int rowCount = Math.min(hourlyHistogram.length, TIMELINE_HOUR_COUNT);

            for (int hour = 0; hour < rowCount; hour++) {
                long count = hourlyHistogram[hour];

                ArrayList<String> row = new ArrayList<>();
                row.add(String.format("%02d:00", hour));
                row.add(String.valueOf(count));
                row.add(buildTimelineBar(count, maxCount));
                rows.add(row);
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the timeline rows.", e);
        }

        return rows;
    }

    static ArrayList<ArrayList<String>> buildTopMessageRows(
        LogAuditStatisticsModule statistics
    ) {
        ArrayList<ArrayList<String>> rows = new ArrayList<>();

        try {
            List<Map.Entry<String, Integer>> topMessages = statistics.getTopMessages();
            for (int i = 0; i < topMessages.size(); i++) {
                Map.Entry<String, Integer> topMessage = topMessages.get(i);

                ArrayList<String> row = new ArrayList<>();
                row.add(String.valueOf(topMessage.getValue()));
                // c-06 masking-at-source: the command-output channel
                // (printCommandOutput via Output.printTable) is
                // byte-faithful and never sees the pipeline scrubber, so
                // log-file message text — which may predate the
                // redaction pipeline or come from an unscrubbed channel —
                // is SecretScrubber-scrubbed here before display. The
                // scrubber's fast path returns clean messages unchanged
                String topMessageText = AnsiText.truncate(topMessage.getKey(), TOP_MESSAGE_MAX_LENGTH, '~');
                row.add(SecretScrubber.scrub(topMessageText));
                rows.add(row);
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the top message rows.", e);
        }

        return rows;
    }

    static String buildTimelineBar(
        long count,
        long maxCount
    ) {
        try {
            if (count <= 0 || maxCount <= 0)
                return "";

            int barLength = (int) Math.round(count * (double) TIMELINE_BAR_MAX_LENGTH / maxCount);
            if (barLength < 1)
                barLength = 1;
            if (barLength > TIMELINE_BAR_MAX_LENGTH)
                barLength = TIMELINE_BAR_MAX_LENGTH;

            StringBuilder barBuilder = new StringBuilder();
            for (int i = 0; i < barLength; i++)
                barBuilder.append(TIMELINE_BAR_CHAR);

            return barBuilder.toString();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the timeline bar.", e);
            return "";
        }
    }

    static String formatDurationMillis(
        long durationMillis
    ) {
        try {
            if (durationMillis < 0)
                return "-";

            long totalSeconds = durationMillis / 1000;
            long hours = totalSeconds / 3600;
            long minutes = (totalSeconds % 3600) / 60;
            long seconds = totalSeconds % 60;

            return String.format("%02d:%02d:%02d", hours, minutes, seconds);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while formatting the duration.", e);
            return "-";
        }
    }

    static String formatFileSize(
        long sizeBytes
    ) {
        try {
            if (sizeBytes < 0)
                return "-";

            if (sizeBytes < 1024)
                return sizeBytes + " B";

            double kilobytes = sizeBytes / 1024.0;
            if (kilobytes < 1024)
                return String.format("%.1f KB", kilobytes);

            double megabytes = kilobytes / 1024.0;
            if (megabytes < 1024)
                return String.format("%.1f MB", megabytes);

            double gigabytes = megabytes / 1024.0;
            return String.format("%.1f GB", gigabytes);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while formatting the file size.", e);
            return "-";
        }
    }

    private static String formatSharePercent(
        long count,
        long totalRecords
    ) {
        try {
            if (totalRecords <= 0)
                return "0.0%";

            double share = count * 100.0 / totalRecords;
            return String.format("%.1f%%", share);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while formatting the share percent.", e);
            return "-";
        }
    }

    private static String formatGap(
        long gapMillis
    ) {
        return formatDurationMillis(gapMillis);
    }

    private static long fetchMaxHistogramCount(
        long[] hourlyHistogram
    ) {
        long maxCount = 0;

        if (hourlyHistogram == null)
            return 0;

        for (int i = 0; i < hourlyHistogram.length; i++) {
            if (hourlyHistogram[i] > maxCount)
                maxCount = hourlyHistogram[i];
        }

        return maxCount;
    }

    private static int parseSelectionIndex(
        String input
    ) {
        try {
            return Integer.parseInt(input);
        }
        catch (NumberFormatException e) {
            return -1;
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

    private ProcessingResult<String> readSelectionInput(
        Scanner scanner
    ) {
        try {
            String input = scanner.nextLine();

            if (input == null)
                return ProcessingResult.error(LogStatus.ERROR, "Terminal input line is null.");

            return ProcessingResult.success(LogStatus.INFO, "Terminal input line was read.", input);
        }
        catch (NoSuchElementException e) {
            if (Thread.currentThread().isInterrupted())
                return ProcessingResult.error(LogStatus.WARNING, "Terminal input reading was interrupted.", e);

            return ProcessingResult.error(LogStatus.ERROR, "Terminal input was closed.", e);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while reading terminal input line.", e);
        }
    }
}
