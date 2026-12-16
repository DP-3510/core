package io.github.dp3510.core.interfaces.execution;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Cycle-scoped context object handed to
 * {@link LxCycleProcessorInt#processCycle}.
 *
 * @since 2.0.0-beta
 */
public interface LxExecutionCycleInt {

    /**
     * @return the zero-based index of this cycle within the task run
     */
    public long getCycleIndex();

    /**
     * @return the cycle start timestamp in nanoseconds
     *         ({@link System#nanoTime()} basis)
     */
    public long getCycleStartedAtNanos();

    /**
     * @return the strategy-produced data view for this cycle
     */
    public LxDataHandleInt getData();

    /**
     * @return the latest checkpoint stored for this cycle, or
     *         {@code null} when none exists
     */
    public LxExecutionCheckpointInt getCheckpoint();

    /**
     * Cooperative early termination: ends the cycle loop after this cycle
     * completes.
     *
     * @param reason human-readable reason recorded for diagnostics
     * @return {@code true} when the termination request was recorded
     */
    public ProcessingResult<Boolean> requestEarlyTermination(
        String reason
    );
}
