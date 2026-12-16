package io.github.dp3510.core.interfaces.execution;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Role interface composed by the task implementation; the engine
 * dispatches {@code processTask} on the resolved task-scoped execution
 * context. A task that does not implement this role is rejected at
 * validation.
 *
 * @since 2.0.0-beta
 */
public interface LxTaskProcessorInt {

    /**
     * Executes the task body.
     *
     * @param context the task-scoped execution context
     * @return {@code true} when the task completed; an error
     *         {@link ProcessingResult} on failure
     */
    public ProcessingResult<Boolean> processTask(
        LxExecutionContextInt context
    );
}
