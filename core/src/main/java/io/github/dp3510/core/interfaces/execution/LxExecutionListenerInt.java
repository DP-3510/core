package io.github.dp3510.core.interfaces.execution;
// java
// mvn
// own
import io.github.dp3510.core.execution.models.TaskRunResult;
import io.github.dp3510.core.execution.models.WorkloadRunResult;

/**
 * Run-listener contract (engine-facing AND consumer-optional role
 * interface).
 *
 * <p><b>Invocation contract:</b> exactly-once per run; invoked OUTSIDE
 * all engine locks; on the worker thread for task runs and on the
 * last-finishing worker thread for the workload run. Listener exceptions
 * are caught by the engine, logged via
 * {@code ProcessingResult.error(LogStatus.EXCEPTION, ...)} and never
 * propagated — a throwing listener must not kill the pool thread or mask
 * the run outcome.
 *
 * @since 2.0.0-beta
 */
public interface LxExecutionListenerInt {

    /**
     * Called exactly once per task run, after the run reaches a terminal
     * state.
     *
     * @param result the immutable task-run result
     */
    public void onTaskRunFinished(
        TaskRunResult result
    );

    /**
     * Called once per workload run, after all task runs are terminal.
     *
     * @param result the immutable workload-run result
     */
    public void onWorkloadFinished(
        WorkloadRunResult result
    );
}
