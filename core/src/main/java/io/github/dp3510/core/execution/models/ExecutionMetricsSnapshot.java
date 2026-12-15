package io.github.dp3510.core.execution.models;
// java
import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;
// mvn
// own

// immutable point-in-time view of one metric scope (a workload run, a task
// run, or a consumer-chosen scope key) inside ExecutionMetricsRegistryModule —
// sorted maps for deterministic stats output; throughput is derived from the
// recorded run durations and processed items, 0.0 when nothing was recorded
public final class ExecutionMetricsSnapshot {

    // VARIABLES
    private final String scopeKey;
    private final Map<String, Long> counters;
    private final Map<String, ExecutionTimerSnapshot> timers;
    private final Map<String, Long> gauges;
    private final long runsRecorded;
    private final long itemsProcessedTotal;
    private final long totalDurationNanos;
    private final double throughputItemsPerSecond;

    // CONSTRUCTORS
    public ExecutionMetricsSnapshot(
        String scopeKey,
        Map<String, Long> counters,
        Map<String, ExecutionTimerSnapshot> timers,
        Map<String, Long> gauges,
        long runsRecorded,
        long itemsProcessedTotal,
        long totalDurationNanos
    ) {
        this.scopeKey = scopeKey;
        this.counters = Collections.unmodifiableMap(new TreeMap<>(counters));
        this.timers = Collections.unmodifiableMap(new TreeMap<>(timers));
        this.gauges = Collections.unmodifiableMap(new TreeMap<>(gauges));
        this.runsRecorded = runsRecorded;
        this.itemsProcessedTotal = itemsProcessedTotal;
        this.totalDurationNanos = totalDurationNanos;

        if (totalDurationNanos > 0)
            this.throughputItemsPerSecond = itemsProcessedTotal * 1_000_000_000.0 / totalDurationNanos;
        else
            this.throughputItemsPerSecond = 0.0;
    }

    // GETTERS
    public String getScopeKey() { return this.scopeKey; }
    public Map<String, Long> getCounters() { return this.counters; }
    public Map<String, ExecutionTimerSnapshot> getTimers() { return this.timers; }
    public Map<String, Long> getGauges() { return this.gauges; }
    public long getRunsRecorded() { return this.runsRecorded; }
    public long getItemsProcessedTotal() { return this.itemsProcessedTotal; }
    public long getTotalDurationNanos() { return this.totalDurationNanos; }
    public double getThroughputItemsPerSecond() { return this.throughputItemsPerSecond; }
}
