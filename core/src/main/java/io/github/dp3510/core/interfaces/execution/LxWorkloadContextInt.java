package io.github.dp3510.core.interfaces.execution;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.interfaces.progress.LxProgressSessionInt;
import io.github.dp3510.core.interfaces.configuration.LxWorkloadConfigurationInt;

/**
 * Workload scope — one per workload run; strategy/scheduler SPI
 * signatures receive this level and must not see task-scope members.
 *
 * @since 2.0.0-beta
 */
public interface LxWorkloadContextInt {

    /**
     * @return the id of the workload this run belongs to
     */
    public String getWorkloadId();

    /**
     * @return the workload-level cancellation token (parent of all task
     *         tokens)
     */
    public LxCancellationTokenInt getCancellationToken();

    /**
     * Explicit parent accessor — same object at workload scope; on task
     * scope ALWAYS returns the parent even though
     * {@link #getCancellationToken()} is overridden to the task token.
     *
     * @return the workload-level cancellation token
     */
    public LxCancellationTokenInt getWorkloadCancellationToken();

    /**
     * @return the workload-level metrics handle
     */
    public LxExecutionMetricsInt getMetrics();

    /**
     * NULLABLE: {@code null} when no progress controller module is
     * registered, progress was disabled for the run via config, or the
     * session failed to start; consumers MUST null-check.
     *
     * @return the progress session for the whole workload run, or
     *         {@code null}
     */
    public LxProgressSessionInt getWorkloadProgress();

    /**
     * @return the resolved effective workload-level config snapshot
     *         (post-clamp), not the raw consumer object
     */
    public LxWorkloadConfigurationInt getConfiguration();

    /**
     * Cooperative stop of remaining tasks in this workload run.
     *
     * @param reason human-readable reason recorded for diagnostics
     * @return {@code true} when the termination was requested; an error
     *         {@link ProcessingResult} on failure
     */
    public ProcessingResult<Boolean> requestWorkloadTermination(
        String reason
    );
}
