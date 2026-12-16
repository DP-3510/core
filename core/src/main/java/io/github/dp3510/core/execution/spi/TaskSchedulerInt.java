package io.github.dp3510.core.execution.spi;
// java
import java.util.List;
// mvn
// own
import io.github.dp3510.core.execution.models.TaskRun;
import io.github.dp3510.core.execution.models.TaskSchedulingMode;
import io.github.dp3510.core.interfaces.execution.LxWorkloadContextInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// engine SPI — task-level scheduling inside a workload run (sibling role of
// ExecutionStrategyInt, sections/04 §4.6); implemented only by built-in
// scheduler modules in execution/, consumed by the execution
// scheduler/manager. NOT a consumer contract.
// Async contract: scheduleTasks returns once work is ACCEPTED for
// execution, not when it finishes — per-task completion is reported through
// the LxExecutionListenerInt callbacks registered on the WorkloadRun
public interface TaskSchedulerInt {

    public TaskSchedulingMode getMode();

    public ProcessingResult<Boolean> scheduleTasks(
        List<TaskRun> taskRuns,
        LxWorkloadContextInt workloadContext
    );
}
