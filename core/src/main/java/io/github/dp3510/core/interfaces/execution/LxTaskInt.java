package io.github.dp3510.core.interfaces.execution;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.interfaces.configuration.LxTaskConfigurationInt;

/**
 * Schedulable unit inside a {@link LxWorkloadInt}; executed through the
 * {@link LxTaskProcessorInt} role — a task object may itself implement it.
 *
 * @since 2.0.0-beta
 */
public interface LxTaskInt {

    /**
     * @return the task id, unique within the workload
     */
    public String getTaskId();

    /**
     * @return the task-level configuration, or {@code null} — the
     *         resolver then falls through to workload/defaults
     */
    public LxTaskConfigurationInt getConfiguration();

    /**
     * Consumer-side validation; the engine calls it before running.
     *
     * @return {@code true} when the task definition is valid; an error
     *         {@link ProcessingResult} describing the problem otherwise
     */
    public ProcessingResult<Boolean> validate();
}
