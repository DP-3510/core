package io.github.dp3510.core.interfaces.execution;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Consumer-supplied per-cycle processor. The Execution Cycle itself is a
 * Core-owned concept — whether a task loops cycles at all is decided by
 * its resolved cycle configuration ({@code maxCycles},
 * {@code cycleIntervalMillis}, {@code maxDurationMillis},
 * {@code terminationCondition}).
 *
 * @since 2.0.0-beta
 */
public interface LxCycleProcessorInt {

    /**
     * Processes one execution cycle.
     *
     * @param cycle the cycle-scoped context object
     * @param context the task-scoped execution context
     * @return {@code true} when the cycle completed; an error
     *         {@link ProcessingResult} on failure
     */
    public ProcessingResult<Boolean> processCycle(
        LxExecutionCycleInt cycle,
        LxExecutionContextInt context
    );
}
