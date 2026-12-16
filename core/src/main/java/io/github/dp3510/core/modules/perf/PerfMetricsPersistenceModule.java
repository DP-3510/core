package io.github.dp3510.core.modules.perf;
// java
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.performance.LxMemoryManagementInt;
import io.github.dp3510.core.modules.DebuggingModule;
import io.github.dp3510.core.modules.PerformanceTuningModule;
import io.github.dp3510.core.modules.perf.models.MemorySample;
import io.github.dp3510.core.modules.perf.models.PerfSample;
import io.github.dp3510.core.modules.perf.models.WorkloadMetricSnapshot;
import io.github.dp3510.core.tools.debugging.FileLoggingControllerModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.debugging.TaskLogSessionControllerModule;

// perf-metrics persistence component (sections/09 §2.3, PERF-08) — owned by
// PerfMetricsRegistryModule, which starts/stops it with its own lifecycle
// and drives flushIfDue() on every sampler tick, so persistence shares the
// collector's headless daemon and never opens its own scheduler or file
// handles. Two throttled channels per PERF_WORKLOAD_METRICS_FILE_LOG_INTERVAL_MS
// (default 60000 ms, gated by PERF_WORKLOAD_METRICS_FILE_LOG_ENABLED —
// disabled config produces zero writes):
//   1. file sink + console: one INFO ProcessingResult per line — the
//      [perf-stats]/[execution-metrics] precedent — landing in
//      info.log/core.log per the existing FileLogSink level modes;
//   2. terminal session capture: the same lines mirrored through
//      FileLoggingControllerModule.recordTerminalSessionEntry under a
//      [perf-metrics]/[perf-workload] prefix + timestamp.
// Per-workload summary lines carry scope key, tasks done/in-flight,
// elements, average/last task duration, window rates, worker gauges,
// outcome counters, closed flag and allocated MB (read from the
// PERF-04b MemoryScopeRegistry via the module-class
// MemoryManagerModule.fetchScopeAllocatedBytes accessor — the frozen
// LxMemoryManagementInt contract has no scope-allocation read; -1 when
// the memory engine or the scope is absent). Per-task aggregation rides
// the LOG-04 registry: on closeScope of a task scope (scopeKey contains
// '/') the registry calls recordScopeClosed, which appends one
// event=scope-summary key=value record through
// TaskLogSessionControllerModule.recordTaskPerformance — the SAME writer
// registry the engine's LOG-06 emission uses, so no second writer per
// task exists and FILE_LOGGING_TASK_LOGS_ENABLED gating is inherited.
// The perf-file slug is the scope's task segment (contract
// workloadId[/taskId]); engine run-scoped keys
// (workloadRunId/taskRunId) therefore summarize into a per-run-instance
// <taskRunId>.perf.log sibling of the engine's <taskId>.perf.log — the
// record itself carries the full scope key for attribution. The §2.3
// dedicated perf-metrics.log file was resolved as NOT implemented: the
// single LogOutput FILE_SINK slot is already owned by FileLogSinkModule
// and the session-file mirror covers the session-tree requirement, so
// no tools/debugging sink composite was added (open-question decision,
// flagged for review). No ProcessingResult is constructed inside
// FLUSH_LOCK (T-0002): the throttle check-and-set only moves a timestamp.
public class PerfMetricsPersistenceModule {

    // VARIABLES
    private static final long DEFAULT_FLUSH_INTERVAL_MS = 60000L;
    private static final double NANOS_PER_MILLI = 1_000_000.0;
    private static final double BYTES_PER_MB = 1_000_000.0;
    private static final String SESSION_ENTRY_PREFIX = "[perf-metrics]";
    private static final String SAMPLE_LINE_PREFIX = "[perf-metrics]";
    private static final String WORKLOAD_LINE_PREFIX = "[perf-workload]";
    private static final String UNAVAILABLE = "-1";
    private static final DateTimeFormatter SESSION_ENTRY_TIMESTAMP_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");
    private static final PerformanceTuningModule DEFAULT_TUNING_MODULE = new PerformanceTuningModule();

    private final Object FLUSH_LOCK;
    private final PerformanceTuningModule PERFORMANCE_TUNING_MODULE;

    private volatile long LAST_FLUSH_EPOCH_MILLIS;
    private volatile boolean ACTIVE;

    // CONSTRUCTORS
    // the registry is passed per call instead of held as a field: the
    // owning PerfMetricsRegistryModule constructs this component in its
    // own constructor, so a stored back-reference would be a `this`
    // escape before the registry is fully initialized (-Werror)
    public PerfMetricsPersistenceModule(
        PerformanceTuningModule performanceTuningModule
    ) {
        this.FLUSH_LOCK = new Object();
        this.PERFORMANCE_TUNING_MODULE = performanceTuningModule;

        this.LAST_FLUSH_EPOCH_MILLIS = 0L;
        this.ACTIVE = false;
    }

    // GETTERS & SETTERS
    public boolean isActive() { return this.ACTIVE; }

    // LIFECYCLE — driven by the owning registry; persistence has no
    // scheduler of its own (flushIfDue rides the registry sampler tick)
    public ProcessingResult<Boolean> start(

    ) {
        try {
            synchronized (this.FLUSH_LOCK) {
                this.ACTIVE = true;
                this.LAST_FLUSH_EPOCH_MILLIS = 0L;
            }

            return ProcessingResult.success(LogStatus.INFO, "The perf metrics persistence was started.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while starting the perf metrics persistence.", e);
        }
    }

    public ProcessingResult<Boolean> stop(

    ) {
        try {
            this.ACTIVE = false;

            return ProcessingResult.success(LogStatus.INFO, "The perf metrics persistence was stopped.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while stopping the perf metrics persistence.", e);
        }
    }

    // FLUSH — called by the registry sampler tick; throttled by
    // PERF_WORKLOAD_METRICS_FILE_LOG_INTERVAL_MS and fully gated by
    // PERF_WORKLOAD_METRICS_FILE_LOG_ENABLED so a disabled config writes
    // nothing. The throttle check-and-set happens inside FLUSH_LOCK and
    // every ProcessingResult is constructed after it is released
    void flushIfDue(
        PerfMetricsRegistryModule registry
    ) {
        try {
            if (!isFlushable(registry))
                return;

            long intervalMs = fetchFlushIntervalMs();
            long nowEpochMillis = System.currentTimeMillis();

            synchronized (this.FLUSH_LOCK) {
                if (nowEpochMillis - this.LAST_FLUSH_EPOCH_MILLIS < intervalMs)
                    return;

                this.LAST_FLUSH_EPOCH_MILLIS = nowEpochMillis;
            }

            flush(registry);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while flushing the perf metrics persistence.", e);
        }
    }

    // forced flush for tests and explicit consumers — same gates minus
    // the throttle; the throttle timestamp is reset so the next
    // flushIfDue waits a full interval again
    public ProcessingResult<Boolean> flushNow(
        PerfMetricsRegistryModule registry
    ) {
        try {
            if (!this.ACTIVE || registry == null || !registry.isActive())
                return ProcessingResult.success(LogStatus.INFO, "The perf metrics persistence is not active; nothing was flushed.", false);

            if (!fetchFileLogEnabled())
                return ProcessingResult.success(LogStatus.INFO, "The perf metrics file logging is disabled; nothing was flushed.", false);

            synchronized (this.FLUSH_LOCK) {
                this.LAST_FLUSH_EPOCH_MILLIS = System.currentTimeMillis();
            }

            flush(registry);

            return ProcessingResult.success(LogStatus.INFO, "The perf metrics persistence was flushed.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while flushing the perf metrics persistence.", e);
        }
    }

    // SCOPE CLOSE — called by the registry after a successful closeScope;
    // task scopes (scopeKey contains '/') get one aggregated
    // event=scope-summary record appended to the task's .perf.log via the
    // LOG-04 controller. Quiet-path like the registry record methods —
    // the engine calls closeScope per task, so routine results stay
    // output-free and every absence degrades silently
    void recordScopeClosed(
        PerfMetricsRegistryModule registry,
        String scopeKey
    ) {
        try {
            if (!isFlushable(registry))
                return;

            if (scopeKey == null)
                return;

            int separatorIndex = scopeKey.lastIndexOf('/');

            if (separatorIndex < 0 || separatorIndex == scopeKey.length() - 1)
                return;

            String taskSlug = scopeKey.substring(separatorIndex + 1);

            ProcessingResult<WorkloadMetricSnapshot> snapshotResult = registry.fetchSeriesSnapshot(scopeKey);

            if (snapshotResult == null || !snapshotResult.getSuccess() || snapshotResult.getData() == null)
                return;

            TaskLogSessionControllerModule taskLogController = fetchTaskLogController();

            if (taskLogController == null)
                return;

            taskLogController.recordTaskPerformance(taskSlug, buildScopeSummaryRecord(snapshotResult.getData()));
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording the closed metric scope [" + scopeKey + "].", e);
        }
    }

    // FLUSH INTERNAL — gathers the latest PerfSample plus every workload
    // series snapshot OUTSIDE any lock, then emits one INFO
    // ProcessingResult + one session-file mirror per line; a missing
    // sample or empty series set simply yields fewer lines
    private void flush(
        PerfMetricsRegistryModule registry
    ) {
        try {
            PerfSample perfSample = null;
            ProcessingResult<PerfSample> sampleResult = registry.fetchLatestSample();

            if (sampleResult != null && sampleResult.getSuccess())
                perfSample = sampleResult.getData();

            List<WorkloadMetricSnapshot> snapshots = new ArrayList<>();
            ProcessingResult<List<WorkloadMetricSnapshot>> snapshotsResult = registry.fetchAllSeriesSnapshots();

            if (snapshotsResult != null && snapshotsResult.getSuccess() && snapshotsResult.getData() != null)
                snapshots.addAll(snapshotsResult.getData());

            if (perfSample != null)
                emitPersistedLine(buildSampleLine(perfSample), SESSION_ENTRY_PREFIX);

            for (int i = 0; i < snapshots.size(); i++)
                emitPersistedLine(buildWorkloadLine(snapshots.get(i)), WORKLOAD_LINE_PREFIX);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while writing the perf metrics persistence lines.", e);
        }
    }

    // one line reaches both channels: the INFO ProcessingResult is the
    // single allowed sink path into info.log/core.log (level modes
    // apply), the session mirror goes through the terminal session
    // capture and is skipped silently when no capture session is active
    private void emitPersistedLine(
        String line,
        String sessionPrefix
    ) {
        try {
            if (line == null || line.isEmpty())
                return;

            ProcessingResult.success(LogStatus.INFO, line, true);

            writeSessionFileEntry(sessionPrefix, line);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while emitting the perf metrics persistence line.", e);
        }
    }

    private void writeSessionFileEntry(
        String sessionPrefix,
        String line
    ) {
        try {
            FileLoggingControllerModule fileLoggingController = ModuleManager.getFileLoggingControllerModule();

            if (fileLoggingController == null)
                return;

            String sessionEntry = sessionPrefix + " " + fetchSessionEntryTimestamp() + " " + line;
            ProcessingResult<Boolean> sessionEntryResult = fileLoggingController.recordTerminalSessionEntry(sessionEntry);

            if (sessionEntryResult == null || !sessionEntryResult.getSuccess())
                ProcessingResult.error(LogStatus.ERROR, "Cannot write the perf metrics entry into the terminal session file.");
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while writing the perf metrics session entry.", e);
        }
    }

    // the timestamp matches the [date] [time] log prefix of
    // ProcessingResult, including the configured toggle-time offset
    // (same helper shape as PerformanceMonitorModule)
    private String fetchSessionEntryTimestamp() {
        try {
            DebuggingModule debuggingModule = ModuleManager.getDebuggingModule();

            if (debuggingModule == null)
                debuggingModule = new DebuggingModule();

            return ZonedDateTime.now().minusHours(debuggingModule.TOGGLE_TIME_HOURS).format(SESSION_ENTRY_TIMESTAMP_FORMATTER);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the perf metrics session entry timestamp.", e);
            return ZonedDateTime.now().format(SESSION_ENTRY_TIMESTAMP_FORMATTER);
        }
    }

    // LINE BUILDERS — key=value records in the engine-owned .perf.log
    // schema style; unavailable readings render as -1 per the
    // PerfSample/WorkloadMetricSnapshot convention
    private String buildSampleLine(
        PerfSample perfSample
    ) {
        try {
            StringBuilder line = new StringBuilder(SAMPLE_LINE_PREFIX);
            MemorySample memorySample = perfSample.getMemorySample();

            line.append(" heapUsedMB=").append(toMegabytes(memorySample == null ? -1L : memorySample.getHeapUsedBytes()));
            line.append(" heapMaxMB=").append(toMegabytes(memorySample == null ? -1L : memorySample.getHeapMaxBytes()));
            line.append(" heapPct=").append(memorySample == null ? UNAVAILABLE : formatDecimal(memorySample.getHeapUsedPercent()));
            line.append(" nonHeapUsedMB=").append(toMegabytes(memorySample == null ? -1L : memorySample.getNonHeapUsedBytes()));
            line.append(" directUsedMB=").append(toMegabytes(memorySample == null ? -1L : memorySample.getDirectBufferUsedBytes()));
            line.append(" allocTotalMB=").append(toMegabytes(memorySample == null ? -1L : memorySample.getAllocatedTotalBytes()));
            line.append(" allocRateMBps=").append(memorySample == null || memorySample.getAllocationRateBytesPerSec() < 0.0 ?
                UNAVAILABLE : formatDecimal(memorySample.getAllocationRateBytesPerSec() / BYTES_PER_MB));
            line.append(" gcCount=").append(perfSample.getGcCollectionCount());
            line.append(" gcTimeMs=").append(perfSample.getGcCollectionTimeMillis());
            line.append(" gcDelta=").append(perfSample.getGcCollectionCountDelta());
            line.append(" gcTimeDeltaMs=").append(perfSample.getGcCollectionTimeMillisDelta());
            line.append(" gcAvgPauseMs=").append(formatDecimal(perfSample.getGcAveragePauseMillis()));
            line.append(" gcMaxPauseMs=").append(perfSample.getGcMaxPauseMillis());
            line.append(" gcRecentEvents=").append(perfSample.getGcRecentEventCount());
            line.append(" threads=").append(perfSample.getThreadCount());
            line.append(" processCpu=").append(formatDecimal(perfSample.getProcessCpuLoad()));
            line.append(" systemCpu=").append(formatDecimal(perfSample.getSystemCpuLoad()));
            line.append(" processRssMB=").append(toMegabytes(perfSample.getProcessRssBytes()));
            line.append(" pressure=").append(perfSample.getMemoryPressureState() == null ?
                "none" : perfSample.getMemoryPressureState().name());
            line.append(" directives=").append(perfSample.getActiveAdaptiveDirectiveCount());
            line.append(" uptimeMs=").append(perfSample.getUptimeMillis());

            return line.toString();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the perf metrics sample line.", e);
            return null;
        }
    }

    private String buildWorkloadLine(
        WorkloadMetricSnapshot snapshot
    ) {
        try {
            StringBuilder line = new StringBuilder(WORKLOAD_LINE_PREFIX);

            line.append(" scope=").append(snapshot.getScopeKey());
            line.append(" workload=").append(nullToDash(snapshot.getWorkloadId()));
            line.append(" task=").append(nullToDash(snapshot.getTaskId()));
            line.append(" tasks=").append(snapshot.getTaskDurationCount());
            line.append(" inFlight=").append(snapshot.getInFlightTasks());
            line.append(" elements=").append(snapshot.getElementsProcessed());
            line.append(" avgTaskMs=").append(formatAverageTaskMs(snapshot));
            line.append(" lastTaskMs=").append(snapshot.getLastTaskDurationNanos() < 0L ?
                UNAVAILABLE : formatDecimal((double) snapshot.getLastTaskDurationNanos() / NANOS_PER_MILLI));
            line.append(" tasksPerMin=").append(formatRate(snapshot.getLastWindowTasksPerMinute()));
            line.append(" elementsPerSec=").append(formatRate(snapshot.getLastWindowElementsPerSecond()));
            line.append(" workers=").append(snapshot.getActiveWorkers()).append('/').append(snapshot.getAllocatedWorkers());
            line.append(" peakWorkers=").append(snapshot.getPeakActiveWorkers());
            line.append(" allocMB=").append(fetchScopeAllocatedMegabytes(snapshot.getScopeKey()));
            line.append(" closed=").append(snapshot.isClosed());

            appendOutcomeCounts(line, snapshot);

            return line.toString();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the workload metric line for scope [" + snapshot.getScopeKey() + "].", e);
            return null;
        }
    }

    private String buildScopeSummaryRecord(
        WorkloadMetricSnapshot snapshot
    ) {
        try {
            StringBuilder record = new StringBuilder("event=scope-summary");

            record.append(" scope=").append(snapshot.getScopeKey());
            record.append(" tasks=").append(snapshot.getTaskDurationCount());
            record.append(" inFlight=").append(snapshot.getInFlightTasks());
            record.append(" elements=").append(snapshot.getElementsProcessed());
            record.append(" durationTotalNanos=").append(snapshot.getTaskDurationNanosTotal());
            record.append(" durationAvgNanos=").append(snapshot.getTaskDurationCount() > 0L ?
                snapshot.getTaskDurationNanosTotal() / snapshot.getTaskDurationCount() : -1L);
            record.append(" lastDurationNanos=").append(snapshot.getLastTaskDurationNanos());
            record.append(" workersActive=").append(snapshot.getActiveWorkers());
            record.append(" workersAllocated=").append(snapshot.getAllocatedWorkers());
            record.append(" allocBytes=").append(fetchScopeAllocatedBytes(snapshot.getScopeKey()));
            record.append(" closed=").append(snapshot.isClosed());

            appendOutcomeCounts(record, snapshot);

            return record.toString();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the scope summary record for scope [" + snapshot.getScopeKey() + "].", e);
            return null;
        }
    }

    private void appendOutcomeCounts(
        StringBuilder target,
        WorkloadMetricSnapshot snapshot
    ) {
        try {
            for (Map.Entry<String, Long> outcomeEntry : snapshot.getOutcomeCounts().entrySet())
                target.append(" outcome.").append(outcomeEntry.getKey()).append('=').append(outcomeEntry.getValue().longValue());
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while appending the outcome counts for scope [" + snapshot.getScopeKey() + "].", e);
        }
    }

    // per-scope allocation read — the PERF-04b MemoryScopeRegistry
    // cumulative allocated bytes exposed through the module-class
    // MemoryManagerModule accessor (the frozen LxMemoryManagementInt
    // contract has no scope-allocation read). Allocation counters are
    // ThreadMXBean-based and JVM-dependent: unsupported engines, absent
    // scopes and foreign LxMemoryManagementInt implementations all
    // degrade to -1
    private long fetchScopeAllocatedBytes(
        String scopeKey
    ) {
        try {
            LxMemoryManagementInt memoryManagement = ModuleManager.getModule(LxMemoryManagementInt.class);

            if (!(memoryManagement instanceof MemoryManagerModule))
                return -1L;

            ProcessingResult<Long> allocatedResult =
                ((MemoryManagerModule) memoryManagement).fetchScopeAllocatedBytes(scopeKey);

            if (allocatedResult == null || !allocatedResult.getSuccess() || allocatedResult.getData() == null)
                return -1L;

            return allocatedResult.getData().longValue();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching the scope allocated bytes [" + scopeKey + "].", e);
            return -1L;
        }
    }

    private String fetchScopeAllocatedMegabytes(
        String scopeKey
    ) {
        long allocatedBytes = fetchScopeAllocatedBytes(scopeKey);

        if (allocatedBytes < 0L)
            return UNAVAILABLE;

        return formatDecimal((double) allocatedBytes / BYTES_PER_MB);
    }

    private TaskLogSessionControllerModule fetchTaskLogController() {
        try {
            FileLoggingControllerModule fileLoggingController = ModuleManager.getFileLoggingControllerModule();

            if (fileLoggingController == null)
                return null;

            TaskLogSessionControllerModule taskLogController = fileLoggingController.getTaskLogSessionController();

            return taskLogController != null && taskLogController.isActive() ? taskLogController : null;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching the task log session controller.", e);
            return null;
        }
    }

    // shared gates for both flush and scope-close emission: component
    // active, owning registry active and the PERF-08 file-log flag on
    private boolean isFlushable(
        PerfMetricsRegistryModule registry
    ) {
        try {
            if (!this.ACTIVE || registry == null || !registry.isActive())
                return false;

            return fetchFileLogEnabled();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while checking the perf metrics persistence gates.", e);
            return false;
        }
    }

    private boolean fetchFileLogEnabled() {
        try {
            return fetchTuningModule().PERF_WORKLOAD_METRICS_FILE_LOG_ENABLED;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the perf metrics file logging flag.", e);
            return false;
        }
    }

    private long fetchFlushIntervalMs() {
        try {
            long intervalMs = fetchTuningModule().PERF_WORKLOAD_METRICS_FILE_LOG_INTERVAL_MS;

            if (intervalMs <= 0L)
                intervalMs = DEFAULT_FLUSH_INTERVAL_MS;

            return intervalMs;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the perf metrics file log interval.", e);
            return DEFAULT_FLUSH_INTERVAL_MS;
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

    private String formatAverageTaskMs(
        WorkloadMetricSnapshot snapshot
    ) {
        try {
            if (snapshot.getTaskDurationCount() <= 0L)
                return UNAVAILABLE;

            return formatDecimal((double) snapshot.getTaskDurationNanosTotal() / snapshot.getTaskDurationCount() / NANOS_PER_MILLI);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while formatting the average task duration for scope [" + snapshot.getScopeKey() + "].", e);
            return UNAVAILABLE;
        }
    }

    private String formatRate(
        double rate
    ) {
        try {
            if (rate < 0.0)
                return UNAVAILABLE;

            return formatDecimal(rate);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while formatting the metric rate.", e);
            return UNAVAILABLE;
        }
    }

    private String toMegabytes(
        long bytes
    ) {
        try {
            if (bytes < 0L)
                return UNAVAILABLE;

            return formatDecimal((double) bytes / BYTES_PER_MB);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while formatting the megabyte value.", e);
            return UNAVAILABLE;
        }
    }

    private String formatDecimal(
        double value
    ) {
        try {
            if (value < 0.0 || Double.isNaN(value))
                return UNAVAILABLE;

            return String.format(Locale.ROOT, "%.1f", value);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while formatting the decimal value.", e);
            return UNAVAILABLE;
        }
    }

    private String nullToDash(
        String value
    ) {
        return value == null || value.isEmpty() ? "-" : value;
    }
}
