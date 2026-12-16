package io.github.dp3510.core.execution;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.execution.LxCancellationTokenInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionMetricsInt;
import io.github.dp3510.core.interfaces.progress.LxProgressSessionInt;
import io.github.dp3510.core.interfaces.configuration.LxWorkloadConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadContextInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// workload-scope execution context (sections/04 §4.7, §5.7) — one instance
// per workload run, shared by the scheduler/strategy SPIs and every task
// context of the run. requestWorkloadTermination delegates to the owning
// ExecutionManagerModule so the lifecycle transition + token cancel stay
// consistent with the public cancellation API; when the run is no longer
// tracked (already finalized) it falls back to a direct cooperative token
// cancel so the call can never be lost.
public class ExecutionWorkloadContext implements LxWorkloadContextInt {

    // VARIABLES
    private final String workloadId;
    private final String workloadRunId;
    private final LxCancellationTokenInt workloadToken;
    private final LxExecutionMetricsInt metrics;
    private final LxProgressSessionInt workloadProgress;
    private final LxWorkloadConfigurationInt configuration;
    private final ExecutionManagerModule manager;

    // CONSTRUCTORS
    public ExecutionWorkloadContext(
        String workloadId,
        String workloadRunId,
        LxCancellationTokenInt workloadToken,
        LxExecutionMetricsInt metrics,
        LxProgressSessionInt workloadProgress,
        LxWorkloadConfigurationInt configuration,
        ExecutionManagerModule manager
    ) {
        this.workloadId = workloadId;
        this.workloadRunId = workloadRunId;
        this.workloadToken = workloadToken;
        this.metrics = metrics;
        this.workloadProgress = workloadProgress;
        this.configuration = configuration;
        this.manager = manager;
    }

    // GETTERS & SETTERS — LxWorkloadContextInt
    @Override
    public String getWorkloadId() { return this.workloadId; }

    @Override
    public LxCancellationTokenInt getCancellationToken() { return this.workloadToken; }

    @Override
    public LxCancellationTokenInt getWorkloadCancellationToken() { return this.workloadToken; }

    @Override
    public LxExecutionMetricsInt getMetrics() { return this.metrics; }

    // NULLABLE per contract — null when no progress controller is registered
    @Override
    public LxProgressSessionInt getWorkloadProgress() { return this.workloadProgress; }

    @Override
    public LxWorkloadConfigurationInt getConfiguration() { return this.configuration; }

    // OTHER
    @Override
    public ProcessingResult<Boolean> requestWorkloadTermination(
        String reason
    ) {
        try {
            if (reason == null || reason.isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [reason] is null or empty.");
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");
            }

            if (this.manager != null) {
                ProcessingResult<Boolean> cancelResult = this.manager.requestWorkloadCancellation(this.workloadRunId, reason);

                if (cancelResult.getSuccess())
                    return cancelResult;
            }

            // run already finalized/untracked — cooperative token cancel is
            // still the correct last-resort signal for in-flight work
            if (this.workloadToken != null)
                return this.workloadToken.requestCancellation(reason, false);

            ProcessingResult.error(LogStatus.ERROR, "No cancellation path is available for workload run [" + this.workloadRunId + "].");
            return ProcessingResult.error(LogStatus.ERROR, "Cannot request workload termination.");
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while requesting workload termination.", e);
        }
    }
}
