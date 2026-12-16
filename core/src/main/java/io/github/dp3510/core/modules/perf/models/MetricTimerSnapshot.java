package io.github.dp3510.core.modules.perf.models;
// java
// mvn
// own

/**
 * Immutable point-in-time copy of one named {@code WorkloadMetricSeries}
 * timer (sections/09 §2.2) — total/count/last/EWMA(α=0.25) duration
 * stats for a free-form dot-name metric such as {@code "cycle.duration.nanos"}
 * or {@code "queue.wait.nanos"} recorded through the PERF-10 facade.
 *
 * @since 2.0.0-beta
 */
public final class MetricTimerSnapshot {

    // VARIABLES
    private final long totalNanos;
    private final long count;
    private final long lastNanos;
    private final double ewmaNanos;

    // CONSTRUCTORS
    public MetricTimerSnapshot(
        long totalNanos,
        long count,
        long lastNanos,
        double ewmaNanos
    ) {
        this.totalNanos = totalNanos;
        this.count = count;
        this.lastNanos = lastNanos;
        this.ewmaNanos = ewmaNanos;
    }

    // GETTERS
    public long getTotalNanos() { return this.totalNanos; }
    public long getCount() { return this.count; }
    public long getLastNanos() { return this.lastNanos; }
    public double getEwmaNanos() { return this.ewmaNanos; }

    // OTHER
    public String toString() {
        StringBuilder sb = new StringBuilder("MetricTimerSnapshot [");

        sb.append("totalNanos=").append(this.totalNanos);
        sb.append(", count=").append(this.count);
        sb.append(", lastNanos=").append(this.lastNanos);
        sb.append(", ewmaNanos=").append(this.ewmaNanos);
        sb.append(']');

        return sb.toString();
    }
}
