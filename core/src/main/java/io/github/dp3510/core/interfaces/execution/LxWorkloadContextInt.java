package io.github.dp3510.core.interfaces.execution;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.interfaces.progress.LxProgressSessionInt;
import io.github.dp3510.core.interfaces.configuration.LxWorkloadConfigurationInt;

// workload scope — one per workload run; strategy/scheduler SPI signatures
// receive this level and must not see task-scope members
public interface LxWorkloadContextInt {

    public String getWorkloadId();

    // workload-level token (parent of all task tokens)
    public LxCancellationTokenInt getCancellationToken();

    // explicit parent accessor — same object at workload scope; on task scope
    // ALWAYS returns the parent even though getCancellationToken() is
    // overridden to the task token
    public LxCancellationTokenInt getWorkloadCancellationToken();

    // workload-level metrics handle
    public LxExecutionMetricsInt getMetrics();

    // progress session for the whole workload run — NULLABLE: null when no
    // progress controller module is registered, progress was disabled for the
    // run via config, or the session failed to start; consumers MUST null-check
    public LxProgressSessionInt getWorkloadProgress();

    // resolved effective workload-level config snapshot (post-clamp), not the
    // raw consumer object
    public LxWorkloadConfigurationInt getConfiguration();

    // cooperative stop of remaining tasks
    public ProcessingResult<Boolean> requestWorkloadTermination(
        String reason
    );
}
