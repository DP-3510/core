package io.github.dp3510.core.modules.perf;
// java
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.OperatingSystemMXBean;
import java.lang.management.RuntimeMXBean;
import java.lang.management.ThreadMXBean;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
// mvn
// com.sun.management is part of the JDK jdk.management module on HotSpot
// and OpenJDK; references stay fully qualified so the
// java.lang.management.OperatingSystemMXBean import keeps its simple name
// and non-HotSpot JVMs degrade to -1 CPU readings
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.performance.LxAdaptivePolicyInt;
import io.github.dp3510.core.interfaces.performance.LxGcMonitoringInt;
import io.github.dp3510.core.interfaces.performance.LxMemoryManagementInt;
import io.github.dp3510.core.interfaces.performance.LxPerfMetricsInt;
import io.github.dp3510.core.interfaces.lifecycle.LxStartableInt;
import io.github.dp3510.core.interfaces.lifecycle.LxTeardownInt;
import io.github.dp3510.core.interfaces.lifecycle.TeardownOwnership;
import io.github.dp3510.core.interfaces.performance.LxWorkloadPerformanceProfileInt;
import io.github.dp3510.core.modules.PerformanceTuningModule;
import io.github.dp3510.core.modules.perf.models.AdaptiveDirective;
import io.github.dp3510.core.modules.perf.models.GcStatsSnapshot;
import io.github.dp3510.core.modules.perf.models.MemorySample;
import io.github.dp3510.core.modules.perf.models.MemoryPressureState;
import io.github.dp3510.core.modules.perf.models.PerfSample;
import io.github.dp3510.core.modules.perf.models.WorkloadMetricSnapshot;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// headless perf-metrics collector (sections/09 §1–2) — PERF-07 impl of
// LxPerfMetricsInt; implements LxStartableInt/LxTeardownInt so
// PerfCoordinatorModule manages its lifecycle (started only when
// PERF_WORKLOAD_METRICS_ENABLED, default ON). The interval sampler daemon
// "perf-metrics-registry" ticks every PERF_MONITOR_INTERVAL_MS (default
// 1000 ms — the same cadence as the interactive footer) and appends an
// immutable PerfSample to a bounded history of PERF_METRICS_HISTORY_WINDOW
// entries; it NEVER touches console APIs — display is PERF-09's concern
// and persistence is PERF-08's, both consume the query API below.
// Memory/GC/pressure/adaptive readings are pulled live from the sibling
// perf engines through ModuleManager typed-module lookups each tick, so a
// missing engine degrades that field group to -1/null instead of failing
// the sample. Workload metric series live in a scopeKey→
// WorkloadMetricSeries map; recording methods are quiet-path
// (successWithoutOutput) because the execution engine calls them per
// task/batch — summaries are emitted on scope close / interval flush.
// GC correlation is temporal hint data only (§2.2 honesty rule): scopes
// active inside a GC pause window get lastGcCorrelation + pause count.
// Lock discipline (T-0002): SERIES_LOCK/HISTORY_LOCK guard only raw
// collections and counters — every ProcessingResult is constructed after
// the monitor release. ur-08b disposition: SERIES and HISTORY stay
// consumer-side concurrency structures, NOT universal-registry stores —
// record methods are quiet-path per task/batch (a store mutation always
// emits a ProcessingResult log), LinkedHashMap insertion order is
// observable via fetchAllSeriesSnapshots, and closeScope needs a
// value-conditional remove (SERIES.remove(key, series)) that
// RegistryModule.remove(key) cannot express. See
// plan/universal-registry/research/ur-08-disposition.md.
// ur-09: per-level concurrency contract —
// plan/universal-registry/research/concurrency-model.md
// Lifecycle (F36): stop() publishes STOPPING for the whole drain
// (bounded scheduler shutdown + persistence stop) so a concurrent
// start() is rejected with WARNING instead of building a second
// sampler; the guarantee is "start() may not proceed while a stop
// drain is outstanding" — an in-flight sampleTick (including a
// PERSISTENCE.flushIfDue call) may still overlap the drain by design.
public class PerfMetricsRegistryModule implements LxPerfMetricsInt, LxStartableInt, LxTeardownInt {

    // VARIABLES
    private static final long DEFAULT_SAMPLE_INTERVAL_MS = 1000L;
    private static final long MIN_SAMPLE_INTERVAL_MS = 100L;
    private static final long SCHEDULER_SHUTDOWN_DRAIN_MS = 1000L;
    private static final long SCHEDULER_SHUTDOWN_FORCE_AWAIT_MS = 1000L;
    private static final int DEFAULT_HISTORY_WINDOW = 300;
    private static final long UNAVAILABLE = -1L;
    private static final PerformanceTuningModule DEFAULT_TUNING_MODULE = new PerformanceTuningModule();

    private final Object LIFECYCLE_LOCK;
    private final Object SERIES_LOCK;
    private final Object HISTORY_LOCK;
    private final PerformanceTuningModule PERFORMANCE_TUNING_MODULE;

    private final RuntimeMXBean RUNTIME_MX_BEAN;
    private final ThreadMXBean THREAD_MX_BEAN;
    private final OperatingSystemMXBean OS_MX_BEAN;
    private final List<GarbageCollectorMXBean> GC_MX_BEANS;

    private final Map<String, WorkloadMetricSeries> SERIES;
    private final ArrayDeque<PerfSample> HISTORY;
    private final PerfMetricsPersistenceModule PERSISTENCE;

    private volatile ScheduledExecutorService samplerScheduler;
    private volatile PerfSample LAST_SAMPLE;
    private volatile boolean ACTIVE;
    // F36 tri-state: true from the moment stop() detaches the scheduler
    // until the drain (bounded shutdown + persistence stop) completes;
    // start() rejects while set
    private volatile boolean STOPPING;
    private volatile long LAST_TICK_EPOCH_MILLIS;

    // sampler-thread-only GC delta state — the scheduler is single-threaded
    // so plain fields suffice; -1 marks "no previous reading"
    private long prevGcCollectionCount;
    private long prevGcCollectionTimeMillis;

    // CONSTRUCTORS
    public PerfMetricsRegistryModule() {
        this(null, null, null, null, null);
    }

    public PerfMetricsRegistryModule(
        PerformanceTuningModule performanceTuningModule
    ) {
        this(performanceTuningModule, null, null, null, null);
    }

    // test seam — MXBeans are injectable so unit tests exercise the
    // capture/delta math without a live JVM reading
    public PerfMetricsRegistryModule(
        PerformanceTuningModule performanceTuningModule,
        RuntimeMXBean runtimeMXBean,
        ThreadMXBean threadMXBean,
        OperatingSystemMXBean operatingSystemMXBean,
        List<GarbageCollectorMXBean> gcMxBeans
    ) {
        this.LIFECYCLE_LOCK = new Object();
        this.SERIES_LOCK = new Object();
        this.HISTORY_LOCK = new Object();
        this.PERFORMANCE_TUNING_MODULE = performanceTuningModule;

        this.RUNTIME_MX_BEAN = runtimeMXBean == null ? ManagementFactory.getRuntimeMXBean() : runtimeMXBean;
        this.THREAD_MX_BEAN = threadMXBean == null ? ManagementFactory.getThreadMXBean() : threadMXBean;
        this.OS_MX_BEAN = operatingSystemMXBean == null ? ManagementFactory.getOperatingSystemMXBean() : operatingSystemMXBean;
        this.GC_MX_BEANS = gcMxBeans == null ?
            ManagementFactory.getPlatformMXBeans(GarbageCollectorMXBean.class) : new ArrayList<>(gcMxBeans);

        this.SERIES = new LinkedHashMap<>();
        this.HISTORY = new ArrayDeque<>();
        // PERF-08 persistence component — shares this registry's
        // lifecycle and sampler ticks; file/session writes stay gated by
        // PERF_WORKLOAD_METRICS_FILE_LOG_ENABLED inside the component
        this.PERSISTENCE = new PerfMetricsPersistenceModule(performanceTuningModule);

        this.samplerScheduler = null;
        this.LAST_SAMPLE = null;
        this.ACTIVE = false;
        this.STOPPING = false;
        this.LAST_TICK_EPOCH_MILLIS = -1L;
        this.prevGcCollectionCount = UNAVAILABLE;
        this.prevGcCollectionTimeMillis = UNAVAILABLE;
    }

    // GETTERS & SETTERS
    public boolean isActive() { return this.ACTIVE; }

    // TEST SEAM — exposes the stop-drain window so lifecycle tests can
    // prove start() rejection deterministically instead of racing the
    // drain timing; not part of any contract
    boolean isStopping() { return this.STOPPING; }

    // PERF-08 — persistence component handle; module-class visible like
    // the query API (not part of the frozen LxPerfMetricsInt contract)
    PerfMetricsPersistenceModule fetchPersistence() { return this.PERSISTENCE; }

    // package-visible observation seam for the bounded-retention
    // regression tests — SERIES stays private; the count is read under
    // SERIES_LOCK so it never observes a half-mutated map
    int seriesCount() {
        synchronized (this.SERIES_LOCK) {
            return this.SERIES.size();
        }
    }

    // LIFECYCLE
    public ProcessingResult<Boolean> start() {
        try {
            long sampleIntervalMs = fetchSampleIntervalMs();
            ScheduledExecutorService scheduler;

            synchronized (this.LIFECYCLE_LOCK) {
                // F36: a stop drain is outstanding — starting now would
                // race the old scheduler's termination and could leave
                // two samplers alive; the caller may retry after the
                // drain completes
                if (this.STOPPING)
                    return ProcessingResult.error(LogStatus.WARNING, "Cannot start the perf metrics registry module because it is stopping.");

                if (this.ACTIVE)
                    return ProcessingResult.error(LogStatus.WARNING, "Cannot start the perf metrics registry module because it is already active.");

                scheduler = createSamplerScheduler();
                scheduler.scheduleAtFixedRate(new Runnable() {
                    @Override
                    public void run() {
                        sampleTick();
                    }
                }, 0L, sampleIntervalMs, TimeUnit.MILLISECONDS);

                this.samplerScheduler = scheduler;
                this.LAST_TICK_EPOCH_MILLIS = -1L;
                this.ACTIVE = true;
            }

            // PERF-08: persistence starts with the collector; a start
            // failure degrades file/session writes but never fails the
            // registry itself
            ProcessingResult<Boolean> persistenceStartResult = this.PERSISTENCE.start();

            if (persistenceStartResult == null || !persistenceStartResult.getSuccess())
                ProcessingResult.error(LogStatus.ERROR, "Cannot start the perf metrics persistence; the registry continues without metric persistence.");

            return ProcessingResult.success(LogStatus.MESSAGE, "The perf metrics registry module was started; sample interval [" + sampleIntervalMs + "] ms, history window [" + fetchHistoryWindow() + "].", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while starting the perf metrics registry module.", e);
        }
    }

    // lifecycle-hardening b-03 — teardown ownership: perf/monitoring
    // infrastructure is CORE_INFRA; the declared CORE_INFRA/0 matches
    // the walk's former undeclared default exactly, so shutdown order
    // is unchanged — only the one-time migration WARNING goes away
    @Override
    public TeardownOwnership teardownOwnership() {
        return TeardownOwnership.CORE_INFRA;
    }

    public ProcessingResult<Boolean> stop() {
        try {
            ScheduledExecutorService schedulerSnapshot;

            synchronized (this.LIFECYCLE_LOCK) {
                if (!this.ACTIVE)
                    return ProcessingResult.error(LogStatus.WARNING, "Cannot stop the perf metrics registry module because it is not active.");

                this.ACTIVE = false;
                this.STOPPING = true;
                schedulerSnapshot = this.samplerScheduler;
                this.samplerScheduler = null;
            }

            // F36: STOPPING stays set for the whole drain (bounded
            // scheduler shutdown + persistence stop) and is cleared in
            // finally so start() stays rejected even on the error path
            try {
                if (schedulerSnapshot != null)
                    shutdownSamplerScheduler(schedulerSnapshot);

                // PERF-08: persistence stops with the collector so no flush
                // can fire after the registry reports inactive
                this.PERSISTENCE.stop();

                return ProcessingResult.success(LogStatus.MESSAGE, "The perf metrics registry module was stopped.", true);
            }
            finally {
                synchronized (this.LIFECYCLE_LOCK) {
                    this.STOPPING = false;
                }
            }
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while stopping the perf metrics registry module.", e);
        }
    }

    // REGISTRATION — workload profile attaches metric labels and the
    // expected-elements baseline to the workload's series; scopeKey is
    // workloadId[/taskId] per the contract comment
    public ProcessingResult<Boolean> registerWorkloadProfile(
        LxWorkloadPerformanceProfileInt profile
    ) {
        try {
            if (profile == null)
                return ProcessingResult.error(LogStatus.ERROR, "Variable [profile] is null.");

            String workloadId = profile.getWorkloadId();

            if (workloadId == null || workloadId.trim().isEmpty())
                return ProcessingResult.error(LogStatus.ERROR, "Variable [profile.workloadId] is null or empty.");

            String taskId = profile.getTaskId();
            String scopeKey = taskId == null || taskId.trim().isEmpty() ?
                workloadId.trim() : workloadId.trim() + "/" + taskId.trim();

            WorkloadMetricSeries series = getOrCreateSeries(scopeKey);
            ProcessingResult<Boolean> updateResult = series.updateProfile(profile);

            if (!updateResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot register the workload profile for scope [" + scopeKey + "] because the series update failed.");

            return ProcessingResult.success(LogStatus.INFO, "The workload profile was registered for scope [" + scopeKey + "].", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while registering the workload profile.", e);
        }
    }

    public ProcessingResult<Boolean> unregisterWorkloadProfile(
        String workloadId
    ) {
        try {
            if (workloadId == null || workloadId.trim().isEmpty())
                return ProcessingResult.error(LogStatus.ERROR, "Variable [workloadId] is null or empty.");

            List<String> removedScopeKeys = new ArrayList<>();

            synchronized (this.SERIES_LOCK) {
                for (Map.Entry<String, WorkloadMetricSeries> entry : this.SERIES.entrySet()) {
                    if (workloadId.trim().equals(entry.getValue().getWorkloadId()))
                        removedScopeKeys.add(entry.getKey());
                }

                for (int i = 0; i < removedScopeKeys.size(); i++)
                    this.SERIES.remove(removedScopeKeys.get(i));
            }

            if (removedScopeKeys.isEmpty())
                return ProcessingResult.error(LogStatus.ERROR, "No metric series is registered for workload [" + workloadId + "].");

            return ProcessingResult.success(LogStatus.INFO, "The workload metric series were unregistered for workload [" + workloadId + "]; scopes [" + removedScopeKeys.size() + "].", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while unregistering the workload profile [" + workloadId + "].", e);
        }
    }

    // RECORD — quiet-path contract methods (LxPerfMetricsInt): the engine
    // calls these per task/batch, so routine results use
    // successWithoutOutput and never reach the sinks; summaries are
    // emitted on scope close / interval flush (PERF-08 owns persistence).
    // Unknown scopeKeys auto-create a bare series — recording must never
    // fail because a profile was not registered first.
    public ProcessingResult<Boolean> recordTaskLifecycle(
        String scopeKey,
        String phase,
        String outcome
    ) {
        try {
            if (!validateScopeKey(scopeKey))
                return ProcessingResult.error(LogStatus.ERROR, "Variable [scopeKey] is null or empty.");

            WorkloadMetricSeries series = getOrCreateSeries(scopeKey.trim());

            if (series == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot record the task lifecycle for scope [" + scopeKey + "] because the metric series is unavailable.");

            return series.recordLifecycle(phase, outcome);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording the task lifecycle for scope [" + scopeKey + "].", e);
        }
    }

    public ProcessingResult<Boolean> recordElements(
        String scopeKey,
        long count
    ) {
        try {
            if (!validateScopeKey(scopeKey))
                return ProcessingResult.error(LogStatus.ERROR, "Variable [scopeKey] is null or empty.");

            WorkloadMetricSeries series = getOrCreateSeries(scopeKey.trim());

            if (series == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot record the elements for scope [" + scopeKey + "] because the metric series is unavailable.");

            return series.recordElements(count);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording the elements for scope [" + scopeKey + "].", e);
        }
    }

    public ProcessingResult<Boolean> recordWorkerAllocation(
        String scopeKey,
        int allocatedWorkers,
        int activeWorkers
    ) {
        try {
            if (!validateScopeKey(scopeKey))
                return ProcessingResult.error(LogStatus.ERROR, "Variable [scopeKey] is null or empty.");

            WorkloadMetricSeries series = getOrCreateSeries(scopeKey.trim());

            if (series == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot record the worker allocation for scope [" + scopeKey + "] because the metric series is unavailable.");

            return series.recordWorkerAllocation(allocatedWorkers, activeWorkers);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording the worker allocation for scope [" + scopeKey + "].", e);
        }
    }

    // NAMED METRICS — PERF-10 facade surface for the §2.2 items the
    // frozen LxPerfMetricsInt contract cannot express (bytes processed,
    // cleanup actions, temp sweeps, per-cycle/queue-wait timers,
    // batch-size gauge, GC/pressure events). Same quiet-path contract as
    // the interface record methods; module-class public because the
    // contract signature is frozen — canonical metric names live on
    // PerfMetricsFacade
    public ProcessingResult<Boolean> recordNamedCounter(
        String scopeKey,
        String metricName,
        long delta
    ) {
        try {
            if (!validateScopeKey(scopeKey))
                return ProcessingResult.error(LogStatus.ERROR, "Variable [scopeKey] is null or empty.");

            WorkloadMetricSeries series = getOrCreateSeries(scopeKey.trim());

            if (series == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot record the metric counter for scope [" + scopeKey + "] because the metric series is unavailable.");

            return series.recordNamedCounter(metricName, delta);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording the metric counter for scope [" + scopeKey + "].", e);
        }
    }

    public ProcessingResult<Boolean> recordNamedTimer(
        String scopeKey,
        String metricName,
        long durationNanos
    ) {
        try {
            if (!validateScopeKey(scopeKey))
                return ProcessingResult.error(LogStatus.ERROR, "Variable [scopeKey] is null or empty.");

            WorkloadMetricSeries series = getOrCreateSeries(scopeKey.trim());

            if (series == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot record the metric timer for scope [" + scopeKey + "] because the metric series is unavailable.");

            return series.recordNamedTimer(metricName, durationNanos);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording the metric timer for scope [" + scopeKey + "].", e);
        }
    }

    public ProcessingResult<Boolean> recordNamedGauge(
        String scopeKey,
        String metricName,
        long value
    ) {
        try {
            if (!validateScopeKey(scopeKey))
                return ProcessingResult.error(LogStatus.ERROR, "Variable [scopeKey] is null or empty.");

            WorkloadMetricSeries series = getOrCreateSeries(scopeKey.trim());

            if (series == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot record the metric gauge for scope [" + scopeKey + "] because the metric series is unavailable.");

            return series.recordNamedGauge(metricName, value);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording the metric gauge for scope [" + scopeKey + "].", e);
        }
    }

    public ProcessingResult<Boolean> closeScope(
        String scopeKey
    ) {
        try {
            if (!validateScopeKey(scopeKey))
                return ProcessingResult.error(LogStatus.ERROR, "Variable [scopeKey] is null or empty.");

            WorkloadMetricSeries series = findSeries(scopeKey.trim());

            if (series == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot close the metric scope [" + scopeKey + "] because no series is registered for it.");

            ProcessingResult<Boolean> closeResult = series.close();

            if (!closeResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot close the metric scope [" + scopeKey + "] because the series close failed.");

            // PERF-08: task scopes get one aggregated scope-summary
            // record appended to the task's .perf.log through the LOG-04
            // controller; quiet-path, every absence degrades silently.
            // This MUST run before the eviction below — it reads the
            // closing series through fetchSeriesSnapshot
            this.PERSISTENCE.recordScopeClosed(this, scopeKey.trim());

            // D18 (RESOLVED: evict on close) — per-taskRun scope keys are
            // unique per run, so a closed series that stayed in SERIES
            // would grow the map without bound. remove(key, series)
            // drops only THIS instance: a late record that already
            // recreated the key keeps its fresh open series. Closed
            // scopes become non-queryable — fetchSeriesSnapshot and
            // fetchAllSeriesSnapshots report not-found for them; open
            // scopes are unaffected. No aggregate fold-in is required:
            // task scopes already persist their final snapshot through
            // recordScopeClosed above, workload scopes record their own
            // counters on the workloadRunId key, and no read path needs
            // a closed series post-close.
            synchronized (this.SERIES_LOCK) {
                this.SERIES.remove(scopeKey.trim(), series);
            }

            return ProcessingResult.success(LogStatus.INFO, "The metric scope [" + scopeKey + "] was closed and its series was evicted.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while closing the metric scope [" + scopeKey + "].", e);
        }
    }

    // READ — snapshot query API consumed by PERF-09 display and PERF-08
    // persistence; quiet-path reads like the PERF-04a fetch contract
    public ProcessingResult<PerfSample> fetchLatestSample() {
        try {
            PerfSample lastSample = this.LAST_SAMPLE;

            if (lastSample == null)
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "No perf sample has been captured yet.");

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The latest perf sample was fetched.", lastSample);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching the latest perf sample.", e);
        }
    }

    public ProcessingResult<List<PerfSample>> fetchSampleHistory() {
        try {
            List<PerfSample> historySnapshot = new ArrayList<>();

            synchronized (this.HISTORY_LOCK) {
                historySnapshot.addAll(this.HISTORY);
            }

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The perf sample history was fetched; samples [" + historySnapshot.size() + "].", historySnapshot);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching the perf sample history.", e);
        }
    }

    public ProcessingResult<WorkloadMetricSnapshot> fetchSeriesSnapshot(
        String scopeKey
    ) {
        try {
            if (!validateScopeKey(scopeKey))
                return ProcessingResult.error(LogStatus.ERROR, "Variable [scopeKey] is null or empty.");

            WorkloadMetricSeries series = findSeries(scopeKey.trim());

            if (series == null)
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "No metric series is registered for scope [" + scopeKey + "].");

            WorkloadMetricSnapshot snapshot = series.captureSnapshot();

            if (snapshot == null)
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "The metric series snapshot for scope [" + scopeKey + "] could not be captured.");

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The workload metric snapshot was fetched for scope [" + scopeKey + "].", snapshot);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching the workload metric snapshot for scope [" + scopeKey + "].", e);
        }
    }

    public ProcessingResult<List<WorkloadMetricSnapshot>> fetchAllSeriesSnapshots() {
        try {
            List<WorkloadMetricSeries> seriesSnapshot = new ArrayList<>();

            synchronized (this.SERIES_LOCK) {
                seriesSnapshot.addAll(this.SERIES.values());
            }

            List<WorkloadMetricSnapshot> snapshots = new ArrayList<>();

            for (int i = 0; i < seriesSnapshot.size(); i++) {
                WorkloadMetricSnapshot snapshot = seriesSnapshot.get(i).captureSnapshot();

                if (snapshot != null)
                    snapshots.add(snapshot);
            }

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The workload metric snapshots were fetched; scopes [" + snapshots.size() + "].", snapshots);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching the workload metric snapshots.", e);
        }
    }

    // SAMPLER — package-visible so unit tests drive ticks deterministically;
    // runs on the daemon scheduler thread in production
    void sampleTick() {
        try {
            if (!this.ACTIVE)
                return;

            long nowEpochMillis = System.currentTimeMillis();
            long nowNanos = System.nanoTime();

            // sibling-engine readings — each degrades independently
            MemorySample memorySample = fetchMemorySample();
            MemoryPressureState pressureState = fetchMemoryPressureState();
            GcStatsSnapshot gcStatsSnapshot = fetchGcStatsSnapshot();
            int activeAdaptiveDirectiveCount = fetchActiveAdaptiveDirectiveCount();

            // GC cumulative counters + per-window deltas
            long gcCollectionCount = -1L;
            long gcCollectionTimeMillis = -1L;
            long gcCollectionCountDelta = UNAVAILABLE;
            long gcCollectionTimeMillisDelta = UNAVAILABLE;
            long gcRecentEventCount = 0L;
            double gcAveragePauseMillis = -1.0;
            long gcMaxPauseMillis = UNAVAILABLE;

            long[] gcTotals = sumGcCounters();

            if (gcTotals != null) {
                gcCollectionCount = gcTotals[0];
                gcCollectionTimeMillis = gcTotals[1];

                if (this.prevGcCollectionCount >= 0L) {
                    gcCollectionCountDelta = gcCollectionCount - this.prevGcCollectionCount;
                    gcCollectionTimeMillisDelta = gcCollectionTimeMillis - this.prevGcCollectionTimeMillis;
                }

                this.prevGcCollectionCount = gcCollectionCount;
                this.prevGcCollectionTimeMillis = gcCollectionTimeMillis;
            }

            if (gcStatsSnapshot != null) {
                gcAveragePauseMillis = gcStatsSnapshot.getAveragePauseMillis();
                gcMaxPauseMillis = gcStatsSnapshot.getMaxPauseMillis();
                gcRecentEventCount = gcStatsSnapshot.getRecentEvents().size();
            }

            PerfSample perfSample = new PerfSample(
                nowEpochMillis,
                memorySample,
                gcCollectionCount,
                gcCollectionTimeMillis,
                gcCollectionCountDelta,
                gcCollectionTimeMillisDelta,
                gcAveragePauseMillis,
                gcMaxPauseMillis,
                gcRecentEventCount,
                this.THREAD_MX_BEAN == null ? 0 : this.THREAD_MX_BEAN.getThreadCount(),
                this.THREAD_MX_BEAN == null ? 0 : this.THREAD_MX_BEAN.getDaemonThreadCount(),
                this.THREAD_MX_BEAN == null ? 0 : this.THREAD_MX_BEAN.getPeakThreadCount(),
                this.RUNTIME_MX_BEAN == null ? UNAVAILABLE : this.RUNTIME_MX_BEAN.getUptime(),
                this.RUNTIME_MX_BEAN == null ? null : this.RUNTIME_MX_BEAN.getVmName(),
                this.OS_MX_BEAN == null ? -1.0 : this.OS_MX_BEAN.getSystemLoadAverage(),
                this.OS_MX_BEAN == null ? 0 : this.OS_MX_BEAN.getAvailableProcessors(),
                sanitizeCpuLoad(this.OS_MX_BEAN instanceof com.sun.management.OperatingSystemMXBean ?
                    ((com.sun.management.OperatingSystemMXBean) this.OS_MX_BEAN).getProcessCpuLoad() : -1.0),
                sanitizeCpuLoad(this.OS_MX_BEAN instanceof com.sun.management.OperatingSystemMXBean ?
                    ((com.sun.management.OperatingSystemMXBean) this.OS_MX_BEAN).getCpuLoad() : -1.0),
                fetchProcessRssBytes(),
                pressureState,
                activeAdaptiveDirectiveCount
            );

            int historyWindow = fetchHistoryWindow();

            synchronized (this.HISTORY_LOCK) {
                while (this.HISTORY.size() >= historyWindow)
                    this.HISTORY.pollFirst();

                this.HISTORY.addLast(perfSample);
            }

            this.LAST_SAMPLE = perfSample;

            // series housekeeping: roll per-window rates and apply the GC
            // correlation hint for scopes active inside the pause window
            applyGcCorrelation(gcStatsSnapshot, nowEpochMillis);
            rollSeriesWindows(nowNanos);

            this.LAST_TICK_EPOCH_MILLIS = nowEpochMillis;

            // PERF-08: the persistence flush rides this tick and applies
            // its own PERF_WORKLOAD_METRICS_FILE_LOG_INTERVAL_MS throttle
            this.PERSISTENCE.flushIfDue(this);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while sampling the perf metrics.", e);
        }
    }

    // TOOLS
    private WorkloadMetricSeries getOrCreateSeries(
        String scopeKey
    ) {
        try {
            synchronized (this.SERIES_LOCK) {
                WorkloadMetricSeries series = this.SERIES.get(scopeKey);

                if (series != null)
                    return series;

                series = new WorkloadMetricSeries(scopeKey);
                this.SERIES.put(scopeKey, series);

                return series;
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the workload metric series for scope [" + scopeKey + "].", e);
            return null;
        }
    }

    private WorkloadMetricSeries findSeries(
        String scopeKey
    ) {
        try {
            synchronized (this.SERIES_LOCK) {
                return this.SERIES.get(scopeKey);
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while finding the workload metric series for scope [" + scopeKey + "].", e);
            return null;
        }
    }

    private boolean validateScopeKey(
        String scopeKey
    ) {
        return scopeKey != null && !scopeKey.trim().isEmpty();
    }

    // GC correlation (sections/09 §2.2): counts pause events newer than
    // the previous tick and marks every series whose last activity falls
    // inside that window — hint data only, never attribution
    private void applyGcCorrelation(
        GcStatsSnapshot gcStatsSnapshot,
        long nowEpochMillis
    ) {
        try {
            if (gcStatsSnapshot == null || gcStatsSnapshot.getRecentEvents().isEmpty())
                return;

            long windowStartMillis = this.LAST_TICK_EPOCH_MILLIS;

            if (windowStartMillis < 0L)
                return;

            long pauseCount = 0L;

            for (int i = 0; i < gcStatsSnapshot.getRecentEvents().size(); i++) {
                long eventTimestamp = gcStatsSnapshot.getRecentEvents().get(i).getTimestampEpochMillis();

                if (eventTimestamp > windowStartMillis && eventTimestamp <= nowEpochMillis)
                    pauseCount++;
            }

            if (pauseCount <= 0L)
                return;

            List<WorkloadMetricSeries> seriesSnapshot = new ArrayList<>();

            synchronized (this.SERIES_LOCK) {
                seriesSnapshot.addAll(this.SERIES.values());
            }

            for (int i = 0; i < seriesSnapshot.size(); i++) {
                WorkloadMetricSeries series = seriesSnapshot.get(i);

                if (series.fetchLastActivityEpochMillis() >= windowStartMillis)
                    series.recordGcCorrelation(nowEpochMillis, pauseCount);
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while applying the GC correlation hints.", e);
        }
    }

    private void rollSeriesWindows(
        long nowNanos
    ) {
        try {
            List<WorkloadMetricSeries> seriesSnapshot = new ArrayList<>();

            synchronized (this.SERIES_LOCK) {
                seriesSnapshot.addAll(this.SERIES.values());
            }

            for (int i = 0; i < seriesSnapshot.size(); i++)
                seriesSnapshot.get(i).rollWindow(nowNanos);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while rolling the workload metric windows.", e);
        }
    }

    // sibling-engine reads — every lookup degrades independently so the
    // sample still lands when an engine is absent or not yet started
    private MemorySample fetchMemorySample() {
        try {
            LxMemoryManagementInt memoryManagement = ModuleManager.getModule(LxMemoryManagementInt.class);

            if (memoryManagement == null)
                return null;

            ProcessingResult<MemorySample> sampleResult = memoryManagement.fetchLatestSample();

            if (sampleResult == null || !sampleResult.getSuccess())
                return null;

            return sampleResult.getData();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching the latest memory sample for the perf metrics.", e);
            return null;
        }
    }

    private MemoryPressureState fetchMemoryPressureState() {
        try {
            LxMemoryManagementInt memoryManagement = ModuleManager.getModule(LxMemoryManagementInt.class);

            if (memoryManagement == null)
                return null;

            ProcessingResult<MemoryPressureState> stateResult = memoryManagement.fetchPressureState();

            if (stateResult == null || !stateResult.getSuccess())
                return null;

            return stateResult.getData();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching the memory pressure state for the perf metrics.", e);
            return null;
        }
    }

    private GcStatsSnapshot fetchGcStatsSnapshot() {
        try {
            LxGcMonitoringInt gcMonitoring = ModuleManager.getModule(LxGcMonitoringInt.class);

            if (gcMonitoring == null)
                return null;

            ProcessingResult<GcStatsSnapshot> snapshotResult = gcMonitoring.fetchGcStatsSnapshot();

            if (snapshotResult == null || !snapshotResult.getSuccess())
                return null;

            return snapshotResult.getData();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching the GC stats snapshot for the perf metrics.", e);
            return null;
        }
    }

    private int fetchActiveAdaptiveDirectiveCount() {
        try {
            LxAdaptivePolicyInt adaptivePolicy = ModuleManager.getModule(LxAdaptivePolicyInt.class);

            if (adaptivePolicy == null)
                return (int) UNAVAILABLE;

            // null scopeId selects global-scope directives per the contract
            ProcessingResult<List<AdaptiveDirective>> directivesResult =
                adaptivePolicy.fetchActiveDirectives(null);

            if (directivesResult == null || !directivesResult.getSuccess() || directivesResult.getData() == null)
                return (int) UNAVAILABLE;

            return directivesResult.getData().size();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching the active adaptive directive count for the perf metrics.", e);
            return (int) UNAVAILABLE;
        }
    }

    // JVM-wide GC counter totals — null when no beans are registered or
    // every bean reports unsupported (-1); [count, timeMillis]
    private long[] sumGcCounters() {
        try {
            if (this.GC_MX_BEANS.isEmpty())
                return null;

            long totalCount = 0L;
            long totalTimeMillis = 0L;
            boolean anySupported = false;

            for (int i = 0; i < this.GC_MX_BEANS.size(); i++) {
                GarbageCollectorMXBean gcMxBean = this.GC_MX_BEANS.get(i);

                if (gcMxBean == null)
                    continue;

                long collectionCount = gcMxBean.getCollectionCount();
                long collectionTime = gcMxBean.getCollectionTime();

                if (collectionCount >= 0L) {
                    totalCount += collectionCount;
                    anySupported = true;
                }

                if (collectionTime >= 0L)
                    totalTimeMillis += collectionTime;
            }

            if (!anySupported)
                return null;

            return new long[] { totalCount, totalTimeMillis };
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while summing the GC counters.", e);
            return null;
        }
    }

    private PerformanceTuningModule fetchTuningModule() {
        try {
            PerformanceTuningModule tuningModule = this.PERFORMANCE_TUNING_MODULE;

            if (tuningModule == null)
                tuningModule = ModuleManager.getPerformanceTuningModule();

            if (tuningModule == null)
                tuningModule = DEFAULT_TUNING_MODULE;

            return tuningModule;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the performance tuning module.", e);
            return DEFAULT_TUNING_MODULE;
        }
    }

    private long fetchSampleIntervalMs() {
        try {
            long intervalMs = fetchTuningModule().PERF_MONITOR_INTERVAL_MS;

            if (intervalMs < MIN_SAMPLE_INTERVAL_MS)
                intervalMs = MIN_SAMPLE_INTERVAL_MS;

            return intervalMs;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the perf metrics sample interval.", e);
            return DEFAULT_SAMPLE_INTERVAL_MS;
        }
    }

    private int fetchHistoryWindow() {
        try {
            int historyWindow = fetchTuningModule().PERF_METRICS_HISTORY_WINDOW;

            if (historyWindow <= 0)
                historyWindow = DEFAULT_HISTORY_WINDOW;

            return historyWindow;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the perf metrics history window.", e);
            return DEFAULT_HISTORY_WINDOW;
        }
    }

    private static double sanitizeCpuLoad(
        double cpuLoad
    ) {
        try {
            if (cpuLoad < 0.0 || Double.isNaN(cpuLoad))
                return -1.0;

            return cpuLoad;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while sanitizing the CPU load reading.", e);
            return -1.0;
        }
    }

    // process RSS proxy — com.sun.management.OperatingSystemMXBean exposes
    // the committed virtual memory size, the closest portable reading to
    // process RSS; a plain java.lang.management bean on a non-HotSpot JVM
    // degrades the field to -1
    private long fetchProcessRssBytes() {
        try {
            if (!(this.OS_MX_BEAN instanceof com.sun.management.OperatingSystemMXBean))
                return UNAVAILABLE;

            return ((com.sun.management.OperatingSystemMXBean) this.OS_MX_BEAN).getCommittedVirtualMemorySize();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching the process RSS for the perf metrics.", e);
            return UNAVAILABLE;
        }
    }

    // bounded drain mirrors ExecutionWorkerPoolModule.shutdown: a live
    // sampler tick finishes inside the drain window; a hung tick is
    // interrupted through shutdownNow and given one short bounded wait,
    // so stop() never returns while leaving an unbounded scheduler behind
    private void shutdownSamplerScheduler(
        ScheduledExecutorService scheduler
    ) {
        try {
            scheduler.shutdown();

            if (awaitSchedulerTermination(scheduler, SCHEDULER_SHUTDOWN_DRAIN_MS))
                return;

            ProcessingResult.error(LogStatus.WARNING, "The perf metrics registry sampler did not drain within [" + SCHEDULER_SHUTDOWN_DRAIN_MS + "] ms, forcing shutdownNow.");
            scheduler.shutdownNow();
            awaitSchedulerTermination(scheduler, SCHEDULER_SHUTDOWN_FORCE_AWAIT_MS);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while shutting down the perf metrics registry sampler.", e);
        }
    }

    private boolean awaitSchedulerTermination(
        ScheduledExecutorService scheduler,
        long timeoutMillis
    ) {
        try {
            return scheduler.awaitTermination(timeoutMillis, TimeUnit.MILLISECONDS);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            scheduler.shutdownNow();
            return false;
        }
    }

    private ScheduledExecutorService createSamplerScheduler() {
        return Executors.newSingleThreadScheduledExecutor(new ThreadFactory() {
            @Override
            public Thread newThread(
                Runnable runnable
            ) {
                Thread samplerThread = new Thread(runnable);
                samplerThread.setName("perf-metrics-registry");
                samplerThread.setDaemon(true);
                return samplerThread;
            }
        });
    }
}
