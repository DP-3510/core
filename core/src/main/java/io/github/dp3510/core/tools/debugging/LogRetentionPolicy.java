package io.github.dp3510.core.tools.debugging;
// java
// mvn
// own
import io.github.dp3510.core.modules.FileLoggingModule;

// core-log-retention S1: immutable value object carrying the effective
// FILE_LOGGING_RETENTION_* settings for one retention pass. Pure — no
// I/O, no clock, no module reads outside fromModule(). keepRuns and
// keepDays are INDEPENDENT bounds where 0 disables that bound
// (keepRuns=0 = no count floor, keepDays=0 = no age bound); only BOTH
// at 0 keeps everything. maxDeletePerPass and scanLimit are hard
// bounds and must be >= 1. The constructor rejects every out-of-range
// value so an invalid policy can never reach the housekeeper
public final class LogRetentionPolicy {

    public final boolean enabled;
    public final int keepRuns;
    public final long keepDays;
    public final int maxDeletePerPass;
    public final int scanLimit;

    public LogRetentionPolicy(
        boolean enabled,
        int keepRuns,
        long keepDays,
        int maxDeletePerPass,
        int scanLimit
    ) {
        if (keepRuns < 0)
            throw new IllegalArgumentException("[keepRuns] must be >= 0 (0 = bound disabled).");
        if (keepDays < 0)
            throw new IllegalArgumentException("[keepDays] must be >= 0 (0 = bound disabled).");
        if (maxDeletePerPass < 1)
            throw new IllegalArgumentException("[maxDeletePerPass] must be >= 1.");
        if (scanLimit < 1)
            throw new IllegalArgumentException("[scanLimit] must be >= 1.");

        this.enabled = enabled;
        this.keepRuns = keepRuns;
        this.keepDays = keepDays;
        this.maxDeletePerPass = maxDeletePerPass;
        this.scanLimit = scanLimit;
    }

    // canonical off state: retention disabled, every bound at its
    // disabled default — the delete-nothing default mandated for
    // FILE_LOGGING_RETENTION_*
    public static LogRetentionPolicy disabled() {
        return new LogRetentionPolicy(
            false,
            FileLoggingModule.DEFAULT_RETENTION_KEEP_RUNS,
            FileLoggingModule.DEFAULT_RETENTION_KEEP_DAYS,
            FileLoggingModule.DEFAULT_RETENTION_MAX_DELETE_PER_PASS,
            FileLoggingModule.DEFAULT_RETENTION_SCAN_LIMIT
        );
    }

    // the ONLY place module fields are read: a null module or a module
    // whose retention switch is off both resolve to the canonical
    // disabled policy, so callers never branch on module internals
    public static LogRetentionPolicy fromModule(
        FileLoggingModule module
    ) {
        if (module == null || !module.FILE_LOGGING_RETENTION_ENABLED)
            return disabled();

        return new LogRetentionPolicy(
            true,
            module.FILE_LOGGING_RETENTION_KEEP_RUNS,
            module.FILE_LOGGING_RETENTION_KEEP_DAYS,
            module.FILE_LOGGING_RETENTION_MAX_DELETE_PER_PASS,
            module.FILE_LOGGING_RETENTION_SCAN_LIMIT
        );
    }

    @Override
    public boolean equals(
        Object other
    ) {
        if (this == other)
            return true;
        if (!(other instanceof LogRetentionPolicy that))
            return false;

        return this.enabled == that.enabled
            && this.keepRuns == that.keepRuns
            && this.keepDays == that.keepDays
            && this.maxDeletePerPass == that.maxDeletePerPass
            && this.scanLimit == that.scanLimit;
    }

    @Override
    public int hashCode() {
        int result = enabled ? 1 : 0;
        result = 31 * result + keepRuns;
        result = 31 * result + (int) (keepDays ^ (keepDays >>> 32));
        result = 31 * result + maxDeletePerPass;
        result = 31 * result + scanLimit;
        return result;
    }

    @Override
    public String toString() {
        return "LogRetentionPolicy[enabled=" + enabled
            + ", keepRuns=" + keepRuns
            + ", keepDays=" + keepDays
            + ", maxDeletePerPass=" + maxDeletePerPass
            + ", scanLimit=" + scanLimit + "]";
    }
}
