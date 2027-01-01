package io.github.dp3510.core.tools.debugging;
// java
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
// mvn
// own

// core-log-retention S1: immutable-after-return snapshot of one
// retention pass. Counters are accumulated by LogRetentionHousekeeper
// during the pass; deletedPaths is bounded (MAX_RECORDED_DELETED_PATHS)
// so a huge sweep cannot produce an unbounded report — getDeletedCount()
// always carries the true total
public final class LogRetentionReport {

    // deletedPaths recording bound; deletedCount keeps the true total
    public static final int MAX_RECORDED_DELETED_PATHS = 100;

    // honest-skip reasons reported through getSkippedReason()
    public static final String SKIPPED_DISABLED = "DISABLED";
    public static final String SKIPPED_UNSAFE_BASE = "UNSAFE_BASE";
    public static final String SKIPPED_NO_BASE_DIR = "NO_BASE_DIR";

    private final boolean dryRun;
    private String skippedReason;
    private int scanned;
    private boolean scanTruncated;
    private int recognized;
    private int skippedActive;
    private int kept;
    private int deletedCount;
    private int deferred;
    private int failed;
    private final List<Path> deletedPaths = new ArrayList<>();

    public LogRetentionReport(
        boolean dryRun
    ) {
        this.dryRun = dryRun;
    }

    // package-private — only the housekeeper marks an honest skip; the
    // first reason wins so a later stage cannot overwrite it
    void markSkipped(
        String reason
    ) {
        if (this.skippedReason == null)
            this.skippedReason = reason;
    }

    public boolean isDryRun() {
        return this.dryRun;
    }

    public String getSkippedReason() {
        return this.skippedReason;
    }

    public int getScanned() {
        return this.scanned;
    }

    public boolean isScanTruncated() {
        return this.scanTruncated;
    }

    public int getRecognized() {
        return this.recognized;
    }

    public int getSkippedActive() {
        return this.skippedActive;
    }

    public int getKept() {
        return this.kept;
    }

    public int getDeletedCount() {
        return this.deletedCount;
    }

    public List<Path> getDeletedPaths() {
        return Collections.unmodifiableList(this.deletedPaths);
    }

    public int getDeferred() {
        return this.deferred;
    }

    public int getFailed() {
        return this.failed;
    }

    // package-private mutators — only the housekeeper accumulates
    void recordScanned() {
        this.scanned++;
    }

    void recordScanTruncated() {
        this.scanTruncated = true;
    }

    void recordRecognized() {
        this.recognized++;
    }

    void recordSkippedActive() {
        this.skippedActive++;
    }

    void recordKept() {
        this.kept++;
    }

    void recordDeleted(
        Path path
    ) {
        this.deletedCount++;
        if (this.deletedPaths.size() < MAX_RECORDED_DELETED_PATHS)
            this.deletedPaths.add(path);
    }

    void recordDeferred() {
        this.deferred++;
    }

    void recordFailed() {
        this.failed++;
    }
}
