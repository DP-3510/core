package io.github.dp3510.core.tools.debugging.audit;
// java
import java.io.BufferedReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
// mvn
// core
// sdk
// own
import io.github.dp3510.core.interfaces.logging.LxLogAuditVisitorInt;
import io.github.dp3510.core.interfaces.logging.LxLogFileReaderInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class LogFileReaderModule implements LxLogFileReaderInt {

    // VARIABLES
    private final LogLineParserModule lineParser;

    // CONSTRUCTORS
    public LogFileReaderModule(

    ) {
        this.lineParser = new LogLineParserModule();
    }

    // READ
    public ProcessingResult<Integer> processing(
        Path file,
        LxLogAuditVisitorInt visitor
    ) {
        try {
            if (!validateInputArgs(file, visitor))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            int recordCount = 0;
            LogEntry pendingEntry = null;
            int pendingContinuationCount = 0;

            // stream line by line: the file is never loaded into memory; a record
            // stays pending until the next header (or EOF) so continuation lines
            // can be folded into its continuationCount before the visit
            try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                String line;
                while ((line = reader.readLine()) != null) {
                    ProcessingResult<LogEntry> parseResult = this.lineParser.processing(line);

                    if (parseResult.getSuccess() && parseResult.getData() != null) {
                        ProcessingResult<Boolean> flushResult = flushPendingEntry(pendingEntry, pendingContinuationCount, visitor);
                        if (!flushResult.getSuccess())
                            return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed, failed to visit pending log entry.");

                        if (pendingEntry != null)
                            recordCount++;

                        pendingEntry = parseResult.getData();
                        pendingContinuationCount = 0;
                    }
                    else {
                        if (pendingEntry != null) {
                            pendingContinuationCount++;
                        }
                        else {
                            ProcessingResult<Boolean> unparsableResult = visitor.visitUnparsable(line);
                            if (!unparsableResult.getSuccess())
                                return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed, failed to visit unparsable line.");
                        }
                    }
                }
            }

            ProcessingResult<Boolean> flushResult = flushPendingEntry(pendingEntry, pendingContinuationCount, visitor);
            if (!flushResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed, failed to visit pending log entry.");

            if (pendingEntry != null)
                recordCount++;

            return ProcessingResult.success(LogStatus.INFO, "Log file read.", recordCount);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while reading log file [" + file + "].", e);
        }
    }

    // VALIDATORS
    private boolean validateInputArgs(
        Path file,
        LxLogAuditVisitorInt visitor
    ) {
        try {
            if (file == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [file] is null.");
                return false;
            }

            if (visitor == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [visitor] is null.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating input args.", e);
            return false;
        }
    }

    // TOOLS
    private ProcessingResult<Boolean> flushPendingEntry(
        LogEntry pendingEntry,
        int pendingContinuationCount,
        LxLogAuditVisitorInt visitor
    ) {
        try {
            if (pendingEntry == null)
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "No pending log entry.", Boolean.TRUE);

            pendingEntry.setContinuationCount(pendingContinuationCount);
            return visitor.visit(pendingEntry);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while flushing pending log entry.", e);
        }
    }
}
