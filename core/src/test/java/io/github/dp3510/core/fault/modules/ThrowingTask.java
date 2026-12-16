package io.github.dp3510.core.fault.modules;
// java
// mvn
// own
import io.github.dp3510.core.fault.FaultPolicy;
import io.github.dp3510.core.interfaces.configuration.LxTaskConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionContextInt;
import io.github.dp3510.core.interfaces.execution.LxTaskInt;
import io.github.dp3510.core.interfaces.execution.LxTaskProcessorInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// mat-09a fault-injection harness — LxTaskInt+LxTaskProcessorInt task
// whose processTask injects a fault through a FaultPolicy (propagated
// via sneakyThrow, so CHECKED_EXCEPTION kinds also work) or, when the
// policy does not fire, completes successfully. For mat-09d/09e
// kill/throw and OOM legs (asError(() -> new OutOfMemoryError(...))).
public class ThrowingTask implements LxTaskInt, LxTaskProcessorInt {

    // VARIABLES
    private final String TASK_ID;
    private volatile FaultPolicy faultPolicy;

    // CONSTRUCTORS
    public ThrowingTask(
        String taskId
    ) {
        this.TASK_ID = taskId;
    }

    // FAULT HOOKS
    public void setFaultPolicy(
        FaultPolicy policy
    ) {
        this.faultPolicy = policy;
    }

    // LxTaskInt
    @Override
    public String getTaskId() {
        return this.TASK_ID;
    }

    @Override
    public LxTaskConfigurationInt getConfiguration() {
        return null;
    }

    @Override
    public ProcessingResult<Boolean> validate() {
        return ProcessingResult.success(true);
    }

    // LxTaskProcessorInt
    @Override
    public ProcessingResult<Boolean> processTask(
        LxExecutionContextInt context
    ) {
        FaultPolicy policy = this.faultPolicy;
        if (policy != null && policy.shouldFire())
            FaultPolicy.sneakyThrow(policy.createThrowable());

        return ProcessingResult.success(true);
    }
}
