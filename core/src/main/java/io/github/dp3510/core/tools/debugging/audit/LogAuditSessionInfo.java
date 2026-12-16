package io.github.dp3510.core.tools.debugging.audit;
// java
import java.nio.file.Path;
// mvn
// own

/**
 * Describes one level-1 app-session directory under the file logging
 * base directory for the audit commands: identity, parsed start
 * timestamp, the number of finalized date-session children, whether an
 * in-progress date-session exists, and bounded {@code *.log} file
 * statistics.
 *
 * @since 2.0.0-beta
 */
public class LogAuditSessionInfo {

    // VARIABLES
    private Path appSessionDir;
    private String displayName;
    private long startedAtMillis;
    private int dateSessionCount;
    private boolean activeRun;
    private int fileCount;
    private long totalSizeBytes;

    // CONSTRUCTORS
    public LogAuditSessionInfo(
        Path appSessionDir,
        String displayName,
        long startedAtMillis,
        int dateSessionCount,
        boolean activeRun,
        int fileCount,
        long totalSizeBytes
    ) {
        this.appSessionDir = appSessionDir;
        this.displayName = displayName;
        this.startedAtMillis = startedAtMillis;
        this.dateSessionCount = dateSessionCount;
        this.activeRun = activeRun;
        this.fileCount = fileCount;
        this.totalSizeBytes = totalSizeBytes;
    }

    // GETTERS & SETTERS
    public Path getAppSessionDir() { return this.appSessionDir; }
    public void setAppSessionDir(Path appSessionDir) { this.appSessionDir = appSessionDir; }

    public String getDisplayName() { return this.displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }

    public long getStartedAtMillis() { return this.startedAtMillis; }
    public void setStartedAtMillis(long startedAtMillis) { this.startedAtMillis = startedAtMillis; }

    public int getDateSessionCount() { return this.dateSessionCount; }
    public void setDateSessionCount(int dateSessionCount) { this.dateSessionCount = dateSessionCount; }

    public boolean isActiveRun() { return this.activeRun; }
    public void setActiveRun(boolean activeRun) { this.activeRun = activeRun; }

    public int getFileCount() { return this.fileCount; }
    public void setFileCount(int fileCount) { this.fileCount = fileCount; }

    public long getTotalSizeBytes() { return this.totalSizeBytes; }
    public void setTotalSizeBytes(long totalSizeBytes) { this.totalSizeBytes = totalSizeBytes; }
}
