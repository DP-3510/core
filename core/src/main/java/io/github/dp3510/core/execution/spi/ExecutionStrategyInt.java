package io.github.dp3510.core.execution.spi;
// java
// mvn
// own
import io.github.dp3510.core.execution.models.ExecutionStrategyType;
import io.github.dp3510.core.execution.models.TaskRun;
import io.github.dp3510.core.execution.models.WorkloadRun;
import io.github.dp3510.core.interfaces.execution.LxWorkloadContextInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// engine SPI — orchestrates how a workload run's work is spread over
// workers (batch distribution vs upfront partitioning, sections/04 §4.6);
// implemented only by built-in strategy modules in execution/, consumed by
// the execution scheduler/manager. NOT a consumer contract.
// Async contract: executeWorkload returns once work is ACCEPTED for
// execution, not when it finishes — completion is reported through the
// LxExecutionListenerInt callbacks registered on the WorkloadRun
public interface ExecutionStrategyInt {

    public ExecutionStrategyType getType();

    public ProcessingResult<Boolean> executeWorkload(
        WorkloadRun run,
        LxWorkloadContextInt workloadContext
    );
}
