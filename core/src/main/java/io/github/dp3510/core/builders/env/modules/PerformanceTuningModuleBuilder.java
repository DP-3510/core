package io.github.dp3510.core.builders.env.modules;
// java
import java.util.Map;
// mvn
// own
import io.github.dp3510.core.modules.PerformanceTuningModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.modules.LxBuildableInt;
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class PerformanceTuningModuleBuilder implements LxBuildableInt<PerformanceTuningModule> {

    private final LxEnvironmentInt environment;

    public PerformanceTuningModuleBuilder() {
        this.environment = ModuleManager.getEnvironment();
    }

    public PerformanceTuningModuleBuilder(
        LxEnvironmentInt environment
    ) {
        this.environment = environment == null ? ModuleManager.getEnvironment() : environment;
    }

    private boolean validateInputArgs(
        int perfHeapWarningPercent,
        int perfHeapCriticalPercent,

        int perfAdaptiveHeapLowPercent,
        int perfAdaptiveHeapHighPercent,

        long perfMemoryPressureCheckIntervalMs,
        long perfMonitorIntervalMs,

        boolean perfAdaptiveEnabled,
        long perfAdaptiveCheckIntervalMs,
        long perfAdaptiveCooldownMs,
        long perfAdaptiveMaxSchedulingDelayMillis,

        boolean perfGcAutoRequestEnabled,
        long perfGcRequestCooldownMs,

        boolean perfWorkloadMetricsFileLogEnabled,
        long perfWorkloadMetricsFileLogIntervalMs
    ) {
        if (perfHeapWarningPercent >= perfHeapCriticalPercent) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [PERF_HEAP_WARNING_PERCENT] must be less than [PERF_HEAP_CRITICAL_PERCENT].");
            return false;
        }

        if (perfAdaptiveHeapLowPercent >= perfAdaptiveHeapHighPercent) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [PERF_ADAPTIVE_HEAP_LOW_PERCENT] must be less than [PERF_ADAPTIVE_HEAP_HIGH_PERCENT].");
            return false;
        }

        if (perfMemoryPressureCheckIntervalMs <= 0) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [PERF_MEMORY_PRESSURE_CHECK_INTERVAL_MS] must be greater than [0].");
            return false;
        }

        if (perfMonitorIntervalMs <= 0) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [PERF_MONITOR_INTERVAL_MS] must be greater than [0].");
            return false;
        }

        if (perfAdaptiveEnabled && perfAdaptiveCheckIntervalMs <= 0) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [PERF_ADAPTIVE_CHECK_INTERVAL_MS] must be greater than [0] when [PERF_ADAPTIVE_ENABLED]=true.");
            return false;
        }

        if (perfAdaptiveEnabled && perfAdaptiveCooldownMs <= 0) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [PERF_ADAPTIVE_COOLDOWN_MS] must be greater than [0] when [PERF_ADAPTIVE_ENABLED]=true.");
            return false;
        }

        // s6 K2 — must stay >= the 100 ms SCHEDULING_DELAY seed so the
        // engine's seed <= ceiling invariant holds; applies whether or
        // not the adaptive engine is enabled (the applier clamp reads it
        // independently of PERF_ADAPTIVE_ENABLED)
        if (perfAdaptiveMaxSchedulingDelayMillis < 100L) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [PERF_ADAPTIVE_MAX_SCHEDULING_DELAY_MILLIS] must be greater than or equal to [100] (the SCHEDULING_DELAY seed).");
            return false;
        }

        if (perfGcAutoRequestEnabled && perfGcRequestCooldownMs <= 0) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [PERF_GC_REQUEST_COOLDOWN_MS] must be greater than [0] when [PERF_GC_AUTO_REQUEST_ENABLED]=true.");
            return false;
        }

        if (perfWorkloadMetricsFileLogEnabled && perfWorkloadMetricsFileLogIntervalMs <= 0) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [PERF_WORKLOAD_METRICS_FILE_LOG_INTERVAL_MS] must be greater than [0] when [PERF_WORKLOAD_METRICS_FILE_LOG_ENABLED]=true.");
            return false;
        }

        return true;
    }

    private PerformanceTuningModule tryToBuild() {
        ProcessingResult<Boolean> isCustomResult = environment.parseBoolean("PERF_MODULE_IS_CUSTOM", true);

        if (!isCustomResult.getSuccess())
            return null;

        if (!isCustomResult.getData())
            return new PerformanceTuningModuleBuilder(EnvironmentModule.of(Map.of())).tryToBuild();

        // cpu / worker ceilings
        ProcessingResult<Integer> perfMaxRealCoresResult = environment.parseInt("PERF_MAX_REAL_CORES", 0);
        ProcessingResult<Integer> perfReservedCoresResult = environment.parseInt("PERF_RESERVED_CORES", 0);
        ProcessingResult<Integer> perfMaxWorkerThreadsResult = environment.parseInt("PERF_MAX_WORKER_THREADS", 0);
        ProcessingResult<Integer> perfDefaultWorkerPriorityResult = environment.parseInt("PERF_DEFAULT_WORKER_PRIORITY", 0);

        // memory thresholds & pressure
        ProcessingResult<Integer> perfHeapWarningPercentResult = environment.parseInt("PERF_HEAP_WARNING_PERCENT", 75);
        ProcessingResult<Integer> perfHeapCriticalPercentResult = environment.parseInt("PERF_HEAP_CRITICAL_PERCENT", 90);
        ProcessingResult<Long> perfNonHeapWarningBytesResult = environment.parseBytes("PERF_NON_HEAP_WARNING_BYTES", 0);
        ProcessingResult<Long> perfDirectMemoryWarningBytesResult = environment.parseBytes("PERF_DIRECT_MEMORY_WARNING_BYTES", 0);
        ProcessingResult<Long> perfMemoryPressureCheckIntervalMsResult = environment.parseLong("PERF_MEMORY_PRESSURE_CHECK_INTERVAL_MS", 5000);
        ProcessingResult<Long> perfAllocationRateWarningBytesPerSecResult = environment.parseBytes("PERF_ALLOCATION_RATE_WARNING_BYTES_PER_SEC", 0);

        // cleanup policy
        ProcessingResult<Boolean> perfCleanupAfterBatchResult = environment.parseBoolean("PERF_CLEANUP_AFTER_BATCH", false);
        ProcessingResult<Boolean> perfCleanupAfterTaskResult = environment.parseBoolean("PERF_CLEANUP_AFTER_TASK", false);
        ProcessingResult<Boolean> perfCleanupAfterCycleResult = environment.parseBoolean("PERF_CLEANUP_AFTER_CYCLE", false);
        ProcessingResult<Integer> perfCleanupHeapPercentThresholdResult = environment.parseInt("PERF_CLEANUP_HEAP_PERCENT_THRESHOLD", 80);
        ProcessingResult<Boolean> perfExplicitGcEnabledResult = environment.parseBoolean("PERF_EXPLICIT_GC_ENABLED", false);
        ProcessingResult<Boolean> perfTempResourceSweepEnabledResult = environment.parseBoolean("PERF_TEMP_RESOURCE_SWEEP_ENABLED", true);

        // gc policy
        ProcessingResult<Boolean> perfGcMonitorEnabledResult = environment.parseBoolean("PERF_GC_MONITOR_ENABLED", true);
        ProcessingResult<Boolean> perfGcNotificationEnabledResult = environment.parseBoolean("PERF_GC_NOTIFICATION_ENABLED", true);
        ProcessingResult<Boolean> perfGcAutoRequestEnabledResult = environment.parseBoolean("PERF_GC_AUTO_REQUEST_ENABLED", false);
        ProcessingResult<Integer> perfGcAutoRequestHeapPercentResult = environment.parseInt("PERF_GC_AUTO_REQUEST_HEAP_PERCENT", 85);
        ProcessingResult<Long> perfGcRequestCooldownMsResult = environment.parseLong("PERF_GC_REQUEST_COOLDOWN_MS", 60000);
        ProcessingResult<Integer> perfGcRequestMaxPerWindowResult = environment.parseInt("PERF_GC_REQUEST_MAX_PER_WINDOW", 3);
        ProcessingResult<Long> perfGcPauseWarningMsResult = environment.parseLong("PERF_GC_PAUSE_WARNING_MS", 0);

        // adaptive policy engine
        ProcessingResult<Boolean> perfAdaptiveEnabledResult = environment.parseBoolean("PERF_ADAPTIVE_ENABLED", false);
        ProcessingResult<Long> perfAdaptiveCheckIntervalMsResult = environment.parseLong("PERF_ADAPTIVE_CHECK_INTERVAL_MS", 10000);
        ProcessingResult<Integer> perfAdaptiveHeapHighPercentResult = environment.parseInt("PERF_ADAPTIVE_HEAP_HIGH_PERCENT", 85);
        ProcessingResult<Integer> perfAdaptiveHeapLowPercentResult = environment.parseInt("PERF_ADAPTIVE_HEAP_LOW_PERCENT", 60);
        ProcessingResult<Integer> perfAdaptiveMaxStepPercentResult = environment.parseInt("PERF_ADAPTIVE_MAX_STEP_PERCENT", 25);
        ProcessingResult<Long> perfAdaptiveCooldownMsResult = environment.parseLong("PERF_ADAPTIVE_COOLDOWN_MS", 30000);
        ProcessingResult<Integer> perfAdaptiveStabilizationSamplesResult = environment.parseInt("PERF_ADAPTIVE_STABILIZATION_SAMPLES", 3);
        // s6 K2 — adaptive SCHEDULING_DELAY ceiling (engine emission)
        // AND applied clamp (applier via LxPerformanceConstraintsInt);
        // >= 100 keeps it at or above the 100 ms seed
        ProcessingResult<Long> perfAdaptiveMaxSchedulingDelayMillisResult = environment.parseLong("PERF_ADAPTIVE_MAX_SCHEDULING_DELAY_MILLIS", 30000);

        // monitoring / metrics persistence
        ProcessingResult<Long> perfMonitorIntervalMsResult = environment.parseLong("PERF_MONITOR_INTERVAL_MS", 1000);
        ProcessingResult<Integer> perfMetricsHistoryWindowResult = environment.parseInt("PERF_METRICS_HISTORY_WINDOW", 300);
        ProcessingResult<Boolean> perfWorkloadMetricsEnabledResult = environment.parseBoolean("PERF_WORKLOAD_METRICS_ENABLED", true);
        ProcessingResult<Boolean> perfWorkloadMetricsFileLogEnabledResult = environment.parseBoolean("PERF_WORKLOAD_METRICS_FILE_LOG_ENABLED", false);
        ProcessingResult<Long> perfWorkloadMetricsFileLogIntervalMsResult = environment.parseLong("PERF_WORKLOAD_METRICS_FILE_LOG_INTERVAL_MS", 60000);

        if (!perfMaxRealCoresResult.getSuccess() ||
            !perfReservedCoresResult.getSuccess() ||
            !perfMaxWorkerThreadsResult.getSuccess() ||
            !perfDefaultWorkerPriorityResult.getSuccess() ||

            !perfHeapWarningPercentResult.getSuccess() ||
            !perfHeapCriticalPercentResult.getSuccess() ||
            !perfNonHeapWarningBytesResult.getSuccess() ||
            !perfDirectMemoryWarningBytesResult.getSuccess() ||
            !perfMemoryPressureCheckIntervalMsResult.getSuccess() ||
            !perfAllocationRateWarningBytesPerSecResult.getSuccess() ||

            !perfCleanupAfterBatchResult.getSuccess() ||
            !perfCleanupAfterTaskResult.getSuccess() ||
            !perfCleanupAfterCycleResult.getSuccess() ||
            !perfCleanupHeapPercentThresholdResult.getSuccess() ||
            !perfExplicitGcEnabledResult.getSuccess() ||
            !perfTempResourceSweepEnabledResult.getSuccess() ||

            !perfGcMonitorEnabledResult.getSuccess() ||
            !perfGcNotificationEnabledResult.getSuccess() ||
            !perfGcAutoRequestEnabledResult.getSuccess() ||
            !perfGcAutoRequestHeapPercentResult.getSuccess() ||
            !perfGcRequestCooldownMsResult.getSuccess() ||
            !perfGcRequestMaxPerWindowResult.getSuccess() ||
            !perfGcPauseWarningMsResult.getSuccess() ||

            !perfAdaptiveEnabledResult.getSuccess() ||
            !perfAdaptiveCheckIntervalMsResult.getSuccess() ||
            !perfAdaptiveHeapHighPercentResult.getSuccess() ||
            !perfAdaptiveHeapLowPercentResult.getSuccess() ||
            !perfAdaptiveMaxStepPercentResult.getSuccess() ||
            !perfAdaptiveCooldownMsResult.getSuccess() ||
            !perfAdaptiveStabilizationSamplesResult.getSuccess() ||
            !perfAdaptiveMaxSchedulingDelayMillisResult.getSuccess() ||

            !perfMonitorIntervalMsResult.getSuccess() ||
            !perfMetricsHistoryWindowResult.getSuccess() ||
            !perfWorkloadMetricsEnabledResult.getSuccess() ||
            !perfWorkloadMetricsFileLogEnabledResult.getSuccess() ||
            !perfWorkloadMetricsFileLogIntervalMsResult.getSuccess()
        )
            return null;

        if (!validateInputArgs(
            perfHeapWarningPercentResult.getData(),
            perfHeapCriticalPercentResult.getData(),

            perfAdaptiveHeapLowPercentResult.getData(),
            perfAdaptiveHeapHighPercentResult.getData(),

            perfMemoryPressureCheckIntervalMsResult.getData(),
            perfMonitorIntervalMsResult.getData(),

            perfAdaptiveEnabledResult.getData(),
            perfAdaptiveCheckIntervalMsResult.getData(),
            perfAdaptiveCooldownMsResult.getData(),
            perfAdaptiveMaxSchedulingDelayMillisResult.getData(),

            perfGcAutoRequestEnabledResult.getData(),
            perfGcRequestCooldownMsResult.getData(),

            perfWorkloadMetricsFileLogEnabledResult.getData(),
            perfWorkloadMetricsFileLogIntervalMsResult.getData()
        ))
            return null;

        return new PerformanceTuningModule(
            perfMaxRealCoresResult.getData(),
            perfReservedCoresResult.getData(),
            perfMaxWorkerThreadsResult.getData(),
            perfDefaultWorkerPriorityResult.getData(),

            perfHeapWarningPercentResult.getData(),
            perfHeapCriticalPercentResult.getData(),
            perfNonHeapWarningBytesResult.getData(),
            perfDirectMemoryWarningBytesResult.getData(),
            perfMemoryPressureCheckIntervalMsResult.getData(),
            perfAllocationRateWarningBytesPerSecResult.getData(),

            perfCleanupAfterBatchResult.getData(),
            perfCleanupAfterTaskResult.getData(),
            perfCleanupAfterCycleResult.getData(),
            perfCleanupHeapPercentThresholdResult.getData(),
            perfExplicitGcEnabledResult.getData(),
            perfTempResourceSweepEnabledResult.getData(),

            perfGcMonitorEnabledResult.getData(),
            perfGcNotificationEnabledResult.getData(),
            perfGcAutoRequestEnabledResult.getData(),
            perfGcAutoRequestHeapPercentResult.getData(),
            perfGcRequestCooldownMsResult.getData(),
            perfGcRequestMaxPerWindowResult.getData(),
            perfGcPauseWarningMsResult.getData(),

            perfAdaptiveEnabledResult.getData(),
            perfAdaptiveCheckIntervalMsResult.getData(),
            perfAdaptiveHeapHighPercentResult.getData(),
            perfAdaptiveHeapLowPercentResult.getData(),
            perfAdaptiveMaxStepPercentResult.getData(),
            perfAdaptiveCooldownMsResult.getData(),
            perfAdaptiveStabilizationSamplesResult.getData(),
            perfAdaptiveMaxSchedulingDelayMillisResult.getData(),

            perfMonitorIntervalMsResult.getData(),
            perfMetricsHistoryWindowResult.getData(),
            perfWorkloadMetricsEnabledResult.getData(),
            perfWorkloadMetricsFileLogEnabledResult.getData(),
            perfWorkloadMetricsFileLogIntervalMsResult.getData()
        );
    }

    @Override
    public ProcessingResult<PerformanceTuningModule> build() {
        try {
            PerformanceTuningModule PERFORMANCE_TUNING_MODULE = tryToBuild();

            if (PERFORMANCE_TUNING_MODULE == null)
                return ProcessingResult.error(LogStatus.ERROR, "Failed to build the PERFORMANCE_TUNING_MODULE module.");

            return ProcessingResult.success(LogStatus.INFO, "The PERFORMANCE_TUNING_MODULE module was built successfully.", PERFORMANCE_TUNING_MODULE);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the PERFORMANCE_TUNING_MODULE module.", e);
        }
    }

    @Override
    public ProcessingResult<PerformanceTuningModule> buildDefaultPreset() {
        try {
            return new PerformanceTuningModuleBuilder(EnvironmentModule.of(Map.of())).build();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the default preset for the PERFORMANCE_TUNING_MODULE module.", e);
        }
    }
}
