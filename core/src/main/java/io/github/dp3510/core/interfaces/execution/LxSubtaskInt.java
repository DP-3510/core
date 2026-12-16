package io.github.dp3510.core.interfaces.execution;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Optional finer-grained unit produced by the task's own iteration
 * (per-batch or per-item work inside {@code processTask}); executed
 * synchronously on the task's worker thread by default, nested under the
 * task progress session.
 *
 * <p><b>Reserved consumer-facing role contract.</b> The engine does not
 * dispatch {@code LxSubtaskInt} directly — the owning task invokes its
 * subtasks itself inside {@code processTask}/{@code processCycle}. The
 * interface is kept stable so consumers can structure per-item work
 * polymorphically and so a future engine revision can dispatch subtasks
 * natively without breaking implementors.
 *
 * @since 2.0.0-beta
 */
public interface LxSubtaskInt {

    /**
     * @return the unique id of this subtask within its task
     */
    public String getSubtaskId();

    /**
     * Processes this subtask.
     *
     * @param context the task-scoped execution context
     * @return {@code true} when the subtask completed; an error
     *         {@link ProcessingResult} on failure
     */
    public ProcessingResult<Boolean> processSubtask(
        LxExecutionContextInt context
    );
}
