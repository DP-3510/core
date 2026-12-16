package io.github.dp3510.core.tools.debugging.audit;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

/**
 * Mutable parsed representation of one log record produced by
 * {@code LxLogLineParserInt} and consumed by
 * {@code LxLogAuditVisitorInt} during log audits. Continuation lines are
 * folded into {@code continuationCount} by the reader.
 *
 * @since 2.0.0-beta
 */
public class LogEntry {

    // VARIABLES
    private String date;
    private String time;
    private long timestampMillis;
    private LogStatus level;
    private String message;
    private int continuationCount;

    // CONSTRUCTORS
    public LogEntry(
        String date,
        String time,
        long timestampMillis,
        LogStatus level,
        String message
    ) {
        this.date = date;
        this.time = time;
        this.timestampMillis = timestampMillis;
        this.level = level;
        this.message = message;
        this.continuationCount = 0;
    }

    // GETTERS & SETTERS
    public String getDate() { return this.date; }
    public void setDate(String date) { this.date = date; }

    public String getTime() { return this.time; }
    public void setTime(String time) { this.time = time; }

    public long getTimestampMillis() { return this.timestampMillis; }
    public void setTimestampMillis(long timestampMillis) { this.timestampMillis = timestampMillis; }

    public LogStatus getLevel() { return this.level; }
    public void setLevel(LogStatus level) { this.level = level; }

    public String getMessage() { return this.message; }
    public void setMessage(String message) { this.message = message; }

    public int getContinuationCount() { return this.continuationCount; }
    public void setContinuationCount(int continuationCount) { this.continuationCount = continuationCount; }
}
