package io.github.dp3510.core.interfaces.configuration;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Parallelism wishes aspect of an {@link LxExecutionConfigurationInt}.
 * Requests are clamped by the composed ceiling formula when resolved;
 * {@code preferredWorkerCount} is a hint only, never authoritative.
 *
 * @since 2.0.0-beta
 */
public interface LxConcurrencyConfigurationInt {

    /**
     * @return the maximum number of tasks processed in parallel;
     *         {@code 0} means unspecified — falls through to the workload
     *         level, then core defaults
     */
    public int getMaxParallelTasks();

    /**
     * @return the maximum number of subtasks processed in parallel;
     *         {@code 0} means unspecified
     */
    public int getMaxParallelSubtasks();

    /**
     * @return the preferred worker pool size; {@code 0} means no
     *         preference; hint only, never authoritative
     */
    public int getPreferredWorkerCount();

    /**
     * Validates this aspect. Validators log their own concrete failure
     * through {@link ProcessingResult} and then return {@code false}.
     *
     * @return {@code true} when the aspect values are valid
     */
    public ProcessingResult<Boolean> validate();
}
