package io.github.dp3510.core.execution.models;
// java
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
// mvn
// own

// mutable live metric series for one scope inside ExecutionMetricsRegistryModule
// — named counters (delta may be negative), named timers (nanosecond duration
// samples) and named gauges, plus the engine run accumulators (runs recorded,
// items processed, total run duration) that feed the derived throughput.
// Thread-safe: concurrent maps + atomic accumulators; timer stats serialize
// internally. Produces immutable ExecutionMetricsSnapshot reads.
public final class ExecutionMetricSeries {

    // VARIABLES
    private final String scopeKey;
    private final ConcurrentHashMap<String, AtomicLong> counters;
    private final ConcurrentHashMap<String, ExecutionTimerStats> timers;
    private final ConcurrentHashMap<String, AtomicLong> gauges;
    private final AtomicLong runsRecorded;
    private final AtomicLong itemsProcessedTotal;
    private final AtomicLong totalDurationNanos;

    // CONSTRUCTORS
    public ExecutionMetricSeries(
        String scopeKey
    ) {
        this.scopeKey = scopeKey;
        this.counters = new ConcurrentHashMap<>();
        this.timers = new ConcurrentHashMap<>();
        this.gauges = new ConcurrentHashMap<>();
        this.runsRecorded = new AtomicLong(0);
        this.itemsProcessedTotal = new AtomicLong(0);
        this.totalDurationNanos = new AtomicLong(0);
    }

    // GETTERS
    public String getScopeKey() { return this.scopeKey; }

    // RECORD — consumer-facing metric writes (LxExecutionMetricsInt payloads)
    public void incrementCounter(
        String metricName,
        long delta
    ) {
        counterFor(metricName).addAndGet(delta);
    }

    public void recordDurationNanos(
        String metricName,
        long durationNanos
    ) {
        timerFor(metricName).addSample(durationNanos);
    }

    public void setGauge(
        String metricName,
        long value
    ) {
        gaugeFor(metricName).set(value);
    }

    // RECORD — engine run accumulators; one call per completed run at the
    // scope the run belongs to (task scope per task run, workload scope per
    // workload run)
    public void recordRun(
        long durationNanos,
        long itemsProcessed
    ) {
        this.runsRecorded.incrementAndGet();
        this.totalDurationNanos.addAndGet(durationNanos);
        this.itemsProcessedTotal.addAndGet(itemsProcessed);
    }

    // READ — point lookups used by the registry file-line aggregation and tests
    public long fetchCounter(
        String metricName
    ) {
        AtomicLong counter = this.counters.get(metricName);

        if (counter == null)
            return 0;

        return counter.get();
    }

    public long getRunsRecorded() { return this.runsRecorded.get(); }
    public long getItemsProcessedTotal() { return this.itemsProcessedTotal.get(); }
    public long getTotalDurationNanos() { return this.totalDurationNanos.get(); }

    // SNAPSHOT
    public ExecutionMetricsSnapshot fetchSnapshot() {
        Map<String, Long> countersSnapshot = new TreeMap<>();
        Object[] counterNames = this.counters.keySet().toArray();
        for (int i = 0; i < counterNames.length; i++) {
            String metricName = (String) counterNames[i];
            AtomicLong counter = this.counters.get(metricName);

            if (counter != null)
                countersSnapshot.put(metricName, counter.get());
        }

        Map<String, ExecutionTimerSnapshot> timersSnapshot = new TreeMap<>();
        Object[] timerNames = this.timers.keySet().toArray();
        for (int i = 0; i < timerNames.length; i++) {
            String metricName = (String) timerNames[i];
            ExecutionTimerStats stats = this.timers.get(metricName);

            if (stats != null)
                timersSnapshot.put(metricName, stats.fetchSnapshot());
        }

        Map<String, Long> gaugesSnapshot = new TreeMap<>();
        Object[] gaugeNames = this.gauges.keySet().toArray();
        for (int i = 0; i < gaugeNames.length; i++) {
            String metricName = (String) gaugeNames[i];
            AtomicLong gauge = this.gauges.get(metricName);

            if (gauge != null)
                gaugesSnapshot.put(metricName, gauge.get());
        }

        return new ExecutionMetricsSnapshot(
            this.scopeKey,
            countersSnapshot,
            timersSnapshot,
            gaugesSnapshot,
            this.runsRecorded.get(),
            this.itemsProcessedTotal.get(),
            this.totalDurationNanos.get()
        );
    }

    // TOOLS — get-or-create without computeIfAbsent (no lambdas per style)
    private AtomicLong counterFor(
        String metricName
    ) {
        AtomicLong counter = this.counters.get(metricName);

        if (counter != null)
            return counter;

        AtomicLong created = new AtomicLong(0);
        AtomicLong previous = this.counters.putIfAbsent(metricName, created);

        return previous == null ? created : previous;
    }

    private ExecutionTimerStats timerFor(
        String metricName
    ) {
        ExecutionTimerStats stats = this.timers.get(metricName);

        if (stats != null)
            return stats;

        ExecutionTimerStats created = new ExecutionTimerStats();
        ExecutionTimerStats previous = this.timers.putIfAbsent(metricName, created);

        return previous == null ? created : previous;
    }

    private AtomicLong gaugeFor(
        String metricName
    ) {
        AtomicLong gauge = this.gauges.get(metricName);

        if (gauge != null)
            return gauge;

        AtomicLong created = new AtomicLong(0);
        AtomicLong previous = this.gauges.putIfAbsent(metricName, created);

        return previous == null ? created : previous;
    }
}
