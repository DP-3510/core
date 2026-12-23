package io.github.dp3510.core.builders.env.modules;
// java
import java.util.Locale;
import java.util.Map;
// mvn
// own
import io.github.dp3510.core.execution.models.ExecutionFailurePolicy;
import io.github.dp3510.core.modules.ExecutionModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.modules.LxBuildableInt;
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class ExecutionModuleBuilder implements LxBuildableInt<ExecutionModule> {

    private final LxEnvironmentInt environment;

    public ExecutionModuleBuilder() {
        this.environment = ModuleManager.getEnvironment();
    }

    public ExecutionModuleBuilder(
        LxEnvironmentInt environment
    ) {
        this.environment = environment == null ? ModuleManager.getEnvironment() : environment;
    }

    private boolean validateInputArgs(
        int executionModuleMaxConcurrency,
        int executionModuleMaxWorkloads,
        int executionModuleQueueCapacity,
        long executionModuleShutdownDrainMs,
        long executionModuleActivityWatchIntervalMs,
        long executionModuleCancellationAbandonTimeoutMs,
        int executionModuleFailurePolicyOrdinal,
        long executionModuleMetricsLogIntervalMs,
        long executionModulePermitWaitMillis,
        int executionModuleBatchQueueCapacity,
        int executionModuleAbandonedRunsMax,
        long executionModulePriorityAgingStepMillis
    ) {
        if (executionModuleMaxConcurrency < 1) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [EXECUTION_MODULE_MAX_CONCURRENCY] must be greater than or equal to [1].");
            return false;
        }

        // EXECUTION_MODULE_MAX_WORKLOADS has NO lower bound: <= 0 means
        // unlimited concurrent workloads, matching the programmatic
        // ExecutionModule contract enforced by
        // ExecutionManagerModule.tryReserveInFlightSlot (known-issues
        // ws-a env parity). Non-numeric values are still rejected by
        // parseInt upstream.

        if (executionModuleQueueCapacity < 1) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [EXECUTION_MODULE_QUEUE_CAPACITY] must be greater than or equal to [1].");
            return false;
        }

        if (executionModuleShutdownDrainMs < 0) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [EXECUTION_MODULE_SHUTDOWN_DRAIN_MS] must be greater than or equal to [0].");
            return false;
        }

        if (executionModuleCancellationAbandonTimeoutMs < 0) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS] must be greater than or equal to [0].");
            return false;
        }

        if (executionModuleActivityWatchIntervalMs < 50) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS] must be greater than or equal to [50].");
            return false;
        }

        if (executionModuleFailurePolicyOrdinal < 0 ||
            executionModuleFailurePolicyOrdinal >= ExecutionFailurePolicy.values().length
        ) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [EXECUTION_MODULE_FAILURE_POLICY] must be one of [FAIL_FAST], [CONTINUE_INDEPENDENT] or [RETRY_ONCE].");
            return false;
        }

        if (executionModuleMetricsLogIntervalMs < 0) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS] must be greater than or equal to [0].");
            return false;
        }

        if (executionModulePermitWaitMillis < 0) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [EXECUTION_MODULE_PERMIT_WAIT_MILLIS] must be greater than or equal to [0].");
            return false;
        }

        if (executionModuleBatchQueueCapacity < 1) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [EXECUTION_MODULE_BATCH_QUEUE_CAPACITY] must be greater than or equal to [1].");
            return false;
        }

        // b-05 — -1 = unlimited (operator-accepted unbounded residency),
        // 0 = registry disabled, >0 = cap; values below -1 are rejected
        if (executionModuleAbandonedRunsMax < -1) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [EXECUTION_MODULE_ABANDONED_RUNS_MAX] must be greater than or equal to [-1].");
            return false;
        }

        // s6 K1 — the queue aging step must be positive: 0 would divide
        // by zero inside the queue's effective-level computation and a
        // negative step inverts the starvation bound
        if (executionModulePriorityAgingStepMillis <= 0) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [EXECUTION_MODULE_PRIORITY_AGING_STEP_MILLIS] must be greater than [0].");
            return false;
        }

        return true;
    }

    private int resolveFailurePolicyOrdinal(
        String failurePolicy
    ) {
        if (failurePolicy == null)
            return -1;

        try {
            return ExecutionFailurePolicy.valueOf(failurePolicy.trim().toUpperCase(Locale.ROOT)).ordinal();
        }
        catch (IllegalArgumentException e) {
            return -1;
        }
    }

    private ExecutionModule tryToBuild() {
        ProcessingResult<Boolean> isCustomResult = environment.parseBoolean("EXECUTION_MODULE_IS_CUSTOM", true);

        if (!isCustomResult.getSuccess())
            return null;

        if (!isCustomResult.getData())
            return new ExecutionModuleBuilder(EnvironmentModule.of(Map.of())).tryToBuild();

        // safety ceilings
        ProcessingResult<Boolean> executionModuleEnabledResult = environment.parseBoolean("EXECUTION_MODULE_ENABLED", true);
        ProcessingResult<Integer> executionModuleMaxConcurrencyResult = environment.parseInt("EXECUTION_MODULE_MAX_CONCURRENCY", Runtime.getRuntime().availableProcessors());
        ProcessingResult<Integer> executionModuleMaxWorkloadsResult = environment.parseInt("EXECUTION_MODULE_MAX_WORKLOADS", 8);
        ProcessingResult<Integer> executionModuleMaxParallelTasksPerWorkloadResult = environment.parseInt("EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD", 4);
        ProcessingResult<Long> executionModuleMaxCyclesResult = environment.parseLong("EXECUTION_MODULE_MAX_CYCLES", -1);
        ProcessingResult<Integer> executionModuleQueueCapacityResult = environment.parseInt("EXECUTION_MODULE_QUEUE_CAPACITY", 1024);
        ProcessingResult<Long> executionModuleShutdownDrainMsResult = environment.parseLong("EXECUTION_MODULE_SHUTDOWN_DRAIN_MS", 5000);
        ProcessingResult<String> executionModuleFailurePolicyResult = environment.parseString("EXECUTION_MODULE_FAILURE_POLICY", ExecutionFailurePolicy.FAIL_FAST.name());

        // behavior toggles
        ProcessingResult<Boolean> executionModuleCancellationEnabledResult = environment.parseBoolean("EXECUTION_MODULE_CANCELLATION_ENABLED", true);
        ProcessingResult<Long> executionModuleCancellationAbandonTimeoutMsResult = environment.parseLong("EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS", 0);
        ProcessingResult<Long> executionModuleActivityWatchIntervalMsResult = environment.parseLong("EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS", 250);
        ProcessingResult<Boolean> executionModuleMetricsEnabledResult = environment.parseBoolean("EXECUTION_MODULE_METRICS_ENABLED", true);
        ProcessingResult<Long> executionModuleMetricsLogIntervalMsResult = environment.parseLong("EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS", 60000);
        ProcessingResult<Boolean> executionModulePermitWaitEnabledResult = environment.parseBoolean("EXECUTION_MODULE_PERMIT_WAIT_ENABLED", false);
        ProcessingResult<Long> executionModulePermitWaitMillisResult = environment.parseLong("EXECUTION_MODULE_PERMIT_WAIT_MILLIS", 30000);

        // batch-distributor bounds (audit H3): the offer timeout accepts
        // any long — values <= 0 mean "block until queue space frees"
        // (still queue-bounded), mirroring the distributor contract
        ProcessingResult<Integer> executionModuleBatchQueueCapacityResult = environment.parseInt("EXECUTION_MODULE_BATCH_QUEUE_CAPACITY", 1024);
        ProcessingResult<Long> executionModuleBatchOfferTimeoutMsResult = environment.parseLong("EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS", 30000);

        // b-05 — abandoned-run audit registry bound: -1 = unlimited,
        // 0 = disabled, >0 = cap (oldest-by-abandonedAtNanos FIFO
        // eviction on overflow)
        ProcessingResult<Integer> executionModuleAbandonedRunsMaxResult = environment.parseInt("EXECUTION_MODULE_ABANDONED_RUNS_MAX", 1024);

        // s6 K1 — worker-queue starvation aging step (PriorityAwareWorkerQueue);
        // latched into the queue at pool construction like QUEUE_CAPACITY
        ProcessingResult<Long> executionModulePriorityAgingStepMillisResult = environment.parseLong("EXECUTION_MODULE_PRIORITY_AGING_STEP_MILLIS", 500);

        if (!executionModuleEnabledResult.getSuccess() ||
            !executionModuleMaxConcurrencyResult.getSuccess() ||
            !executionModuleMaxWorkloadsResult.getSuccess() ||
            !executionModuleMaxParallelTasksPerWorkloadResult.getSuccess() ||
            !executionModuleMaxCyclesResult.getSuccess() ||
            !executionModuleQueueCapacityResult.getSuccess() ||
            !executionModuleShutdownDrainMsResult.getSuccess() ||
            !executionModuleFailurePolicyResult.getSuccess() ||

            !executionModuleCancellationEnabledResult.getSuccess() ||
            !executionModuleCancellationAbandonTimeoutMsResult.getSuccess() ||
            !executionModuleActivityWatchIntervalMsResult.getSuccess() ||
            !executionModuleMetricsEnabledResult.getSuccess() ||
            !executionModuleMetricsLogIntervalMsResult.getSuccess() ||
            !executionModulePermitWaitEnabledResult.getSuccess() ||
            !executionModulePermitWaitMillisResult.getSuccess() ||
            !executionModuleBatchQueueCapacityResult.getSuccess() ||
            !executionModuleBatchOfferTimeoutMsResult.getSuccess() ||
            !executionModuleAbandonedRunsMaxResult.getSuccess() ||
            !executionModulePriorityAgingStepMillisResult.getSuccess()
        )
            return null;

        int executionModuleFailurePolicyOrdinal = resolveFailurePolicyOrdinal(executionModuleFailurePolicyResult.getData());

        if (!validateInputArgs(
            executionModuleMaxConcurrencyResult.getData(),
            executionModuleMaxWorkloadsResult.getData(),
            executionModuleQueueCapacityResult.getData(),
            executionModuleShutdownDrainMsResult.getData(),
            executionModuleActivityWatchIntervalMsResult.getData(),
            executionModuleCancellationAbandonTimeoutMsResult.getData(),
            executionModuleFailurePolicyOrdinal,
            executionModuleMetricsLogIntervalMsResult.getData(),
            executionModulePermitWaitMillisResult.getData(),
            executionModuleBatchQueueCapacityResult.getData(),
            executionModuleAbandonedRunsMaxResult.getData(),
            executionModulePriorityAgingStepMillisResult.getData()
        ))
            return null;

        return new ExecutionModule(
            executionModuleEnabledResult.getData(),
            executionModuleMaxConcurrencyResult.getData(),
            executionModuleMaxWorkloadsResult.getData(),
            executionModuleMaxParallelTasksPerWorkloadResult.getData(),
            executionModuleMaxCyclesResult.getData(),
            executionModuleQueueCapacityResult.getData(),
            executionModuleShutdownDrainMsResult.getData(),
            executionModuleFailurePolicyOrdinal,

            executionModuleCancellationEnabledResult.getData(),
            executionModuleCancellationAbandonTimeoutMsResult.getData(),
            executionModuleActivityWatchIntervalMsResult.getData(),
            executionModuleMetricsEnabledResult.getData(),
            executionModuleMetricsLogIntervalMsResult.getData(),
            executionModulePermitWaitEnabledResult.getData(),
            executionModulePermitWaitMillisResult.getData(),
            executionModuleBatchQueueCapacityResult.getData(),
            executionModuleBatchOfferTimeoutMsResult.getData(),
            executionModuleAbandonedRunsMaxResult.getData(),
            executionModulePriorityAgingStepMillisResult.getData()
        );
    }

    @Override
    public ProcessingResult<ExecutionModule> build() {
        try {
            ExecutionModule EXECUTION_MODULE = tryToBuild();
            if (EXECUTION_MODULE == null)
                return ProcessingResult.error(LogStatus.ERROR, "Failed to build the execution module.");

            return ProcessingResult.success(LogStatus.INFO, "The execution module was built successfully.", EXECUTION_MODULE);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the execution module.", e);
        }
    }

    @Override
    public ProcessingResult<ExecutionModule> buildDefaultPreset() {
        try {
            return new ExecutionModuleBuilder(EnvironmentModule.of(Map.of())).build();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the default preset for the execution module.", e);
        }
    }
}
