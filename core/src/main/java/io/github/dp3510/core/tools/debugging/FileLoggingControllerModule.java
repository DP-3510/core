package io.github.dp3510.core.tools.debugging;
// java
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Iterator;
// mvn
// own
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.modules.MainModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.interfaces.lifecycle.LxStartableInt;
import io.github.dp3510.core.interfaces.lifecycle.LxStoppableInt;

public class FileLoggingControllerModule implements LxStartableInt, LxStoppableInt, AutoCloseable {

    private static final Object LIFECYCLE_LOCK = new Object();

    private volatile static FileLoggingControllerModule ACTIVE_CONTROLLER;
    private volatile static Thread SHUTDOWN_HOOK;

    private volatile FileLoggingModule module;

    private Path runDirectory;
    private String runStartDate;
    private AsyncFileLogSinkModule fileLogSink;
    private TerminalSessionCaptureControllerModule terminalSessionCaptureController;
    private TaskLogSessionControllerModule taskLogSessionController;
    private boolean running;

    public FileLoggingControllerModule(
        FileLoggingModule module
    ) {
        this.module = module;
        this.running = false;

        // constructed eagerly so the accessor is stable for engine consumers;
        // start/stop lifecycle wiring inside start()/stopInternal() is LOG-05
        this.taskLogSessionController = new TaskLogSessionControllerModule();
        this.taskLogSessionController.setModule(module);
    }

    public Path getRunDirectory() { return this.runDirectory; }
    public boolean isRunning() { return this.running; }
    public TaskLogSessionControllerModule getTaskLogSessionController() { return this.taskLogSessionController; }

    public ProcessingResult<Boolean> recordTerminalSessionInput(
        String input,
        String inputKind
    ) {
        try {
            if (!this.running || this.terminalSessionCaptureController == null)
                return ProcessingResult.success(LogStatus.INFO, "Terminal session capture is not active.", false);

            return this.terminalSessionCaptureController.recordUserInput(input, inputKind);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording terminal session input.", e);
        }
    }

    public ProcessingResult<Boolean> recordTerminalSessionEntry(
        String entry
    ) {
        try {
            if (entry == null || entry.isEmpty())
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            if (!this.running || this.terminalSessionCaptureController == null)
                return ProcessingResult.success(LogStatus.INFO, "Terminal session capture is not active.", false);

            return this.terminalSessionCaptureController.recordSessionEntry(entry);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording terminal session entry.", e);
        }
    }

    public void updateModule(
        FileLoggingModule module
    ) {
        if (module == null)
            return;

        this.module = module;

        AsyncFileLogSinkModule currentFileLogSink = fileLogSink;
        if (currentFileLogSink != null)
            currentFileLogSink.setModule(module);

        if (taskLogSessionController != null)
            taskLogSessionController.setModule(module);
    }

    public ProcessingResult<Boolean> start() {
        synchronized (LIFECYCLE_LOCK) {
            try {
                if (module == null)
                    return ProcessingResult.error(LogStatus.ERROR, "Cannot start file logging because the FILE_LOGGING_MODULE module is null.");
                if (!module.FILE_LOGGING_ENABLED)
                    return ProcessingResult.success(LogStatus.INFO, "File logging is disabled.", false);
                if (running)
                    return ProcessingResult.success(LogStatus.INFO, "File logging is already active.", true);

                // a programmatically built module can bypass the builder's
                // validation; refuse to create a literal "not-set" directory
                // in the process working directory (audit B5)
                String baseDirectoryName = module.FILE_LOGGING_BASE_DIRECTORY;
                if (baseDirectoryName == null ||
                    baseDirectoryName.isEmpty() ||
                    "not-set".equals(baseDirectoryName))
                    return ProcessingResult.error(LogStatus.ERROR, "Cannot start file logging because [FILE_LOGGING_BASE_DIRECTORY] is not configured while file logging is enabled.");

                Path baseDirectory = Paths.get(baseDirectoryName);
                Files.createDirectories(baseDirectory);

                recoverInterruptedRuns(baseDirectory);

                // level 1: one app-session directory per application run,
                // named <app-slug>-<yyyy.MM.dd-HHmmss> and never renamed
                Path appSessionDirectory = fetchUniquePath(
                    baseDirectory,
                    LogSessionDirectoryNaming.formatAppSessionDirectoryName(fetchAppName(), ZonedDateTime.now())
                );
                Files.createDirectories(appSessionDirectory);

                // level 2: the in-progress date-session keeps the current-run
                // name and lifecycle; FileLogSink and the terminal session
                // capture only ever see this directory
                runStartDate = LogSessionDirectoryNaming.DATE_SESSION_DATE_FORMATTER.format(ZonedDateTime.now());
                runDirectory = fetchUniquePath(appSessionDirectory, LogSessionDirectoryNaming.ACTIVE_RUN_FOLDER_NAME);
                Files.createDirectories(runDirectory);

                Path tasksDirectory = createTasksDirectory(runDirectory);

                // the async wrapper keeps the blocking file I/O off the
                // OUTPUT_LOCK producers; close() drains the queue before the
                // run directory is renamed for finish
                fileLogSink = new AsyncFileLogSinkModule(new FileLogSinkModule(runDirectory, module));
                LogOutputModule.getInstance().setFileSink(fileLogSink);

                running = true;
                ACTIVE_CONTROLLER = this;
                ensureShutdownHook();

                // task file logging is best-effort like the terminal session
                // capture: a task-log start failure logs an error but must
                // never fail file logging itself
                startTaskLogSessionController(tasksDirectory);

                // terminal session capture is best-effort: a capture failure logs
                // an error but must never fail file logging itself
                if (module.FILE_LOGGING_TERMINAL_CAPTURE) {
                    terminalSessionCaptureController = new TerminalSessionCaptureControllerModule();

                    ProcessingResult<Boolean> captureStartResult = terminalSessionCaptureController.start(runDirectory, module.FILE_LOGGING_TERMINAL_SESSION_FILE_NAME);
                    if (!captureStartResult.getSuccess())
                        ProcessingResult.error(LogStatus.ERROR, "Cannot start terminal session capture, file logging continues without session capture.");
                }

                return ProcessingResult.success(LogStatus.MESSAGE, "File logging was started in directory [" + runDirectory.toString() + "].", true);
            }
            catch (Exception e) {
                closePartiallyStartedResources();
                return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while starting file logging.", e);
            }
        }
    }

    public ProcessingResult<Boolean> stop() {
        synchronized (LIFECYCLE_LOCK) {
            try {
                if (!running)
                    return ProcessingResult.success(LogStatus.INFO, "File logging is not active.", false);

                stopInternal();

                return ProcessingResult.success(LogStatus.MESSAGE, "File logging was stopped successfully.", true);
            }
            catch (Exception e) {
                return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while stopping file logging.", e);
            }
        }
    }

    private void recoverInterruptedRuns(
        Path baseDirectory
    ) throws IOException {
        // two levels deep: every level-1 app-session directory is scanned for
        // in-progress date-session children (current-run/current-run-N and the
        // legacy <run> names); flat-layout runs directly under the base
        // directory are intentionally not recovered
        DirectoryStream<Path> stream = Files.newDirectoryStream(baseDirectory);
        try {
            Iterator<Path> iterator = stream.iterator();
            while (iterator.hasNext()) {
                Path appSessionDirectory = iterator.next();
                if (!Files.isDirectory(appSessionDirectory))
                    continue;

                String appSessionName = appSessionDirectory.getFileName().toString();
                if (!LogSessionDirectoryNaming.isAppSessionDirectoryName(appSessionName))
                    continue;

                recoverInterruptedRunsInAppSession(appSessionDirectory);
            }
        }
        finally {
            stream.close();
        }
    }

    private void recoverInterruptedRunsInAppSession(
        Path appSessionDirectory
    ) throws IOException {
        DirectoryStream<Path> stream = Files.newDirectoryStream(appSessionDirectory);
        try {
            Iterator<Path> iterator = stream.iterator();
            while (iterator.hasNext()) {
                Path interruptedRunDirectory = iterator.next();
                if (!Files.isDirectory(interruptedRunDirectory))
                    continue;

                String directoryName = interruptedRunDirectory.getFileName().toString();
                if (!isActiveRunDirectoryName(directoryName))
                    continue;

                String startDate = fetchInterruptedRunStartDate(interruptedRunDirectory);
                Path recoveredDirectory = fetchUniqueArchivedPath(appSessionDirectory, startDate, true);

                Files.move(interruptedRunDirectory, recoveredDirectory);
            }
        }
        finally {
            stream.close();
        }
    }

    private boolean isActiveRunDirectoryName(
        String directoryName
    ) {
        // legacy <run> and <run>-N directories are recognized as well so that
        // pre-rename interrupted runs are recovered instead of orphaned
        return LogSessionDirectoryNaming.isActiveDateSessionName(directoryName);
    }

    private String fetchInterruptedRunStartDate(
        Path interruptedRunDirectory
    ) {
        FileTime startTime = null;

        try {
            BasicFileAttributes attributes = Files.readAttributes(interruptedRunDirectory, BasicFileAttributes.class);
            startTime = attributes.creationTime();
            if (startTime == null || startTime.toMillis() == 0)
                startTime = attributes.lastModifiedTime();
        }
        catch (Exception ignored) {

        }

        if (startTime == null) {
            try {
                startTime = Files.getLastModifiedTime(interruptedRunDirectory);
            }
            catch (Exception ignored) {

            }
        }

        if (startTime == null)
            return LogSessionDirectoryNaming.DATE_SESSION_DATE_FORMATTER.format(ZonedDateTime.now());

        return LogSessionDirectoryNaming.DATE_SESSION_DATE_FORMATTER.format(ZonedDateTime.ofInstant(startTime.toInstant(), ZoneId.systemDefault()));
    }

    private Path fetchUniqueArchivedPath(
        Path baseDirectory,
        String startDate,
        boolean interrupted
    ) throws IOException {
        int runIndex = fetchNextRunIndex(baseDirectory, startDate);
        Path candidate = baseDirectory.resolve(LogSessionDirectoryNaming.formatArchivedDateSessionName(startDate, runIndex, interrupted));

        while (Files.exists(candidate)) {
            runIndex++;
            candidate = baseDirectory.resolve(LogSessionDirectoryNaming.formatArchivedDateSessionName(startDate, runIndex, interrupted));
        }

        return candidate;
    }

    private int fetchNextRunIndex(
        Path baseDirectory,
        String startDate
    ) throws IOException {
        int nextRunIndex = 1;
        DirectoryStream<Path> stream = Files.newDirectoryStream(baseDirectory);

        try {
            Iterator<Path> iterator = stream.iterator();
            while (iterator.hasNext()) {
                Path path = iterator.next();
                String directoryName = path.getFileName().toString();
                int archivedRunIndex = fetchArchivedRunIndex(directoryName, startDate);

                if (archivedRunIndex >= nextRunIndex && archivedRunIndex < Integer.MAX_VALUE)
                    nextRunIndex = archivedRunIndex + 1;
            }
        }
        finally {
            stream.close();
        }

        return nextRunIndex;
    }

    private int fetchArchivedRunIndex(
        String directoryName,
        String startDate
    ) {
        if (directoryName == null)
            return 0;

        String indexString = null;
        String normalPrefix = startDate + "-";
        String abnormalPrefix = "!" + startDate + "-";

        if (directoryName.startsWith(normalPrefix))
            indexString = directoryName.substring(normalPrefix.length());
        else if (directoryName.startsWith(abnormalPrefix))
            indexString = directoryName.substring(abnormalPrefix.length());

        if (indexString == null)
            return 0;

        return LogSessionDirectoryNaming.parseCanonicalArchivedIndex(indexString);
    }

    private Path fetchUniquePath(
        Path baseDirectory,
        String directoryName
    ) {
        Path candidate = baseDirectory.resolve(directoryName);
        int index = 2;

        while (Files.exists(candidate)) {
            candidate = baseDirectory.resolve(directoryName + "-" + index);
            index++;
        }

        return candidate;
    }

    private String fetchAppName() {
        try {
            MainModule mainModule = ModuleManager.getMainModule();
            if (mainModule == null)
                return null;

            return mainModule.APP_NAME;
        }
        catch (Exception e) {
            return null;
        }
    }

    // best-effort: the tasks directory is created eagerly so the
    // FILE_LOGGING_TASK_LOGS_ENABLED semantics are observable immediately;
    // a creation failure degrades task logging gracefully and never fails
    // file logging itself. returns the resolved tasks directory, or null
    // when task logging is disabled or the directory could not be created
    private Path createTasksDirectory(
        Path runDirectory
    ) {
        try {
            if (!module.FILE_LOGGING_TASK_LOGS_ENABLED) {
                ProcessingResult.success(LogStatus.INFO, "Task file logging is disabled, the tasks directory was not created.", true);
                return null;
            }

            String tasksDirectoryName = module.FILE_LOGGING_TASKS_DIRECTORY_NAME;
            if (tasksDirectoryName == null || tasksDirectoryName.isEmpty())
                tasksDirectoryName = "tasks";

            Path tasksDirectory = runDirectory.resolve(tasksDirectoryName);
            Files.createDirectories(tasksDirectory);

            return tasksDirectory;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.WARNING, "Cannot create the task logs directory, task logging degrades gracefully.", e);
            return null;
        }
    }

    // best-effort: the task-log session controller starts only when the
    // tasks directory exists (enabled flag + successful creation); the
    // disabled flag and a missing directory were already reported by
    // createTasksDirectory, so the skip is silent here. a controller start
    // failure logs an error but must never fail file logging itself
    private void startTaskLogSessionController(
        Path tasksDirectory
    ) {
        try {
            if (taskLogSessionController == null || tasksDirectory == null)
                return;

            ProcessingResult<Boolean> taskLogStartResult = taskLogSessionController.start(tasksDirectory);
            // a refused start (error WARNING with data=false) already reported
            // itself inside the controller; only unexpected failures without
            // the false payload get the caller-side escalation line, so the
            // failure stays single-report
            if (!taskLogStartResult.getSuccess()
                && !Boolean.FALSE.equals(taskLogStartResult.getData()))
                ProcessingResult.error(LogStatus.ERROR, "Cannot start task file logging, file logging continues without task logs.");
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.WARNING, "Exception while starting task file logging, file logging continues without task logs.", e);
        }
    }

    private void ensureShutdownHook() {
        if (SHUTDOWN_HOOK != null)
            return;

        SHUTDOWN_HOOK = new Thread(new Runnable() {
            @Override
            public void run() {
                FileLoggingControllerModule activeController = ACTIVE_CONTROLLER;
                if (activeController != null)
                    activeController.finishFromShutdownHook();
            }
        }, "file-logging-shutdown-hook");

        Runtime.getRuntime().addShutdownHook(SHUTDOWN_HOOK);
    }

    private void finishFromShutdownHook() {
        synchronized (LIFECYCLE_LOCK) {
            try {
                if (running)
                    stopInternal();
            }
            catch (Exception e) {
                LogOutputModule.getInstance().printStreamFailure("File logging shutdown failure: " + e.getClass().getSimpleName() + ": " + e.getMessage());
            }
        }
    }

    private void stopInternal() throws IOException {
        running = false;

        if (ACTIVE_CONTROLLER == this)
            ACTIVE_CONTROLLER = null;

        // capture must stop BEFORE the sink close and the run directory rename:
        // the session writer has to be flushed and closed while current-run still exists
        if (terminalSessionCaptureController != null) {
            ProcessingResult<Boolean> captureStopResult = terminalSessionCaptureController.stop();
            if (!captureStopResult.getSuccess())
                ProcessingResult.error(LogStatus.ERROR, "Cannot stop terminal session capture cleanly, continuing file logging shutdown.");

            terminalSessionCaptureController = null;
        }

        // task log writers must be flushed and closed BEFORE the sink close
        // and the run directory rename, right after the session capture
        // stops; a task-log stop failure never blocks file logging shutdown.
        // the controller instance is kept (not nulled) so the accessor stays
        // stable for engine consumers and a controller restart can reuse it
        if (taskLogSessionController != null) {
            ProcessingResult<Boolean> taskLogStopResult = taskLogSessionController.stop();
            if (!taskLogStopResult.getSuccess())
                ProcessingResult.error(LogStatus.ERROR, "Cannot stop task file logging cleanly, continuing file logging shutdown.");
        }

        if (fileLogSink != null) {
            LogOutputModule.getInstance().clearFileSink(fileLogSink);
            fileLogSink.close();
            fileLogSink = null;
        }

        renameRunDirectoryForFinish();
    }

    private void renameRunDirectoryForFinish() throws IOException {
        if (runDirectory == null || !Files.exists(runDirectory))
            return;

        String directoryName = runDirectory.getFileName().toString();
        if (!isActiveRunDirectoryName(directoryName))
            return;

        String startDate = runStartDate;
        if (startDate == null)
            startDate = LogSessionDirectoryNaming.DATE_SESSION_DATE_FORMATTER.format(ZonedDateTime.now());

        Path finishedDirectory = fetchUniqueArchivedPath(runDirectory.getParent(), startDate, false);

        Files.move(runDirectory, finishedDirectory);
        runDirectory = finishedDirectory;
        runStartDate = null;
    }

    private void closePartiallyStartedResources() {
        try {
            if (terminalSessionCaptureController != null) {
                terminalSessionCaptureController.stop();
                terminalSessionCaptureController = null;
            }
        }
        catch (Exception ignored) {

        }

        try {
            if (taskLogSessionController != null)
                taskLogSessionController.stop();
        }
        catch (Exception ignored) {

        }

        try {
            if (fileLogSink != null) {
                LogOutputModule.getInstance().clearFileSink(fileLogSink);
                fileLogSink.close();
                fileLogSink = null;
            }
        }
        catch (Exception ignored) {

        }

        if (ACTIVE_CONTROLLER == this)
            ACTIVE_CONTROLLER = null;

        running = false;
    }

    @Override
    public void close() {
        finishFromShutdownHook();
    }
}
