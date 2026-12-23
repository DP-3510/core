package io.github.dp3510.core.execution;
// java
import java.util.ArrayList;
import java.util.List;
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.execution.models.BatchDistributionMode;
import io.github.dp3510.core.execution.models.DataStrategyType;
import io.github.dp3510.core.execution.models.ExecutionDefaults;
import io.github.dp3510.core.execution.models.ExecutionProfile;
import io.github.dp3510.core.execution.models.ExecutionStrategyType;
import io.github.dp3510.core.execution.models.TaskSchedulingMode;
import io.github.dp3510.core.execution.spi.ConfigurationResolverInt;
import io.github.dp3510.core.interfaces.configuration.LxBatchConfigurationInt;
import io.github.dp3510.core.interfaces.configuration.LxCancellationConfigurationInt;
import io.github.dp3510.core.interfaces.configuration.LxConcurrencyConfigurationInt;
import io.github.dp3510.core.interfaces.configuration.LxCycleConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxAdaptiveRuntimeStateInt;
import io.github.dp3510.core.interfaces.execution.LxCycleTerminationConditionInt;
import io.github.dp3510.core.interfaces.configuration.LxDataConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxDataSourceInt;
import io.github.dp3510.core.interfaces.configuration.LxExecutionConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionProfileInt;
import io.github.dp3510.core.interfaces.performance.LxPerformanceConstraintsInt;
import io.github.dp3510.core.interfaces.configuration.LxResourceConfigurationInt;
import io.github.dp3510.core.interfaces.configuration.LxTaskConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxTaskInt;
import io.github.dp3510.core.interfaces.configuration.LxWorkloadConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadInt;
import io.github.dp3510.core.modules.ExecutionModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// deterministic hierarchical configuration resolver (sections/04 §4.4,
// sections/06 §6.2/§6.6) — the only ConfigurationResolverInt implementation.
// Resolution order per key: task config -> workload config ->
// ExecutionDefaults core default -> global ExecutionModule constraint
// clamp. A key "specified" at a level wins; keys whose contract documents
// an unspecified sentinel (0 for the concurrency wishes, null for
// enum/String/object members) fall through per-key, while primitive keys
// without a sentinel follow their aspect object's presence (a non-null
// aspect is an immutable snapshot — all of its values are considered set).
// Cross-plane ceiling (§4.4 step 7): effectiveMaxConcurrency =
// min(task request, workload request, EXECUTION_MODULE_MAX_CONCURRENCY,
// EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD,
// perfConstraints.getMaxWorkerThreads(), availableProcessors()) with
// non-positive inputs normalized to Integer.MAX_VALUE before the min —
// the strictest plane wins, no plane can raise another's ceiling.
// PURITY: static configuration arrives only as explicit arguments —
// global constraints as the ExecutionModule argument (null -> fresh
// defaults) and perf ceilings as the explicit LxPerformanceConstraintsInt
// argument (null -> all-zero unconstrained sentinel). The single pinned
// exception (adaptive-policy-targets s10) is the live adaptive BATCH_SIZE
// directive: one quiet, lock-free, fail-safe ModuleManager.
// getAdaptiveRuntimeState() read per resolution — the same ambient-read
// class as ExecutionWorkerPoolModule.resolveLiveCeiling(), applied only
// to subsequently resolved profiles. Runs once per task per run.
public class ExecutionProfileResolverModule implements ConfigurationResolverInt {

    // CONSTANTS
    private static final LxPerformanceConstraintsInt UNCONSTRAINED_PERFORMANCE_CONSTRAINTS =
        new UnconstrainedPerformanceConstraints();

    // CONSTRUCTORS
    public ExecutionProfileResolverModule(

    ) {
        ProcessingResult.success(LogStatus.INFO, "Execution profile resolver module was created.");
    }

    // SPI — resolve
    @Override
    public ProcessingResult<LxExecutionProfileInt> resolve(
        LxWorkloadInt workload,
        LxTaskInt task,
        ExecutionModule global,
        LxPerformanceConstraintsInt perfConstraints
    ) {
        try {
            if (!validateInputArgs(workload, task))
                return ProcessingResult.error(LogStatus.ERROR, "Cannot resolve execution profile, validations are not passed.");

            // explicit inputs only — never ModuleManager (purity contract)
            ExecutionModule executionModule = global != null ? global : new ExecutionModule();
            LxPerformanceConstraintsInt constraints = perfConstraints != null ? perfConstraints : UNCONSTRAINED_PERFORMANCE_CONSTRAINTS;

            // validation ordering (§4.4 step 6): workload -> task ->
            // per-config validate() -> resolution; first failure aborts
            ProcessingResult<Boolean> workloadValidation = workload.validate();

            if (!isValidationPassed(workloadValidation)) {
                ProcessingResult.error(LogStatus.ERROR, "Workload [" + safeWorkloadId(workload) + "] validation failed: " + validationMessage(workloadValidation) + ".");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot resolve execution profile, workload validation failed.");
            }

            ProcessingResult<Boolean> taskValidation = task.validate();

            if (!isValidationPassed(taskValidation)) {
                ProcessingResult.error(LogStatus.ERROR, "Task [" + safeTaskId(task) + "] of workload [" + safeWorkloadId(workload) + "] validation failed: " + validationMessage(taskValidation) + ".");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot resolve execution profile, task validation failed.");
            }

            LxWorkloadConfigurationInt workloadConfiguration = workload.getConfiguration();
            LxTaskConfigurationInt taskConfiguration = task.getConfiguration();

            if (!validateConfiguration("workload", workloadConfiguration))
                return ProcessingResult.error(LogStatus.ERROR, "Cannot resolve execution profile, workload configuration validation failed.");

            if (!validateConfiguration("task", taskConfiguration))
                return ProcessingResult.error(LogStatus.ERROR, "Cannot resolve execution profile, task configuration validation failed.");

            // aspect extraction — null aspect or null config means the whole
            // level does not specify that aspect (both level configs extend
            // LxExecutionConfigurationInt, so the aspect getters are shared)
            LxBatchConfigurationInt workloadBatch = workloadConfiguration == null ? null : workloadConfiguration.getBatch();
            LxConcurrencyConfigurationInt workloadConcurrency = workloadConfiguration == null ? null : workloadConfiguration.getConcurrency();
            LxDataConfigurationInt workloadData = workloadConfiguration == null ? null : workloadConfiguration.getData();
            LxCycleConfigurationInt workloadCycle = workloadConfiguration == null ? null : workloadConfiguration.getCycle();
            LxResourceConfigurationInt workloadResource = workloadConfiguration == null ? null : workloadConfiguration.getResource();
            LxCancellationConfigurationInt workloadCancellation = workloadConfiguration == null ? null : workloadConfiguration.getCancellation();

            LxBatchConfigurationInt taskBatch = taskConfiguration == null ? null : taskConfiguration.getBatch();
            LxConcurrencyConfigurationInt taskConcurrency = taskConfiguration == null ? null : taskConfiguration.getConcurrency();
            LxDataConfigurationInt taskData = taskConfiguration == null ? null : taskConfiguration.getData();
            LxCycleConfigurationInt taskCycle = taskConfiguration == null ? null : taskConfiguration.getCycle();
            LxResourceConfigurationInt taskResource = taskConfiguration == null ? null : taskConfiguration.getResource();
            LxCancellationConfigurationInt taskCancellation = taskConfiguration == null ? null : taskConfiguration.getCancellation();

            // CONCURRENCY — wishes carry the documented 0 = unspecified
            // sentinel and resolve per-key; effectiveMaxConcurrency is the
            // composed cross-plane ceiling of §4.4 step 7
            int taskMaxParallelTasks = taskConcurrency == null ? 0 : taskConcurrency.getMaxParallelTasks();
            int workloadMaxParallelTasks = workloadConcurrency == null ? 0 : workloadConcurrency.getMaxParallelTasks();
            int taskMaxParallelSubtasks = taskConcurrency == null ? 0 : taskConcurrency.getMaxParallelSubtasks();
            int workloadMaxParallelSubtasks = workloadConcurrency == null ? 0 : workloadConcurrency.getMaxParallelSubtasks();
            int taskPreferredWorkerCount = taskConcurrency == null ? 0 : taskConcurrency.getPreferredWorkerCount();
            int workloadPreferredWorkerCount = workloadConcurrency == null ? 0 : workloadConcurrency.getPreferredWorkerCount();

            int maxParallelTasks = ExecutionDefaults.DEFAULT_MAX_PARALLEL_TASKS;

            if (workloadMaxParallelTasks > 0)
                maxParallelTasks = workloadMaxParallelTasks;

            if (taskMaxParallelTasks > 0)
                maxParallelTasks = taskMaxParallelTasks;

            // global ceiling: min(resolved, EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD)
            int parallelTasksCeiling = Math.max(1, executionModule.EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD);

            if (maxParallelTasks > parallelTasksCeiling) {
                logClamp("MaxParallelTasks", maxParallelTasks, parallelTasksCeiling);
                maxParallelTasks = parallelTasksCeiling;
            }

            int maxParallelSubtasks = ExecutionDefaults.DEFAULT_MAX_PARALLEL_SUBTASKS;

            if (workloadMaxParallelSubtasks > 0)
                maxParallelSubtasks = workloadMaxParallelSubtasks;

            if (taskMaxParallelSubtasks > 0)
                maxParallelSubtasks = taskMaxParallelSubtasks;

            // bounded by the composed concurrency ceiling at enforcement
            // time (worker pool live re-read) — resolved here as a floor of 1
            maxParallelSubtasks = Math.max(1, maxParallelSubtasks);

            int preferredWorkerCount = ExecutionDefaults.DEFAULT_PREFERRED_WORKER_COUNT;

            if (workloadPreferredWorkerCount > 0)
                preferredWorkerCount = workloadPreferredWorkerCount;

            if (taskPreferredWorkerCount > 0)
                preferredWorkerCount = taskPreferredWorkerCount;

            // composed ceiling (§4.4 step 7): every non-positive input is
            // unconstrained/unspecified and normalizes to MAX_VALUE before
            // the min; hardware bound is plain availableProcessors()
            int effectiveMaxConcurrency = Math.min(
                Math.min(normalizeLimit(taskMaxParallelTasks), normalizeLimit(workloadMaxParallelTasks)),
                Math.min(
                    Math.min(normalizeLimit(executionModule.EXECUTION_MODULE_MAX_CONCURRENCY), normalizeLimit(executionModule.EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD)),
                    Math.min(normalizeLimit(constraints.getMaxWorkerThreads()), Runtime.getRuntime().availableProcessors())
                )
            );

            effectiveMaxConcurrency = Math.max(1, effectiveMaxConcurrency);

            // clamp visibility (§6.6): one INFO line per clamped consumer
            // request, naming requested vs effective
            if (taskMaxParallelTasks > 0 && effectiveMaxConcurrency < taskMaxParallelTasks)
                logClamp("Task concurrency", taskMaxParallelTasks, effectiveMaxConcurrency);

            if (workloadMaxParallelTasks > 0 && effectiveMaxConcurrency < workloadMaxParallelTasks)
                logClamp("Workload concurrency", workloadMaxParallelTasks, effectiveMaxConcurrency);

            // BATCH — primitives follow aspect presence (0 is a real value:
            // unbounded / no per-cycle cap); the enum falls through on null
            int batchSize = ExecutionDefaults.DEFAULT_BATCH_SIZE;

            if (workloadBatch != null)
                batchSize = workloadBatch.getBatchSize();

            if (taskBatch != null)
                batchSize = taskBatch.getBatchSize();

            // ADAPTIVE batch-size directive (adaptive-policy-targets s10) —
            // the stored BATCH_SIZE target's runtime consumer. Directives
            // tighten, never bypass configured limits: configured==0
            // (unbounded / no per-cycle cap) takes the directive;
            // configured>0 takes min(configured, adaptive) so a RELAX
            // directive can never raise the bound and a REDUCE directive
            // shrinks it. adaptive<=0/absent module -> unchanged. Applies
            // to THIS resolution only — already-issued profiles are
            // immutable.
            int adaptiveBatchSize = fetchAdaptiveBatchSize();

            if (adaptiveBatchSize > 0) {
                if (batchSize == 0) {
                    batchSize = adaptiveBatchSize;
                }
                else if (adaptiveBatchSize < batchSize) {
                    logClamp("BatchSize", batchSize, adaptiveBatchSize);
                    batchSize = adaptiveBatchSize;
                }
            }

            int maxBatchesPerCycle = ExecutionDefaults.DEFAULT_MAX_BATCHES_PER_CYCLE;

            if (workloadBatch != null)
                maxBatchesPerCycle = workloadBatch.getMaxBatchesPerCycle();

            if (taskBatch != null)
                maxBatchesPerCycle = taskBatch.getMaxBatchesPerCycle();

            BatchDistributionMode batchDistributionMode = ExecutionDefaults.DEFAULT_BATCH_DISTRIBUTION_MODE;

            if (workloadBatch != null && workloadBatch.getBatchDistributionMode() != null)
                batchDistributionMode = workloadBatch.getBatchDistributionMode();

            if (taskBatch != null && taskBatch.getBatchDistributionMode() != null)
                batchDistributionMode = taskBatch.getBatchDistributionMode();

            boolean dynamicRebalanceEnabled = ExecutionDefaults.DEFAULT_DYNAMIC_REBALANCE_ENABLED;

            if (workloadBatch != null)
                dynamicRebalanceEnabled = workloadBatch.isDynamicRebalanceEnabled();

            if (taskBatch != null)
                dynamicRebalanceEnabled = taskBatch.isDynamicRebalanceEnabled();

            // DATA — enum/String/object members fall through on null;
            // booleans follow aspect presence; values are validated, never
            // clamped (§4.4 step 3 "validate" direction)
            DataStrategyType effectiveDataStrategy = ExecutionDefaults.DEFAULT_DATA_STRATEGY;

            if (workloadData != null && workloadData.getDataStrategy() != null)
                effectiveDataStrategy = workloadData.getDataStrategy();

            if (taskData != null && taskData.getDataStrategy() != null)
                effectiveDataStrategy = taskData.getDataStrategy();

            String dataSourceId = ExecutionDefaults.DEFAULT_DATA_SOURCE_ID;

            if (workloadData != null && workloadData.getSourceId() != null)
                dataSourceId = workloadData.getSourceId();

            if (taskData != null && taskData.getSourceId() != null)
                dataSourceId = taskData.getSourceId();

            LxDataSourceInt dataSource = ExecutionDefaults.DEFAULT_DATA_SOURCE;

            if (workloadData != null && workloadData.getSource() != null)
                dataSource = workloadData.getSource();

            if (taskData != null && taskData.getSource() != null)
                dataSource = taskData.getSource();

            boolean reloadPerTask = ExecutionDefaults.DEFAULT_RELOAD_PER_TASK;

            if (workloadData != null)
                reloadPerTask = workloadData.isReloadPerTask();

            if (taskData != null)
                reloadPerTask = taskData.isReloadPerTask();

            boolean reloadPerCycle = ExecutionDefaults.DEFAULT_RELOAD_PER_CYCLE;

            if (workloadData != null)
                reloadPerCycle = workloadData.isReloadPerCycle();

            if (taskData != null)
                reloadPerCycle = taskData.isReloadPerCycle();

            boolean dataReusedAcrossTasks = ExecutionDefaults.DEFAULT_DATA_REUSED_ACROSS_TASKS;

            if (workloadData != null)
                dataReusedAcrossTasks = workloadData.isDataReusedAcrossTasks();

            if (taskData != null)
                dataReusedAcrossTasks = taskData.isDataReusedAcrossTasks();

            // a consumer-specified data aspect must resolve to a usable
            // source — missing LxDataSourceInt is a resolution error, never
            // a silent fallback (§4.5); with NO consumer data config at all
            // the compiled-in defaults stand and the strategy layer reports
            // the missing source only if data is actually prepared
            if ((workloadData != null || taskData != null) && effectiveDataStrategy != null && dataSource == null) {
                ProcessingResult.error(LogStatus.ERROR, "Data configuration specifies strategy [" + effectiveDataStrategy + "] but no data source [sourceId=" + dataSourceId + "].");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot resolve execution profile, data source is not set.");
            }

            // CYCLE — primitives follow aspect presence; -1 = unbounded is
            // a real consumer value and is capped by the global
            // EXECUTION_MODULE_MAX_CYCLES when that cap is >= 0
            long maxCycles = ExecutionDefaults.DEFAULT_MAX_CYCLES;

            if (workloadCycle != null)
                maxCycles = workloadCycle.getMaxCycles();

            if (taskCycle != null)
                maxCycles = taskCycle.getMaxCycles();

            long globalMaxCycles = executionModule.EXECUTION_MODULE_MAX_CYCLES;

            if (globalMaxCycles >= 0 && (maxCycles < 0 || maxCycles > globalMaxCycles)) {
                if (workloadCycle != null || taskCycle != null)
                    logClamp("MaxCycles", maxCycles, globalMaxCycles);

                maxCycles = globalMaxCycles;
            }

            long cycleIntervalMillis = ExecutionDefaults.DEFAULT_CYCLE_INTERVAL_MILLIS;

            if (workloadCycle != null)
                cycleIntervalMillis = workloadCycle.getCycleIntervalMillis();

            if (taskCycle != null)
                cycleIntervalMillis = taskCycle.getCycleIntervalMillis();

            long maxDurationMillis = ExecutionDefaults.DEFAULT_MAX_DURATION_MILLIS;

            if (workloadCycle != null)
                maxDurationMillis = workloadCycle.getMaxDurationMillis();

            if (taskCycle != null)
                maxDurationMillis = taskCycle.getMaxDurationMillis();

            LxCycleTerminationConditionInt terminationCondition = ExecutionDefaults.DEFAULT_TERMINATION_CONDITION;

            if (workloadCycle != null && workloadCycle.getTerminationCondition() != null)
                terminationCondition = workloadCycle.getTerminationCondition();

            if (taskCycle != null && taskCycle.getTerminationCondition() != null)
                terminationCondition = taskCycle.getTerminationCondition();

            // RESOURCE — advisory to the perf module only; non-positive
            // numeric wishes mean "no preference" and fall through
            int maxHeapPercent = ExecutionDefaults.DEFAULT_MAX_HEAP_PERCENT;

            if (workloadResource != null && workloadResource.getMaxHeapPercent() > 0)
                maxHeapPercent = workloadResource.getMaxHeapPercent();

            if (taskResource != null && taskResource.getMaxHeapPercent() > 0)
                maxHeapPercent = taskResource.getMaxHeapPercent();

            long maxDirectMemoryMb = ExecutionDefaults.DEFAULT_MAX_DIRECT_MEMORY_MB;

            if (workloadResource != null && workloadResource.getMaxDirectMemoryMb() > 0)
                maxDirectMemoryMb = workloadResource.getMaxDirectMemoryMb();

            if (taskResource != null && taskResource.getMaxDirectMemoryMb() > 0)
                maxDirectMemoryMb = taskResource.getMaxDirectMemoryMb();

            double cpuShare = ExecutionDefaults.DEFAULT_CPU_SHARE;

            if (workloadResource != null && workloadResource.getCpuShare() > 0.0)
                cpuShare = workloadResource.getCpuShare();

            if (taskResource != null && taskResource.getCpuShare() > 0.0)
                cpuShare = taskResource.getCpuShare();

            boolean gcPressureAdaptive = ExecutionDefaults.DEFAULT_GC_PRESSURE_ADAPTIVE;

            if (workloadResource != null)
                gcPressureAdaptive = workloadResource.isGcPressureAdaptive();

            if (taskResource != null)
                gcPressureAdaptive = taskResource.isGcPressureAdaptive();

            // CANCELLATION — checkpoint interval falls through on
            // non-positive; the global EXECUTION_MODULE_CANCELLATION_ENABLED
            // kill-switch wins unconditionally (global safety can never be
            // weakened by config); shutdown timeout clamps to the global
            // EXECUTION_MODULE_SHUTDOWN_DRAIN_MS ceiling
            long checkpointIntervalMillis = ExecutionDefaults.DEFAULT_CHECKPOINT_INTERVAL_MILLIS;

            if (workloadCancellation != null && workloadCancellation.getCheckpointIntervalMillis() > 0)
                checkpointIntervalMillis = workloadCancellation.getCheckpointIntervalMillis();

            if (taskCancellation != null && taskCancellation.getCheckpointIntervalMillis() > 0)
                checkpointIntervalMillis = taskCancellation.getCheckpointIntervalMillis();

            boolean cancellationEnabled = ExecutionDefaults.DEFAULT_CANCELLATION_ENABLED;

            if (workloadCancellation != null)
                cancellationEnabled = workloadCancellation.isCancellationEnabled();

            if (taskCancellation != null)
                cancellationEnabled = taskCancellation.isCancellationEnabled();

            if (cancellationEnabled && !executionModule.EXECUTION_MODULE_CANCELLATION_ENABLED) {
                ProcessingResult.success(LogStatus.INFO, "Local cancellation was requested but disabled by the global EXECUTION_MODULE_CANCELLATION_ENABLED constraint.");
                cancellationEnabled = false;
            }

            long shutdownTimeoutMillis = ExecutionDefaults.DEFAULT_SHUTDOWN_TIMEOUT_MILLIS;

            if (workloadCancellation != null && workloadCancellation.getShutdownTimeoutMillis() > 0)
                shutdownTimeoutMillis = workloadCancellation.getShutdownTimeoutMillis();

            if (taskCancellation != null && taskCancellation.getShutdownTimeoutMillis() > 0)
                shutdownTimeoutMillis = taskCancellation.getShutdownTimeoutMillis();

            long shutdownDrainCeiling = executionModule.EXECUTION_MODULE_SHUTDOWN_DRAIN_MS;

            if (shutdownDrainCeiling >= 0 && shutdownTimeoutMillis > shutdownDrainCeiling) {
                if (workloadCancellation != null || taskCancellation != null)
                    logClamp("ShutdownTimeoutMillis", shutdownTimeoutMillis, shutdownDrainCeiling);

                shutdownTimeoutMillis = shutdownDrainCeiling;
            }

            // DERIVED fields — recorded for observability, never re-resolved
            // mid-run: scheduling mode follows the §4.6 rule on the resolved
            // maxParallelTasks; the execution strategy delegates to the
            // deterministic ExecutionStrategySelector with the task-level
            // explicit request (null = unspecified -> auto-selection);
            // resolvedWorkerCount honors the preferredWorkerCount hint
            // capped by the composed ceiling
            TaskSchedulingMode effectiveSchedulingMode = maxParallelTasks > 1
                ? TaskSchedulingMode.PARALLEL
                : TaskSchedulingMode.SEQUENTIAL;

            ExecutionStrategyType requestedExecutionStrategy = taskConfiguration == null
                ? null
                : taskConfiguration.getRequestedExecutionStrategy();

            ExecutionStrategyType executionStrategy = ExecutionStrategySelector.selectStrategy(
                requestedExecutionStrategy,
                effectiveDataStrategy,
                maxParallelTasks
            );

            int resolvedWorkerCount = preferredWorkerCount > 0
                ? Math.min(preferredWorkerCount, effectiveMaxConcurrency)
                : effectiveMaxConcurrency;

            ExecutionProfile profile = new ExecutionProfile(
                effectiveMaxConcurrency,
                maxParallelTasks,
                maxParallelSubtasks,
                preferredWorkerCount,
                resolvedWorkerCount,
                effectiveDataStrategy,
                dataSourceId,
                reloadPerTask,
                reloadPerCycle,
                dataReusedAcrossTasks,
                maxCycles,
                cycleIntervalMillis,
                maxDurationMillis,
                terminationCondition,
                batchSize,
                maxBatchesPerCycle,
                batchDistributionMode,
                dynamicRebalanceEnabled,
                effectiveSchedulingMode,
                executionStrategy,
                maxHeapPercent,
                maxDirectMemoryMb,
                cpuShare,
                gcPressureAdaptive,
                checkpointIntervalMillis,
                cancellationEnabled,
                shutdownTimeoutMillis
            );

            return ProcessingResult.success(LogStatus.INFO, "Resolved execution profile for task [" + safeTaskId(task) + "] of workload [" + safeWorkloadId(workload) + "]: " + profile + ".", (LxExecutionProfileInt) profile);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving execution profile.", e);
        }
    }

    // VALIDATORS — validateInputArgs pattern: one if per argument, each
    // logs its concrete failure then returns false; wrapped in try/catch
    private boolean validateInputArgs(
        LxWorkloadInt workload,
        LxTaskInt task
    ) {
        try {
            if (workload == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [workload] is null.");
                return false;
            }

            if (task == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [task] is null.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating resolver input args.", e);
            return false;
        }
    }

    // a ProcessingResult<Boolean> passes when it succeeded and did not
    // carry an explicit Boolean.FALSE payload
    private static boolean isValidationPassed(
        ProcessingResult<Boolean> validation
    ) {
        try {
            if (validation == null || !validation.getSuccess())
                return false;

            return !Boolean.FALSE.equals(validation.getData());
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while checking validation result.", e);
            return false;
        }
    }

    private static String validationMessage(
        ProcessingResult<Boolean> validation
    ) {
        try {
            return validation == null ? "no result" : validation.getMessage();
        }
        catch (Exception e) {
            return "unreadable result";
        }
    }

    // per-config validation (§4.4 step 6): composite validate() first,
    // then every non-null aspect's own validate(); level+aspect are named
    // in the failure log so the consumer sees exactly which key failed
    private boolean validateConfiguration(
        String level,
        LxExecutionConfigurationInt configuration
    ) {
        try {
            if (configuration == null)
                return true;

            ProcessingResult<Boolean> compositeValidation = configuration.validate();

            if (!isValidationPassed(compositeValidation)) {
                ProcessingResult.error(LogStatus.ERROR, level + " configuration validation failed: " + validationMessage(compositeValidation) + ".");
                return false;
            }

            List<String> failedAspect = new ArrayList<>();

            if (!validateAspect(level, "batch", configuration.getBatch()))
                failedAspect.add("batch");

            if (!validateAspect(level, "concurrency", configuration.getConcurrency()))
                failedAspect.add("concurrency");

            if (!validateAspect(level, "data", configuration.getData()))
                failedAspect.add("data");

            if (!validateAspect(level, "cycle", configuration.getCycle()))
                failedAspect.add("cycle");

            if (!validateAspect(level, "resource", configuration.getResource()))
                failedAspect.add("resource");

            if (!validateAspect(level, "cancellation", configuration.getCancellation()))
                failedAspect.add("cancellation");

            if (!failedAspect.isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, level + " configuration aspect validation failed for [" + failedAspect + "].");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating " + level + " configuration.", e);
            return false;
        }
    }

    private boolean validateAspect(
        String level,
        String aspectName,
        Object aspect
    ) {
        try {
            if (aspect == null)
                return true;

            ProcessingResult<Boolean> validation;

            if (aspect instanceof LxBatchConfigurationInt)
                validation = ((LxBatchConfigurationInt) aspect).validate();
            else if (aspect instanceof LxConcurrencyConfigurationInt)
                validation = ((LxConcurrencyConfigurationInt) aspect).validate();
            else if (aspect instanceof LxDataConfigurationInt)
                validation = ((LxDataConfigurationInt) aspect).validate();
            else if (aspect instanceof LxCycleConfigurationInt)
                validation = ((LxCycleConfigurationInt) aspect).validate();
            else if (aspect instanceof LxResourceConfigurationInt)
                validation = ((LxResourceConfigurationInt) aspect).validate();
            else if (aspect instanceof LxCancellationConfigurationInt)
                validation = ((LxCancellationConfigurationInt) aspect).validate();
            else
                return true;

            if (!isValidationPassed(validation)) {
                ProcessingResult.error(LogStatus.ERROR, level + " configuration aspect [" + aspectName + "] validation failed: " + validationMessage(validation) + ".");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating " + level + " configuration aspect [" + aspectName + "].", e);
            return false;
        }
    }

    // OTHER — clamp + normalization helpers
    // non-positive perf/execution ceilings mean unconstrained and
    // normalize to MAX_VALUE before the composed min (§4.4 step 7)
    private static int normalizeLimit(
        int value
    ) {
        return value <= 0 ? Integer.MAX_VALUE : value;
    }

    // one INFO line per clamped key per task-run naming requested vs
    // effective (§6.6 example: "Concurrency [64] clamped to composed
    // limit [8].")
    private static void logClamp(
        String key,
        long requested,
        long effective
    ) {
        ProcessingResult.success(LogStatus.INFO, key + " [" + requested + "] clamped to [" + effective + "].");
    }

    // quiet fail-safe adaptive batch-size read (adaptive-policy-targets
    // s10) — ModuleManager.getAdaptiveRuntimeState() is a lock-free CHM
    // lookup returning null when the applier module is absent; the state
    // getter contract guarantees <=0 = no directive. Any failure
    // (absent module, null state, throwing consumer getter) degrades to 0
    // = unconstrained rather than failing the whole resolution — the
    // directive is a hint, never a resolution blocker
    private static int fetchAdaptiveBatchSize() {
        try {
            LxAdaptiveRuntimeStateInt adaptiveState = ModuleManager.getAdaptiveRuntimeState();

            if (adaptiveState == null)
                return 0;

            return adaptiveState.getBatchSizeItems();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while reading the adaptive batch-size directive; treating it as unconstrained.", e);
            return 0;
        }
    }

    private static String safeWorkloadId(
        LxWorkloadInt workload
    ) {
        try {
            return workload.getWorkloadId();
        }
        catch (Exception e) {
            return "unknown";
        }
    }

    private static String safeTaskId(
        LxTaskInt task
    ) {
        try {
            return task.getTaskId();
        }
        catch (Exception e) {
            return "unknown";
        }
    }

    // TOOLS — absent-perf-module sentinel: every getter returns 0 =
    // unconstrained per the LxPerformanceConstraintsInt contract (same
    // convention as ExecutionWorkerPoolModule's private sentinel; PERF-03
    // owns the public UnconstrainedPerformanceConstraintsModule)
    private static final class UnconstrainedPerformanceConstraints implements LxPerformanceConstraintsInt {

        @Override
        public int getMaxWorkerThreads() { return 0; }
        @Override
        public int getMaxRealCores() { return 0; }
        @Override
        public int getReservedCores() { return 0; }
        @Override
        public int getDefaultWorkerPriority() { return 0; }
    }
}
