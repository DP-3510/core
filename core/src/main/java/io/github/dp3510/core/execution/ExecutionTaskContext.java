package io.github.dp3510.core.execution;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.execution.LxCancellationTokenInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionCheckpointInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionContextInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionCycleInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionMetricsInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionProfileInt;
import io.github.dp3510.core.interfaces.progress.LxProgressSessionInt;
import io.github.dp3510.core.interfaces.configuration.LxWorkloadConfigurationInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// task-scope execution context (sections/04 §4.7, §5.7) — one instance per
// task run. getCancellationToken()/getTaskCancellationToken() return the
// TASK token (child of the workload token, so ancestor cancels cascade);
// getWorkloadCancellationToken() always returns the workload token even
// though the scope-relative accessor is overridden. The checkpoint slot is
// an opaque volatile cell written by saveCheckpoint (cycle-boundary
// checkpoints from CycleControllerModule) and read back via fetchCheckpoint
// — in-run resume only, restart-resume is out of scope (OQ-4.5).
public class ExecutionTaskContext extends ExecutionWorkloadContext implements LxExecutionContextInt {

    // VARIABLES
    private final String taskId;
    private final LxCancellationTokenInt taskToken;
    private final LxExecutionMetricsInt taskMetrics;
    private final LxProgressSessionInt taskProgress;
    private final LxExecutionProfileInt profile;
    private volatile LxExecutionCheckpointInt checkpoint;

    // CONSTRUCTORS
    public ExecutionTaskContext(
        String workloadId,
        String workloadRunId,
        String taskId,
        LxCancellationTokenInt workloadToken,
        LxCancellationTokenInt taskToken,
        LxExecutionMetricsInt taskMetrics,
        LxProgressSessionInt workloadProgress,
        LxProgressSessionInt taskProgress,
        LxExecutionProfileInt profile,
        LxWorkloadConfigurationInt configuration,
        ExecutionManagerModule manager
    ) {
        super(workloadId, workloadRunId, workloadToken, null, workloadProgress, configuration, manager);
        this.taskId = taskId;
        this.taskToken = taskToken;
        this.taskMetrics = taskMetrics;
        this.taskProgress = taskProgress;
        this.profile = profile;
    }

    // GETTERS & SETTERS — LxExecutionContextInt
    @Override
    public String getTaskId() { return this.taskId; }

    // scope-relative cancellation token — the TASK token at task scope
    @Override
    public LxCancellationTokenInt getCancellationToken() { return this.taskToken; }

    @Override
    public LxCancellationTokenInt getTaskCancellationToken() { return this.taskToken; }

    @Override
    public LxExecutionMetricsInt getMetrics() { return this.taskMetrics; }

    // NULLABLE per contract — null when no progress controller is registered
    @Override
    public LxProgressSessionInt getTaskProgress() { return this.taskProgress; }

    @Override
    public LxExecutionProfileInt getProfile() { return this.profile; }

    // no setter exists on the consumer contract and CycleControllerModule
    // never publishes the live cycle object back — always null (documented
    // limitation; the cycle-scoped LxExecutionCycleInt reaches consumers
    // through processCycle's parameter instead)
    @Override
    public LxExecutionCycleInt getCurrentCycle() { return null; }

    @Override
    public ProcessingResult<LxExecutionCheckpointInt> fetchCheckpoint() {
        try {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Fetched task checkpoint for [" + this.taskId + "].", this.checkpoint);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching task checkpoint.", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> saveCheckpoint(
        LxExecutionCheckpointInt checkpoint
    ) {
        try {
            if (checkpoint == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [checkpoint] is null.");
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");
            }

            this.checkpoint = checkpoint;

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Task checkpoint saved for [" + this.taskId + "].", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while saving task checkpoint.", e);
        }
    }

}
