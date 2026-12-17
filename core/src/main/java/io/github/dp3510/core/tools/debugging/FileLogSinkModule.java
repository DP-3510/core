package io.github.dp3510.core.tools.debugging;
// java
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Locale;
import java.util.regex.Pattern;
// mvn
// own
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.interfaces.logging.LxLogSinkInt;

public class FileLogSinkModule implements LxLogSinkInt, AutoCloseable {

    public static final Pattern ANSI_COLOR_PATTERN = Pattern.compile("\u001B\\[[;\\d]*m");
    private static final int FLUSH_EVERY_LINES = 10;

    private final Path runDirectory;
    private volatile FileLoggingModule module;
    private final Map<String, BufferedWriter> writers;

    private boolean closed;
    private boolean failureWasReported;
    private int unflushedWrites;
    private Exception deferredFailureException;

    public FileLogSinkModule(
        Path runDirectory,
        FileLoggingModule module
    ) {
        this.runDirectory = runDirectory;
        this.module = module;
        this.writers = new HashMap<>();
        this.closed = false;
        this.failureWasReported = false;
        this.deferredFailureException = null;
    }


    public void setModule(
        FileLoggingModule module
    ) {
        if (module != null)
            this.module = module;
    }

    @Override
    public void print(
        String output,
        boolean errorStream
    ) {
        synchronized (this) {
            write(output, null);
        }

        emitDeferredFailure();
    }

    @Override
    public void print(
        String output,
        boolean errorStream,
        LogStatus logStatus
    ) {
        synchronized (this) {
            write(output, logStatus);
        }

        emitDeferredFailure();
    }

    @Override
    public void print(
        String output,
        boolean errorStream,
        LogStatus logStatus,
        LogEventCategory category
    ) {
        // ROUTINE events (and legacy callers that pass no category) keep the
        // pre-category path through the overridable 3-arg overload so
        // subclass delegates keep intercepting routine lines unchanged
        if (category == null || category == LogEventCategory.ROUTINE) {
            print(output, errorStream, logStatus);
            return;
        }

        synchronized (this) {
            writeCoreEvent(output);
        }

        emitDeferredFailure();
    }

    private void write(
        String output,
        LogStatus logStatus
    ) {
        FileLoggingModule currentModule = module;
        if (closed || output == null)
            return;
        if (currentModule == null || !currentModule.FILE_LOGGING_ENABLED)
            return;
        if (logStatus != null && !isEnabled(currentModule, logStatus))
            return;

        try {
            String strippedOutput = stripConsoleColors(output);
            String[] fileNames = fetchFileNames(currentModule, logStatus);

            // each file gets its own try so one failing target never loses the
            // line in the remaining files (MODE_MIXED writes up to two files)
            for (int i = 0; i < fileNames.length; i++) {
                if (fileNames[i] == null)
                    continue;

                writeToFile(fileNames[i], strippedOutput);
            }

            unflushedWrites++;
            if (unflushedWrites >= FLUSH_EVERY_LINES || requiresImmediateFlush(logStatus))
                flushWriters();
        }
        catch (Exception e) {
            reportFailure(e);
        }
    }

    // CORE-category events take the dedicated audit channel: gated only by
    // FILE_LOGGING_CORE_EVENT_OUT_PUT, written to
    // FILE_LOGGING_CORE_EVENT_FILE_NAME in every FILE_LOGGING_MODE — never
    // mixed into the per-status/all-in-one files and never gated by the
    // per-status toggles. the line is flushed immediately because core
    // management/security events must reach the audit file even when the
    // process dies before the buffered flush threshold or line count
    private void writeCoreEvent(
        String output
    ) {
        FileLoggingModule currentModule = module;
        if (closed || output == null)
            return;
        if (currentModule == null || !currentModule.FILE_LOGGING_ENABLED)
            return;
        if (!currentModule.FILE_LOGGING_CORE_EVENT_OUT_PUT)
            return;

        try {
            String strippedOutput = stripConsoleColors(output);
            writeToFile(currentModule.FILE_LOGGING_CORE_EVENT_FILE_NAME, strippedOutput);

            unflushedWrites++;
            flushWriters();
        }
        catch (Exception e) {
            reportFailure(e);
        }
    }

    private void writeToFile(
        String fileName,
        String strippedOutput
    ) {
        try {
            BufferedWriter writer = fetchWriter(fileName);
            writer.write(strippedOutput);
            writer.newLine();
        }
        catch (Exception e) {
            reportFailure(e);
        }
    }

    private boolean requiresImmediateFlush(
        LogStatus logStatus
    ) {
        if (logStatus == null)
            return false;

        switch (logStatus) {
            case CORE:
            case ERROR:
            case EXCEPTION:
            case SECURITY:  return true;
            default:        return false;
        }
    }

    private void flushWriters() {
        Iterator<BufferedWriter> iterator = writers.values().iterator();
        while (iterator.hasNext()) {
            try {
                iterator.next().flush();
            }
            catch (Exception e) {
                reportFailure(e);
            }
        }

        unflushedWrites = 0;
    }

    private boolean isEnabled(
        FileLoggingModule currentModule,
        LogStatus logStatus
    ) {
        switch (logStatus) {
            case CORE:      return currentModule.FILE_LOGGING_CORE_OUT_PUT;
            case INFO:      return currentModule.FILE_LOGGING_INFO_OUT_PUT;
            case MESSAGE:   return currentModule.FILE_LOGGING_MESSAGE_OUT_PUT;
            case SECURITY:  return currentModule.FILE_LOGGING_SECURITY_OUT_PUT;
            case WARNING:   return currentModule.FILE_LOGGING_WARNING_OUT_PUT;
            case ERROR:     return currentModule.FILE_LOGGING_ERROR_OUT_PUT;
            case EXCEPTION: return currentModule.FILE_LOGGING_EXCEPTION_OUT_PUT;
            default:        return false;
        }
    }

    private String[] fetchFileNames(
        FileLoggingModule currentModule,
        LogStatus logStatus
    ) {
        String[] fileNames = new String[2];

        if (FileLoggingModule.MODE_PER_TYPE.equals(currentModule.FILE_LOGGING_MODE) && logStatus != null) {
            fileNames[0] = fetchPerTypeFileName(logStatus);
            return fileNames;
        }

        if (FileLoggingModule.MODE_MIXED.equals(currentModule.FILE_LOGGING_MODE) && logStatus != null) {
            fileNames[0] = fetchPerTypeFileName(logStatus);
            if (!fileNames[0].equals(currentModule.FILE_LOGGING_ALL_IN_ONE_FILE_NAME))
                fileNames[1] = currentModule.FILE_LOGGING_ALL_IN_ONE_FILE_NAME;

            return fileNames;
        }

        fileNames[0] = currentModule.FILE_LOGGING_ALL_IN_ONE_FILE_NAME;
        return fileNames;
    }

    private String fetchPerTypeFileName(
        LogStatus logStatus
    ) {
        return logStatus.name().toLowerCase(Locale.ROOT) + ".log";
    }

    private BufferedWriter fetchWriter(
        String fileName
    ) throws IOException {
        BufferedWriter writer = writers.get(fileName);
        if (writer != null)
            return writer;

        Path filePath = runDirectory.resolve(fileName);
        writer = Files.newBufferedWriter(filePath, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        writers.put(fileName, writer);

        return writer;
    }

    private String stripConsoleColors(
        String output
    ) {
        return ANSI_COLOR_PATTERN.matcher(output).replaceAll("");
    }

    private void reportFailure(
        Exception exception
    ) {
        // caller holds the sink monitor; the console warning is deferred and
        // emitted by emitDeferredFailure after the monitor is released because
        // printing acquires the System.err stream lock and can transitively
        // reach CAPTURE_LOCK or the console controller lock (ABBA deadlock)
        if (failureWasReported)
            return;

        failureWasReported = true;
        deferredFailureException = exception;
    }

    private void emitDeferredFailure() {
        Exception failureException = null;

        synchronized (this) {
            failureException = this.deferredFailureException;
            this.deferredFailureException = null;
        }

        if (failureException == null)
            return;

        // the report is queued and printed by LogOutput's dedicated reporter
        // thread: callers may still hold OUTPUT_LOCK or another reachable
        // lock, and a direct console write could join a lock-ordering cycle
        LogOutputModule.getInstance().printStreamFailure("File logging failure: " + failureException.getClass().getSimpleName() + ": " + failureException.getMessage());
    }

    @Override
    public void close() {
        synchronized (this) {
            if (closed)
                return;

            closed = true;

            Iterator<Map.Entry<String, BufferedWriter>> iterator = writers.entrySet().iterator();
            while (iterator.hasNext()) {
                Map.Entry<String, BufferedWriter> entry = iterator.next();
                try {
                    entry.getValue().close();
                }
                catch (IOException e) {
                    reportFailure(e);
                }
            }

            writers.clear();
        }

        emitDeferredFailure();
    }
}
