package io.github.dp3510.core.interfaces.logging;
// java
// mvn
// core
// sdk
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.audit.LogEntry;

/**
 * Log line parser contract: converts one raw log-file line into a
 * structured {@link LogEntry}.
 *
 * <p>Implemented by {@code LogLineParserModule}; used by
 * {@link LxLogFileReaderInt} during log audits.
 *
 * @since 2.0.0-beta
 */
public interface LxLogLineParserInt {

    /**
     * Parses one log line.
     *
     * @param line the raw line read from the log file
     * @return the parsed {@link LogEntry}; an error {@link ProcessingResult}
     *         when the line does not match the log format (the reader then
     *         routes the raw line to
     *         {@link LxLogAuditVisitorInt#visitUnparsable})
     */
    public ProcessingResult<LogEntry> processing(
        String line
    );
}
