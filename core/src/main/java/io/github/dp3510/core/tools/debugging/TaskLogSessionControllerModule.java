package io.github.dp3510.core.tools.debugging;
// java
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.DebuggingModule;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.interfaces.lifecycle.LxStoppableInt;

// per-task log/perf file writers under the run's tasks directory. this is a
// separate writer registry fed ONLY through the explicit task API below —
// task records never travel the global ProcessingResult -> LogOutput sink
// pipeline, so the single FILE_SINK slot is untouched and task files contain
// task-scoped records only. write discipline mirrors FileLogSinkModule: ANSI
// strip, per-file try/catch, flush every FLUSH_EVERY_LINES lines, immediate
// flush for severe levels, deferred failure reporting AFTER TASK_LOG_LOCK is
// released (no ProcessingResult is ever constructed while the lock is held —
// T-0002 rule)
public class TaskLogSessionControllerModule implements LxStoppableInt {

    // VARIABLES
    private static final int FLUSH_EVERY_LINES = 10;
    private static final int MAX_OPEN_TASK_WRITERS = 256;
    private static final String TASK_SLUG_FALLBACK = "task";
    private static final DateTimeFormatter TASK_LOG_DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter TASK_LOG_TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");
    private static final DateTimeFormatter TASK_MARKER_TIMESTAMP_FORMATTER = DateTimeFormatter.ISO_OFFSET_DATE_TIME;

    // console color prefixes identical to ProcessingResult.logBuilder output;
    // ANSI is stripped before every file write, so the on-disk line format
    // matches the shared session files and stays LogLineParser-compatible
    private static final String RESET  = "\u001B[0m";
    private static final String GREEN  = "\u001B[32m";          // INFO
    private static final String CYAN = "\u001B[36m";            // MESSAGE
    private static final String YELLOW = "\u001B[33m";          // WARNING
    private static final String ORANGE = "\u001B[38;5;208m";    // SECURITY
    private static final String RED    = "\u001B[31m";          // ERROR
    private static final String BOLD_RED = "\u001B[1;31m";      // EXCEPTION
    private static final String BOLD_CYAN = "\u001B[1;36m";     // CORE

    private final Object TASK_LOG_LOCK;
    private final Map<String, TaskLogWriters> writers;
    private final Map<String, TaskLogRunState> runs;

    private volatile FileLoggingModule module;
    private Path tasksDirectory;
    private boolean active;
    private int unflushedWrites;
    private boolean failureWasReported;
    private Exception deferredFailureException;

    // CONSTRUCTORS
    public TaskLogSessionControllerModule(

    ) {
        this.TASK_LOG_LOCK = new Object();
        this.writers = new HashMap<>();
        this.runs = new HashMap<>();

        this.module = null;
        this.tasksDirectory = null;
        this.active = false;
        this.unflushedWrites = 0;
        this.failureWasReported = false;
        this.deferredFailureException = null;
    }

    // GETTERS & SETTERS
    public boolean isActive() { return this.active; }
    public Path getTasksDirectory() { return this.tasksDirectory; }

    public void setModule(
        FileLoggingModule module
    ) {
        if (module != null)
            this.module = module;
    }

    // VALIDATORS
    private boolean validateStartInputArgs(
        Path tasksDirectory
    ) {
        try {
            if (tasksDirectory == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [tasksDirectory] is null.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating task file logging start input arguments.", e);
            return false;
        }
    }

    private boolean validateTaskContext(
        TaskLogTaskContext context
    ) {
        try {
            if (context == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [context] is null.");
                return false;
            }

            boolean hasTaskId = context.getTaskId() != null && !context.getTaskId().isEmpty();
            boolean hasTaskSlug = context.getTaskSlug() != null && !context.getTaskSlug().isEmpty();
            if (!hasTaskId && !hasTaskSlug) {
                ProcessingResult.error(LogStatus.ERROR, "Variables [taskId] and [taskSlug] are both null or empty.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating task log context input arguments.", e);
            return false;
        }
    }

    // LIFECYCLE
    // opens the writer registry against the run's tasks directory; file
    // handles themselves stay lazy — nothing touches disk until the first
    // task record arrives, so a disabled or task-free session creates no files
    public ProcessingResult<Boolean> start(
        Path tasksDirectory
    ) {
        try {
            if (!validateStartInputArgs(tasksDirectory))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            FileLoggingModule currentModule = this.module;
            if (currentModule != null
                && (!currentModule.FILE_LOGGING_ENABLED || !currentModule.FILE_LOGGING_TASK_LOGS_ENABLED))
                return ProcessingResult.success(LogStatus.INFO, "Task file logging is disabled.", false);

            boolean alreadyActive = false;
            boolean directoryReady = false;

            synchronized (TASK_LOG_LOCK) {
                alreadyActive = this.active;
                if (!alreadyActive) {
                    try {
                        Files.createDirectories(tasksDirectory);
                        this.tasksDirectory = tasksDirectory;
                        this.active = true;
                        directoryReady = true;
                    }
                    catch (Exception e) {
                        reportFailure(e);
                    }
                }
            }

            emitDeferredFailure();

            if (alreadyActive)
                return ProcessingResult.success(LogStatus.INFO, "Task file logging is already active.", true);
            if (!directoryReady)
                return ProcessingResult.error(LogStatus.WARNING, "Cannot prepare the task logs directory, task file logging stays inactive.", false);

            return ProcessingResult.success(LogStatus.MESSAGE, "Task file logging was started in directory [" + tasksDirectory.toString() + "].", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while starting task file logging.", e);
        }
    }

    // flushes and closes every open task writer; runs still open are bracketed
    // with an abandoned/UNFINISHED marker in their .log before closing
    @Override
    public ProcessingResult<Boolean> stop() {
        try {
            boolean wasActive = false;
            long toggleHours = fetchToggleTimeHours();

            synchronized (TASK_LOG_LOCK) {
                wasActive = this.active || !this.writers.isEmpty() || !this.runs.isEmpty();
                if (wasActive) {
                    markUnfinishedRunsLocked(toggleHours);
                    closeAllWritersLocked();
                }

                this.active = false;
                this.tasksDirectory = null;
                this.writers.clear();
                this.runs.clear();
                this.unflushedWrites = 0;
            }

            emitDeferredFailure();

            if (!wasActive)
                return ProcessingResult.success(LogStatus.INFO, "Task file logging is not active.", false);

            return ProcessingResult.success(LogStatus.MESSAGE, "Task file logging was stopped.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while stopping task file logging.", e);
        }
    }

    // TASK API (explicit channel for the execution engine)
    // opens/reuses the per-slug writers and writes the start marker; the
    // per-slug #seq counter is owned here so repeated runs of one task id stay
    // distinguishable inside the same appended files
    public ProcessingResult<Boolean> taskStarted(
        TaskLogTaskContext context
    ) {
        try {
            if (!validateTaskContext(context))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            String slug = resolveTaskSlug(context);
            if (slug == null)
                return ProcessingResult.success(LogStatus.INFO, "Task slug is invalid, the task run was not started.", false);

            long toggleHours = fetchToggleTimeHours();
            boolean writable = false;
            boolean accepted = false;

            synchronized (TASK_LOG_LOCK) {
                writable = isWritableLocked();
                if (writable) {
                    TaskLogWriters taskWriters = fetchOrCreateWritersLocked(slug);
                    if (taskWriters != null) {
                        TaskLogRunState runState = fetchOrCreateRunStateLocked(slug);
                        runState.seq = runState.seq + 1;
                        runState.openTaskId = fetchMarkerTaskId(context, slug);
                        runState.runOpen = true;

                        accepted = appendTaskRecordLocked(
                            taskWriters,
                            TaskFileKind.LOG_FILE,
                            LogStatus.INFO,
                            buildTaskRunMarker("started", runState.openTaskId, runState.seq, null),
                            toggleHours
                        );
                    }
                }
            }

            emitDeferredFailure();

            if (!writable)
                return ProcessingResult.success(LogStatus.INFO, "Task file logging is not active, the task run was not started.", false);
            if (!accepted)
                return ProcessingResult.success(LogStatus.INFO, "The task writer limit was reached, the task run marker was not written.", false);

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Task run [" + context.getTaskId() + "] was started.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while starting task log session.", e);
        }
    }

    // appends one task-scoped record to <slug>.log with the ProcessingResult
    // line header; the caller owns attribution — a global ProcessingResult
    // carries no task context, so mirroring is an explicit engine decision
    public ProcessingResult<Boolean> recordTaskLog(
        String taskSlug,
        LogStatus level,
        String message
    ) {
        try {
            if (taskSlug == null || taskSlug.isEmpty())
                return ProcessingResult.success(LogStatus.INFO, "Task slug is invalid, the record was not written.", false);
            if (message == null)
                return ProcessingResult.error(LogStatus.ERROR, "Variable [message] is null.");

            String slug = LogSessionDirectoryNaming.sanitizeSlug(taskSlug, TASK_SLUG_FALLBACK);
            LogStatus effectiveLevel = level != null ? level : LogStatus.INFO;
            long toggleHours = fetchToggleTimeHours();

            boolean writable = false;
            boolean accepted = false;

            synchronized (TASK_LOG_LOCK) {
                writable = isWritableLocked();
                if (writable) {
                    TaskLogWriters taskWriters = fetchOrCreateWritersLocked(slug);
                    if (taskWriters != null)
                        accepted = appendTaskRecordLocked(taskWriters, TaskFileKind.LOG_FILE, effectiveLevel, message, toggleHours);
                }
            }

            emitDeferredFailure();

            if (!writable)
                return ProcessingResult.success(LogStatus.INFO, "Task file logging is not active, the record was not written.", false);
            if (!accepted)
                return ProcessingResult.success(LogStatus.INFO, "The task writer limit was reached, the record was not written.", false);

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Task log record was written.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording task log.", e);
        }
    }

    public ProcessingResult<Boolean> recordTaskLog(
        String taskSlug,
        String message
    ) {
        return recordTaskLog(taskSlug, LogStatus.INFO, message);
    }

    // appends one performance-consumption record to <slug>.perf.log; the
    // message schema is engine/perf-module owned — the controller treats it as
    // opaque text under the same header format so audit parses it uniformly
    public ProcessingResult<Boolean> recordTaskPerformance(
        String taskSlug,
        LogStatus level,
        String message
    ) {
        try {
            if (taskSlug == null || taskSlug.isEmpty())
                return ProcessingResult.success(LogStatus.INFO, "Task slug is invalid, the record was not written.", false);
            if (message == null)
                return ProcessingResult.error(LogStatus.ERROR, "Variable [message] is null.");

            String slug = LogSessionDirectoryNaming.sanitizeSlug(taskSlug, TASK_SLUG_FALLBACK);
            LogStatus effectiveLevel = level != null ? level : LogStatus.INFO;
            long toggleHours = fetchToggleTimeHours();

            boolean writable = false;
            boolean accepted = false;

            synchronized (TASK_LOG_LOCK) {
                writable = isWritableLocked();
                if (writable) {
                    TaskLogWriters taskWriters = fetchOrCreateWritersLocked(slug);
                    if (taskWriters != null)
                        accepted = appendTaskRecordLocked(taskWriters, TaskFileKind.PERF_FILE, effectiveLevel, message, toggleHours);
                }
            }

            emitDeferredFailure();

            if (!writable)
                return ProcessingResult.success(LogStatus.INFO, "Task file logging is not active, the record was not written.", false);
            if (!accepted)
                return ProcessingResult.success(LogStatus.INFO, "The task writer limit was reached, the record was not written.", false);

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Task performance record was written.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording task performance.", e);
        }
    }

    public ProcessingResult<Boolean> recordTaskPerformance(
        String taskSlug,
        String message
    ) {
        return recordTaskPerformance(taskSlug, LogStatus.INFO, message);
    }

    // writes the finish marker with the caller-supplied status, flushes both
    // file kinds for the slug, and keeps the writers open for slug reuse
    public ProcessingResult<Boolean> taskFinished(
        TaskLogTaskContext context,
        TaskLogFinishStatus status
    ) {
        try {
            if (!validateTaskContext(context))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");
            if (status == null)
                return ProcessingResult.error(LogStatus.ERROR, "Variable [status] is null.");

            String slug = resolveTaskSlug(context);
            if (slug == null)
                return ProcessingResult.success(LogStatus.INFO, "Task slug is invalid, the finish marker was not written.", false);

            long toggleHours = fetchToggleTimeHours();
            boolean writable = false;
            boolean accepted = false;

            synchronized (TASK_LOG_LOCK) {
                writable = isWritableLocked();
                if (writable) {
                    TaskLogWriters taskWriters = fetchOrCreateWritersLocked(slug);
                    if (taskWriters != null) {
                        TaskLogRunState runState = fetchOrCreateRunStateLocked(slug);
                        int seq = runState.seq > 0 ? runState.seq : context.getSeq();
                        String markerTaskId = runState.openTaskId != null ? runState.openTaskId : fetchMarkerTaskId(context, slug);

                        accepted = appendTaskRecordLocked(
                            taskWriters,
                            TaskFileKind.LOG_FILE,
                            LogStatus.INFO,
                            buildTaskRunMarker("finished", markerTaskId, seq, "status=" + status.name()),
                            toggleHours
                        );

                        runState.runOpen = false;
                        runState.openTaskId = null;

                        flushTaskWritersLocked(taskWriters);
                    }
                }
            }

            emitDeferredFailure();

            if (!writable)
                return ProcessingResult.success(LogStatus.INFO, "Task file logging is not active, the finish marker was not written.", false);
            if (!accepted)
                return ProcessingResult.success(LogStatus.INFO, "The task writer limit was reached, the finish marker was not written.", false);

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Task run was finished with status [" + status.name() + "].", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while finishing task log session.", e);
        }
    }

    // optional early close: an open run is bracketed with the abandoned
    // marker first, then both writers are flushed and closed and removed from
    // the registry; the per-slug seq counter survives for later reuse
    public ProcessingResult<Boolean> taskClosed(
        String taskSlug
    ) {
        try {
            if (taskSlug == null || taskSlug.isEmpty())
                return ProcessingResult.success(LogStatus.INFO, "Task slug is invalid, the task writers were not closed.", false);

            String slug = LogSessionDirectoryNaming.sanitizeSlug(taskSlug, TASK_SLUG_FALLBACK);
            long toggleHours = fetchToggleTimeHours();
            boolean activeSession = false;

            synchronized (TASK_LOG_LOCK) {
                activeSession = this.active;
                if (activeSession) {
                    TaskLogRunState runState = this.runs.get(slug);
                    TaskLogWriters taskWriters = this.writers.get(slug);

                    if (runState != null && runState.runOpen && taskWriters != null) {
                        try {
                            BufferedWriter logWriter = taskWriters.logWriter;
                            if (logWriter != null) {
                                logWriter.write(buildLogLine(LogStatus.INFO, buildTaskRunMarker("abandoned", runState.openTaskId, runState.seq, "status=UNFINISHED"), toggleHours));
                                logWriter.newLine();
                            }
                        }
                        catch (Exception e) {
                            reportFailure(e);
                        }

                        runState.runOpen = false;
                        runState.openTaskId = null;
                    }

                    if (taskWriters != null) {
                        closeTaskWritersLocked(taskWriters);
                        this.writers.remove(slug);
                    }
                }
            }

            emitDeferredFailure();

            if (!activeSession)
                return ProcessingResult.success(LogStatus.INFO, "Task file logging is not active, the task writers were not closed.", false);

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Task writers were closed.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while closing task writers.", e);
        }
    }

    // WRITE (all methods below run under TASK_LOG_LOCK; none of them may
    // construct a ProcessingResult — see class comment, T-0002 rule)
    private boolean isWritableLocked() {
        FileLoggingModule currentModule = this.module;

        return this.active
            && this.tasksDirectory != null
            && currentModule != null
            && currentModule.FILE_LOGGING_ENABLED
            && currentModule.FILE_LOGGING_TASK_LOGS_ENABLED;
    }

    private TaskLogWriters fetchOrCreateWritersLocked(
        String slug
    ) {
        TaskLogWriters taskWriters = this.writers.get(slug);
        if (taskWriters != null)
            return taskWriters;

        // critic N3 guard: writers stay open after taskFinished for slug
        // reuse, so the registry is capped; the excess task degrades to the
        // shared session files only instead of growing unboundedly
        if (this.writers.size() >= MAX_OPEN_TASK_WRITERS)
            return null;

        taskWriters = new TaskLogWriters();
        taskWriters.slug = slug;
        this.writers.put(slug, taskWriters);

        return taskWriters;
    }

    private TaskLogRunState fetchOrCreateRunStateLocked(
        String slug
    ) {
        TaskLogRunState runState = this.runs.get(slug);
        if (runState != null)
            return runState;

        runState = new TaskLogRunState();
        this.runs.put(slug, runState);

        return runState;
    }

    // returns true when the record was accepted for writing; file-level
    // failures are deferred-reported and still count as accepted because the
    // API contract is best-effort and never throws
    private boolean appendTaskRecordLocked(
        TaskLogWriters taskWriters,
        TaskFileKind fileKind,
        LogStatus level,
        String message,
        long toggleHours
    ) {
        try {
            BufferedWriter writer = fetchWriterLocked(taskWriters, fileKind);
            if (writer == null)
                return false;

            writer.write(buildLogLine(level, message, toggleHours));
            writer.newLine();

            this.unflushedWrites++;
            if (this.unflushedWrites >= FLUSH_EVERY_LINES || requiresImmediateFlush(level))
                flushAllWritersLocked();

            return true;
        }
        catch (Exception e) {
            reportFailure(e);
            return true;
        }
    }

    private BufferedWriter fetchWriterLocked(
        TaskLogWriters taskWriters,
        TaskFileKind fileKind
    ) throws IOException {
        if (fileKind == TaskFileKind.PERF_FILE) {
            if (taskWriters.perfWriter == null)
                taskWriters.perfWriter = Files.newBufferedWriter(
                    this.tasksDirectory.resolve(taskWriters.slug + fileKind.fileSuffix),
                    StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND
                );

            return taskWriters.perfWriter;
        }

        if (taskWriters.logWriter == null)
            taskWriters.logWriter = Files.newBufferedWriter(
                this.tasksDirectory.resolve(taskWriters.slug + fileKind.fileSuffix),
                StandardCharsets.UTF_8,
                StandardOpenOption.CREATE,
                StandardOpenOption.APPEND
            );

        return taskWriters.logWriter;
    }

    private void flushTaskWritersLocked(
        TaskLogWriters taskWriters
    ) {
        flushWriterLocked(taskWriters.logWriter);
        flushWriterLocked(taskWriters.perfWriter);
        this.unflushedWrites = 0;
    }

    private void flushAllWritersLocked() {
        Iterator<TaskLogWriters> iterator = this.writers.values().iterator();
        while (iterator.hasNext()) {
            TaskLogWriters taskWriters = iterator.next();
            flushWriterLocked(taskWriters.logWriter);
            flushWriterLocked(taskWriters.perfWriter);
        }

        this.unflushedWrites = 0;
    }

    private void flushWriterLocked(
        BufferedWriter writer
    ) {
        if (writer == null)
            return;

        try {
            writer.flush();
        }
        catch (Exception e) {
            reportFailure(e);
        }
    }

    private void closeAllWritersLocked() {
        Iterator<TaskLogWriters> iterator = this.writers.values().iterator();
        while (iterator.hasNext())
            closeTaskWritersLocked(iterator.next());
    }

    private void closeTaskWritersLocked(
        TaskLogWriters taskWriters
    ) {
        closeWriterLocked(taskWriters.logWriter);
        taskWriters.logWriter = null;
        closeWriterLocked(taskWriters.perfWriter);
        taskWriters.perfWriter = null;
    }

    private void closeWriterLocked(
        BufferedWriter writer
    ) {
        if (writer == null)
            return;

        try {
            writer.close();
        }
        catch (Exception e) {
            reportFailure(e);
        }
    }

    private boolean requiresImmediateFlush(
        LogStatus level
    ) {
        if (level == null)
            return false;

        switch (level) {
            case CORE:
            case ERROR:
            case EXCEPTION:
            case SECURITY:  return true;
            default:        return false;
        }
    }

    private void markUnfinishedRunsLocked(
        long toggleHours
    ) {
        Iterator<Map.Entry<String, TaskLogRunState>> iterator = this.runs.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<String, TaskLogRunState> entry = iterator.next();
            TaskLogRunState runState = entry.getValue();
            if (runState == null || !runState.runOpen)
                continue;

            TaskLogWriters taskWriters = this.writers.get(entry.getKey());
            if (taskWriters != null && taskWriters.logWriter != null) {
                try {
                    taskWriters.logWriter.write(buildLogLine(
                        LogStatus.INFO,
                        buildTaskRunMarker("abandoned", runState.openTaskId, runState.seq, "status=UNFINISHED"),
                        toggleHours
                    ));
                    taskWriters.logWriter.newLine();
                }
                catch (Exception e) {
                    reportFailure(e);
                }
            }

            runState.runOpen = false;
            runState.openTaskId = null;
        }
    }

    // TOOLS
    private String resolveTaskSlug(
        TaskLogTaskContext context
    ) {
        String slugSource = context.getTaskSlug();
        if (slugSource == null || slugSource.isEmpty())
            slugSource = context.getTaskId();

        if (slugSource == null || slugSource.isEmpty())
            return null;

        return LogSessionDirectoryNaming.sanitizeSlug(slugSource, TASK_SLUG_FALLBACK);
    }

    private String fetchMarkerTaskId(
        TaskLogTaskContext context,
        String slug
    ) {
        if (context.getTaskId() != null && !context.getTaskId().isEmpty())
            return context.getTaskId();

        return slug;
    }

    // marker grammar: [task-run <taskId> #<seq> <event> <ISO-8601> status=<STATUS>]
    // written as the message part of a standard log line so audit parsing and
    // the shared line format stay uniform; #<seq> is the controller-owned
    // per-slug run counter
    private String buildTaskRunMarker(
        String event,
        String taskId,
        int seq,
        String statusSuffix
    ) {
        StringBuilder marker = new StringBuilder("[task-run ");
        marker.append(taskId).append(" #").append(seq).append(' ').append(event).append(' ');
        marker.append(TASK_MARKER_TIMESTAMP_FORMATTER.format(ZonedDateTime.now()));

        if (statusSuffix != null && !statusSuffix.isEmpty())
            marker.append(' ').append(statusSuffix);

        return marker.append(']').toString();
    }

    // same header as ProcessingResult.logBuilder: [yyyy-MM-dd] [HH:mm:ss.SSS]
    // with DEBUGGING_MODULE_TOGGLE_TIME_HOURS subtracted, colored level
    // prefix, then ANSI-stripped so the file line matches FileLogSink output
    private String buildLogLine(
        LogStatus level,
        String message,
        long toggleHours
    ) {
        ZonedDateTime timestamp = ZonedDateTime.now().minusHours(toggleHours);
        String line = LogLineLayout.header(
            timestamp.format(TASK_LOG_DATE_FORMATTER),
            timestamp.format(TASK_LOG_TIME_FORMATTER),
            fetchColoredPrefix(level)
        ) + message;

        // ANSI strip first, then the same tab expansion the console
        // line gets — the task-log file keeps identical columns in
        // any viewer
        return LogLineLayout.expandTabs(
            FileLogSinkModule.ANSI_COLOR_PATTERN.matcher(line).replaceAll("")
        );
    }

    private String fetchColoredPrefix(
        LogStatus status
    ) {
        if (status == null)
            return GREEN + "[INFO]     " + RESET;

        switch (status) {
            case CORE:      return BOLD_CYAN + "[CORE]     " + RESET;
            case MESSAGE:   return CYAN     + "[MESSAGE]  " + RESET;
            case SECURITY:  return ORANGE   + "[SECURITY] " + RESET;
            case WARNING:   return YELLOW   + "[WARNING]  " + RESET;
            case ERROR:     return RED      + "[ERROR]    " + RESET;
            case EXCEPTION: return BOLD_RED + "[EXCEPTION]" + RESET;
            default:        return GREEN    + "[INFO]     " + RESET;
        }
    }

    private long fetchToggleTimeHours() {
        try {
            DebuggingModule debuggingModule = ModuleManager.getDebuggingModule();
            if (debuggingModule == null)
                return 0;

            return debuggingModule.TOGGLE_TIME_HOURS;
        }
        catch (Exception e) {
            return 0;
        }
    }

    private void reportFailure(
        Exception exception
    ) {
        // caller holds TASK_LOG_LOCK; the console warning is deferred and
        // emitted by emitDeferredFailure after the lock is released because
        // printing can transitively reach OUTPUT_LOCK or CAPTURE_LOCK (ABBA)
        if (this.failureWasReported)
            return;

        this.failureWasReported = true;
        this.deferredFailureException = exception;
    }

    private void emitDeferredFailure() {
        Exception failureException = null;

        synchronized (TASK_LOG_LOCK) {
            failureException = this.deferredFailureException;
            this.deferredFailureException = null;
        }

        if (failureException == null)
            return;

        // the report is queued and printed by LogOutput's dedicated reporter
        // thread: callers may still hold OUTPUT_LOCK or another reachable
        // lock, and a direct console write could join a lock-ordering cycle
        LogOutputModule.getInstance().printStreamFailure("Task file logging failure: " + failureException.getClass().getSimpleName() + ": " + failureException.getMessage());
    }

    // INTERNAL TYPES
    private enum TaskFileKind {
        LOG_FILE(".log"),
        PERF_FILE(".perf.log");

        private final String fileSuffix;

        TaskFileKind(
            String fileSuffix
        ) {
            this.fileSuffix = fileSuffix;
        }
    }

    private static class TaskLogWriters {
        private String slug;
        private BufferedWriter logWriter;
        private BufferedWriter perfWriter;
    }

    private static class TaskLogRunState {
        private int seq;
        private String openTaskId;
        private boolean runOpen;
    }
}
