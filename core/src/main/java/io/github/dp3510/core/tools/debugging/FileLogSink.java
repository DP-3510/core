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
import io.github.dp3510.core.configs.FileLoggingConfigurations;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class FileLogSink implements LogOutput.Sink, AutoCloseable {

    private static final Pattern ANSI_COLOR_PATTERN = Pattern.compile("\u001B\\[[;\\d]*m");
    private static final int FLUSH_EVERY_LINES = 10;

    private final Path runDirectory;
    private volatile FileLoggingConfigurations configurations;
    private final Map<String, BufferedWriter> writers;

    private boolean closed;
    private boolean failureWasReported;
    private int unflushedWrites;

    public FileLogSink(
        Path runDirectory,
        FileLoggingConfigurations configurations
    ) {
        this.runDirectory = runDirectory;
        this.configurations = configurations;
        this.writers = new HashMap<>();
        this.closed = false;
        this.failureWasReported = false;
    }


    public void setConfigurations(
        FileLoggingConfigurations configurations
    ) {
        if (configurations != null)
            this.configurations = configurations;
    }

    @Override
    public synchronized void print(
        String output,
        boolean errorStream
    ) {
        write(output, null);
    }

    @Override
    public synchronized void print(
        String output,
        boolean errorStream,
        LogStatus logStatus
    ) {
        write(output, logStatus);
    }

    private void write(
        String output,
        LogStatus logStatus
    ) {
        FileLoggingConfigurations currentConfigurations = configurations;
        if (closed || output == null)
            return;
        if (currentConfigurations == null || !currentConfigurations.FILE_LOGGING_ENABLED)
            return;
        if (logStatus != null && !isEnabled(currentConfigurations, logStatus))
            return;

        try {
            String strippedOutput = stripConsoleColors(output);
            String[] fileNames = fetchFileNames(currentConfigurations, logStatus);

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
        FileLoggingConfigurations currentConfigurations,
        LogStatus logStatus
    ) {
        switch (logStatus) {
            case INFO:      return currentConfigurations.FILE_LOGGING_INFO_OUT_PUT;
            case MESSAGE:   return currentConfigurations.FILE_LOGGING_MESSAGE_OUT_PUT;
            case SECURITY:  return currentConfigurations.FILE_LOGGING_SECURITY_OUT_PUT;
            case WARNING:   return currentConfigurations.FILE_LOGGING_WARNING_OUT_PUT;
            case ERROR:     return currentConfigurations.FILE_LOGGING_ERROR_OUT_PUT;
            case EXCEPTION: return currentConfigurations.FILE_LOGGING_EXCEPTION_OUT_PUT;
            default:        return false;
        }
    }

    private String[] fetchFileNames(
        FileLoggingConfigurations currentConfigurations,
        LogStatus logStatus
    ) {
        String[] fileNames = new String[2];

        if (FileLoggingConfigurations.MODE_PER_TYPE.equals(currentConfigurations.FILE_LOGGING_MODE) && logStatus != null) {
            fileNames[0] = fetchPerTypeFileName(logStatus);
            return fileNames;
        }

        if (FileLoggingConfigurations.MODE_MIXED.equals(currentConfigurations.FILE_LOGGING_MODE) && logStatus != null) {
            fileNames[0] = fetchPerTypeFileName(logStatus);
            if (!fileNames[0].equals(currentConfigurations.FILE_LOGGING_ALL_IN_ONE_FILE_NAME))
                fileNames[1] = currentConfigurations.FILE_LOGGING_ALL_IN_ONE_FILE_NAME;

            return fileNames;
        }

        fileNames[0] = currentConfigurations.FILE_LOGGING_ALL_IN_ONE_FILE_NAME;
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
        if (failureWasReported)
            return;

        failureWasReported = true;
        System.err.println("File logging failure: " + exception.getClass().getSimpleName() + ": " + exception.getMessage());
    }

    @Override
    public synchronized void close() {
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
}
