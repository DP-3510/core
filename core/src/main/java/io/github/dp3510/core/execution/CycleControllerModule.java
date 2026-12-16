package io.github.dp3510.core.execution;
// java
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.execution.models.CycleRunOutcome;
import io.github.dp3510.core.execution.models.DataStrategyType;
import io.github.dp3510.core.execution.models.ExecutionCheckpoint;
import io.github.dp3510.core.execution.models.ExecutionCycle;
import io.github.dp3510.core.execution.models.TaskRun;
import io.github.dp3510.core.execution.models.WorkloadRun;
import io.github.dp3510.core.execution.spi.CycleControllerInt;
import io.github.dp3510.core.interfaces.execution.LxCancellationTokenInt;
import io.github.dp3510.core.interfaces.execution.LxCycleProcessorInt;
import io.github.dp3510.core.interfaces.execution.LxCycleTerminationConditionInt;
import io.github.dp3510.core.interfaces.configuration.LxDataConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxDataHandleInt;
import io.github.dp3510.core.interfaces.execution.LxDataSourceInt;
import io.github.dp3510.core.interfaces.execution.LxDataStrategyInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionContextInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionMetricsInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionProfileInt;
import io.github.dp3510.core.interfaces.progress.LxProgressControllerInt;
import io.github.dp3510.core.interfaces.progress.LxProgressSessionInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadContextInt;
import io.github.dp3510.core.modules.ExecutionModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// centralized cycle control (sections/05 §5.6) — the only CycleControllerInt
// implementation. Owns the per-task-run cycle loop: scope-correct data
// preparation (prepareSharedData once per workload run for SHARED_*,
// prepareTaskData per task for COPY_PER_TASK/RELOAD_PER_TASK, per-cycle
// release+prepare when isReloadPerCycle), max-cycles/max-duration/interval
// enforcement, LxCycleTerminationConditionInt evaluation, cooperative
// cancellation checkpoints at every documented location, per-cycle metrics +
// nested progress bars, boundary checkpoints via context.saveCheckpoint, and
// exactly-once finalization (data release + progress completion + summary).
// Run state lives in local variables / the private CycleRunState holder —
// the module itself is shareable across concurrent task runs; the only
// cross-run state is the SHARED_* data registry keyed by workload run id,
// released once via releaseWorkloadData at workload finalization.
public class CycleControllerModule implements CycleControllerInt {

    // CONSTANTS
    // interval sleep granularity — the token is re-checked at least this
    // often so cancellation latency stays <= 100 ms (§5.4 checkpoint rule)
    private static final long INTERVAL_SLEEP_SLICE_MILLIS = 100;
    // sliding-window total for the STEPS progress bar of unbounded cycles
    // without a duration budget — internal constant, NOT an env var (OQ-5.4)
    private static final long UNBOUNDED_CYCLE_PROGRESS_WINDOW = 100;
    // progress session calls construct log results, so per-cycle updates are
    // throttled to this interval (hot-loop rule §5.9.7); the final complete()
    // renders the true end state regardless
    private static final long PROGRESS_UPDATE_MIN_INTERVAL_NANOS = 250L * 1000L * 1000L;

    private static final String METRIC_CYCLES_TOTAL = "cycles.total";
    private static final String METRIC_CYCLE_DURATION_NANOS = "cycle.duration.nanos";
    private static final String METRIC_CYCLES_OUTCOME_PREFIX = "cycles.outcome.";

    // VARIABLES
    private final List<LxDataStrategyInt> dataStrategies;
    private final ConcurrentHashMap<String, Object> sharedDataLocks;
    private final ConcurrentHashMap<String, SharedDataEntry> sharedDataEntries;

    // CONSTRUCTORS
    public CycleControllerModule(
        List<LxDataStrategyInt> dataStrategies
    ) {
        this.dataStrategies = dataStrategies == null ? new ArrayList<LxDataStrategyInt>() : new ArrayList<>(dataStrategies);
        this.sharedDataLocks = new ConcurrentHashMap<>();
        this.sharedDataEntries = new ConcurrentHashMap<>();
    }

    // GETTERS & SETTERS — none beyond the SPI contract

    // VALIDATORS
    private boolean validateRunCyclesArgs(
        TaskRun taskRun,
        LxCycleProcessorInt processor,
        LxExecutionContextInt context
    ) {
        try {
            if (taskRun == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [taskRun] is null.");
                return false;
            }

            if (processor == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [processor] is null.");
                return false;
            }

            if (context == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [context] is null.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating run cycles args.", e);
            return false;
        }
    }

    private boolean validateReleaseWorkloadDataArgs(
        WorkloadRun workloadRun
    ) {
        try {
            if (workloadRun == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [workloadRun] is null.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating release workload data args.", e);
            return false;
        }
    }

    // SPI — CycleControllerInt
    @Override
    public ProcessingResult<CycleRunOutcome> runCycles(
        TaskRun taskRun,
        LxCycleProcessorInt processor,
        LxExecutionContextInt context
    ) {
        // run-scoped state — the finally block always finalizes data release +
        // progress exactly once on every exit path
        CycleRunState state = new CycleRunState();
        LxProgressSessionInt cycleProgress = null;

        try {
            if (!validateRunCyclesArgs(taskRun, processor, context))
                return ProcessingResult.error(LogStatus.ERROR, "Cannot run cycles, validations are not passed.");

            // resolve the per-task execution profile (context is authoritative,
            // the run descriptor is the fallback)
            LxExecutionProfileInt profile = context.getProfile();

            if (profile == null)
                profile = taskRun.getProfile();

            if (profile == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot run cycles for task [" + taskRun.getTaskRunId() + "], resolved execution profile is not available.");

            // cooperative cancellation token — task scope cascades to the
            // workload and global ancestors
            LxCancellationTokenInt token = context.getTaskCancellationToken();

            if (token == null)
                token = context.getWorkloadCancellationToken();

            if (token == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot run cycles for task [" + taskRun.getTaskRunId() + "], cancellation token is not available.");

            // effective data configuration — task aspect wins per key, workload
            // aspect fills the gaps, resolved profile values are authoritative
            // for the strategy/reload flags (same hierarchy the resolver used)
            LxDataConfigurationInt taskData = null;
            LxDataConfigurationInt workloadData = null;

            if (taskRun.getTask() != null && taskRun.getTask().getConfiguration() != null)
                taskData = taskRun.getTask().getConfiguration().getData();

            if (context.getConfiguration() != null)
                workloadData = context.getConfiguration().getData();

            if (taskData == null && workloadData == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot run cycles for task [" + taskRun.getTaskRunId() + "], no data configuration is resolved.");

            EffectiveDataConfiguration dataConfig = new EffectiveDataConfiguration(taskData, workloadData, profile);

            ProcessingResult<Boolean> dataValidation = dataConfig.validate();

            if (!dataValidation.getSuccess() || !Boolean.TRUE.equals(dataValidation.getData()))
                return ProcessingResult.error(LogStatus.ERROR, "Cannot run cycles for task [" + taskRun.getTaskRunId() + "], data configuration validation failed.");

            // strategy module selection by the RESOLVED profile type — never
            // by the raw config request
            LxDataStrategyInt dataStrategy = resolveDataStrategy(profile.getEffectiveDataStrategy());

            if (dataStrategy == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot run cycles for task [" + taskRun.getTaskRunId() + "], no data strategy module is registered for type [" + profile.getEffectiveDataStrategy() + "].");

            boolean sharedScope = isSharedScope(dataStrategy.getType());

            // recorded on the run state so the finally-block finalization can
            // release task-scope data on every exit path
            state.dataStrategy = dataStrategy;
            state.sharedScope = sharedScope;

            if (profile.isReloadPerCycle() && sharedScope)
                ProcessingResult.error(LogStatus.WARNING, "Task [" + taskRun.getTaskRunId() + "] resolves reloadPerCycle with shared data strategy [" + dataStrategy.getType() + "]; shared data is kept for the whole workload run and per-cycle reload is skipped.");

            // cycle bounds — the resolver already clamped against the global
            // EXECUTION_MODULE_MAX_CYCLES cap; re-checked defensively here
            long maxCycles = profile.getMaxCycles();

            if (maxCycles == 0 || maxCycles < -1)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot run cycles for task [" + taskRun.getTaskRunId() + "], resolved maxCycles [" + maxCycles + "] is invalid (must be >= 1 or -1 for unbounded).");

            long effectiveMaxCycles = resolveEffectiveMaxCycles(taskRun.getTaskRunId(), maxCycles);
            boolean boundedCycles = effectiveMaxCycles >= 0;

            long cycleIntervalMillis = Math.max(0, profile.getCycleIntervalMillis());
            long maxDurationMillis = Math.max(0, profile.getMaxDurationMillis());

            // data preparation — scope-correct strategy method, with its own
            // nested single-step progress bar (global nested-bars rule)
            LxProgressSessionInt dataProgress = startSingleStepProgress(
                "task-data-" + taskRun.getTaskRunId(),
                "Preparing task data for [" + taskRun.getTaskRunId() + "] via strategy [" + dataStrategy.getType() + "];",
                context.getTaskProgress()
            );

            ProcessingResult<LxDataHandleInt> prepareResult;

            if (sharedScope)
                prepareResult = acquireSharedData(taskRun, context, dataStrategy, dataConfig);
            else
                prepareResult = dataStrategy.prepareTaskData(dataConfig, context);

            finalizeSingleStepProgress(dataProgress, prepareResult.getSuccess() && prepareResult.getData() != null);

            if (!prepareResult.getSuccess() || prepareResult.getData() == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot run cycles for task [" + taskRun.getTaskRunId() + "], data preparation failed.");

            state.dataHandle = prepareResult.getData();

            // cycle progress — bounded: STEPS total=effectiveMaxCycles;
            // unbounded with duration budget: PERCENT of elapsed-vs-maxDuration;
            // truly unbounded: STEPS sliding window of UNBOUNDED_CYCLE_PROGRESS_WINDOW
            cycleProgress = startCycleProgress(taskRun, context, boundedCycles, effectiveMaxCycles, maxDurationMillis);

            return runCycleLoop(
                taskRun,
                processor,
                context,
                profile,
                token,
                dataStrategy,
                dataConfig,
                sharedScope,
                boundedCycles,
                effectiveMaxCycles,
                cycleIntervalMillis,
                maxDurationMillis,
                cycleProgress,
                state
            );
        }
        catch (Exception e) {
            state.outcome = CycleRunOutcome.FAILED;
            state.outcomeReason = "Exception while initializing the cycle run: " + e.getMessage();

            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while initializing the cycle run for task [" + safeTaskRunId(taskRun) + "].", e);

            return ProcessingResult.success(LogStatus.ERROR, "Cycle run for task [" + safeTaskRunId(taskRun) + "] failed during initialization.", CycleRunOutcome.FAILED);
        }
        finally {
            finalizeCycleRun(taskRun, context, state, cycleProgress);
        }
    }

    @Override
    public ProcessingResult<Boolean> releaseWorkloadData(
        WorkloadRun workloadRun
    ) {
        try {
            if (!validateReleaseWorkloadDataArgs(workloadRun))
                return ProcessingResult.error(LogStatus.ERROR, "Cannot release workload data, validations are not passed.");

            String runId = workloadRun.getRunId();
            SharedDataEntry entry = this.sharedDataEntries.remove(runId);
            this.sharedDataLocks.remove(runId);

            if (entry == null)
                return ProcessingResult.success(LogStatus.INFO, "No shared data is registered for workload run [" + runId + "]; nothing to release.", true);

            LxWorkloadContextInt releaseContext = workloadRun.getContext() != null ? workloadRun.getContext() : entry.context;
            ProcessingResult<Boolean> releaseResult = entry.strategy.releaseData(entry.data, releaseContext);

            if (!releaseResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot release shared data for workload run [" + runId + "].");

            return ProcessingResult.success(LogStatus.INFO, "Shared data for workload run [" + runId + "] was released.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while releasing workload shared data.", e);
        }
    }

    // WRITE — cycle loop; returns the final ProcessingResult<CycleRunOutcome>
    // for every loop exit path (complete/cancel/terminate/fail/exception)
    private ProcessingResult<CycleRunOutcome> runCycleLoop(
        TaskRun taskRun,
        LxCycleProcessorInt processor,
        LxExecutionContextInt context,
        LxExecutionProfileInt profile,
        LxCancellationTokenInt token,
        LxDataStrategyInt dataStrategy,
        EffectiveDataConfiguration dataConfig,
        boolean sharedScope,
        boolean boundedCycles,
        long effectiveMaxCycles,
        long cycleIntervalMillis,
        long maxDurationMillis,
        LxProgressSessionInt cycleProgress,
        CycleRunState state
    ) {
        try {
            long runStartNanos = System.nanoTime();

            while (true) {
                // planned completion wins over every other exit check
                if (boundedCycles && state.cycleIndex >= effectiveMaxCycles) {
                    state.outcome = CycleRunOutcome.COMPLETED;
                    state.outcomeReason = "max cycles [" + effectiveMaxCycles + "] reached";
                    break;
                }

                if (!token.checkpoint("before-cycle-" + state.cycleIndex)) {
                    state.outcome = CycleRunOutcome.CANCELLED;
                    state.outcomeReason = cancellationReason(token, "before-cycle-" + state.cycleIndex);
                    break;
                }

                if (isMaxDurationExceeded(runStartNanos, maxDurationMillis)) {
                    state.outcome = CycleRunOutcome.TERMINATED;
                    state.outcomeReason = "max duration [" + maxDurationMillis + "] ms exceeded";
                    break;
                }

                // cycle interval — slept BETWEEN cycles (never before cycle 0),
                // in <= 100 ms slices with a token checkpoint per slice and
                // the sleep capped by the remaining max-duration budget
                if (state.cycleIndex > 0 && cycleIntervalMillis > 0) {
                    if (!sleepCycleInterval(taskRun.getTaskRunId(), state.cycleIndex, cycleIntervalMillis, maxDurationMillis, runStartNanos, token)) {
                        state.outcome = CycleRunOutcome.CANCELLED;
                        state.outcomeReason = cancellationReason(token, "cycle-interval-" + state.cycleIndex);
                        break;
                    }

                    // duration may have been reached during the sleep — the
                    // loop-top check already passed, so re-check before work
                    if (isMaxDurationExceeded(runStartNanos, maxDurationMillis)) {
                        state.outcome = CycleRunOutcome.TERMINATED;
                        state.outcomeReason = "max duration [" + maxDurationMillis + "] ms exceeded during cycle interval";
                        break;
                    }
                }

                // cycle-scoped context object for this iteration
                ExecutionCycle cycle = new ExecutionCycle(state.cycleIndex, System.nanoTime(), state.dataHandle, context);

                // consumer/global termination condition — evaluated once per
                // cycle before the processor runs
                LxCycleTerminationConditionInt terminationCondition = profile.getTerminationCondition();

                if (terminationCondition != null) {
                    ProcessingResult<Boolean> terminationResult = terminationCondition.shouldTerminate(cycle, context);

                    if (!terminationResult.getSuccess()) {
                        state.outcome = CycleRunOutcome.FAILED;
                        state.outcomeReason = "termination condition evaluation failed: " + terminationResult.getMessage();
                        break;
                    }

                    if (Boolean.TRUE.equals(terminationResult.getData())) {
                        state.outcome = CycleRunOutcome.TERMINATED;
                        state.outcomeReason = "termination condition requested stop";
                        break;
                    }
                }

                // cooperative early termination requested via the cycle object
                if (cycle.isTerminationRequested()) {
                    state.outcome = CycleRunOutcome.TERMINATED;
                    state.outcomeReason = cycle.getTerminationReason() != null ? cycle.getTerminationReason() : "early termination requested";
                    break;
                }

                // per-cycle processing
                long cycleStartNanos = System.nanoTime();
                ProcessingResult<Boolean> processResult = processor.processCycle(cycle, context);
                long cycleDurationNanos = System.nanoTime() - cycleStartNanos;

                if (!processResult.getSuccess()) {
                    state.outcome = CycleRunOutcome.FAILED;
                    state.outcomeReason = "cycle processor failed: " + processResult.getMessage();
                    break;
                }

                if (!Boolean.TRUE.equals(processResult.getData())) {
                    state.outcome = CycleRunOutcome.FAILED;
                    state.outcomeReason = "cycle processor reported an unsuccessful cycle.";
                    break;
                }

                if (!token.checkpoint("after-cycle-" + state.cycleIndex)) {
                    state.outcome = CycleRunOutcome.CANCELLED;
                    state.outcomeReason = cancellationReason(token, "after-cycle-" + state.cycleIndex);
                    break;
                }

                recordCycleMetrics(context, cycleDurationNanos);
                state.cycleIndex++;
                updateCycleProgress(cycleProgress, state, runStartNanos, maxDurationMillis, boundedCycles, effectiveMaxCycles);

                // cooperative early termination requested via the cycle
                // object — the flag is raised during processCycle (or by the
                // termination condition above) and ends the loop AFTER this
                // cycle completes: metrics/progress for it already ran, the
                // cycle-boundary checkpoint below still saves, but no further
                // cycle or per-cycle reload happens
                boolean earlyTermination = cycle.isTerminationRequested();

                String earlyTerminationReason = null;

                if (earlyTermination)
                    earlyTerminationReason = cycle.getTerminationReason() != null ? cycle.getTerminationReason() : "early termination requested";

                boolean moreCycles = !earlyTermination && (!boundedCycles || state.cycleIndex < effectiveMaxCycles);

                // conditional per-cycle data reload — task-scope strategies
                // only; SHARED_* data belongs to the whole workload run
                if (moreCycles && profile.isReloadPerCycle() && !sharedScope) {
                    if (!token.checkpoint("before-data-reload-cycle-" + state.cycleIndex)) {
                        state.outcome = CycleRunOutcome.CANCELLED;
                        state.outcomeReason = cancellationReason(token, "before-data-reload-cycle-" + state.cycleIndex);
                        break;
                    }

                    ProcessingResult<LxDataHandleInt> reloadResult = reloadTaskData(taskRun, context, dataStrategy, dataConfig, state, cycleProgress, state.cycleIndex);

                    if (!reloadResult.getSuccess() || reloadResult.getData() == null) {
                        state.outcome = CycleRunOutcome.FAILED;
                        state.outcomeReason = "per-cycle data reload failed.";
                        break;
                    }

                    state.dataHandle = reloadResult.getData();

                    if (!token.checkpoint("after-data-reload-cycle-" + state.cycleIndex)) {
                        state.outcome = CycleRunOutcome.CANCELLED;
                        state.outcomeReason = cancellationReason(token, "after-data-reload-cycle-" + state.cycleIndex);
                        break;
                    }
                }

                // in-run resume checkpoint at every completed cycle boundary —
                // gated on the resolved cancellation flag (the §5.6
                // "isCheckpointingEnabled" contract method does not exist;
                // checkpointIntervalMillis=0 already means engine-mandated
                // locations only, and cycle boundaries ARE mandated locations)
                if (profile.isCancellationEnabled())
                    saveCycleCheckpoint(context, state.cycleIndex);

                if (earlyTermination) {
                    state.outcome = CycleRunOutcome.TERMINATED;
                    state.outcomeReason = earlyTerminationReason;
                    break;
                }
            }

            return ProcessingResult.success(
                LogStatus.INFO,
                "Cycle loop finished for task [" + taskRun.getTaskRunId() + "] with outcome [" + state.outcome + "] after [" + state.cycleIndex + "] cycle(s). Reason [" + state.outcomeReason + "].",
                state.outcome
            );
        }
        catch (Exception e) {
            state.outcome = CycleRunOutcome.FAILED;
            state.outcomeReason = "Exception while running the cycle loop: " + e.getMessage();

            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while running the cycle loop for task [" + safeTaskRunId(taskRun) + "].", e);

            return ProcessingResult.success(LogStatus.ERROR, "Cycle loop for task [" + safeTaskRunId(taskRun) + "] failed with an exception.", CycleRunOutcome.FAILED);
        }
    }

    // TOOLS — data scope helpers
    private LxDataStrategyInt resolveDataStrategy(
        DataStrategyType dataStrategyType
    ) {
        try {
            if (dataStrategyType == null) {
                ProcessingResult.error(LogStatus.ERROR, "Resolved data strategy type is null.");
                return null;
            }

            for (int i = 0; i < this.dataStrategies.size(); i++) {
                LxDataStrategyInt candidate = this.dataStrategies.get(i);

                if (candidate != null && candidate.getType() == dataStrategyType)
                    return candidate;
            }

            ProcessingResult.error(LogStatus.ERROR, "No data strategy module is registered for type [" + dataStrategyType + "].");
            return null;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving data strategy module.", e);
            return null;
        }
    }

    private boolean isSharedScope(
        DataStrategyType dataStrategyType
    ) {
        try {
            return dataStrategyType == DataStrategyType.SHARED_READ_ONLY || dataStrategyType == DataStrategyType.SHARED_MUTABLE;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while checking data strategy scope.", e);
            return false;
        }
    }

    // SHARED_* data is prepared once per workload run and shared by every
    // task run of that run; concurrent first-touchers serialize on a
    // per-run lock so exactly one prepareSharedData call happens, losers wait
    // and reuse the winner's handle
    private ProcessingResult<LxDataHandleInt> acquireSharedData(
        TaskRun taskRun,
        LxExecutionContextInt context,
        LxDataStrategyInt dataStrategy,
        EffectiveDataConfiguration dataConfig
    ) {
        try {
            String runId = resolveWorkloadRunId(taskRun, context);
            SharedDataEntry existing = this.sharedDataEntries.get(runId);

            if (existing != null)
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Shared data for workload run [" + runId + "] is reused by task [" + taskRun.getTaskRunId() + "].", existing.data);

            Object runLock = this.sharedDataLocks.get(runId);

            if (runLock == null) {
                Object newLock = new Object();
                Object previous = this.sharedDataLocks.putIfAbsent(runId, newLock);
                runLock = previous == null ? newLock : previous;
            }

            synchronized (runLock) {
                existing = this.sharedDataEntries.get(runId);

                if (existing != null)
                    return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Shared data for workload run [" + runId + "] is reused by task [" + taskRun.getTaskRunId() + "].", existing.data);

                ProcessingResult<LxDataHandleInt> prepareResult = dataStrategy.prepareSharedData(dataConfig, context);

                if (!prepareResult.getSuccess() || prepareResult.getData() == null)
                    return ProcessingResult.error(LogStatus.ERROR, "Cannot prepare shared data for workload run [" + runId + "] via strategy [" + dataStrategy.getType() + "].");

                SharedDataEntry entry = new SharedDataEntry(prepareResult.getData(), dataStrategy, context);
                this.sharedDataEntries.put(runId, entry);

                return ProcessingResult.success(LogStatus.INFO, "Shared data for workload run [" + runId + "] was prepared via strategy [" + dataStrategy.getType() + "].", entry.data);
            }
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while acquiring shared data.", e);
        }
    }

    private String resolveWorkloadRunId(
        TaskRun taskRun,
        LxExecutionContextInt context
    ) {
        try {
            if (taskRun.getWorkloadRun() != null)
                return taskRun.getWorkloadRun().getRunId();

            return context.getWorkloadId();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving workload run id.", e);
            return context == null ? "unknown" : context.getWorkloadId();
        }
    }

    // per-cycle reload for task-scope strategies — releaseData(previous
    // handle) + prepareTaskData between cycles; the before/after checkpoints
    // are emitted by the caller. Carries its own nested single-step progress
    // bar under the cycle progress session. Exactly-once release contract:
    // on a SUCCESSFUL releaseData the run-state handle reference is cleared
    // BEFORE prepareTaskData runs, so a prepare failure cannot release the
    // same handle a second time in finalization; a FAILED release keeps the
    // reference so finalization still gets its one release attempt
    private ProcessingResult<LxDataHandleInt> reloadTaskData(
        TaskRun taskRun,
        LxExecutionContextInt context,
        LxDataStrategyInt dataStrategy,
        EffectiveDataConfiguration dataConfig,
        CycleRunState state,
        LxProgressSessionInt parentProgress,
        long cycleIndex
    ) {
        try {
            LxProgressSessionInt reloadProgress = startSingleStepProgress(
                "cycle-data-reload-" + taskRun.getTaskRunId() + "-" + cycleIndex,
                "Reloading task data for [" + taskRun.getTaskRunId() + "] before cycle [" + cycleIndex + "] via strategy [" + dataStrategy.getType() + "].",
                parentProgress
            );

            LxDataHandleInt previousHandle = state.dataHandle;
            ProcessingResult<Boolean> releaseResult = dataStrategy.releaseData(previousHandle, context);
            ProcessingResult<LxDataHandleInt> prepareResult;

            if (releaseResult.getSuccess()) {
                state.dataHandle = null;
                prepareResult = dataStrategy.prepareTaskData(dataConfig, context);
            }
            else {
                prepareResult = ProcessingResult.error(LogStatus.ERROR, "Cannot release previous task data before reload.");
            }

            boolean reloadOk = prepareResult.getSuccess() && prepareResult.getData() != null;
            finalizeSingleStepProgress(reloadProgress, reloadOk);

            if (!reloadOk)
                return ProcessingResult.error(LogStatus.ERROR, "Per-cycle data reload failed for task [" + taskRun.getTaskRunId() + "] before cycle [" + cycleIndex + "].");

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Task data for [" + taskRun.getTaskRunId() + "] was reloaded before cycle [" + cycleIndex + "].", prepareResult.getData());
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while reloading task data per cycle.", e);
        }
    }

    // TOOLS — cycle bounds
    private long resolveEffectiveMaxCycles(
        String taskRunId,
        long maxCycles
    ) {
        try {
            long globalCap = -1;
            ExecutionModule executionModule = ModuleManager.getExecutionModule();

            if (executionModule != null)
                globalCap = executionModule.EXECUTION_MODULE_MAX_CYCLES;

            if (globalCap < 0)
                return maxCycles;

            long effective = maxCycles == -1 ? globalCap : Math.min(maxCycles, globalCap);

            if (effective != maxCycles)
                ProcessingResult.error(LogStatus.WARNING, "Task [" + taskRunId + "] resolved maxCycles [" + maxCycles + "] was clamped by the global EXECUTION_MODULE_MAX_CYCLES cap to [" + effective + "].");

            return effective;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving effective max cycles.", e);
            return maxCycles;
        }
    }

    private boolean isMaxDurationExceeded(
        long runStartNanos,
        long maxDurationMillis
    ) {
        try {
            if (maxDurationMillis <= 0)
                return false;

            long elapsedNanos = System.nanoTime() - runStartNanos;
            return TimeUnit.NANOSECONDS.toMillis(elapsedNanos) > maxDurationMillis;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while checking max cycle duration.", e);
            return false;
        }
    }

    // interruptible interval sleep in <= 100 ms slices; returns false on
    // cancellation (token checkpoint) or thread interruption (interrupt flag
    // restored, treated as cancellation per §5.9 rule 5). The deadline is
    // capped by the remaining max-duration budget so the loop wakes in time
    // for the duration check instead of oversleeping
    private boolean sleepCycleInterval(
        String taskRunId,
        long cycleIndex,
        long intervalMillis,
        long maxDurationMillis,
        long runStartNanos,
        LxCancellationTokenInt token
    ) {
        try {
            long deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(intervalMillis);

            if (maxDurationMillis > 0) {
                long durationDeadlineNanos = runStartNanos + TimeUnit.MILLISECONDS.toNanos(maxDurationMillis);

                if (durationDeadlineNanos < deadlineNanos)
                    deadlineNanos = durationDeadlineNanos;
            }

            while (System.nanoTime() < deadlineNanos) {
                long remainingNanos = deadlineNanos - System.nanoTime();
                long remainingMillis = TimeUnit.NANOSECONDS.toMillis(remainingNanos);

                if (remainingMillis <= 0)
                    break;

                long sliceMillis = Math.min(remainingMillis, INTERVAL_SLEEP_SLICE_MILLIS);
                Thread.sleep(sliceMillis);

                if (!token.checkpoint("cycle-interval-" + taskRunId + "-" + cycleIndex))
                    return false;
            }

            return true;
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            ProcessingResult.error(LogStatus.WARNING, "Cycle interval sleep for task [" + taskRunId + "] was interrupted; treating as cancellation.");
            return false;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while sleeping the cycle interval.", e);
            return false;
        }
    }

    private String cancellationReason(
        LxCancellationTokenInt token,
        String location
    ) {
        try {
            String reason = token == null ? null : token.getCancellationReason();

            if (reason == null || reason.isEmpty())
                reason = "cancellation requested at [" + location + "]";

            return reason;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving cancellation reason.", e);
            return "cancellation requested";
        }
    }

    private void recordCycleMetrics(
        LxExecutionContextInt context,
        long cycleDurationNanos
    ) {
        try {
            if (context == null)
                return;

            LxExecutionMetricsInt metrics = context.getMetrics();

            if (metrics == null)
                return;

            metrics.incrementCounter(METRIC_CYCLES_TOTAL, 1);
            metrics.recordDurationNanos(METRIC_CYCLE_DURATION_NANOS, cycleDurationNanos);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording cycle metrics.", e);
        }
    }

    private void recordOutcomeMetric(
        LxExecutionContextInt context,
        CycleRunOutcome outcome
    ) {
        try {
            if (context == null || outcome == null)
                return;

            LxExecutionMetricsInt metrics = context.getMetrics();

            if (metrics == null)
                return;

            metrics.incrementCounter(METRIC_CYCLES_OUTCOME_PREFIX + outcome.name().toLowerCase(), 1);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording cycle outcome metric.", e);
        }
    }

    private void saveCycleCheckpoint(
        LxExecutionContextInt context,
        long nextCycleIndex
    ) {
        try {
            if (context == null)
                return;

            ExecutionCheckpoint checkpoint = new ExecutionCheckpoint(
                ExecutionCheckpoint.CHECKPOINT_TYPE_CYCLE_BOUNDARY,
                nextCycleIndex,
                Long.valueOf(nextCycleIndex)
            );

            ProcessingResult<Boolean> saveResult = context.saveCheckpoint(checkpoint);

            if (!saveResult.getSuccess())
                ProcessingResult.error(LogStatus.WARNING, "Cycle boundary checkpoint for next cycle [" + nextCycleIndex + "] was not saved.");
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while saving the cycle boundary checkpoint.", e);
        }
    }

    // progress — throttled per-cycle updates (session calls construct log
    // results; §5.9 rule 7). Bounded runs track absolute completed steps;
    // unbounded+duration runs track percent of the duration budget; truly
    // unbounded runs slide a fixed window so the bar keeps moving
    private void updateCycleProgress(
        LxProgressSessionInt cycleProgress,
        CycleRunState state,
        long runStartNanos,
        long maxDurationMillis,
        boolean boundedCycles,
        long effectiveMaxCycles
    ) {
        try {
            if (cycleProgress == null)
                return;

            long nowNanos = System.nanoTime();

            if (nowNanos - state.lastProgressUpdateNanos < PROGRESS_UPDATE_MIN_INTERVAL_NANOS)
                return;

            state.lastProgressUpdateNanos = nowNanos;

            if (boundedCycles) {
                cycleProgress.updateSteps(state.cycleIndex);
                return;
            }

            if (maxDurationMillis > 0) {
                long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(nowNanos - runStartNanos);
                int percent = (int) Math.min(99L, elapsedMillis * 100L / maxDurationMillis);
                cycleProgress.updatePercent(percent);
                return;
            }

            long windowPosition = state.cycleIndex % UNBOUNDED_CYCLE_PROGRESS_WINDOW;
            cycleProgress.updateSteps(windowPosition == 0 ? UNBOUNDED_CYCLE_PROGRESS_WINDOW : windowPosition);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while updating cycle progress.", e);
        }
    }

    private LxProgressSessionInt startCycleProgress(
        TaskRun taskRun,
        LxExecutionContextInt context,
        boolean boundedCycles,
        long effectiveMaxCycles,
        long maxDurationMillis
    ) {
        try {
            ModuleManager.initTerminalProgressController();
            LxProgressControllerInt progressController = ModuleManager.getTerminalProgressController();

            if (progressController == null)
                return null;

            String progressName = "cycles-" + taskRun.getTaskRunId();
            String progressDescription = "Execution cycles for task [" + taskRun.getTaskRunId() + "];";
            LxProgressSessionInt parentProgress = context.getTaskProgress();
            ProcessingResult<LxProgressSessionInt> startResult;

            if (boundedCycles)
                startResult = progressController.startStepProgress(progressName, effectiveMaxCycles, progressDescription, parentProgress);
            else if (maxDurationMillis > 0)
                startResult = progressController.startProgress(progressName, progressDescription, parentProgress);
            else
                startResult = progressController.startStepProgress(progressName, UNBOUNDED_CYCLE_PROGRESS_WINDOW, progressDescription, parentProgress);

            if (!startResult.getSuccess() || startResult.getData() == null)
                return null;

            return startResult.getData();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while starting the cycle progress session for task [" + taskRun.getTaskRunId() + "].", e);
            return null;
        }
    }

    // nested single-step progress for one observable data action (initial
    // task-data prepare, per-cycle reload) — best-effort, null-safe
    private LxProgressSessionInt startSingleStepProgress(
        String progressName,
        String progressDescription,
        LxProgressSessionInt parentProgress
    ) {
        try {
            ModuleManager.initTerminalProgressController();
            LxProgressControllerInt progressController = ModuleManager.getTerminalProgressController();

            if (progressController == null)
                return null;

            ProcessingResult<LxProgressSessionInt> startResult = progressController.startStepProgress(progressName, 1, progressDescription, parentProgress);

            if (!startResult.getSuccess() || startResult.getData() == null)
                return null;

            return startResult.getData();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while starting progress session [" + progressName + "].", e);
            return null;
        }
    }

    private void finalizeSingleStepProgress(
        LxProgressSessionInt progress,
        boolean succeeded
    ) {
        try {
            if (progress == null)
                return;

            if (succeeded) {
                progress.advanceStep();
                progress.complete();
            }
            else {
                progress.completeFailed();
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while finalizing single-step progress.", e);
        }
    }

    // exactly-once finalization on EVERY exit path (complete/cancel/
    // terminate/fail/exception): task-scope data is released here (log-and-
    // continue on failure), SHARED_* data stays cached for the workload
    // finalization hook, the cycle progress session is completed exactly
    // once, and a summary metric + milestone log are emitted
    private void finalizeCycleRun(
        TaskRun taskRun,
        LxExecutionContextInt context,
        CycleRunState state,
        LxProgressSessionInt cycleProgress
    ) {
        try {
            LxCancellationTokenInt token = context == null ? null : context.getTaskCancellationToken();

            if (token == null && context != null)
                token = context.getWorkloadCancellationToken();

            if (token != null)
                token.checkpoint("before-cycle-finalize");

            // task-scope data release — failure is logged and never masks the
            // run outcome; shared data is released via releaseWorkloadData
            if (!state.sharedScope && state.dataHandle != null && context != null && state.dataStrategy != null) {
                ProcessingResult<Boolean> releaseResult = state.dataStrategy.releaseData(state.dataHandle, context);

                if (!releaseResult.getSuccess())
                    ProcessingResult.error(LogStatus.WARNING, "Task data for [" + safeTaskRunId(taskRun) + "] was not released cleanly; continuing finalization.");
            }

            finalizeCycleProgress(cycleProgress, state.outcome);
            recordOutcomeMetric(context, state.outcome);

            if (state.outcome != null) {
                ProcessingResult.success(
                    LogStatus.MESSAGE,
                    "Cycle run for task [" + safeTaskRunId(taskRun) + "] finished with outcome [" + state.outcome + "] after [" + state.cycleIndex + "] cycle(s). Reason [" + state.outcomeReason + "].",
                    state.outcome
                );
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while finalizing the cycle run.", e);
        }
    }

    private void finalizeCycleProgress(
        LxProgressSessionInt cycleProgress,
        CycleRunOutcome outcome
    ) {
        try {
            if (cycleProgress == null || outcome == null)
                return;

            if (outcome == CycleRunOutcome.COMPLETED)
                cycleProgress.complete();
            else if (outcome == CycleRunOutcome.CANCELLED || outcome == CycleRunOutcome.TERMINATED)
                cycleProgress.completeInterrupted();
            else
                cycleProgress.completeFailed();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while finalizing cycle progress.", e);
        }
    }

    private String safeTaskRunId(
        TaskRun taskRun
    ) {
        try {
            return taskRun == null ? "unknown" : taskRun.getTaskRunId();
        }
        catch (Exception e) {
            return "unknown";
        }
    }

    // cycle-scoped run state holder — keeps runCycles readable without
    // threading a dozen locals through every helper; NOT thread-safe by
    // design (one instance per runCycles call, single worker thread)
    private static final class CycleRunState {
        private CycleRunOutcome outcome;
        private String outcomeReason;
        private long cycleIndex;
        private LxDataHandleInt dataHandle;
        private LxDataStrategyInt dataStrategy;
        private boolean sharedScope;
        private long lastProgressUpdateNanos;
    }

    // prepared SHARED_* data registered per workload run — released once via
    // releaseWorkloadData; holds the strategy + preparing context so the
    // releaseData call can be replayed at workload finalization
    private static final class SharedDataEntry {
        private final LxDataHandleInt data;
        private final LxDataStrategyInt strategy;
        private final LxWorkloadContextInt context;

        private SharedDataEntry(
            LxDataHandleInt data,
            LxDataStrategyInt strategy,
            LxWorkloadContextInt context
        ) {
            this.data = data;
            this.strategy = strategy;
            this.context = context;
        }
    }

    // effective per-key merge of the task/workload LxDataConfigurationInt
    // aspects with the resolved ExecutionProfile as the authority for the
    // strategy + reload flags — mirrors the resolver hierarchy so a partial
    // task-level data config cannot shadow a workload-level source or
    // disagree with the resolved strategy type
    private static final class EffectiveDataConfiguration implements LxDataConfigurationInt {

        private final LxDataConfigurationInt taskData;
        private final LxDataConfigurationInt workloadData;
        private final LxExecutionProfileInt profile;

        private EffectiveDataConfiguration(
            LxDataConfigurationInt taskData,
            LxDataConfigurationInt workloadData,
            LxExecutionProfileInt profile
        ) {
            this.taskData = taskData;
            this.workloadData = workloadData;
            this.profile = profile;
        }

        @Override
        public DataStrategyType getDataStrategy() {
            return this.profile == null ? null : this.profile.getEffectiveDataStrategy();
        }

        @Override
        public String getSourceId() {
            String sourceId = this.taskData == null ? null : this.taskData.getSourceId();

            if (sourceId == null && this.workloadData != null)
                sourceId = this.workloadData.getSourceId();

            if (sourceId == null && this.profile != null)
                sourceId = this.profile.getDataSourceId();

            return sourceId;
        }

        @Override
        public LxDataSourceInt getSource() {
            if (this.taskData != null && this.taskData.getSource() != null)
                return this.taskData.getSource();

            if (this.workloadData != null)
                return this.workloadData.getSource();

            return null;
        }

        @Override
        public boolean isReloadPerTask() {
            return this.profile != null && this.profile.isReloadPerTask();
        }

        @Override
        public boolean isReloadPerCycle() {
            return this.profile != null && this.profile.isReloadPerCycle();
        }

        @Override
        public boolean isDataReusedAcrossTasks() {
            return this.profile == null || this.profile.isDataReusedAcrossTasks();
        }

        @Override
        public ProcessingResult<Boolean> validate() {
            try {
                if (this.taskData != null)
                    return this.taskData.validate();

                if (this.workloadData != null)
                    return this.workloadData.validate();

                return ProcessingResult.success(true);
            }
            catch (Exception e) {
                return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating the effective data configuration.", e);
            }
        }
    }
}
