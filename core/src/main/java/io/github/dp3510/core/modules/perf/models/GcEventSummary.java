package io.github.dp3510.core.modules.perf.models;
// java
// mvn
// own

/**
 * Immutable summary of one GC notification event (sections/08 §2.1/§2.3) —
 * JVM-wide data only; a GC event is never attributable to a specific
 * task/workload, consumers get temporal correlation hints only.
 *
 * <p>{@code memoryUsedBeforeBytes}/{@code memoryUsedAfterBytes} are the
 * sum of used bytes across ALL memory pools reported by {@code GcInfo}
 * (heap + non-heap), not a heap-only reading;
 * {@code reclaimedBytesEstimate} is the before-minus-after delta clamped
 * at zero — an estimate, allocations during the pause make it
 * approximate.
 *
 * @since 2.0.0-beta
 */
public final class GcEventSummary {

    // VARIABLES
    private final long timestampEpochMillis;
    private final String collectorName;
    private final GcPauseKind pauseKind;
    private final long durationMillis;
    private final long reclaimedBytesEstimate;
    private final long memoryUsedBeforeBytes;
    private final long memoryUsedAfterBytes;

    // CONSTRUCTORS
    public GcEventSummary(
        long timestampEpochMillis,
        String collectorName,
        GcPauseKind pauseKind,
        long durationMillis,
        long reclaimedBytesEstimate,
        long memoryUsedBeforeBytes,
        long memoryUsedAfterBytes
    ) {
        this.timestampEpochMillis = timestampEpochMillis;
        this.collectorName = collectorName;
        this.pauseKind = pauseKind == null ? GcPauseKind.OTHER : pauseKind;
        this.durationMillis = durationMillis;
        this.reclaimedBytesEstimate = reclaimedBytesEstimate;
        this.memoryUsedBeforeBytes = memoryUsedBeforeBytes;
        this.memoryUsedAfterBytes = memoryUsedAfterBytes;
    }

    // GETTERS
    public long getTimestampEpochMillis() { return this.timestampEpochMillis; }
    public String getCollectorName() { return this.collectorName; }
    public GcPauseKind getPauseKind() { return this.pauseKind; }
    public long getDurationMillis() { return this.durationMillis; }
    public long getReclaimedBytesEstimate() { return this.reclaimedBytesEstimate; }
    public long getMemoryUsedBeforeBytes() { return this.memoryUsedBeforeBytes; }
    public long getMemoryUsedAfterBytes() { return this.memoryUsedAfterBytes; }

    // OTHER
    public String toString() {
        StringBuilder sb = new StringBuilder("GcEventSummary [");

        sb.append("timestampEpochMillis=").append(this.timestampEpochMillis);
        sb.append(", collectorName=").append(this.collectorName);
        sb.append(", pauseKind=").append(this.pauseKind);
        sb.append(", durationMillis=").append(this.durationMillis);
        sb.append(", reclaimedBytesEstimate=").append(this.reclaimedBytesEstimate);
        sb.append(", memoryUsedBeforeBytes=").append(this.memoryUsedBeforeBytes);
        sb.append(", memoryUsedAfterBytes=").append(this.memoryUsedAfterBytes);
        sb.append(']');

        return sb.toString();
    }
}
