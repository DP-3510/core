package io.github.dp3510.core.execution;
// java
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
// mvn
// own
import io.github.dp3510.core.execution.models.ExecutionStrategyType;
import io.github.dp3510.core.execution.models.TaskRun;
import io.github.dp3510.core.execution.models.TaskRunOutcome;
import io.github.dp3510.core.execution.models.TaskRunResult;
import io.github.dp3510.core.execution.models.TaskRunState;
import io.github.dp3510.core.execution.models.TaskSchedulingMode;
import io.github.dp3510.core.execution.models.WorkloadRun;
import io.github.dp3510.core.execution.models.WorkloadRunResult;
import io.github.dp3510.core.execution.spi.ExecutionSchedulerInt;
import io.github.dp3510.core.execution.spi.ExecutionStrategyInt;
import io.github.dp3510.core.execution.spi.TaskSchedulerInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionListenerInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionProfileInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadContextInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// workload-run dispatcher + run-ordering bookkeeping (sections/05 §5.3) —
// the only ExecutionSchedulerInt implementation. Translates the run's
// resolved ExecutionStrategyType into pool submissions: SEQUENTIAL_SINGLE
// goes to the SEQUENTIAL TaskSchedulerInt, BATCH_DISTRIBUTION /
// PARTITIONING go to the matching ExecutionStrategyInt. Owns the
// ConcurrentHashMap<String, TaskRunState> bookkeeping (taskRunId -> state,
// plus a taskRunId -> workloadRunId index); terminal transitions are driven
// by an internal LxExecutionListenerInt registered on the WorkloadRun, so
// queued/running/completed tracking stays correct without the manager
// polling. Pure orchestration — no domain logic.
// D6/ki-12: this bookkeeping is a DIAGNOSTIC PROJECTION only — a separate
// TaskRunState enum that may lag the authoritative LifecycleControllerInt
// track; the mark*/fetch* SPI surface has no production consumers.
// Lifecycle truth is LxExecutionManagerInt.fetchWorkloadStates() plus
// LxExecutionListenerInt events; the onWorkloadFinished fold below
// terminates stragglers once ki-09's exactly-once notify fires.
public class ExecutionSchedulerModule implements ExecutionSchedulerInt {

    // VARIABLES
    private final List<ExecutionStrategyInt> strategies;
    private final List<TaskSchedulerInt> taskSchedulers;
    // ur-08a NOT-A-REGISTRY (see plan/universal-registry/research/
    // ur-08-disposition.md): these three maps are ONE diagnostic
    // bookkeeping unit — a per-task-run/run-churn projection written on
    // the task terminal hot path and read only through the mark*/fetch*
    // SPI surface (ki-12: no production consumers; lifecycle truth is
    // LxExecutionManagerInt.fetchWorkloadStates). A RegistryModule store
    // would (a) leave a REMOVED tombstone per task run retaining entries
    // for the registry lifetime — unbounded growth on exactly the churn
    // profile the lazy releaseWorkload purge exists to avoid — (b) emit a
    // ProcessingResult log line per mark/put/remove on the per-task hot
    // path, and (c) break the cross-map consistency the unit relies on
    // (taskRunStates + taskRunWorkloads share taskRunId keys;
    // scheduledRuns' putIfAbsent guards exactly-once listener attach).
    // CHM + putIfAbsent is the correct concurrency structure here.
    private final ConcurrentHashMap<String, TaskRunState> taskRunStates;
    private final ConcurrentHashMap<String, String> taskRunWorkloads;
    private final ConcurrentHashMap<String, Boolean> scheduledRuns;

    // CONSTRUCTORS
    public ExecutionSchedulerModule(
        List<ExecutionStrategyInt> strategies,
        List<TaskSchedulerInt> taskSchedulers
    ) {
        this.strategies = strategies == null ? new ArrayList<ExecutionStrategyInt>() : new ArrayList<>(strategies);
        this.taskSchedulers = taskSchedulers == null ? new ArrayList<TaskSchedulerInt>() : new ArrayList<>(taskSchedulers);
        this.taskRunStates = new ConcurrentHashMap<>();
        this.taskRunWorkloads = new ConcurrentHashMap<>();
        this.scheduledRuns = new ConcurrentHashMap<>();
    }

    // GETTERS & SETTERS — none beyond the SPI contract

    // VALIDATORS
    private boolean validateScheduleArgs(
        WorkloadRun run,
        LxWorkloadContextInt workloadContext
    ) {
        try {
            if (run == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [run] is null.");
                return false;
            }

            if (workloadContext == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [workloadContext] is null.");
                return false;
            }

            if (this.strategies.isEmpty() && this.taskSchedulers.isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "No execution strategies or task schedulers are registered.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating schedule args.", e);
            return false;
        }
    }

    private boolean validateTaskRunId(
        String taskRunId
    ) {
        try {
            if (taskRunId == null || taskRunId.isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [taskRunId] is null or empty.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating task run id.", e);
            return false;
        }
    }

    // WRITE
    @Override
    public ProcessingResult<Boolean> scheduleWorkload(
        WorkloadRun run,
        LxWorkloadContextInt workloadContext
    ) {
        try {
            if (!validateScheduleArgs(run, workloadContext))
                return ProcessingResult.error(LogStatus.ERROR, "Cannot schedule workload, validations are not passed.");

            List<TaskRun> taskRuns = run.getTaskRuns();

            if (taskRuns.isEmpty()) {
                ProcessingResult.success(LogStatus.INFO, "Workload run [" + run.getRunId() + "] has no task runs to schedule.", true);
                return ProcessingResult.success(true);
            }

            ExecutionStrategyType strategyType = resolveRunStrategyType(run);

            if (strategyType == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot schedule workload run [" + run.getRunId() + "], task runs carry mixed execution strategies.");

            registerRunBookkeeping(run);

            // shared pending-counter arm fallback (AUD-001, D-EXE-3): when
            // driven through ExecutionManagerModule the counter is already
            // armed to the built task-run count and this CAS is a no-op;
            // direct scheduler use still gets a correctly armed counter so
            // leaf task schedulers/strategies finalize the run exactly once
            run.tryArmPendingTaskCount(taskRuns.size());

            if (strategyType == ExecutionStrategyType.SEQUENTIAL_SINGLE)
                return scheduleSequential(run, taskRuns, workloadContext);

            return scheduleByStrategy(run, workloadContext, strategyType);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while scheduling workload.", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> markTaskRunRunning(
        String taskRunId
    ) {
        try {
            if (!validateTaskRunId(taskRunId))
                return ProcessingResult.error(LogStatus.ERROR, "Cannot mark task run running, validations are not passed.");

            TaskRunState current = this.taskRunStates.get(taskRunId);

            if (current == null) {
                ProcessingResult.error(LogStatus.WARNING, "Task run [" + taskRunId + "] is not tracked by the scheduler.");
                return ProcessingResult.error(LogStatus.WARNING, "Cannot mark task run running, it is not tracked.");
            }

            if (isTerminal(current)) {
                ProcessingResult.error(LogStatus.WARNING, "Task run [" + taskRunId + "] is already terminal [" + current + "].");
                return ProcessingResult.error(LogStatus.WARNING, "Cannot mark task run running, it is already terminal.");
            }

            this.taskRunStates.put(taskRunId, TaskRunState.RUNNING);

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Task run [" + taskRunId + "] marked RUNNING.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while marking task run running.", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> markTaskRunFinished(
        String taskRunId,
        TaskRunOutcome outcome
    ) {
        try {
            if (!validateTaskRunId(taskRunId))
                return ProcessingResult.error(LogStatus.ERROR, "Cannot mark task run finished, validations are not passed.");

            if (outcome == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [outcome] is null.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot mark task run finished, validations are not passed.");
            }

            if (!this.taskRunStates.containsKey(taskRunId)) {
                ProcessingResult.error(LogStatus.WARNING, "Task run [" + taskRunId + "] is not tracked by the scheduler.");
                return ProcessingResult.error(LogStatus.WARNING, "Cannot mark task run finished, it is not tracked.");
            }

            this.taskRunStates.put(taskRunId, toTaskRunState(outcome));

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Task run [" + taskRunId + "] marked " + outcome + ".", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while marking task run finished.", e);
        }
    }

    // READ
    @Override
    public ProcessingResult<TaskRunState> fetchTaskRunState(
        String taskRunId
    ) {
        try {
            if (!validateTaskRunId(taskRunId))
                return ProcessingResult.error(LogStatus.ERROR, "Cannot fetch task run state, validations are not passed.");

            TaskRunState state = this.taskRunStates.get(taskRunId);

            if (state == null) {
                ProcessingResult.error(LogStatus.WARNING, "Task run [" + taskRunId + "] is not tracked by the scheduler.");
                return ProcessingResult.error(LogStatus.WARNING, "Cannot fetch task run state, it is not tracked.");
            }

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Fetched task run [" + taskRunId + "] state [" + state + "].", state);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching task run state.", e);
        }
    }

    @Override
    public ProcessingResult<Map<String, TaskRunState>> fetchWorkloadStates(
        String workloadRunId
    ) {
        try {
            if (workloadRunId == null || workloadRunId.isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [workloadRunId] is null or empty.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot fetch workload states, validations are not passed.");
            }

            Map<String, TaskRunState> states = new LinkedHashMap<>();

            for (Map.Entry<String, TaskRunState> entry : this.taskRunStates.entrySet()) {
                String ownerRunId = this.taskRunWorkloads.get(entry.getKey());

                if (workloadRunId.equals(ownerRunId))
                    states.put(entry.getKey(), entry.getValue());
            }

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Fetched [" + states.size() + "] task run states for workload run [" + workloadRunId + "].", states);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching workload states.", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> releaseWorkload(
        String workloadRunId
    ) {
        try {
            if (workloadRunId == null || workloadRunId.isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [workloadRunId] is null or empty.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot release workload, validations are not passed.");
            }

            List<String> releasedTaskRunIds = new ArrayList<>();

            for (Map.Entry<String, String> entry : this.taskRunWorkloads.entrySet()) {
                if (workloadRunId.equals(entry.getValue()))
                    releasedTaskRunIds.add(entry.getKey());
            }

            for (int i = 0; i < releasedTaskRunIds.size(); i++) {
                String taskRunId = releasedTaskRunIds.get(i);
                this.taskRunStates.remove(taskRunId);
                this.taskRunWorkloads.remove(taskRunId);
            }

            this.scheduledRuns.remove(workloadRunId);

            return ProcessingResult.success(LogStatus.INFO, "Released scheduler bookkeeping for workload run [" + workloadRunId + "] with [" + releasedTaskRunIds.size() + "] task runs.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while releasing workload bookkeeping.", e);
        }
    }

    // OTHER — dispatch internals
    // resolves the single ExecutionStrategyType shared by all non-null task
    // run profiles; null profile entries are ignored, a null task run is a
    // validation failure, mixed resolved strategies -> null (caller errors)
    private ExecutionStrategyType resolveRunStrategyType(
        WorkloadRun run
    ) {
        try {
            ExecutionStrategyType resolved = null;
            List<TaskRun> taskRuns = run.getTaskRuns();

            for (int i = 0; i < taskRuns.size(); i++) {
                TaskRun taskRun = taskRuns.get(i);

                if (taskRun == null) {
                    ProcessingResult.error(LogStatus.ERROR, "Task run at index [" + i + "] is null.");
                    return null;
                }

                LxExecutionProfileInt profile = taskRun.getProfile();

                if (profile == null || profile.getExecutionStrategy() == null)
                    continue;

                ExecutionStrategyType candidate = profile.getExecutionStrategy();

                if (resolved == null)
                    resolved = candidate;
                else if (resolved != candidate) {
                    ProcessingResult.error(LogStatus.ERROR, "Workload run [" + run.getRunId() + "] carries mixed execution strategies [" + resolved + "] and [" + candidate + "].");
                    return null;
                }
            }

            if (resolved == null) {
                ProcessingResult.error(LogStatus.WARNING, "Workload run [" + run.getRunId() + "] has no resolved execution strategy on its task profiles; falling back to SEQUENTIAL_SINGLE.");
                return ExecutionStrategyType.SEQUENTIAL_SINGLE;
            }

            return resolved;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving run strategy type.", e);
            return null;
        }
    }

    // registers every task run as QUEUED and attaches the bookkeeping
    // listener exactly once per workload run
    private void registerRunBookkeeping(
        WorkloadRun run
    ) {
        try {
            List<TaskRun> taskRuns = run.getTaskRuns();

            for (int i = 0; i < taskRuns.size(); i++) {
                TaskRun taskRun = taskRuns.get(i);

                if (taskRun == null)
                    continue;

                this.taskRunStates.put(taskRun.getTaskRunId(), TaskRunState.QUEUED);
                this.taskRunWorkloads.put(taskRun.getTaskRunId(), run.getRunId());
            }

            if (this.scheduledRuns.putIfAbsent(run.getRunId(), Boolean.TRUE) == null)
                run.addListener(new SchedulerBookkeepingListener());
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while registering run bookkeeping.", e);
        }
    }

    private ProcessingResult<Boolean> scheduleSequential(
        WorkloadRun run,
        List<TaskRun> taskRuns,
        LxWorkloadContextInt workloadContext
    ) {
        try {
            for (int i = 0; i < this.taskSchedulers.size(); i++) {
                TaskSchedulerInt scheduler = this.taskSchedulers.get(i);

                if (scheduler == null || scheduler.getMode() != TaskSchedulingMode.SEQUENTIAL)
                    continue;

                return scheduler.scheduleTasks(taskRuns, workloadContext);
            }

            ProcessingResult.error(LogStatus.ERROR, "No SEQUENTIAL task scheduler is registered for workload run [" + run.getRunId() + "].");
            return ProcessingResult.error(LogStatus.ERROR, "Cannot schedule workload, no matching task scheduler is registered.");
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while scheduling sequential workload.", e);
        }
    }

    private ProcessingResult<Boolean> scheduleByStrategy(
        WorkloadRun run,
        LxWorkloadContextInt workloadContext,
        ExecutionStrategyType strategyType
    ) {
        try {
            for (int i = 0; i < this.strategies.size(); i++) {
                ExecutionStrategyInt strategy = this.strategies.get(i);

                if (strategy == null || strategy.getType() != strategyType)
                    continue;

                return strategy.executeWorkload(run, workloadContext);
            }

            ProcessingResult.error(LogStatus.ERROR, "No execution strategy [" + strategyType + "] is registered for workload run [" + run.getRunId() + "].");
            return ProcessingResult.error(LogStatus.ERROR, "Cannot schedule workload, no matching execution strategy is registered.");
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while scheduling workload by strategy.", e);
        }
    }

    private static boolean isTerminal(
        TaskRunState state
    ) {
        try {
            return state == TaskRunState.COMPLETED
                || state == TaskRunState.FAILED
                || state == TaskRunState.CANCELLED
                || state == TaskRunState.TERMINATED
                || state == TaskRunState.ABANDONED;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while checking terminal task run state.", e);
            return true;
        }
    }

    private static TaskRunState toTaskRunState(
        TaskRunOutcome outcome
    ) {
        try {
            if (outcome == TaskRunOutcome.COMPLETED)
                return TaskRunState.COMPLETED;

            if (outcome == TaskRunOutcome.FAILED)
                return TaskRunState.FAILED;

            if (outcome == TaskRunOutcome.CANCELLED)
                return TaskRunState.CANCELLED;

            if (outcome == TaskRunOutcome.ABANDONED)
                return TaskRunState.ABANDONED;

            return TaskRunState.TERMINATED;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while mapping task run outcome.", e);
            return TaskRunState.TERMINATED;
        }
    }

    // TOOLS — internal listener driving bookkeeping terminal transitions
    // from the run's LxExecutionListenerInt events; listener exceptions are
    // impossible here (all updates are map puts) but per-listener isolation
    // is the engine's contract anyway
    private final class SchedulerBookkeepingListener implements LxExecutionListenerInt {

        @Override
        public void onTaskRunFinished(
            TaskRunResult result
        ) {
            try {
                if (result == null || result.getTaskRunId() == null)
                    return;

                ExecutionSchedulerModule.this.taskRunStates.put(result.getTaskRunId(), toTaskRunState(result.getOutcome()));
            }
            catch (Exception e) {
                ProcessingResult.error(LogStatus.EXCEPTION, "Exception while updating scheduler bookkeeping for finished task run.", e);
            }
        }

        @Override
        public void onWorkloadFinished(
            WorkloadRunResult result
        ) {
            try {
                if (result == null || result.getWorkloadRunId() == null)
                    return;

                // onWorkloadFinished fires only after every task run is
                // terminal — fold any bookkeeping entry still QUEUED/RUNNING
                // (a missed notification edge) to TERMINATED so fetches
                // never report a live state for a finished run
                for (Map.Entry<String, String> entry : ExecutionSchedulerModule.this.taskRunWorkloads.entrySet()) {
                    if (!result.getWorkloadRunId().equals(entry.getValue()))
                        continue;

                    TaskRunState state = ExecutionSchedulerModule.this.taskRunStates.get(entry.getKey());

                    if (state != null && !isTerminal(state))
                        ExecutionSchedulerModule.this.taskRunStates.put(entry.getKey(), TaskRunState.TERMINATED);
                }
            }
            catch (Exception e) {
                ProcessingResult.error(LogStatus.EXCEPTION, "Exception while updating scheduler bookkeeping for finished workload.", e);
            }
        }
    }
}
