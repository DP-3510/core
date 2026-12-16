package io.github.dp3510.core.interfaces.execution;
// java
// mvn
// own
import io.github.dp3510.core.execution.models.TaskRunResult;
import io.github.dp3510.core.execution.models.WorkloadRunResult;

// run-listener contract (engine-facing AND consumer-optional role interface).
// Invocation contract: exactly-once per run; invoked OUTSIDE all engine locks;
// on the worker thread for task runs and on the last-finishing worker thread
// for the workload run. Listener exceptions are caught by the engine, logged
// via ProcessingResult.error(LogStatus.EXCEPTION, ...) and never propagated —
// a throwing listener must not kill the pool thread or mask the run outcome.
public interface LxExecutionListenerInt {

    // called exactly once per task-run
    public void onTaskRunFinished(
        TaskRunResult result
    );

    // called once per workload run, after all task-runs are terminal
    public void onWorkloadFinished(
        WorkloadRunResult result
    );
}
