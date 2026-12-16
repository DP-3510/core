package io.github.dp3510.core.interfaces.configuration;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Local cancellation policy aspect of an
 * {@link LxExecutionConfigurationInt}: checkpoint cadence, the
 * cancellation switch, and the per-workload drain budget.
 *
 * @since 2.0.0-beta
 */
public interface LxCancellationConfigurationInt {

    /**
     * @return the minimum checkpoint interval in milliseconds;
     *         {@code 0} restricts checkpoints to engine-mandated locations
     *         only
     */
    public long getCheckpointIntervalMillis();

    /**
     * @return {@code true} when cooperative cancellation of running work
     *         is enabled
     */
    public boolean isCancellationEnabled();

    /**
     * @return the per-workload drain budget in milliseconds — how long a
     *         workload may take to wind down after cancellation before the
     *         engine forces termination
     */
    public long getShutdownTimeoutMillis();

    /**
     * Validates this aspect. Validators log their own concrete failure
     * through {@link ProcessingResult} and then return {@code false}.
     *
     * @return {@code true} when the aspect values are valid
     */
    public ProcessingResult<Boolean> validate();
}
