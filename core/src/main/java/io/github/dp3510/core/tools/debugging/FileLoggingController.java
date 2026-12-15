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
import java.time.format.DateTimeFormatter;
import java.util.Iterator;
// mvn
// own
import io.github.dp3510.core.configs.FileLoggingConfigurations;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class FileLoggingController implements AutoCloseable {

    private static final String RUN_FOLDER_NAME = "current-run";
    private static final String LEGACY_RUN_FOLDER_NAME = "<run>";
    private static final DateTimeFormatter RUN_DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy.MM.dd");
    private static final Object LIFECYCLE_LOCK = new Object();

    private volatile static FileLoggingController ACTIVE_CONTROLLER;
    private volatile static Thread SHUTDOWN_HOOK;

    private volatile FileLoggingConfigurations configurations;

    private Path runDirectory;
    private String runStartDate;
    private FileLogSink fileLogSink;
    private TerminalSessionCaptureController terminalSessionCaptureController;
    private boolean running;

    public FileLoggingController(
        FileLoggingConfigurations configurations
    ) {
        this.configurations = configurations;
        this.running = false;
    }

    public Path getRunDirectory() { return this.runDirectory; }
    public boolean isRunning() { return this.running; }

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

    public void updateConfigurations(
        FileLoggingConfigurations configurations
    ) {
        if (configurations == null)
            return;

        this.configurations = configurations;

        FileLogSink currentFileLogSink = fileLogSink;
        if (currentFileLogSink != null)
            currentFileLogSink.setConfigurations(configurations);
    }

    public ProcessingResult<Boolean> startWithResult() {
        synchronized (LIFECYCLE_LOCK) {
            try {
                if (configurations == null)
                    return ProcessingResult.error(LogStatus.ERROR, "Cannot start file logging because the FILE_LOGGING_CONFIGURATIONS module is null.");
                if (!configurations.FILE_LOGGING_ENABLED)
                    return ProcessingResult.success(LogStatus.INFO, "File logging is disabled.", false);
                if (running)
                    return ProcessingResult.success(LogStatus.INFO, "File logging is already active.", true);

                Path baseDirectory = Paths.get(configurations.FILE_LOGGING_BASE_DIRECTORY);
                Files.createDirectories(baseDirectory);

                recoverInterruptedRuns(baseDirectory);

                runStartDate = RUN_DATE_FORMATTER.format(ZonedDateTime.now());
                runDirectory = fetchUniquePath(baseDirectory, RUN_FOLDER_NAME);
                Files.createDirectories(runDirectory);

                fileLogSink = new FileLogSink(runDirectory, configurations);
                LogOutput.setFileSink(fileLogSink);

                running = true;
                ACTIVE_CONTROLLER = this;
                ensureShutdownHook();

                // terminal session capture is best-effort: a capture failure logs
                // an error but must never fail file logging itself
                if (configurations.FILE_LOGGING_TERMINAL_CAPTURE) {
                    terminalSessionCaptureController = new TerminalSessionCaptureController();

                    ProcessingResult<Boolean> captureStartResult = terminalSessionCaptureController.start(runDirectory, configurations.FILE_LOGGING_TERMINAL_SESSION_FILE_NAME);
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

    public ProcessingResult<Boolean> stopWithResult() {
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
        DirectoryStream<Path> stream = Files.newDirectoryStream(baseDirectory);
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
                Path recoveredDirectory = fetchUniqueArchivedPath(baseDirectory, startDate, true);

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
        return isRunDirectoryName(directoryName, RUN_FOLDER_NAME)
            || isRunDirectoryName(directoryName, LEGACY_RUN_FOLDER_NAME);
    }

    private boolean isRunDirectoryName(
        String directoryName,
        String folderName
    ) {
        if (directoryName == null)
            return false;
        if (folderName.equals(directoryName))
            return true;

        String collisionPrefix = folderName + "-";
        if (!directoryName.startsWith(collisionPrefix))
            return false;

        String collisionIndex = directoryName.substring(collisionPrefix.length());
        return isActiveRunCollisionIndex(collisionIndex);
    }

    private boolean isActiveRunCollisionIndex(
        String collisionIndex
    ) {
        if (!containsOnlyDigits(collisionIndex))
            return false;
        if (collisionIndex.length() > 1 && collisionIndex.startsWith("0"))
            return false;

        try {
            return Integer.parseInt(collisionIndex) >= 2;
        }
        catch (NumberFormatException e) {
            return false;
        }
    }

    private boolean containsOnlyDigits(
        String value
    ) {
        if (value == null || value.isEmpty())
            return false;

        for (int i = 0; i < value.length(); i++) {
            if (value.charAt(i) < '0' || value.charAt(i) > '9')
                return false;
        }

        return true;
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
            return RUN_DATE_FORMATTER.format(ZonedDateTime.now());

        return RUN_DATE_FORMATTER.format(ZonedDateTime.ofInstant(startTime.toInstant(), ZoneId.systemDefault()));
    }

    private Path fetchUniqueArchivedPath(
        Path baseDirectory,
        String startDate,
        boolean interrupted
    ) throws IOException {
        int runIndex = fetchNextRunIndex(baseDirectory, startDate);
        String abnormalPrefix = interrupted ? "!" : "";
        Path candidate = baseDirectory.resolve(abnormalPrefix + startDate + "-" + formatRunIndex(runIndex));

        while (Files.exists(candidate)) {
            runIndex++;
            candidate = baseDirectory.resolve(abnormalPrefix + startDate + "-" + formatRunIndex(runIndex));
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

        if (indexString == null || indexString.length() < 2 || !containsOnlyDigits(indexString))
            return 0;

        try {
            int archivedRunIndex = Integer.parseInt(indexString);
            if (archivedRunIndex < 1 || !formatRunIndex(archivedRunIndex).equals(indexString))
                return 0;

            return archivedRunIndex;
        }
        catch (NumberFormatException e) {
            return 0;
        }
    }

    private String formatRunIndex(
        int runIndex
    ) {
        if (runIndex < 10)
            return "0" + runIndex;

        return Integer.toString(runIndex);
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

    private void ensureShutdownHook() {
        if (SHUTDOWN_HOOK != null)
            return;

        SHUTDOWN_HOOK = new Thread(new Runnable() {
            @Override
            public void run() {
                FileLoggingController activeController = ACTIVE_CONTROLLER;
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
                LogOutput.printStreamFailure("File logging shutdown failure: " + e.getClass().getSimpleName() + ": " + e.getMessage());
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

        if (fileLogSink != null) {
            LogOutput.clearFileSink(fileLogSink);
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
            startDate = RUN_DATE_FORMATTER.format(ZonedDateTime.now());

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
            if (fileLogSink != null) {
                LogOutput.clearFileSink(fileLogSink);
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
