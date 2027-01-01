package io.github.dp3510.core.modules.perf;
// java
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
// mvn
// own
import io.github.dp3510.core.interfaces.performance.LxWorkloadPerformanceProfileInt;
import io.github.dp3510.core.modules.perf.models.MetricTimerSnapshot;
import io.github.dp3510.core.modules.perf.models.WorkloadMetricSnapshot;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// mutable per-scope workload metric series (sections/09 §2.2) — the
// high-frequency-safe store behind LxPerfMetricsInt.record*. Every record
// method is a quiet-path ProcessingResult (successWithoutOutput): the
// execution engine calls these per task/element batch, so routine results
// never reach the console or file sinks; summaries are emitted by the
// registry on scope close / interval flush (PERF-08 owns persistence).
// scopeKey convention is workloadId[/taskId]; a registered
// LxWorkloadPerformanceProfileInt supplies metric labels and the
// expected-elements baseline. Lifecycle semantics: a recordTaskLifecycle
// event with an empty/null outcome is a non-terminal phase marker
// (in-flight++ and start timestamp pushed); a non-empty outcome is the
// terminal classification (in-flight-- when positive, task duration paired
// with the oldest open start). Counters are keyed by BOTH phase and
// outcome per the frozen contract. Window rates (tasks/min, elements/sec,
// bytes/sec → MB/s) are derived on rollWindow from cumulative-counter
// deltas — never stored per element. The PERF-10 facade surface adds
// generic named counters/timers/gauges for the §2.2 items the frozen
// LxPerfMetricsInt contract cannot express: bytes processed (also feeds
// the windowed MB/s rate under METRIC_BYTES_PROCESSED), cleanup actions,
// temp resources swept, per-cycle and queue/wait timers, the batch-size
// gauge and GC/pressure event counters. GC correlation is temporal hint
// data only: the registry marks scopes active inside a GC pause window
// via recordGcCorrelation; GC events are never attributable to a
// workload. All mutation is guarded by SERIES_LOCK; no ProcessingResult
// is ever constructed inside it (T-0002 lock-audit rule) — callers
// receive the result object built after the lock release.
public class WorkloadMetricSeries {

    // VARIABLES
    private static final double NANOS_PER_SECOND = 1_000_000_000.0;
    private static final double NANOS_PER_MINUTE = 60_000_000_000.0;
    private static final double EWMA_ALPHA = 0.25;
    private static final String UNSPECIFIED_LABEL = "unspecified";

    // quiet-path record results share constant messages: the interpolated
    // per-scope text was never rendered (successWithoutOutput suppresses
    // emission) and no consumer reads getMessage() on these hot-path
    // results, so the per-call string concatenation was dead allocation
    private static final String RECORD_LIFECYCLE_MESSAGE = "The workload lifecycle event was recorded.";
    private static final String RECORD_ELEMENTS_MESSAGE = "The workload elements delta was recorded.";
    private static final String RECORD_WORKER_ALLOCATION_MESSAGE = "The workload worker allocation was recorded.";
    private static final String RECORD_COUNTER_MESSAGE = "The workload metric counter was recorded.";
    private static final String RECORD_TIMER_MESSAGE = "The workload metric timer was recorded.";
    private static final String RECORD_GAUGE_MESSAGE = "The workload metric gauge was set.";
    private static final String UPDATE_PROFILE_MESSAGE = "The workload profile was updated.";
    private static final String CLOSE_MESSAGE = "The workload metric series was closed.";
    private static final String ROLL_SKIPPED_MESSAGE = "The workload metric window roll was skipped because no time elapsed.";
    private static final String ROLL_MESSAGE = "The workload metric window was rolled.";
    private static final String GC_CORRELATION_MESSAGE = "The workload GC correlation was recorded.";

    // canonical named-metric keys — the PERF-10 facade records through
    // these names; METRIC_BYTES_PROCESSED additionally feeds the
    // windowed bytes/sec rate (surfaced as MB/s on the snapshot)
    public static final String METRIC_BYTES_PROCESSED = "bytes.processed";

    private final Object SERIES_LOCK;
    private final String SCOPE_KEY;
    private final String WORKLOAD_ID;
    private final String TASK_ID;

    private LxWorkloadPerformanceProfileInt PROFILE;
    private Map<String, String> METRIC_LABELS;
    private long EXPECTED_ELEMENTS_PER_CYCLE;

    private final Map<String, Long> PHASE_COUNTS;
    private final Map<String, Long> OUTCOME_COUNTS;
    private final ArrayDeque<Long> OPEN_TASK_START_NANOS;

    private long ELEMENTS_PROCESSED;
    private long LAST_ELEMENTS_DELTA;
    private long IN_FLIGHT_TASKS;

    private long ALLOCATED_WORKERS;
    private long ACTIVE_WORKERS;
    private long PEAK_ACTIVE_WORKERS;

    private long TASK_DURATION_NANOS_TOTAL;
    private long TASK_DURATION_COUNT;
    private long LAST_TASK_DURATION_NANOS;
    private double TASK_DURATION_EWMA_NANOS;

    private long LAST_ROLL_NANOS;
    private long WINDOW_ELEMENTS_AT_ROLL;
    private long WINDOW_TASKS_AT_ROLL;
    private long WINDOW_BYTES_AT_ROLL;
    private double LAST_WINDOW_ELEMENTS_PER_SECOND;
    private double LAST_WINDOW_TASKS_PER_MINUTE;
    private double LAST_WINDOW_BYTES_PER_SECOND;
    private long LAST_WINDOW_DURATION_NANOS;

    private final Map<String, Long> NAMED_COUNTERS;
    private final Map<String, Long> NAMED_GAUGES;
    private final Map<String, TimerStats> NAMED_TIMERS;

    private long LAST_GC_CORRELATION_EPOCH_MILLIS;
    private long GC_CORRELATED_PAUSE_COUNT;

    private long LAST_ACTIVITY_EPOCH_MILLIS;

    private volatile boolean CLOSED;

    // CONSTRUCTORS
    public WorkloadMetricSeries(
        String scopeKey
    ) {
        this(scopeKey, null);
    }

    public WorkloadMetricSeries(
        String scopeKey,
        LxWorkloadPerformanceProfileInt profile
    ) {
        this.SERIES_LOCK = new Object();
        this.SCOPE_KEY = scopeKey;

        String parsedWorkloadId = scopeKey;
        String parsedTaskId = null;

        if (scopeKey != null) {
            int separatorIndex = scopeKey.indexOf('/');

            if (separatorIndex >= 0) {
                parsedWorkloadId = scopeKey.substring(0, separatorIndex);
                parsedTaskId = scopeKey.substring(separatorIndex + 1);
            }
        }

        this.WORKLOAD_ID = parsedWorkloadId;
        this.TASK_ID = parsedTaskId;

        this.PROFILE = profile;
        this.METRIC_LABELS = profile == null ?
            Collections.emptyMap() : new LinkedHashMap<>(profile.getMetricLabels());
        this.EXPECTED_ELEMENTS_PER_CYCLE = profile == null ? 0L : profile.getExpectedElementsPerCycle();

        this.PHASE_COUNTS = new LinkedHashMap<>();
        this.OUTCOME_COUNTS = new LinkedHashMap<>();
        this.OPEN_TASK_START_NANOS = new ArrayDeque<>();

        this.ELEMENTS_PROCESSED = 0L;
        this.LAST_ELEMENTS_DELTA = 0L;
        this.IN_FLIGHT_TASKS = 0L;

        this.ALLOCATED_WORKERS = 0L;
        this.ACTIVE_WORKERS = 0L;
        this.PEAK_ACTIVE_WORKERS = 0L;

        this.TASK_DURATION_NANOS_TOTAL = 0L;
        this.TASK_DURATION_COUNT = 0L;
        this.LAST_TASK_DURATION_NANOS = -1L;
        this.TASK_DURATION_EWMA_NANOS = 0.0;

        this.LAST_ROLL_NANOS = -1L;
        this.WINDOW_ELEMENTS_AT_ROLL = 0L;
        this.WINDOW_TASKS_AT_ROLL = 0L;
        this.WINDOW_BYTES_AT_ROLL = 0L;
        this.LAST_WINDOW_ELEMENTS_PER_SECOND = -1.0;
        this.LAST_WINDOW_TASKS_PER_MINUTE = -1.0;
        this.LAST_WINDOW_BYTES_PER_SECOND = -1.0;
        this.LAST_WINDOW_DURATION_NANOS = 0L;

        this.NAMED_COUNTERS = new LinkedHashMap<>();
        this.NAMED_GAUGES = new LinkedHashMap<>();
        this.NAMED_TIMERS = new LinkedHashMap<>();

        this.LAST_GC_CORRELATION_EPOCH_MILLIS = -1L;
        this.GC_CORRELATED_PAUSE_COUNT = 0L;

        this.LAST_ACTIVITY_EPOCH_MILLIS = -1L;

        this.CLOSED = false;
    }

    // GETTERS & SETTERS
    public String getScopeKey() { return this.SCOPE_KEY; }
    public String getWorkloadId() { return this.WORKLOAD_ID; }
    public String getTaskId() { return this.TASK_ID; }
    public boolean isClosed() { return this.CLOSED; }

    // RECORD — all quiet-path: the engine calls these per task/batch and
    // routine results must never reach the sinks (sections/09 §2.2)
    public ProcessingResult<Boolean> recordLifecycle(
        String phase,
        String outcome
    ) {
        try {
            String normalizedPhase = normalizeLabel(phase);
            String normalizedOutcome = normalizeLabel(outcome);
            boolean terminal = outcome != null && !outcome.trim().isEmpty();
            long nowNanos = System.nanoTime();
            long nowEpochMillis = System.currentTimeMillis();

            synchronized (this.SERIES_LOCK) {
                this.LAST_ACTIVITY_EPOCH_MILLIS = nowEpochMillis;
                incrementCounter(this.PHASE_COUNTS, normalizedPhase);

                if (terminal) {
                    incrementCounter(this.OUTCOME_COUNTS, normalizedOutcome);

                    if (this.IN_FLIGHT_TASKS > 0L)
                        this.IN_FLIGHT_TASKS--;

                    if (!this.OPEN_TASK_START_NANOS.isEmpty()) {
                        long taskDurationNanos = nowNanos - this.OPEN_TASK_START_NANOS.pollFirst().longValue();

                        if (taskDurationNanos < 0L)
                            taskDurationNanos = 0L;

                        this.TASK_DURATION_NANOS_TOTAL += taskDurationNanos;
                        this.TASK_DURATION_COUNT++;
                        this.LAST_TASK_DURATION_NANOS = taskDurationNanos;

                        if (this.TASK_DURATION_EWMA_NANOS <= 0.0)
                            this.TASK_DURATION_EWMA_NANOS = (double) taskDurationNanos;
                        else
                            this.TASK_DURATION_EWMA_NANOS =
                                (1.0 - EWMA_ALPHA) * this.TASK_DURATION_EWMA_NANOS + EWMA_ALPHA * (double) taskDurationNanos;
                    }
                }
                else {
                    this.IN_FLIGHT_TASKS++;
                    this.OPEN_TASK_START_NANOS.addLast(Long.valueOf(nowNanos));
                }
            }

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, RECORD_LIFECYCLE_MESSAGE, true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording the workload lifecycle event for scope [" + this.SCOPE_KEY + "].", e);
        }
    }

    public ProcessingResult<Boolean> recordElements(
        long count
    ) {
        try {
            synchronized (this.SERIES_LOCK) {
                this.LAST_ACTIVITY_EPOCH_MILLIS = System.currentTimeMillis();
                this.ELEMENTS_PROCESSED += count;
                this.LAST_ELEMENTS_DELTA = count;
            }

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, RECORD_ELEMENTS_MESSAGE, true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording the workload elements for scope [" + this.SCOPE_KEY + "].", e);
        }
    }

    public ProcessingResult<Boolean> recordWorkerAllocation(
        int allocatedWorkers,
        int activeWorkers
    ) {
        try {
            synchronized (this.SERIES_LOCK) {
                this.LAST_ACTIVITY_EPOCH_MILLIS = System.currentTimeMillis();
                this.ALLOCATED_WORKERS = allocatedWorkers;
                this.ACTIVE_WORKERS = activeWorkers;

                if (activeWorkers > this.PEAK_ACTIVE_WORKERS)
                    this.PEAK_ACTIVE_WORKERS = activeWorkers;
            }

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, RECORD_WORKER_ALLOCATION_MESSAGE, true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording the workload worker allocation for scope [" + this.SCOPE_KEY + "].", e);
        }
    }

    // NAMED METRICS — the PERF-10 facade surface for the §2.2 items the
    // frozen LxPerfMetricsInt contract cannot express; same quiet-path
    // discipline as the contract record methods (successWithoutOutput,
    // no per-call logging). metricName keys are free-form dot-names;
    // canonical keys live on PerfMetricsFacade
    public ProcessingResult<Boolean> recordNamedCounter(
        String metricName,
        long delta
    ) {
        try {
            if (!validateMetricName(metricName))
                return ProcessingResult.error(LogStatus.ERROR, "Variable [metricName] is null or empty.");

            synchronized (this.SERIES_LOCK) {
                this.LAST_ACTIVITY_EPOCH_MILLIS = System.currentTimeMillis();

                Long current = this.NAMED_COUNTERS.get(metricName.trim());
                this.NAMED_COUNTERS.put(metricName.trim(), Long.valueOf((current == null ? 0L : current.longValue()) + delta));
            }

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, RECORD_COUNTER_MESSAGE, true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording the workload metric counter for scope [" + this.SCOPE_KEY + "].", e);
        }
    }

    public ProcessingResult<Boolean> recordNamedTimer(
        String metricName,
        long durationNanos
    ) {
        try {
            if (!validateMetricName(metricName))
                return ProcessingResult.error(LogStatus.ERROR, "Variable [metricName] is null or empty.");

            if (durationNanos < 0L)
                durationNanos = 0L;

            synchronized (this.SERIES_LOCK) {
                this.LAST_ACTIVITY_EPOCH_MILLIS = System.currentTimeMillis();

                String normalizedName = metricName.trim();
                TimerStats timerStats = this.NAMED_TIMERS.get(normalizedName);

                if (timerStats == null) {
                    timerStats = new TimerStats();
                    this.NAMED_TIMERS.put(normalizedName, timerStats);
                }

                timerStats.record(durationNanos);
            }

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, RECORD_TIMER_MESSAGE, true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording the workload metric timer for scope [" + this.SCOPE_KEY + "].", e);
        }
    }

    public ProcessingResult<Boolean> recordNamedGauge(
        String metricName,
        long value
    ) {
        try {
            if (!validateMetricName(metricName))
                return ProcessingResult.error(LogStatus.ERROR, "Variable [metricName] is null or empty.");

            synchronized (this.SERIES_LOCK) {
                this.LAST_ACTIVITY_EPOCH_MILLIS = System.currentTimeMillis();
                this.NAMED_GAUGES.put(metricName.trim(), Long.valueOf(value));
            }

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, RECORD_GAUGE_MESSAGE, true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while setting the workload metric gauge for scope [" + this.SCOPE_KEY + "].", e);
        }
    }

    public ProcessingResult<Boolean> updateProfile(
        LxWorkloadPerformanceProfileInt profile
    ) {
        try {
            Map<String, String> labels = profile == null ?
                Collections.emptyMap() : new LinkedHashMap<>(profile.getMetricLabels());
            long expectedElementsPerCycle = profile == null ? 0L : profile.getExpectedElementsPerCycle();

            synchronized (this.SERIES_LOCK) {
                this.PROFILE = profile;
                this.METRIC_LABELS = labels;
                this.EXPECTED_ELEMENTS_PER_CYCLE = expectedElementsPerCycle;
            }

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, UPDATE_PROFILE_MESSAGE, true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while updating the workload profile for scope [" + this.SCOPE_KEY + "].", e);
        }
    }

    public ProcessingResult<Boolean> close() {
        try {
            synchronized (this.SERIES_LOCK) {
                this.CLOSED = true;
            }

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, CLOSE_MESSAGE, true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while closing the workload metric series for scope [" + this.SCOPE_KEY + "].", e);
        }
    }

    // WINDOW — called by the registry sampler tick; derives the per-window
    // rates from cumulative-counter deltas. nowNanos is injectable so
    // tests exercise the rate math deterministically.
    public ProcessingResult<Boolean> rollWindow(
        long nowNanos
    ) {
        try {
            boolean windowRolled = false;

            synchronized (this.SERIES_LOCK) {
                if (this.LAST_ROLL_NANOS < 0L) {
                    this.LAST_ROLL_NANOS = nowNanos;
                    this.WINDOW_ELEMENTS_AT_ROLL = this.ELEMENTS_PROCESSED;
                    this.WINDOW_TASKS_AT_ROLL = totalOutcomeCount();
                    this.WINDOW_BYTES_AT_ROLL = counterValue(this.NAMED_COUNTERS, METRIC_BYTES_PROCESSED);
                    this.LAST_WINDOW_DURATION_NANOS = 0L;
                    this.LAST_WINDOW_ELEMENTS_PER_SECOND = -1.0;
                    this.LAST_WINDOW_TASKS_PER_MINUTE = -1.0;
                    this.LAST_WINDOW_BYTES_PER_SECOND = -1.0;
                    windowRolled = true;
                }
                else {
                    long windowDurationNanos = nowNanos - this.LAST_ROLL_NANOS;

                    // non-positive window (same/coarse clock tick or a
                    // backwards reading) keeps the previous rates AND the
                    // previous baseline — advancing the baseline here
                    // would silently absorb recorded deltas; windowRolled
                    // stays false and no ProcessingResult is constructed
                    // inside the lock (T-0002)
                    if (windowDurationNanos > 0L) {
                        double windowSeconds = (double) windowDurationNanos / NANOS_PER_SECOND;
                        double windowMinutes = (double) windowDurationNanos / NANOS_PER_MINUTE;
                        long elementsDelta = this.ELEMENTS_PROCESSED - this.WINDOW_ELEMENTS_AT_ROLL;
                        long tasksDelta = totalOutcomeCount() - this.WINDOW_TASKS_AT_ROLL;
                        long bytesDelta = counterValue(this.NAMED_COUNTERS, METRIC_BYTES_PROCESSED) - this.WINDOW_BYTES_AT_ROLL;

                        this.LAST_WINDOW_ELEMENTS_PER_SECOND = (double) elementsDelta / windowSeconds;
                        this.LAST_WINDOW_TASKS_PER_MINUTE = (double) tasksDelta / windowMinutes;
                        this.LAST_WINDOW_BYTES_PER_SECOND = (double) bytesDelta / windowSeconds;
                        this.LAST_WINDOW_DURATION_NANOS = windowDurationNanos;

                        this.LAST_ROLL_NANOS = nowNanos;
                        this.WINDOW_ELEMENTS_AT_ROLL = this.ELEMENTS_PROCESSED;
                        this.WINDOW_TASKS_AT_ROLL = totalOutcomeCount();
                        this.WINDOW_BYTES_AT_ROLL = counterValue(this.NAMED_COUNTERS, METRIC_BYTES_PROCESSED);
                        windowRolled = true;
                    }
                }
            }

            if (!windowRolled)
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, ROLL_SKIPPED_MESSAGE, true);

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, ROLL_MESSAGE, true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while rolling the workload metric window for scope [" + this.SCOPE_KEY + "].", e);
        }
    }

    // GC CORRELATION — temporal hint only (sections/09 §2.2): the registry
    // marks a scope when GC pause events landed inside a window where the
    // scope showed activity; pauseCount is the number of events observed
    public ProcessingResult<Boolean> recordGcCorrelation(
        long atEpochMillis,
        long pauseCount
    ) {
        try {
            synchronized (this.SERIES_LOCK) {
                this.LAST_GC_CORRELATION_EPOCH_MILLIS = atEpochMillis;
                this.GC_CORRELATED_PAUSE_COUNT += pauseCount;
            }

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, GC_CORRELATION_MESSAGE, true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording the workload GC correlation for scope [" + this.SCOPE_KEY + "].", e);
        }
    }

    // READ — last-activity timestamp the registry uses for GC-window
    // correlation; updated on every record* call
    public long fetchLastActivityEpochMillis() {
        try {
            synchronized (this.SERIES_LOCK) {
                return this.LAST_ACTIVITY_EPOCH_MILLIS;
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching the workload last activity time for scope [" + this.SCOPE_KEY + "].", e);
            return -1L;
        }
    }

    public WorkloadMetricSnapshot captureSnapshot() {
        try {
            Map<String, Long> phaseCounts = new LinkedHashMap<>();
            Map<String, Long> outcomeCounts = new LinkedHashMap<>();
            Map<String, String> metricLabels = new LinkedHashMap<>();
            Map<String, Long> namedCounters = new LinkedHashMap<>();
            Map<String, Long> namedGauges = new LinkedHashMap<>();
            Map<String, MetricTimerSnapshot> namedTimers = new LinkedHashMap<>();

            long elementsProcessed;
            long lastElementsDelta;
            long inFlightTasks;
            long allocatedWorkers;
            long activeWorkers;
            long peakActiveWorkers;
            long taskDurationNanosTotal;
            long taskDurationCount;
            long lastTaskDurationNanos;
            double taskDurationEwmaNanos;
            double lastWindowElementsPerSecond;
            double lastWindowTasksPerMinute;
            double lastWindowBytesPerSecond;
            long lastWindowDurationNanos;
            long lastGcCorrelationEpochMillis;
            long gcCorrelatedPauseCount;
            long expectedElementsPerCycle;
            boolean closed;

            synchronized (this.SERIES_LOCK) {
                phaseCounts.putAll(this.PHASE_COUNTS);
                outcomeCounts.putAll(this.OUTCOME_COUNTS);
                metricLabels.putAll(this.METRIC_LABELS);
                namedCounters.putAll(this.NAMED_COUNTERS);
                namedGauges.putAll(this.NAMED_GAUGES);

                for (Map.Entry<String, TimerStats> timerEntry : this.NAMED_TIMERS.entrySet())
                    namedTimers.put(timerEntry.getKey(), timerEntry.getValue().captureSnapshot());

                elementsProcessed = this.ELEMENTS_PROCESSED;
                lastElementsDelta = this.LAST_ELEMENTS_DELTA;
                inFlightTasks = this.IN_FLIGHT_TASKS;
                allocatedWorkers = this.ALLOCATED_WORKERS;
                activeWorkers = this.ACTIVE_WORKERS;
                peakActiveWorkers = this.PEAK_ACTIVE_WORKERS;
                taskDurationNanosTotal = this.TASK_DURATION_NANOS_TOTAL;
                taskDurationCount = this.TASK_DURATION_COUNT;
                lastTaskDurationNanos = this.LAST_TASK_DURATION_NANOS;
                taskDurationEwmaNanos = this.TASK_DURATION_EWMA_NANOS;
                lastWindowElementsPerSecond = this.LAST_WINDOW_ELEMENTS_PER_SECOND;
                lastWindowTasksPerMinute = this.LAST_WINDOW_TASKS_PER_MINUTE;
                lastWindowBytesPerSecond = this.LAST_WINDOW_BYTES_PER_SECOND;
                lastWindowDurationNanos = this.LAST_WINDOW_DURATION_NANOS;
                lastGcCorrelationEpochMillis = this.LAST_GC_CORRELATION_EPOCH_MILLIS;
                gcCorrelatedPauseCount = this.GC_CORRELATED_PAUSE_COUNT;
                expectedElementsPerCycle = this.EXPECTED_ELEMENTS_PER_CYCLE;
                closed = this.CLOSED;
            }

            double workerUtilization = allocatedWorkers > 0L ?
                (double) activeWorkers / (double) allocatedWorkers : -1.0;

            return new WorkloadMetricSnapshot(
                this.SCOPE_KEY,
                this.WORKLOAD_ID,
                this.TASK_ID,
                metricLabels,
                expectedElementsPerCycle,
                phaseCounts,
                outcomeCounts,
                elementsProcessed,
                lastElementsDelta,
                inFlightTasks,
                allocatedWorkers,
                activeWorkers,
                peakActiveWorkers,
                workerUtilization,
                taskDurationNanosTotal,
                taskDurationCount,
                lastTaskDurationNanos,
                taskDurationEwmaNanos,
                lastWindowElementsPerSecond,
                lastWindowTasksPerMinute,
                lastWindowBytesPerSecond,
                lastWindowDurationNanos,
                lastGcCorrelationEpochMillis,
                gcCorrelatedPauseCount,
                namedCounters,
                namedGauges,
                namedTimers,
                closed,
                System.currentTimeMillis()
            );
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while capturing the workload metric snapshot for scope [" + this.SCOPE_KEY + "].", e);
            return null;
        }
    }

    // TOOLS
    private boolean validateMetricName(
        String metricName
    ) {
        return metricName != null && !metricName.trim().isEmpty();
    }

    // must be called under SERIES_LOCK — plain map read, no result
    // construction (T-0002)
    private static long counterValue(
        Map<String, Long> counters,
        String key
    ) {
        Long value = counters.get(key);
        return value == null ? 0L : value.longValue();
    }

    // must be called under SERIES_LOCK — plain map mutation, no result
    // construction (T-0002)
    private long totalOutcomeCount() {
        long total = 0L;

        for (Map.Entry<String, Long> entry : this.OUTCOME_COUNTS.entrySet())
            total += entry.getValue().longValue();

        return total;
    }

    private static void incrementCounter(
        Map<String, Long> counters,
        String key
    ) {
        Long current = counters.get(key);
        counters.put(key, Long.valueOf(current == null ? 1L : current.longValue() + 1L));
    }

    private static String normalizeLabel(
        String label
    ) {
        if (label == null || label.trim().isEmpty())
            return UNSPECIFIED_LABEL;

        return label.trim();
    }

    // mutable named-timer accumulator — total/count/last plus the same
    // EWMA(α=0.25) smoothing the task-duration stat uses; mutated only
    // under SERIES_LOCK, snapshot copies are immutable
    private static final class TimerStats {

        private long TOTAL_NANOS;
        private long COUNT;
        private long LAST_NANOS;
        private double EWMA_NANOS;

        private void record(
            long durationNanos
        ) {
            this.TOTAL_NANOS += durationNanos;
            this.COUNT++;
            this.LAST_NANOS = durationNanos;

            if (this.EWMA_NANOS <= 0.0)
                this.EWMA_NANOS = (double) durationNanos;
            else
                this.EWMA_NANOS = (1.0 - EWMA_ALPHA) * this.EWMA_NANOS + EWMA_ALPHA * (double) durationNanos;
        }

        private MetricTimerSnapshot captureSnapshot() {
            return new MetricTimerSnapshot(this.TOTAL_NANOS, this.COUNT, this.LAST_NANOS, this.EWMA_NANOS);
        }
    }
}
