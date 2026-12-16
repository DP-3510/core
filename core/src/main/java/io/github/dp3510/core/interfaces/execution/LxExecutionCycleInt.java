package io.github.dp3510.core.interfaces.execution;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// cycle-scoped context object handed to LxCycleProcessorInt.processCycle
public interface LxExecutionCycleInt {

    // 0-based
    public long getCycleIndex();

    public long getCycleStartedAtNanos();

    // strategy-produced data view
    public LxDataHandleInt getData();

    public LxExecutionCheckpointInt getCheckpoint();

    // cooperative: ends the loop after this cycle
    public ProcessingResult<Boolean> requestEarlyTermination(
        String reason
    );
}
