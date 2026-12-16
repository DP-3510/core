package io.github.dp3510.core.execution;
// java
import java.util.concurrent.atomic.AtomicBoolean;
// mvn
// own
import io.github.dp3510.core.execution.models.CycleRunOutcome;
import io.github.dp3510.core.execution.models.ExecutionFailurePolicy;
import io.github.dp3510.core.execution.models.TaskRun;
import io.github.dp3510.core.execution.spi.CycleControllerInt;
import io.github.dp3510.core.interfaces.execution.LxCancellationTokenInt;
import io.github.dp3510.core.interfaces.execution.LxCycleProcessorInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionContextInt;
import io.github.dp3510.core.interfaces.configuration.LxTaskConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxTaskInt;
import io.github.dp3510.core.interfaces.execution.LxTaskProcessorInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.debugging.RuntimeDegradedModeModule;

// per-task-run processor adapter (sections/05 §5.7) — the object actually
// stored on TaskRun.task so TaskRunExecutionSupport always sees an
// LxTaskProcessorInt. Composes the consumer's declared roles:
//   - LxCycleProcessorInt present  -> the Core-owned cycle loop runs via
//     CycleControllerInt.runCycles (cycle tasks need no processTask
//     boilerplate; the adapter IS the LxTaskProcessorInt entry point);
//   - otherwise LxTaskProcessorInt -> delegated directly;
//   - neither role                 -> validation/dispatch error.
// RETRY_ONCE failure policy adds exactly one bounded retry with a short
// interruptible backoff; cancellation is never retried. Outcome mapping:
// cycle COMPLETED -> success, cycle FAILED -> error, cycle CANCELLED ->
// error while the (already cancelled) token makes the upstream outcome
// CANCELLED, cycle TERMINATED -> the task token is cancelled with reason
// "cycle-terminated" so the upstream outcome lands in the CANCELLED bucket
// (TaskRunOutcome.TERMINATED stays reserved — bounded deviation, the
// workload aggregation folds both into cancelledTasks anyway).
public final class ExecutionTaskProcessorAdapter implements LxTaskInt, LxTaskProcessorInt {

    // CONSTANTS
    private static final long RETRY_BACKOFF_MILLIS = 250L;
    private static final long BACKOFF_SLEEP_SLICE_MILLIS = 50L;

    // VARIABLES
    private final LxTaskInt delegate;
    private final CycleControllerInt cycleController;
    private final ExecutionFailurePolicy failurePolicy;
    private final AtomicBoolean retried;
    private volatile TaskRun taskRun;

    // CONSTRUCTORS
    public ExecutionTaskProcessorAdapter(
        LxTaskInt delegate,
        CycleControllerInt cycleController,
        ExecutionFailurePolicy failurePolicy
    ) {
        this.delegate = delegate;
        this.cycleController = cycleController;
        this.failurePolicy = failurePolicy == null ? ExecutionFailurePolicy.FAIL_FAST : failurePolicy;
        this.retried = new AtomicBoolean(false);
    }

    // GETTERS & SETTERS — LxTaskInt (pure delegation; TaskRunResult.taskId
    // and config lookups see the consumer's real task identity)
    @Override
    public String getTaskId() {
        return this.delegate == null ? null : this.delegate.getTaskId();
    }

    @Override
    public LxTaskConfigurationInt getConfiguration() {
        return this.delegate == null ? null : this.delegate.getConfiguration();
    }

    @Override
    public ProcessingResult<Boolean> validate() {
        try {
            if (this.delegate == null)
                return ProcessingResult.error(LogStatus.ERROR, "Delegate task is null.");

            return this.delegate.validate();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating delegated task.", e);
        }
    }

    // OTHER — bound once by the manager right after the TaskRun is built
    public void bindTaskRun(
        TaskRun taskRun
    ) {
        this.taskRun = taskRun;
    }

    // LxTaskProcessorInt — entry point invoked by TaskRunExecutionSupport on
    // the worker thread; never throws
    @Override
    public ProcessingResult<Boolean> processTask(
        LxExecutionContextInt context
    ) {
        try {
            ProcessingResult<Boolean> processResult = dispatchOnce(context);

            if (!processResult.getSuccess()
                && this.failurePolicy == ExecutionFailurePolicy.RETRY_ONCE
                && this.retried.compareAndSet(false, true)
                && !isCancelled(context)) {
                waitRetryBackoff(context);

                if (!isCancelled(context))
                    processResult = dispatchOnce(context);
            }

            return processResult;
        }
        catch (OutOfMemoryError oom) {
            return RuntimeDegradedModeModule.reportOutOfMemory("processing task [" + getTaskId() + "]", oom);
        }
        catch (Throwable t) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing task [" + getTaskId() + "].", t);
        }
    }

    // TOOLS
    private ProcessingResult<Boolean> dispatchOnce(
        LxExecutionContextInt context
    ) {
        try {
            LxCycleProcessorInt cycleProcessor = this.delegate instanceof LxCycleProcessorInt
                ? (LxCycleProcessorInt) this.delegate
                : null;

            if (cycleProcessor != null) {
                if (this.taskRun == null || this.cycleController == null)
                    return ProcessingResult.error(LogStatus.ERROR, "Task [" + getTaskId() + "] declares the cycle-processor role but the cycle controller or task run binding is missing.");

                return mapCycleOutcome(this.cycleController.runCycles(this.taskRun, cycleProcessor, context), context);
            }

            if (this.delegate instanceof LxTaskProcessorInt)
                return ((LxTaskProcessorInt) this.delegate).processTask(context);

            return ProcessingResult.error(LogStatus.ERROR, "Task [" + getTaskId() + "] implements neither LxTaskProcessorInt nor LxCycleProcessorInt.");
        }
        catch (OutOfMemoryError oom) {
            return RuntimeDegradedModeModule.reportOutOfMemory("dispatching task [" + getTaskId() + "]", oom);
        }
        catch (Throwable t) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while dispatching task [" + getTaskId() + "].", t);
        }
    }

    private ProcessingResult<Boolean> mapCycleOutcome(
        ProcessingResult<CycleRunOutcome> cycleResult,
        LxExecutionContextInt context
    ) {
        try {
            if (!cycleResult.getSuccess())
                return ProcessingResult.error(cycleResult.getLogStatus() == null ? LogStatus.ERROR : cycleResult.getLogStatus(), "Cycle loop failed for task [" + getTaskId() + "]: " + cycleResult.getMessage());

            CycleRunOutcome outcome = cycleResult.getData();

            if (outcome == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cycle loop returned no outcome for task [" + getTaskId() + "].");

            if (outcome == CycleRunOutcome.COMPLETED)
                return ProcessingResult.success(LogStatus.INFO, "Cycle loop completed for task [" + getTaskId() + "].", true);

            if (outcome == CycleRunOutcome.CANCELLED)
                return ProcessingResult.error(LogStatus.WARNING, "Cycle loop cancelled for task [" + getTaskId() + "].");

            if (outcome == CycleRunOutcome.TERMINATED) {
                // fold TERMINATED into the cancelled bucket — see class doc
                LxCancellationTokenInt token = context == null ? null : context.getTaskCancellationToken();

                if (token != null)
                    token.requestCancellation("cycle-terminated", false);

                return ProcessingResult.error(LogStatus.WARNING, "Cycle loop terminated for task [" + getTaskId() + "].");
            }

            return ProcessingResult.error(LogStatus.ERROR, "Cycle loop failed for task [" + getTaskId() + "]: " + cycleResult.getMessage());
        }
        catch (OutOfMemoryError oom) {
            return RuntimeDegradedModeModule.reportOutOfMemory("mapping cycle outcome for task [" + getTaskId() + "]", oom);
        }
        catch (Throwable t) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while mapping cycle outcome for task [" + getTaskId() + "].", t);
        }
    }

    private void waitRetryBackoff(
        LxExecutionContextInt context
    ) {
        try {
            long deadlineNanos = System.nanoTime() + RETRY_BACKOFF_MILLIS * 1000000L;

            while (System.nanoTime() < deadlineNanos) {
                if (isCancelled(context))
                    return;

                try {
                    Thread.sleep(Math.min(BACKOFF_SLEEP_SLICE_MILLIS, Math.max(1L, (deadlineNanos - System.nanoTime()) / 1000000L)));
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
        catch (OutOfMemoryError oom) {
            RuntimeDegradedModeModule.reportOutOfMemory("waiting retry backoff for task [" + getTaskId() + "]", oom);
        }
        catch (Throwable t) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while waiting retry backoff for task [" + getTaskId() + "].", t);
        }
    }

    private boolean isCancelled(
        LxExecutionContextInt context
    ) {
        try {
            LxCancellationTokenInt token = context == null ? null : context.getTaskCancellationToken();

            return token != null && token.isCancellationRequested();
        }
        catch (OutOfMemoryError oom) {
            RuntimeDegradedModeModule.reportOutOfMemory("checking task cancellation for [" + getTaskId() + "]", oom);
            return false;
        }
        catch (Throwable t) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while checking task cancellation for [" + getTaskId() + "].", t);
            return false;
        }
    }
}
