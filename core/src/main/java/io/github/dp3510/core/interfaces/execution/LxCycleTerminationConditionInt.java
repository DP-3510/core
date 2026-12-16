package io.github.dp3510.core.interfaces.execution;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Cycle termination condition role — consumer/global implementations
 * decide when the cycle loop ends early; evaluated once per cycle by the
 * cycle controller. Return {@code data=true} to terminate the loop.
 *
 * @since 2.0.0-beta
 */
public interface LxCycleTerminationConditionInt {

    /**
     * Evaluated once per cycle by the cycle controller.
     *
     * @param cycle the current cycle-scoped context object
     * @param context the task-scoped execution context
     * @return {@code data=true} to terminate the cycle loop; an error
     *         {@link ProcessingResult} fails the cycle run in the current
     *         implementation ({@code CycleControllerModule} marks the
     *         outcome {@code FAILED})
     */
    public ProcessingResult<Boolean> shouldTerminate(
        LxExecutionCycleInt cycle,
        LxExecutionContextInt context
    );
}
