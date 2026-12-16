package io.github.dp3510.core.interfaces.logging;
// java
// mvn
// core
// sdk
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.debugging.audit.LogEntry;

/**
 * Log-audit visitor contract: receives parsed {@link LogEntry} records
 * (and optionally unparsable raw lines) while a
 * {@link LxLogFileReaderInt} scans a log file.
 *
 * <p>Returning an error {@link ProcessingResult} from {@link #visit}
 * aborts the scan; visitors that only collect data should return success.
 *
 * @since 2.0.0-beta
 */
public interface LxLogAuditVisitorInt {

    /**
     * Called for every successfully parsed log line.
     *
     * @param entry the parsed log entry
     * @return {@code true} to continue scanning; an error
     *         {@link ProcessingResult} to abort the scan
     */
    public ProcessingResult<Boolean> visit(
        LogEntry entry
    );

    /**
     * Called for lines that failed to parse. The default implementation
     * ignores them and continues.
     *
     * @param line the raw unparsable line
     * @return {@code true} to continue scanning; an error
     *         {@link ProcessingResult} to abort the scan
     */
    public default ProcessingResult<Boolean> visitUnparsable(
        String line
    ) {
        return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Unparsable line visited.", Boolean.TRUE);
    }
}
