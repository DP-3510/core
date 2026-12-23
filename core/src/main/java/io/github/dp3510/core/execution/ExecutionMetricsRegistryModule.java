package io.github.dp3510.core.execution;
// java
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;
// mvn
// own
import io.github.dp3510.core.execution.models.ExecutionMetricSeries;
import io.github.dp3510.core.execution.models.ExecutionMetricsSnapshot;
import io.github.dp3510.core.execution.models.TaskRun;
import io.github.dp3510.core.execution.models.TaskRunOutcome;
import io.github.dp3510.core.execution.models.WorkloadRunResult;
import io.github.dp3510.core.execution.models.WorkloadOutcome;
import io.github.dp3510.core.interfaces.execution.LxExecutionMetricsInt;
import io.github.dp3510.core.interfaces.lifecycle.LxTeardownInt;
import io.github.dp3510.core.interfaces.lifecycle.TeardownOwnership;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.DebuggingModule;
import io.github.dp3510.core.tools.debugging.FileLoggingControllerModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// engine-owned execution metrics registry (sections/05 §5.7, research/
// observability-progress.md §6.1) — the ExecutionMetricsRegistryModule named
// by the component map. Implements the consumer-facing LxExecutionMetricsInt
// (registered under that contract type) AND exposes the engine-side
// recordTaskCompletion/recordWorkloadCompletion entry points the execution
// manager calls on every task/workload terminal transition.
//
// Series are keyed by scope: workload-run scope = workloadRunId, task-run
// scope = workloadRunId + "/" + taskRunId (see the scope-key helpers); the
// module-level LxExecutionMetricsInt methods write to GLOBAL_SCOPE_KEY.
// Consumers receive scoped handles via createWorkloadMetricsHandle /
// createTaskMetricsHandle / createMetricsHandle — never the module itself —
// so their named counters/timers land under the right run.
//
// All per-record writes are quiet-path: they return *WithoutOutput results
// and never emit a log record per metric write. The only output is the
// optional throttled metrics file line (ProcessingResult INFO, same single
// sink pattern as PerformanceMonitor.writeStatsFileEntry) gated by
// metricsEnabled + metricsLogIntervalMs — pushed in via the constructor or
// updateMetricsConfiguration once ExecutionModule (EXE-15/EXE-17) exists;
// defaults match the §6.3 ExecutionModule defaults (enabled, 60000 ms).
//
// lifecycle-hardening b-03: implements LxTeardownInt so the shutdown
// teardown walk releases the bounded series maps on NON-exiting
// shutdowns (heap release — the maps are already bounded at
// MAX_TRACKED_SCOPES, clearing is not a correctness fix). Post-stop
// record paths take the same quiet success-skip shape as
// metricsEnabled=false.
public class ExecutionMetricsRegistryModule implements LxExecutionMetricsInt, LxTeardownInt {

    // VARIABLES
    public static final String GLOBAL_SCOPE_KEY = "global";
    public static final boolean DEFAULT_METRICS_ENABLED = true;
    public static final long DEFAULT_METRICS_LOG_INTERVAL_MS = 60000;
    // bound on tracked scopes so a long-lived process cannot grow the series
    // map without limit; oldest scope is evicted first (FIFO)
    public static final int MAX_TRACKED_SCOPES = 4096;

    // canonical engine metric names recorded by recordTaskCompletion /
    // recordWorkloadCompletion; consumers may add their own named metrics
    // through the scoped handles
    public static final String METRIC_TASKS_TOTAL = "tasks.total";
    public static final String METRIC_TASK_DURATION_NANOS = "task.duration.nanos";
    public static final String METRIC_ITEMS_PROCESSED = "items.processed";
    public static final String METRIC_WORKLOADS_TOTAL = "workloads.total";
    public static final String METRIC_WORKLOAD_DURATION_NANOS = "workload.duration.nanos";
    // b-05 — leaked-permit accounting written by ExecutionWorkerPoolModule
    // on GLOBAL_SCOPE: the gauge is the live count of semaphore units
    // still held by owners declared abandoned (self-heals as zombies
    // release); the counter is monotonic — incremented once per leaked
    // unit at abandon time so the leak rate survives gauge recovery
    public static final String METRIC_PERMITS_LEAKED_UNITS = "execution.permits.leaked.units";
    public static final String METRIC_PERMITS_LEAKED_TOTAL = "execution.permits.leaked.total";
    // b-06 — GLOBAL-scope counter incremented once per run whose
    // abandon-escalation WARNING fired because at least one task token
    // is a foreign LxCancellationTokenInt the interrupt escalation
    // cannot reach (cooperative-cancel-only degradation made loud)
    public static final String METRIC_CANCELLATION_ESCALATION_DEGRADED = "execution.cancellation.escalation.degraded";

    private static final String SESSION_ENTRY_PREFIX = "[execution-metrics]";
    private static final DateTimeFormatter SESSION_ENTRY_TIMESTAMP_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");

    private final ConcurrentHashMap<String, ExecutionMetricSeries> seriesByScope;
    private final ConcurrentLinkedQueue<String> scopeOrder;
    private final Object throttleLock;

    private volatile boolean metricsEnabled;
    private volatile long metricsLogIntervalMs;
    // hard-A/B-WALL-CLOCK-WINDOWS — throttle bookkeeping is monotonic
    // nanoTime, never wall clock: a backward/forward wall-clock step
    // (NTP sync, manual change) must not stall or burst the file line.
    // 0 is the "never written" sentinel so the first record always
    // emits regardless of the nanoTime origin sign
    private volatile long lastMetricsFileWriteAtNanos;

    // lifecycle-hardening b-03: set by stop() after the series maps are
    // cleared; every record path checks it and takes the quiet
    // success-skip branch so a straggler write can neither recreate a
    // series nor emit a metrics file line after teardown
    private volatile boolean stopped;

    // ur-08b disposition: seriesByScope + scopeOrder stay consumer-side
    // concurrency structures, NOT a universal-registry store — every
    // metric write is quiet-path (a RegistryModule register/replace would
    // emit a ProcessingResult log per new scope, violating the
    // per-record silence contract) and FIFO eviction at
    // MAX_TRACKED_SCOPES has no store equivalent. Documented in
    // plan/universal-registry/research/ur-08-disposition.md

    // CONSTRUCTORS
    public ExecutionMetricsRegistryModule(

    ) {
        this(DEFAULT_METRICS_ENABLED, DEFAULT_METRICS_LOG_INTERVAL_MS);
    }

    public ExecutionMetricsRegistryModule(
        boolean metricsEnabled,
        long metricsLogIntervalMs
    ) {
        this.seriesByScope = new ConcurrentHashMap<>();
        this.scopeOrder = new ConcurrentLinkedQueue<>();
        this.throttleLock = new Object();
        this.metricsEnabled = metricsEnabled;
        // negative interval is meaningless — clamp to 0 (file line off)
        this.metricsLogIntervalMs = Math.max(0, metricsLogIntervalMs);
        this.lastMetricsFileWriteAtNanos = 0L;
        this.stopped = false;
    }

    // GETTERS & SETTERS
    public boolean isMetricsEnabled() { return this.metricsEnabled; }
    public long getMetricsLogIntervalMs() { return this.metricsLogIntervalMs; }
    public long getLastMetricsFileWriteAtNanos() { return this.lastMetricsFileWriteAtNanos; }

    // VALIDATORS
    private boolean validateMetricName(
        String metricName
    ) {
        try {
            if (metricName == null || metricName.isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [metricName] is null or empty.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating execution metric name.", e);
            return false;
        }
    }

    private boolean validateScopeKey(
        String scopeKey
    ) {
        try {
            if (scopeKey == null || scopeKey.isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [scopeKey] is null or empty.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating execution metric scope key.", e);
            return false;
        }
    }

    // SCOPE KEYS — canonical key scheme shared with the execution manager so
    // consumer-scoped handles and engine completion records land in the same
    // series
    public static String workloadScopeKey(
        String workloadRunId
    ) {
        return workloadRunId;
    }

    public static String taskScopeKey(
        String workloadRunId,
        String taskRunId
    ) {
        return workloadRunId + "/" + taskRunId;
    }

    // CONFIGURATION — the ExecutionModule values (EXE-15/EXE-17) are pushed in
    // here by the wiring step; defaults already match §6.3 until then
    public ProcessingResult<Boolean> updateMetricsConfiguration(
        boolean metricsEnabled,
        long metricsLogIntervalMs
    ) {
        try {
            if (metricsLogIntervalMs < 0) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [metricsLogIntervalMs] has an invalid value [" + metricsLogIntervalMs + "].");
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");
            }

            this.metricsEnabled = metricsEnabled;
            this.metricsLogIntervalMs = metricsLogIntervalMs;

            return ProcessingResult.success(LogStatus.INFO, "Execution metrics configuration updated; enabled [" + metricsEnabled + "], log interval [" + metricsLogIntervalMs + "] ms.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while updating execution metrics configuration.", e);
        }
    }

    // LxExecutionMetricsInt — the module-level handle writes to GLOBAL_SCOPE_KEY;
    // scoped consumers must use the create*Handle methods below instead
    @Override
    public ProcessingResult<Boolean> incrementCounter(
        String metricName,
        long delta
    ) {
        return recordScopedCounter(GLOBAL_SCOPE_KEY, metricName, delta);
    }

    @Override
    public ProcessingResult<Boolean> recordDurationNanos(
        String metricName,
        long durationNanos
    ) {
        return recordScopedDuration(GLOBAL_SCOPE_KEY, metricName, durationNanos);
    }

    @Override
    public ProcessingResult<Boolean> setGauge(
        String metricName,
        long value
    ) {
        return recordScopedGauge(GLOBAL_SCOPE_KEY, metricName, value);
    }

    // HANDLES — scoped LxExecutionMetricsInt views bound to one series;
    // workloadRunId scopes to the workload-run series, task scopes nest under
    // it via taskScopeKey
    public ProcessingResult<LxExecutionMetricsInt> createMetricsHandle(
        String scopeKey
    ) {
        try {
            if (!validateScopeKey(scopeKey))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            return ProcessingResult.success(LogStatus.INFO, "Execution metrics handle created for scope [" + scopeKey + "].", new ScopedExecutionMetricsHandle(this, scopeKey));
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while creating execution metrics handle.", e);
        }
    }

    public ProcessingResult<LxExecutionMetricsInt> createWorkloadMetricsHandle(
        String workloadRunId
    ) {
        try {
            if (!validateScopeKey(workloadRunId))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            return createMetricsHandle(workloadScopeKey(workloadRunId));
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while creating workload execution metrics handle.", e);
        }
    }

    public ProcessingResult<LxExecutionMetricsInt> createTaskMetricsHandle(
        String workloadRunId,
        String taskRunId
    ) {
        try {
            if (!validateScopeKey(workloadRunId))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            if (!validateScopeKey(taskRunId))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            return createMetricsHandle(taskScopeKey(workloadRunId, taskRunId));
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while creating task execution metrics handle.", e);
        }
    }

    // ENGINE RECORDING — called by ExecutionManagerModule on every task-run
    // terminal transition (§5.7); quiet-path results, never per-record logs
    public ProcessingResult<Boolean> recordTaskCompletion(
        TaskRun taskRun,
        TaskRunOutcome outcome,
        long durationNanos,
        long itemsProcessed
    ) {
        try {
            if (taskRun == null) {
                ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Variable [taskRun] is null.");
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Wrong input args.");
            }

            if (outcome == null) {
                ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Variable [outcome] is null.");
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Wrong input args.");
            }

            if (taskRun.getWorkloadRun() == null || taskRun.getWorkloadRun().getRunId() == null) {
                ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Variable [taskRun.workloadRun.runId] is null.");
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Wrong input args.");
            }

            if (taskRun.getTaskRunId() == null) {
                ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Variable [taskRun.taskRunId] is null.");
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Wrong input args.");
            }

            if (this.stopped)
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Execution metrics registry is stopped; task completion record skipped.", true);

            if (!this.metricsEnabled)
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Execution metrics are disabled; task completion record skipped.", true);

            String workloadRunId = taskRun.getWorkloadRun().getRunId();
            String taskOutcomeMetricName = taskOutcomeMetricName(outcome);

            // task-run scope: full per-run record including items + run
            // accumulators (throughput is per recorded run)
            ExecutionMetricSeries taskSeries = seriesFor(taskScopeKey(workloadRunId, taskRun.getTaskRunId()));
            taskSeries.incrementCounter(METRIC_TASKS_TOTAL, 1);
            taskSeries.incrementCounter(taskOutcomeMetricName, 1);
            taskSeries.recordDurationNanos(METRIC_TASK_DURATION_NANOS, durationNanos);
            taskSeries.incrementCounter(METRIC_ITEMS_PROCESSED, itemsProcessed);
            taskSeries.recordRun(durationNanos, itemsProcessed);

            // workload-run scope: task counters + summed task durations only —
            // items/run accumulators land once via recordWorkloadCompletion so
            // they are not double counted
            ExecutionMetricSeries workloadSeries = seriesFor(workloadScopeKey(workloadRunId));
            workloadSeries.incrementCounter(METRIC_TASKS_TOTAL, 1);
            workloadSeries.incrementCounter(taskOutcomeMetricName, 1);
            workloadSeries.recordDurationNanos(METRIC_TASK_DURATION_NANOS, durationNanos);

            maybeWriteMetricsFileLine();

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Task completion metrics recorded for task run [" + taskRun.getTaskRunId() + "] in workload run [" + workloadRunId + "].", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording task completion metrics.", e);
        }
    }

    // ENGINE RECORDING — called by ExecutionManagerModule on every workload-run
    // terminal transition (§5.7); the WorkloadRunResult snapshot already
    // carries outcome/duration/items, so no live TaskRun reference is needed
    public ProcessingResult<Boolean> recordWorkloadCompletion(
        WorkloadRunResult workloadRunResult
    ) {
        try {
            if (workloadRunResult == null) {
                ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Variable [workloadRunResult] is null.");
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Wrong input args.");
            }

            if (workloadRunResult.getWorkloadRunId() == null) {
                ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Variable [workloadRunResult.workloadRunId] is null.");
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Wrong input args.");
            }

            if (workloadRunResult.getOutcome() == null) {
                ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Variable [workloadRunResult.outcome] is null.");
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Wrong input args.");
            }

            if (this.stopped)
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Execution metrics registry is stopped; workload completion record skipped.", true);

            if (!this.metricsEnabled)
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Execution metrics are disabled; workload completion record skipped.", true);

            ExecutionMetricSeries workloadSeries = seriesFor(workloadScopeKey(workloadRunResult.getWorkloadRunId()));
            workloadSeries.incrementCounter(METRIC_WORKLOADS_TOTAL, 1);
            workloadSeries.incrementCounter(workloadOutcomeMetricName(workloadRunResult.getOutcome()), 1);
            workloadSeries.recordDurationNanos(METRIC_WORKLOAD_DURATION_NANOS, workloadRunResult.getDurationNanos());
            workloadSeries.incrementCounter(METRIC_ITEMS_PROCESSED, workloadRunResult.getItemsProcessed());
            workloadSeries.recordRun(workloadRunResult.getDurationNanos(), workloadRunResult.getItemsProcessed());

            maybeWriteMetricsFileLine();

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Workload completion metrics recorded for workload run [" + workloadRunResult.getWorkloadRunId() + "].", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording workload completion metrics.", e);
        }
    }

    // READ — query API for stats commands (EXE-18) and tests; normal
    // ProcessingResult output is fine here, these are not per-record calls
    public ProcessingResult<ExecutionMetricsSnapshot> fetchMetricsSnapshot(
        String scopeKey
    ) {
        try {
            if (!validateScopeKey(scopeKey))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            ExecutionMetricSeries series = this.seriesByScope.get(scopeKey);

            if (series == null)
                return ProcessingResult.error(LogStatus.WARNING, "No execution metrics recorded for scope [" + scopeKey + "].");

            return ProcessingResult.success(LogStatus.INFO, "Execution metrics snapshot fetched for scope [" + scopeKey + "].", series.fetchSnapshot());
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching execution metrics snapshot.", e);
        }
    }

    public ProcessingResult<List<ExecutionMetricsSnapshot>> fetchAllMetricsSnapshots() {
        try {
            List<ExecutionMetricsSnapshot> snapshots = new ArrayList<>();

            // sorted scope keys for deterministic output
            List<String> scopeKeys = new ArrayList<>(this.seriesByScope.keySet());
            Collections.sort(scopeKeys);

            for (int i = 0; i < scopeKeys.size(); i++) {
                ExecutionMetricSeries series = this.seriesByScope.get(scopeKeys.get(i));

                if (series != null)
                    snapshots.add(series.fetchSnapshot());
            }

            return ProcessingResult.success(LogStatus.INFO, "Execution metrics snapshots fetched; scopes [" + snapshots.size() + "].", snapshots);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching all execution metrics snapshots.", e);
        }
    }

    // SCOPED RECORDING — quiet-path helpers shared by the module-level
    // LxExecutionMetricsInt methods and the scoped handles; disabled registry
    // accepts writes silently (no memory, no file line)
    private ProcessingResult<Boolean> recordScopedCounter(
        String scopeKey,
        String metricName,
        long delta
    ) {
        try {
            if (!validateMetricName(metricName))
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Wrong input args.");

            if (this.stopped)
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Execution metrics registry is stopped; counter record skipped.", true);

            if (!this.metricsEnabled)
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Execution metrics are disabled; counter record skipped.", true);

            seriesFor(scopeKey).incrementCounter(metricName, delta);
            maybeWriteMetricsFileLine();

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Execution metric counter [" + metricName + "] updated in scope [" + scopeKey + "].", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording execution metric counter.", e);
        }
    }

    private ProcessingResult<Boolean> recordScopedDuration(
        String scopeKey,
        String metricName,
        long durationNanos
    ) {
        try {
            if (!validateMetricName(metricName))
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Wrong input args.");

            if (this.stopped)
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Execution metrics registry is stopped; duration record skipped.", true);

            if (!this.metricsEnabled)
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Execution metrics are disabled; duration record skipped.", true);

            seriesFor(scopeKey).recordDurationNanos(metricName, durationNanos);
            maybeWriteMetricsFileLine();

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Execution metric timer [" + metricName + "] updated in scope [" + scopeKey + "].", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording execution metric duration.", e);
        }
    }

    private ProcessingResult<Boolean> recordScopedGauge(
        String scopeKey,
        String metricName,
        long value
    ) {
        try {
            if (!validateMetricName(metricName))
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Wrong input args.");

            if (this.stopped)
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Execution metrics registry is stopped; gauge record skipped.", true);

            if (!this.metricsEnabled)
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Execution metrics are disabled; gauge record skipped.", true);

            seriesFor(scopeKey).setGauge(metricName, value);
            maybeWriteMetricsFileLine();

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Execution metric gauge [" + metricName + "] updated in scope [" + scopeKey + "].", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording execution metric gauge.", e);
        }
    }

    // THROTTLED FILE LINE — mirrors PerformanceMonitor.writeStatsFileEntry:
    // one INFO ProcessingResult (console + file sinks, the single allowed
    // sink path) gated by metricsEnabled and metricsLogIntervalMs, plus the
    // terminal-session mirror; the throttle check-and-set happens inside a
    // short lock and the ProcessingResult is constructed after it is released
    private void maybeWriteMetricsFileLine() {
        try {
            if (this.stopped)
                return;

            if (!this.metricsEnabled)
                return;

            long intervalMs = this.metricsLogIntervalMs;
            if (intervalMs <= 0)
                return;

            // monotonic clock for the throttle window — wall-clock
            // steps must not extend or collapse the interval
            long nowNanos = System.nanoTime();
            long intervalNanos = TimeUnit.MILLISECONDS.toNanos(intervalMs);
            synchronized (this.throttleLock) {
                if (this.lastMetricsFileWriteAtNanos != 0L
                    && nowNanos - this.lastMetricsFileWriteAtNanos < intervalNanos)
                    return;

                this.lastMetricsFileWriteAtNanos = nowNanos;
            }

            String metricsLine = buildMetricsFileLine();
            if (metricsLine == null || metricsLine.isEmpty())
                return;

            ProcessingResult.success(LogStatus.INFO, metricsLine, true);

            writeSessionFileEntry(metricsLine);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while writing the execution metrics file entry.", e);
        }
    }

    // aggregates the well-known engine counters across all scopes plus the
    // run/item/throughput totals — consumer-named metrics stay in the
    // in-memory snapshots for the stats commands, they are not inlined here
    private String buildMetricsFileLine() {
        try {
            long scopes = 0;
            long runs = 0;
            long items = 0;
            long totalDurationNanos = 0;
            long tasksTotal = 0;
            long tasksCompleted = 0;
            long tasksFailed = 0;
            long tasksCancelled = 0;
            long tasksTerminated = 0;
            long workloadsTotal = 0;
            long workloadsCompleted = 0;
            long workloadsFailed = 0;
            long workloadsCancelled = 0;
            long workloadsTerminated = 0;

            List<String> scopeKeys = new ArrayList<>(this.seriesByScope.keySet());
            for (int i = 0; i < scopeKeys.size(); i++) {
                ExecutionMetricSeries series = this.seriesByScope.get(scopeKeys.get(i));
                if (series == null)
                    continue;

                scopes++;
                runs += series.getRunsRecorded();
                items += series.getItemsProcessedTotal();
                totalDurationNanos += series.getTotalDurationNanos();

                // task counters are recorded on BOTH task scope and workload
                // scope — count them on task scopes only (scope key contains
                // the taskRunId separator) to avoid double counting
                boolean isTaskScope = scopeKeys.get(i).indexOf('/') >= 0;
                if (isTaskScope) {
                    tasksTotal += series.fetchCounter(METRIC_TASKS_TOTAL);
                    tasksCompleted += series.fetchCounter("tasks.completed");
                    tasksFailed += series.fetchCounter("tasks.failed");
                    tasksCancelled += series.fetchCounter("tasks.cancelled");
                    tasksTerminated += series.fetchCounter("tasks.terminated");
                }

                workloadsTotal += series.fetchCounter(METRIC_WORKLOADS_TOTAL);
                workloadsCompleted += series.fetchCounter("workloads.completed");
                workloadsFailed += series.fetchCounter("workloads.failed");
                workloadsCancelled += series.fetchCounter("workloads.cancelled");
                workloadsTerminated += series.fetchCounter("workloads.terminated");
            }

            double throughput = totalDurationNanos > 0 ? items * 1_000_000_000.0 / totalDurationNanos : 0.0;

            return "[execution-metrics] scopes=[" + scopes + "] runs=[" + runs + "] itemsProcessed=[" + items
                + "] tasks=[" + tasksCompleted + "/" + tasksFailed + "/" + tasksCancelled + "/" + tasksTerminated + " of " + tasksTotal + "]"
                + " workloads=[" + workloadsCompleted + "/" + workloadsFailed + "/" + workloadsCancelled + "/" + workloadsTerminated + " of " + workloadsTotal + "]"
                + " throughputItemsPerSecond=[" + String.format(Locale.ROOT, "%.2f", throughput) + "]";
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the execution metrics file line.", e);
            return null;
        }
    }

    // mirrors PerformanceMonitor.writeSessionFileEntry — best-effort mirror
    // into the terminal session file, skipped silently when no capture
    // session is active
    private void writeSessionFileEntry(
        String metricsLine
    ) {
        try {
            FileLoggingControllerModule fileLoggingController = ModuleManager.getFileLoggingControllerModule();
            if (fileLoggingController == null)
                return;

            String sessionEntry = SESSION_ENTRY_PREFIX + " " + fetchSessionEntryTimestamp() + " " + metricsLine;
            ProcessingResult<Boolean> sessionEntryResult = fileLoggingController.recordTerminalSessionEntry(sessionEntry);
            if (!sessionEntryResult.getSuccess())
                ProcessingResult.error(LogStatus.ERROR, "Cannot write the execution metrics entry into the terminal session file.");
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while writing the execution metrics session entry.", e);
        }
    }

    // the timestamp matches the [date] [time] log prefix of ProcessingResult,
    // including the configured toggle-time offset (same helper shape as
    // PerformanceMonitorModule)
    private String fetchSessionEntryTimestamp() {
        DebuggingModule debuggingModule = ModuleManager.getDebuggingModule();
        if (debuggingModule == null)
            debuggingModule = new DebuggingModule();

        return ZonedDateTime.now().minusHours(debuggingModule.TOGGLE_TIME_HOURS).format(SESSION_ENTRY_TIMESTAMP_FORMATTER);
    }

    // lifecycle-hardening b-03 — teardown ownership: the metrics
    // registry is core infrastructure and the LAST data producer in
    // the walk — teardownOrder +30 places it after every module that
    // can still record metrics (execution engine, progress, terminal,
    // app-activity); the log pipeline adapter (LogOutputTeardownModule,
    // +40) runs even later because the sinks must outlive every
    // producer that logs through them
    @Override
    public TeardownOwnership teardownOwnership() {
        return TeardownOwnership.CORE_INFRA;
    }

    @Override
    public int teardownOrder() {
        return 30;
    }

    // lifecycle-hardening b-03 — shutdown teardown: clears the bounded
    // series maps for heap release on non-exiting shutdown and latches
    // stopped so straggler writes take the quiet success-skip path.
    // Idempotent — a second call clears already-empty maps and returns
    // success without re-iterating anything meaningful.
    @Override
    public ProcessingResult<Boolean> stop() {
        try {
            if (this.stopped)
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The execution metrics registry was already stopped.", true);

            this.seriesByScope.clear();
            this.scopeOrder.clear();
            this.stopped = true;

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The execution metrics registry stopped; tracked scopes released.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while stopping the execution metrics registry.", e);
        }
    }

    // SERIES STORE — get-or-create with FIFO eviction at MAX_TRACKED_SCOPES;
    // scopeOrder mirrors creation order (a scope is queued exactly once, when
    // its series is first created)
    private ExecutionMetricSeries seriesFor(
        String scopeKey
    ) {
        ExecutionMetricSeries series = this.seriesByScope.get(scopeKey);

        if (series != null)
            return series;

        ExecutionMetricSeries created = new ExecutionMetricSeries(scopeKey);
        ExecutionMetricSeries previous = this.seriesByScope.putIfAbsent(scopeKey, created);

        if (previous != null)
            return previous;

        this.scopeOrder.add(scopeKey);
        evictOverflowScopes();

        return created;
    }

    private void evictOverflowScopes() {
        while (this.scopeOrder.size() > MAX_TRACKED_SCOPES) {
            String oldestScopeKey = this.scopeOrder.poll();

            if (oldestScopeKey == null)
                return;

            this.seriesByScope.remove(oldestScopeKey);
        }
    }

    // OUTCOME METRIC NAMES — canonical "<scope>.<outcome-lowercase>"
    // counters; every enum constant (including ABANDONED, b-04) maps to
    // its own counter so terminal counters tell the truth — an
    // abandoned run increments *.abandoned, never *.failed
    private static String taskOutcomeMetricName(
        TaskRunOutcome outcome
    ) {
        return "tasks." + outcome.name().toLowerCase(Locale.ROOT);
    }

    private static String workloadOutcomeMetricName(
        WorkloadOutcome outcome
    ) {
        return "workloads." + outcome.name().toLowerCase(Locale.ROOT);
    }

    // SCOPED HANDLE — LxExecutionMetricsInt view bound to one scope key;
    // delegates every write back into the registry so throttling, the
    // disabled gate and eviction stay centralized
    private static final class ScopedExecutionMetricsHandle implements LxExecutionMetricsInt {

        private final ExecutionMetricsRegistryModule owner;
        private final String scopeKey;

        private ScopedExecutionMetricsHandle(
            ExecutionMetricsRegistryModule owner,
            String scopeKey
        ) {
            this.owner = owner;
            this.scopeKey = scopeKey;
        }

        @Override
        public ProcessingResult<Boolean> incrementCounter(
            String metricName,
            long delta
        ) {
            return this.owner.recordScopedCounter(this.scopeKey, metricName, delta);
        }

        @Override
        public ProcessingResult<Boolean> recordDurationNanos(
            String metricName,
            long durationNanos
        ) {
            return this.owner.recordScopedDuration(this.scopeKey, metricName, durationNanos);
        }

        @Override
        public ProcessingResult<Boolean> setGauge(
            String metricName,
            long value
        ) {
            return this.owner.recordScopedGauge(this.scopeKey, metricName, value);
        }
    }
}
