package io.github.dp3510.core.interfaces.logging;
// java
import java.nio.file.Path;
// mvn
// core
// sdk
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Log file reader contract: streams a log file line by line, parses each
 * line through a {@link LxLogLineParserInt} and dispatches entries to a
 * {@link LxLogAuditVisitorInt}.
 *
 * <p>Implemented by {@code LogFileReaderModule}.
 *
 * @since 2.0.0-beta
 */
public interface LxLogFileReaderInt {

    /**
     * Reads {@code file} line by line (never loads it into memory),
     * parses each line through a {@link LxLogLineParserInt} and dispatches
     * entries to a {@link LxLogAuditVisitorInt}. Continuation lines are
     * folded into the preceding record's continuation count.
     *
     * @param file the log file to read
     * @param visitor the audit visitor receiving entries (and unparsable
     *        lines through {@link LxLogAuditVisitorInt#visitUnparsable})
     * @return the number of parsed log records visited; an error
     *         {@link ProcessingResult} on I/O failure or when the visitor
     *         aborts the scan
     */
    public ProcessingResult<Integer> processing(
        Path file,
        LxLogAuditVisitorInt visitor
    );
}
