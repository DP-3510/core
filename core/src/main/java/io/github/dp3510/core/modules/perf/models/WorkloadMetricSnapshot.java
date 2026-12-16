package io.github.dp3510.core.modules.perf.models;
// java
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
// mvn
// own

/**
 * Immutable point-in-time copy of one {@code WorkloadMetricSeries}
 * (sections/09 §2.2) — what the registry's snapshot query API returns to
 * display (PERF-09) and persistence (PERF-08) consumers. Rates are the
 * last completed window's derived values ({@code -1} until the first
 * roll produces a positive window); GC correlation fields are temporal
 * hints only.
 *
 * @since 2.0.0-beta
 */
public final class WorkloadMetricSnapshot {

    // VARIABLES
    private final String scopeKey;
    private final String workloadId;
    private final String taskId;
    private final Map<String, String> metricLabels;
    private final long expectedElementsPerCycle;

    private final Map<String, Long> phaseCounts;
    private final Map<String, Long> outcomeCounts;

    private final long elementsProcessed;
    private final long lastElementsDelta;
    private final long inFlightTasks;

    private final long allocatedWorkers;
    private final long activeWorkers;
    private final long peakActiveWorkers;
    private final double workerUtilization;

    private final long taskDurationNanosTotal;
    private final long taskDurationCount;
    private final long lastTaskDurationNanos;
    private final double taskDurationEwmaNanos;

    private final double lastWindowElementsPerSecond;
    private final double lastWindowTasksPerMinute;
    private final double lastWindowBytesPerSecond;
    private final long lastWindowDurationNanos;

    private final long lastGcCorrelationEpochMillis;
    private final long gcCorrelatedPauseCount;

    // PERF-10 facade surface — generic named counters/gauges/timers for
    // the §2.2 items outside the frozen contract (bytes, cleanup actions,
    // temp sweeps, cycle/queue timers, batch-size gauge, GC/pressure
    // events); keys are free-form dot-names
    private final Map<String, Long> namedCounters;
    private final Map<String, Long> namedGauges;
    private final Map<String, MetricTimerSnapshot> namedTimers;

    private final boolean closed;
    private final long capturedAtEpochMillis;

    // CONSTRUCTORS
    public WorkloadMetricSnapshot(
        String scopeKey,
        String workloadId,
        String taskId,
        Map<String, String> metricLabels,
        long expectedElementsPerCycle,
        Map<String, Long> phaseCounts,
        Map<String, Long> outcomeCounts,
        long elementsProcessed,
        long lastElementsDelta,
        long inFlightTasks,
        long allocatedWorkers,
        long activeWorkers,
        long peakActiveWorkers,
        double workerUtilization,
        long taskDurationNanosTotal,
        long taskDurationCount,
        long lastTaskDurationNanos,
        double taskDurationEwmaNanos,
        double lastWindowElementsPerSecond,
        double lastWindowTasksPerMinute,
        double lastWindowBytesPerSecond,
        long lastWindowDurationNanos,
        long lastGcCorrelationEpochMillis,
        long gcCorrelatedPauseCount,
        Map<String, Long> namedCounters,
        Map<String, Long> namedGauges,
        Map<String, MetricTimerSnapshot> namedTimers,
        boolean closed,
        long capturedAtEpochMillis
    ) {
        this.scopeKey = scopeKey;
        this.workloadId = workloadId;
        this.taskId = taskId;
        this.metricLabels = Collections.unmodifiableMap(
            new LinkedHashMap<>(metricLabels == null ? Collections.emptyMap() : metricLabels)
        );
        this.expectedElementsPerCycle = expectedElementsPerCycle;

        this.phaseCounts = Collections.unmodifiableMap(
            new LinkedHashMap<>(phaseCounts == null ? Collections.emptyMap() : phaseCounts)
        );
        this.outcomeCounts = Collections.unmodifiableMap(
            new LinkedHashMap<>(outcomeCounts == null ? Collections.emptyMap() : outcomeCounts)
        );

        this.elementsProcessed = elementsProcessed;
        this.lastElementsDelta = lastElementsDelta;
        this.inFlightTasks = inFlightTasks;

        this.allocatedWorkers = allocatedWorkers;
        this.activeWorkers = activeWorkers;
        this.peakActiveWorkers = peakActiveWorkers;
        this.workerUtilization = workerUtilization;

        this.taskDurationNanosTotal = taskDurationNanosTotal;
        this.taskDurationCount = taskDurationCount;
        this.lastTaskDurationNanos = lastTaskDurationNanos;
        this.taskDurationEwmaNanos = taskDurationEwmaNanos;

        this.lastWindowElementsPerSecond = lastWindowElementsPerSecond;
        this.lastWindowTasksPerMinute = lastWindowTasksPerMinute;
        this.lastWindowBytesPerSecond = lastWindowBytesPerSecond;
        this.lastWindowDurationNanos = lastWindowDurationNanos;

        this.lastGcCorrelationEpochMillis = lastGcCorrelationEpochMillis;
        this.gcCorrelatedPauseCount = gcCorrelatedPauseCount;

        this.namedCounters = Collections.unmodifiableMap(
            new LinkedHashMap<>(namedCounters == null ? Collections.emptyMap() : namedCounters)
        );
        this.namedGauges = Collections.unmodifiableMap(
            new LinkedHashMap<>(namedGauges == null ? Collections.emptyMap() : namedGauges)
        );
        this.namedTimers = Collections.unmodifiableMap(
            new LinkedHashMap<>(namedTimers == null ? Collections.emptyMap() : namedTimers)
        );

        this.closed = closed;
        this.capturedAtEpochMillis = capturedAtEpochMillis;
    }

    // GETTERS
    public String getScopeKey() { return this.scopeKey; }
    public String getWorkloadId() { return this.workloadId; }
    public String getTaskId() { return this.taskId; }
    public Map<String, String> getMetricLabels() { return this.metricLabels; }
    public long getExpectedElementsPerCycle() { return this.expectedElementsPerCycle; }
    public Map<String, Long> getPhaseCounts() { return this.phaseCounts; }
    public Map<String, Long> getOutcomeCounts() { return this.outcomeCounts; }
    public long getElementsProcessed() { return this.elementsProcessed; }
    public long getLastElementsDelta() { return this.lastElementsDelta; }
    public long getInFlightTasks() { return this.inFlightTasks; }
    public long getAllocatedWorkers() { return this.allocatedWorkers; }
    public long getActiveWorkers() { return this.activeWorkers; }
    public long getPeakActiveWorkers() { return this.peakActiveWorkers; }
    public double getWorkerUtilization() { return this.workerUtilization; }
    public long getTaskDurationNanosTotal() { return this.taskDurationNanosTotal; }
    public long getTaskDurationCount() { return this.taskDurationCount; }
    public long getLastTaskDurationNanos() { return this.lastTaskDurationNanos; }
    public double getTaskDurationEwmaNanos() { return this.taskDurationEwmaNanos; }
    public double getLastWindowElementsPerSecond() { return this.lastWindowElementsPerSecond; }
    public double getLastWindowTasksPerMinute() { return this.lastWindowTasksPerMinute; }
    public double getLastWindowBytesPerSecond() { return this.lastWindowBytesPerSecond; }
    // §2.2 MB/s rate — derived view of the windowed bytes/sec counter
    // delta; -1 until the first positive window roll produces a rate
    public double getLastWindowMegabytesPerSecond() {
        return this.lastWindowBytesPerSecond < 0.0 ? -1.0 : this.lastWindowBytesPerSecond / 1_000_000.0;
    }
    public long getLastWindowDurationNanos() { return this.lastWindowDurationNanos; }
    public long getLastGcCorrelationEpochMillis() { return this.lastGcCorrelationEpochMillis; }
    public long getGcCorrelatedPauseCount() { return this.gcCorrelatedPauseCount; }
    public Map<String, Long> getNamedCounters() { return this.namedCounters; }
    public Map<String, Long> getNamedGauges() { return this.namedGauges; }
    public Map<String, MetricTimerSnapshot> getNamedTimers() { return this.namedTimers; }
    public boolean isClosed() { return this.closed; }
    public long getCapturedAtEpochMillis() { return this.capturedAtEpochMillis; }

    // OTHER
    public String toString() {
        StringBuilder sb = new StringBuilder("WorkloadMetricSnapshot [");

        sb.append("scopeKey=").append(this.scopeKey);
        sb.append(", workloadId=").append(this.workloadId);
        sb.append(", taskId=").append(this.taskId);
        sb.append(", elementsProcessed=").append(this.elementsProcessed);
        sb.append(", inFlightTasks=").append(this.inFlightTasks);
        sb.append(", allocatedWorkers=").append(this.allocatedWorkers);
        sb.append(", activeWorkers=").append(this.activeWorkers);
        sb.append(", taskDurationCount=").append(this.taskDurationCount);
        sb.append(", lastWindowElementsPerSecond=").append(this.lastWindowElementsPerSecond);
        sb.append(", lastWindowTasksPerMinute=").append(this.lastWindowTasksPerMinute);
        sb.append(", lastWindowBytesPerSecond=").append(this.lastWindowBytesPerSecond);
        sb.append(", gcCorrelatedPauseCount=").append(this.gcCorrelatedPauseCount);
        sb.append(", closed=").append(this.closed);
        sb.append(']');

        return sb.toString();
    }
}
