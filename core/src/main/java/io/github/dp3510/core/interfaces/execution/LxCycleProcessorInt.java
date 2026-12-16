package io.github.dp3510.core.interfaces.execution;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// consumer-supplied per-cycle processor; the Execution Cycle itself is a
// Core-owned concept — whether a task loops cycles at all is decided by its
// resolved cycle configuration (maxCycles, cycleIntervalMillis,
// maxDurationMillis, terminationCondition)
public interface LxCycleProcessorInt {

    // context is task-scoped; the cycle object itself is cycle-scoped
    public ProcessingResult<Boolean> processCycle(
        LxExecutionCycleInt cycle,
        LxExecutionContextInt context
    );
}
