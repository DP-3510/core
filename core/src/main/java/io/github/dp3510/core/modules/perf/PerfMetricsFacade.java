package io.github.dp3510.core.modules.perf;
// java
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.performance.LxAdaptiveDirectiveConsumerInt;
import io.github.dp3510.core.interfaces.performance.LxAdaptivePolicyInt;
import io.github.dp3510.core.interfaces.performance.LxMemoryManagementInt;
import io.github.dp3510.core.interfaces.performance.LxPerfMetricsInt;
import io.github.dp3510.core.interfaces.performance.LxWorkloadPerformanceProfileInt;
import io.github.dp3510.core.modules.perf.models.AdaptiveDirective;
import io.github.dp3510.core.modules.perf.models.CleanupPoint;
import io.github.dp3510.core.modules.perf.models.MemoryPressureState;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// engine-facing perf-metrics facade (sections/09 §2.4, PERF-10) — the ONE
// adapter the execution engine (EXE-11 call sites) and task logging
// (LOG-06) call to report every §2.4 event; the signature is frozen for
// LOG-06 consumption. The facade is a stateless bridge: each call
// resolves the sibling perf engines through ModuleManager typed-module
// lookups, so it works regardless of assembly order and an absent perf
// plane degrades every method to quiet-path no-op success results
// (NullPerfMetrics for the metrics contract; equivalent skips for the
// memory/adaptive contracts). Extended §2.2 metrics (bytes, cleanup
// actions, temp sweeps, cycle/queue timers, batch-size gauge,
// GC/pressure events, windowed MB/s) ride the PERF-07 deferred surface:
// PerfMetricsRegistryModule module-class recordNamed* methods — foreign
// LxPerfMetricsInt implementations skip them with a success result.
// fetchActiveDirectives exposes the PERF-06-reviewed UNION semantics:
// a scoped pull returns global + scope-matching directives (the raw
// LxAdaptivePolicyInt contract returns scope matches only). All record*
// methods are quiet-path — they must never log per call; summaries are
// emitted by the registry on scope close / interval flush (PERF-08).
public class PerfMetricsFacade {

    // VARIABLES — canonical named-metric keys for the §2.2 surface the
    // frozen LxPerfMetricsInt contract cannot express
    public static final String METRIC_BYTES_PROCESSED = WorkloadMetricSeries.METRIC_BYTES_PROCESSED;
    public static final String METRIC_CLEANUP_ACTIONS = "cleanup.actions";
    public static final String METRIC_TEMP_RESOURCES_SWEPT = "temp.resources.swept";
    public static final String METRIC_TEMP_BYTES_RELEASED = "temp.bytes.released";
    public static final String METRIC_GC_EVENTS = "gc.events";
    public static final String METRIC_PRESSURE_EVENTS_PREFIX = "pressure.events.";
    public static final String TIMER_CYCLE_DURATION_NANOS = "cycle.duration.nanos";
    public static final String TIMER_QUEUE_WAIT_NANOS = "queue.wait.nanos";
    public static final String GAUGE_BATCH_SIZE = "batch.size";

    private static final LxPerfMetricsInt NULL_METRICS = NullPerfMetrics.INSTANCE;

    // ki-10/D4 shed guard result — preallocated once so the degraded
    // early-return on the record* hot path allocates nothing and logs
    // nothing (single volatile flag read + return)
    private static final ProcessingResult<Boolean> DEGRADED_SKIP_RESULT =
        ProcessingResult.successWithoutOutput(LogStatus.INFO, "Skipped: the runtime is in out-of-memory degraded mode.", true);

    // CONSTRUCTORS
    public PerfMetricsFacade(

    ) {
    }

    // LIFECYCLE — true only when a real metrics engine is registered and
    // active; the facade itself is always usable (it degrades to no-ops)
    public boolean isActive() {
        try {
            LxPerfMetricsInt perfMetrics = ModuleManager.getModule(LxPerfMetricsInt.class);
            return perfMetrics != null && perfMetrics.isActive();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while checking the perf metrics facade state.", e);
            return false;
        }
    }

    // WORKLOAD REGISTRATION — §2.4 "workload registration" event
    public ProcessingResult<Boolean> registerWorkloadProfile(
        LxWorkloadPerformanceProfileInt profile
    ) {
        try {
            return resolvePerfMetrics().registerWorkloadProfile(profile);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while registering the workload performance profile.", e);
        }
    }

    public ProcessingResult<Boolean> unregisterWorkloadProfile(
        String workloadId
    ) {
        try {
            return resolvePerfMetrics().unregisterWorkloadProfile(workloadId);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while unregistering the workload performance profile.", e);
        }
    }

    // TASK LIFECYCLE — §2.4 "task start/end + outcome"; convenience
    // wrappers over the frozen recordTaskLifecycle contract (empty
    // outcome = non-terminal phase marker, non-empty = terminal
    // classification); scopeKey convention is workloadId[/taskId]
    public ProcessingResult<Boolean> recordTaskStarted(
        String scopeKey
    ) {
        if (ModuleManager.isOutOfMemoryDetected())
            return DEGRADED_SKIP_RESULT;

        try {
            if (!validateScopeKey(scopeKey))
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Variable [scopeKey] is null or empty.");

            return resolvePerfMetrics().recordTaskLifecycle(scopeKey.trim(), "started", null);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording the task start for scope [" + scopeKey + "].", e);
        }
    }

    public ProcessingResult<Boolean> recordTaskFinished(
        String scopeKey,
        String outcome
    ) {
        if (ModuleManager.isOutOfMemoryDetected())
            return DEGRADED_SKIP_RESULT;

        try {
            if (!validateScopeKey(scopeKey))
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Variable [scopeKey] is null or empty.");

            return resolvePerfMetrics().recordTaskLifecycle(scopeKey.trim(), "finished", outcome);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording the task finish for scope [" + scopeKey + "].", e);
        }
    }

    public ProcessingResult<Boolean> recordTaskLifecycle(
        String scopeKey,
        String phase,
        String outcome
    ) {
        if (ModuleManager.isOutOfMemoryDetected())
            return DEGRADED_SKIP_RESULT;

        try {
            return resolvePerfMetrics().recordTaskLifecycle(scopeKey, phase, outcome);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording the task lifecycle for scope [" + scopeKey + "].", e);
        }
    }

    // ELEMENTS + WORKERS — §2.4 throughput and utilization gauges
    public ProcessingResult<Boolean> recordElements(
        String scopeKey,
        long count
    ) {
        if (ModuleManager.isOutOfMemoryDetected())
            return DEGRADED_SKIP_RESULT;

        try {
            return resolvePerfMetrics().recordElements(scopeKey, count);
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
        if (ModuleManager.isOutOfMemoryDetected())
            return DEGRADED_SKIP_RESULT;

        try {
            return resolvePerfMetrics().recordWorkerAllocation(scopeKey, allocatedWorkers, activeWorkers);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording the worker allocation for scope [" + scopeKey + "].", e);
        }
    }

    public ProcessingResult<Boolean> closeScope(
        String scopeKey
    ) {
        if (ModuleManager.isOutOfMemoryDetected())
            return DEGRADED_SKIP_RESULT;

        try {
            return resolvePerfMetrics().closeScope(scopeKey);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while closing the metric scope [" + scopeKey + "].", e);
        }
    }

    // MEMORY SCOPE MARKERS — §2.4 "scope begin/end (memory)" delegated to
    // LxMemoryManagementInt; absent memory engine → quiet no-op success
    public ProcessingResult<Boolean> beginScope(
        String scopeId,
        long threadId
    ) {
        try {
            LxMemoryManagementInt memoryManagement = ModuleManager.getModule(LxMemoryManagementInt.class);

            if (memoryManagement == null)
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The memory management engine is absent; the scope begin was skipped.", true);

            return memoryManagement.beginScope(scopeId, threadId);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while beginning the memory scope [" + scopeId + "].", e);
        }
    }

    public ProcessingResult<Boolean> endScope(
        String scopeId
    ) {
        try {
            LxMemoryManagementInt memoryManagement = ModuleManager.getModule(LxMemoryManagementInt.class);

            if (memoryManagement == null)
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The memory management engine is absent; the scope end was skipped.", true);

            return memoryManagement.endScope(scopeId);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while ending the memory scope [" + scopeId + "].", e);
        }
    }

    // CLEANUP — §2.4 "cleanup request" delegated to LxMemoryManagementInt
    // (the engine applies the PERF_CLEANUP_* gates there); null/empty
    // scopeId selects the global scope per the contract
    public ProcessingResult<Boolean> requestCleanup(
        CleanupPoint cleanupPoint,
        String scopeId
    ) {
        try {
            LxMemoryManagementInt memoryManagement = ModuleManager.getModule(LxMemoryManagementInt.class);

            if (memoryManagement == null)
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The memory management engine is absent; the cleanup request was skipped.", true);

            return memoryManagement.requestCleanup(cleanupPoint, scopeId);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while requesting the cleanup at [" + cleanupPoint + "].", e);
        }
    }

    // TEMP RESOURCES — scoped/global sweep delegated to
    // LxMemoryManagementInt; null/empty scopeId sweeps every scope
    public ProcessingResult<Boolean> sweepTempResources(
        String scopeId
    ) {
        try {
            LxMemoryManagementInt memoryManagement = ModuleManager.getModule(LxMemoryManagementInt.class);

            if (memoryManagement == null)
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The memory management engine is absent; the temp resource sweep was skipped.", true);

            if (scopeId == null || scopeId.trim().isEmpty())
                return memoryManagement.sweepTempResources();

            return memoryManagement.sweepTempResources(scopeId.trim());
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while sweeping the temp resources for scope [" + scopeId + "].", e);
        }
    }

    // ADAPTIVE DIRECTIVES — pull side with PERF-06 finding-3 UNION
    // semantics: a scoped pull returns global-scope directives PLUS the
    // scope-matching ones (the raw LxAdaptivePolicyInt contract returns
    // scope matches only); null/empty scopeId selects global directives,
    // identical to the contract. Push side registers the single
    // engine-side consumer (null clears)
    public ProcessingResult<List<AdaptiveDirective>> fetchActiveDirectives(
        String scopeId
    ) {
        try {
            LxAdaptivePolicyInt adaptivePolicy = ModuleManager.getModule(LxAdaptivePolicyInt.class);

            if (adaptivePolicy == null)
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The adaptive policy engine is absent; no directives are active.", new ArrayList<>());

            if (scopeId == null || scopeId.trim().isEmpty())
                return adaptivePolicy.fetchActiveDirectives(null);

            ProcessingResult<List<AdaptiveDirective>> globalResult = adaptivePolicy.fetchActiveDirectives(null);
            ProcessingResult<List<AdaptiveDirective>> scopedResult = adaptivePolicy.fetchActiveDirectives(scopeId.trim());

            List<AdaptiveDirective> unionDirectives = new ArrayList<>();

            if (globalResult != null && globalResult.getSuccess() && globalResult.getData() != null) {
                for (int i = 0; i < globalResult.getData().size(); i++) {
                    AdaptiveDirective directive = globalResult.getData().get(i);

                    if (directive != null && !unionDirectives.contains(directive))
                        unionDirectives.add(directive);
                }
            }

            if (scopedResult != null && scopedResult.getSuccess() && scopedResult.getData() != null) {
                for (int i = 0; i < scopedResult.getData().size(); i++) {
                    AdaptiveDirective directive = scopedResult.getData().get(i);

                    if (directive != null && !unionDirectives.contains(directive))
                        unionDirectives.add(directive);
                }
            }

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The active adaptive directives were fetched for scope [" + scopeId + "] including globals; count [" + unionDirectives.size() + "].", unionDirectives);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching the active adaptive directives for scope [" + scopeId + "].", e);
        }
    }

    public ProcessingResult<Boolean> registerAdaptiveDirectiveConsumer(
        LxAdaptiveDirectiveConsumerInt consumer
    ) {
        try {
            LxAdaptivePolicyInt adaptivePolicy = ModuleManager.getModule(LxAdaptivePolicyInt.class);

            if (adaptivePolicy == null)
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The adaptive policy engine is absent; the directive consumer registration was skipped.", true);

            return adaptivePolicy.registerDirectiveConsumer(consumer);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while registering the adaptive directive consumer.", e);
        }
    }

    // EXTENDED §2.2 METRICS — PERF-07 deferred surface: counters, timers
    // and gauges the frozen LxPerfMetricsInt contract cannot express;
    // recorded through PerfMetricsRegistryModule module-class methods,
    // foreign implementations and the absent perf plane skip quietly
    public ProcessingResult<Boolean> recordBytesProcessed(
        String scopeKey,
        long bytes
    ) {
        if (ModuleManager.isOutOfMemoryDetected())
            return DEGRADED_SKIP_RESULT;

        try {
            return recordNamedCounter(scopeKey, METRIC_BYTES_PROCESSED, bytes);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording the bytes for scope [" + scopeKey + "].", e);
        }
    }

    public ProcessingResult<Boolean> recordCleanupActions(
        String scopeKey,
        long count
    ) {
        if (ModuleManager.isOutOfMemoryDetected())
            return DEGRADED_SKIP_RESULT;

        try {
            return recordNamedCounter(scopeKey, METRIC_CLEANUP_ACTIONS, count);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording the cleanup actions for scope [" + scopeKey + "].", e);
        }
    }

    public ProcessingResult<Boolean> recordTempResourcesSwept(
        String scopeKey,
        long resourcesSwept,
        long bytesReleased
    ) {
        if (ModuleManager.isOutOfMemoryDetected())
            return DEGRADED_SKIP_RESULT;

        try {
            ProcessingResult<Boolean> sweptResult = recordNamedCounter(scopeKey, METRIC_TEMP_RESOURCES_SWEPT, resourcesSwept);

            if (!sweptResult.getSuccess())
                return sweptResult;

            return recordNamedCounter(scopeKey, METRIC_TEMP_BYTES_RELEASED, bytesReleased);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording the temp resource sweep for scope [" + scopeKey + "].", e);
        }
    }

    public ProcessingResult<Boolean> recordCycleCompleted(
        String scopeKey,
        long durationNanos
    ) {
        if (ModuleManager.isOutOfMemoryDetected())
            return DEGRADED_SKIP_RESULT;

        try {
            return recordNamedTimer(scopeKey, TIMER_CYCLE_DURATION_NANOS, durationNanos);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording the cycle duration for scope [" + scopeKey + "].", e);
        }
    }

    public ProcessingResult<Boolean> recordQueueWait(
        String scopeKey,
        long waitNanos
    ) {
        if (ModuleManager.isOutOfMemoryDetected())
            return DEGRADED_SKIP_RESULT;

        try {
            return recordNamedTimer(scopeKey, TIMER_QUEUE_WAIT_NANOS, waitNanos);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording the queue wait for scope [" + scopeKey + "].", e);
        }
    }

    public ProcessingResult<Boolean> recordBatchSize(
        String scopeKey,
        long batchSize
    ) {
        if (ModuleManager.isOutOfMemoryDetected())
            return DEGRADED_SKIP_RESULT;

        try {
            return recordNamedGauge(scopeKey, GAUGE_BATCH_SIZE, batchSize);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording the batch size for scope [" + scopeKey + "].", e);
        }
    }

    public ProcessingResult<Boolean> recordGcEvent(
        String scopeKey
    ) {
        if (ModuleManager.isOutOfMemoryDetected())
            return DEGRADED_SKIP_RESULT;

        try {
            return recordNamedCounter(scopeKey, METRIC_GC_EVENTS, 1L);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording the GC event for scope [" + scopeKey + "].", e);
        }
    }

    public ProcessingResult<Boolean> recordPressureEvent(
        String scopeKey,
        MemoryPressureState pressureState
    ) {
        if (ModuleManager.isOutOfMemoryDetected())
            return DEGRADED_SKIP_RESULT;

        try {
            if (pressureState == null)
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Variable [pressureState] is null.");

            return recordNamedCounter(scopeKey, METRIC_PRESSURE_EVENTS_PREFIX + pressureState.name().toLowerCase(Locale.ROOT), 1L);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording the pressure event for scope [" + scopeKey + "].", e);
        }
    }

    // TOOLS
    private LxPerfMetricsInt resolvePerfMetrics() {
        try {
            LxPerfMetricsInt perfMetrics = ModuleManager.getModule(LxPerfMetricsInt.class);
            return perfMetrics == null ? NULL_METRICS : perfMetrics;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the perf metrics engine.", e);
            return NULL_METRICS;
        }
    }

    private ProcessingResult<Boolean> recordNamedCounter(
        String scopeKey,
        String metricName,
        long delta
    ) {
        try {
            if (!validateScopeKey(scopeKey))
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Variable [scopeKey] is null or empty.");

            LxPerfMetricsInt perfMetrics = resolvePerfMetrics();

            if (!(perfMetrics instanceof PerfMetricsRegistryModule))
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The registered perf metrics engine does not expose the named-metric surface; the record was skipped.", true);

            return ((PerfMetricsRegistryModule) perfMetrics).recordNamedCounter(scopeKey.trim(), metricName, delta);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording the named metric counter for scope [" + scopeKey + "].", e);
        }
    }

    private ProcessingResult<Boolean> recordNamedTimer(
        String scopeKey,
        String metricName,
        long durationNanos
    ) {
        try {
            if (!validateScopeKey(scopeKey))
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Variable [scopeKey] is null or empty.");

            LxPerfMetricsInt perfMetrics = resolvePerfMetrics();

            if (!(perfMetrics instanceof PerfMetricsRegistryModule))
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The registered perf metrics engine does not expose the named-metric surface; the record was skipped.", true);

            return ((PerfMetricsRegistryModule) perfMetrics).recordNamedTimer(scopeKey.trim(), metricName, durationNanos);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording the named metric timer for scope [" + scopeKey + "].", e);
        }
    }

    private ProcessingResult<Boolean> recordNamedGauge(
        String scopeKey,
        String metricName,
        long value
    ) {
        try {
            if (!validateScopeKey(scopeKey))
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Variable [scopeKey] is null or empty.");

            LxPerfMetricsInt perfMetrics = resolvePerfMetrics();

            if (!(perfMetrics instanceof PerfMetricsRegistryModule))
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The registered perf metrics engine does not expose the named-metric surface; the record was skipped.", true);

            return ((PerfMetricsRegistryModule) perfMetrics).recordNamedGauge(scopeKey.trim(), metricName, value);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording the named metric gauge for scope [" + scopeKey + "].", e);
        }
    }

    private boolean validateScopeKey(
        String scopeKey
    ) {
        return scopeKey != null && !scopeKey.trim().isEmpty();
    }
}
