package io.github.dp3510.core.execution.models;
// java
// mvn
// own

// mutable live timer accumulator for one named metric inside an
// ExecutionMetricSeries — records duration samples in nanoseconds and
// produces immutable ExecutionTimerSnapshot reads; all mutation and
// multi-field reads are serialized on statsLock so a snapshot is always
// internally consistent
public final class ExecutionTimerStats {

    // VARIABLES
    private final Object statsLock;
    private long sampleCount;
    private long totalNanos;
    private long minNanos;
    private long maxNanos;
    private long lastNanos;

    // CONSTRUCTORS
    public ExecutionTimerStats(

    ) {
        this.statsLock = new Object();
        this.sampleCount = 0;
        this.totalNanos = 0;
        this.minNanos = 0;
        this.maxNanos = 0;
        this.lastNanos = 0;
    }

    // RECORD
    public void addSample(
        long durationNanos
    ) {
        synchronized (this.statsLock) {
            if (this.sampleCount == 0 || durationNanos < this.minNanos)
                this.minNanos = durationNanos;

            if (durationNanos > this.maxNanos)
                this.maxNanos = durationNanos;

            this.sampleCount++;
            this.totalNanos += durationNanos;
            this.lastNanos = durationNanos;
        }
    }

    // SNAPSHOT
    public ExecutionTimerSnapshot fetchSnapshot() {
        synchronized (this.statsLock) {
            return new ExecutionTimerSnapshot(
                this.sampleCount,
                this.totalNanos,
                this.minNanos,
                this.maxNanos,
                this.lastNanos
            );
        }
    }
}
