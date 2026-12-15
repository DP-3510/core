package io.github.dp3510.core.execution.models;
// java
// mvn
// own

// immutable point-in-time view of one named timer metric — durations in
// nanoseconds; min/max/last are 0 when no sample was recorded
public final class ExecutionTimerSnapshot {

    // VARIABLES
    private final long sampleCount;
    private final long totalNanos;
    private final long minNanos;
    private final long maxNanos;
    private final long lastNanos;

    // CONSTRUCTORS
    public ExecutionTimerSnapshot(
        long sampleCount,
        long totalNanos,
        long minNanos,
        long maxNanos,
        long lastNanos
    ) {
        this.sampleCount = sampleCount;
        this.totalNanos = totalNanos;
        this.minNanos = sampleCount > 0 ? minNanos : 0;
        this.maxNanos = sampleCount > 0 ? maxNanos : 0;
        this.lastNanos = lastNanos;
    }

    // GETTERS
    public long getSampleCount() { return this.sampleCount; }
    public long getTotalNanos() { return this.totalNanos; }
    public long getMinNanos() { return this.minNanos; }
    public long getMaxNanos() { return this.maxNanos; }
    public long getLastNanos() { return this.lastNanos; }

    // OTHER
    public long getAverageNanos() {
        if (this.sampleCount <= 0)
            return 0;

        return this.totalNanos / this.sampleCount;
    }
}
