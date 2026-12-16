package io.github.dp3510.core.fault.modules;
// java
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
// own
import io.github.dp3510.core.execution.models.TaskRunResult;
import io.github.dp3510.core.execution.models.WorkloadRunResult;
import io.github.dp3510.core.fault.FaultPolicy;
import io.github.dp3510.core.interfaces.execution.LxExecutionListenerInt;

// mat-09a fault-injection harness — LxExecutionListenerInt fake for the
// mat-09d listener-fault legs. Records every callback and optionally
// injects a fault per callback through a FaultPolicy:
//   setTaskFaultPolicy(policy)      -> onTaskRunFinished
//   setWorkloadFaultPolicy(policy)  -> onWorkloadFinished
// The policy decides per call (never/once/nth/always) and its throwable
// is propagated via sneakyThrow, so CHECKED_EXCEPTION kinds also work —
// exactly what a real listener defect could do.
public final class FakeExecutionListener implements LxExecutionListenerInt {

    // VARIABLES
    private final AtomicInteger TASK_FINISHED_COUNT;
    private final AtomicInteger WORKLOAD_FINISHED_COUNT;
    private final List<TaskRunResult> TASK_RESULTS;
    private volatile WorkloadRunResult workloadResult;
    private volatile FaultPolicy taskFaultPolicy;
    private volatile FaultPolicy workloadFaultPolicy;

    // CONSTRUCTORS
    public FakeExecutionListener(

    ) {
        this.TASK_FINISHED_COUNT = new AtomicInteger(0);
        this.WORKLOAD_FINISHED_COUNT = new AtomicInteger(0);
        this.TASK_RESULTS = new CopyOnWriteArrayList<>();
    }

    // FAULT HOOKS
    public void setTaskFaultPolicy(
        FaultPolicy policy
    ) {
        this.taskFaultPolicy = policy;
    }

    public void setWorkloadFaultPolicy(
        FaultPolicy policy
    ) {
        this.workloadFaultPolicy = policy;
    }

    // RECORDING
    public int getTaskFinishedCount() {
        return this.TASK_FINISHED_COUNT.get();
    }

    public int getWorkloadFinishedCount() {
        return this.WORKLOAD_FINISHED_COUNT.get();
    }

    public List<TaskRunResult> getTaskResults() {
        return this.TASK_RESULTS;
    }

    public WorkloadRunResult getWorkloadResult() {
        return this.workloadResult;
    }

    // LxExecutionListenerInt
    @Override
    public void onTaskRunFinished(
        TaskRunResult result
    ) {
        FaultPolicy policy = this.taskFaultPolicy;
        if (policy != null && policy.shouldFire())
            FaultPolicy.sneakyThrow(policy.createThrowable());

        this.TASK_FINISHED_COUNT.incrementAndGet();
        this.TASK_RESULTS.add(result);
    }

    @Override
    public void onWorkloadFinished(
        WorkloadRunResult result
    ) {
        FaultPolicy policy = this.workloadFaultPolicy;
        if (policy != null && policy.shouldFire())
            FaultPolicy.sneakyThrow(policy.createThrowable());

        this.WORKLOAD_FINISHED_COUNT.incrementAndGet();
        this.workloadResult = result;
    }
}
