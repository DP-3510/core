package core.tools.debugging;
// java
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Iterator;
// mvn
// own
import core.configs.FileLoggingConfigurations;
import core.tools.debugging.ProcessingResult.LogStatus;

public class FileLoggingController implements AutoCloseable {

    private static final String RUNNING_PREFIX = "running-";
    private static final String UNKNOWN_END_TIME = "unknown";
    private static final DateTimeFormatter RUN_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy.MM.dd-HH:mm:ss");
    private static final Object LIFECYCLE_LOCK = new Object();

    private volatile static FileLoggingController ACTIVE_CONTROLLER;
    private volatile static Thread SHUTDOWN_HOOK;

    private volatile FileLoggingConfigurations configurations;

    private Path runDirectory;
    private FileLogSink fileLogSink;
    private boolean running;

    public FileLoggingController(
        FileLoggingConfigurations configurations
    ) {
        this.configurations = configurations;
        this.running = false;
    }

    public Path getRunDirectory() { return this.runDirectory; }
    public boolean isRunning() { return this.running; }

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

                String startTime = RUN_TIME_FORMATTER.format(ZonedDateTime.now());
                runDirectory = fetchUniquePath(baseDirectory, RUNNING_PREFIX + startTime);
                Files.createDirectories(runDirectory);

                fileLogSink = new FileLogSink(runDirectory, configurations);
                LogOutput.setFileSink(fileLogSink);

                running = true;
                ACTIVE_CONTROLLER = this;
                ensureShutdownHook();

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
        DirectoryStream<Path> stream = Files.newDirectoryStream(baseDirectory, RUNNING_PREFIX + "*");
        try {
            Iterator<Path> iterator = stream.iterator();
            while (iterator.hasNext()) {
                Path interruptedRunDirectory = iterator.next();
                if (!Files.isDirectory(interruptedRunDirectory))
                    continue;

                String directoryName = interruptedRunDirectory.getFileName().toString();
                String startTime = directoryName.substring(RUNNING_PREFIX.length());
                String recoveredName = "!" + startTime + "-" + UNKNOWN_END_TIME;
                Path recoveredDirectory = fetchUniquePath(baseDirectory, recoveredName);

                Files.move(interruptedRunDirectory, recoveredDirectory);
            }
        }
        finally {
            stream.close();
        }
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
                System.err.println("File logging shutdown failure: " + e.getClass().getSimpleName() + ": " + e.getMessage());
            }
        }
    }

    private void stopInternal() throws IOException {
        running = false;

        if (ACTIVE_CONTROLLER == this)
            ACTIVE_CONTROLLER = null;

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
        if (!directoryName.startsWith(RUNNING_PREFIX))
            return;

        String startTime = directoryName.substring(RUNNING_PREFIX.length());
        String endTime = RUN_TIME_FORMATTER.format(ZonedDateTime.now());
        String finishedName = startTime + "-" + endTime;
        Path finishedDirectory = fetchUniquePath(runDirectory.getParent(), finishedName);

        Files.move(runDirectory, finishedDirectory);
        runDirectory = finishedDirectory;
    }

    private void closePartiallyStartedResources() {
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
