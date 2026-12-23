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
//
// residency bound (audit H4): each name map is capped at
// MAX_METRIC_NAMES_PER_KIND entries; names past the cap aggregate into the
// single OVERFLOW_METRIC_NAME bucket of the same kind so a consumer
// generating per-item metric names cannot grow the series without limit.
// The cap is enforced on the get-or-create path under a short per-map
// monitor, so the bound is hard: a map holds at most
// MAX_METRIC_NAMES_PER_KIND + 1 entries (the overflow bucket itself may
// occupy one slot past the cap when the cap is reached before it exists).
public final class ExecutionMetricSeries {

    // VARIABLES
    public static final int MAX_METRIC_NAMES_PER_KIND = 512;
    public static final String OVERFLOW_METRIC_NAME = "_overflow";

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

    // TOOLS — get-or-create without computeIfAbsent (no lambdas per style);
    // the create path runs under the map's monitor so the name cap is a
    // hard bound — hot-path hits stay lock-free
    private AtomicLong counterFor(
        String metricName
    ) {
        AtomicLong counter = this.counters.get(metricName);

        if (counter != null)
            return counter;

        synchronized (this.counters) {
            counter = this.counters.get(metricName);

            if (counter != null)
                return counter;

            AtomicLong created = new AtomicLong(0);
            AtomicLong previous = this.counters.putIfAbsent(resolveBoundedName(this.counters, metricName), created);

            return previous == null ? created : previous;
        }
    }

    private ExecutionTimerStats timerFor(
        String metricName
    ) {
        ExecutionTimerStats stats = this.timers.get(metricName);

        if (stats != null)
            return stats;

        synchronized (this.timers) {
            stats = this.timers.get(metricName);

            if (stats != null)
                return stats;

            ExecutionTimerStats created = new ExecutionTimerStats();
            ExecutionTimerStats previous = this.timers.putIfAbsent(resolveBoundedName(this.timers, metricName), created);

            return previous == null ? created : previous;
        }
    }

    private AtomicLong gaugeFor(
        String metricName
    ) {
        AtomicLong gauge = this.gauges.get(metricName);

        if (gauge != null)
            return gauge;

        synchronized (this.gauges) {
            gauge = this.gauges.get(metricName);

            if (gauge != null)
                return gauge;

            AtomicLong created = new AtomicLong(0);
            AtomicLong previous = this.gauges.putIfAbsent(resolveBoundedName(this.gauges, metricName), created);

            return previous == null ? created : previous;
        }
    }

    // names at/over the cap collapse into the shared overflow bucket; a
    // name that already exists always resolves to itself so established
    // metrics keep their identity even after the cap is reached
    private static String resolveBoundedName(
        ConcurrentHashMap<String, ?> metricMap,
        String metricName
    ) {
        if (metricMap.containsKey(metricName) || metricMap.size() < MAX_METRIC_NAMES_PER_KIND)
            return metricName;

        return OVERFLOW_METRIC_NAME;
    }
}
