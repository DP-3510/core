package io.github.dp3510.core.execution.models;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.execution.LxDataHandleInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionCheckpointInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionContextInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionCycleInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// cycle-scoped context object handed to LxCycleProcessorInt.processCycle and
// LxCycleTerminationConditionInt.shouldTerminate (sections/04 §4.5, §5.6) —
// one instance per cycle iteration, created by CycleControllerModule.
// requestEarlyTermination is the cooperative stop: it flags THIS cycle object
// and the controller ends the loop after the current cycle completes.
public final class ExecutionCycle implements LxExecutionCycleInt {

    // VARIABLES
    private final long cycleIndex;
    private final long cycleStartedAtNanos;
    private final LxDataHandleInt data;
    private final LxExecutionContextInt context;
    private volatile boolean terminationRequested;
    private volatile String terminationReason;

    // CONSTRUCTORS
    public ExecutionCycle(
        long cycleIndex,
        long cycleStartedAtNanos,
        LxDataHandleInt data,
        LxExecutionContextInt context
    ) {
        this.cycleIndex = cycleIndex;
        this.cycleStartedAtNanos = cycleStartedAtNanos;
        this.data = data;
        this.context = context;
        this.terminationRequested = false;
        this.terminationReason = null;
    }

    // GETTERS & SETTERS — LxExecutionCycleInt
    @Override
    public long getCycleIndex() {
        return this.cycleIndex;
    }

    @Override
    public long getCycleStartedAtNanos() {
        return this.cycleStartedAtNanos;
    }

    @Override
    public LxDataHandleInt getData() {
        return this.data;
    }

    // checkpoint access — delegates to the task-scoped context store on every
    // call so consumers always see the latest saved boundary checkpoint;
    // null when no checkpoint was saved yet or the fetch failed (the context
    // impl logs its own failure)
    @Override
    public LxExecutionCheckpointInt getCheckpoint() {
        try {
            if (this.context == null)
                return null;

            ProcessingResult<LxExecutionCheckpointInt> checkpointResult = this.context.fetchCheckpoint();

            if (!checkpointResult.getSuccess())
                return null;

            return checkpointResult.getData();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching the cycle checkpoint.", e);
            return null;
        }
    }

    // cooperative: ends the loop after this cycle — idempotent, first reason
    // wins; the controller observes the flag once processCycle returns
    @Override
    public ProcessingResult<Boolean> requestEarlyTermination(
        String reason
    ) {
        try {
            if (reason == null || reason.isEmpty())
                return ProcessingResult.error(LogStatus.ERROR, "Variable [reason] is null or empty.");

            if (!this.terminationRequested) {
                this.terminationReason = reason;
                this.terminationRequested = true;
            }

            return ProcessingResult.success(LogStatus.INFO, "Early cycle termination was requested for cycle [" + this.cycleIndex + "] with reason [" + reason + "].", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while requesting early cycle termination.", e);
        }
    }

    // OTHER — engine-side accessors (not part of the consumer Int)
    public boolean isTerminationRequested() { return this.terminationRequested; }

    public String getTerminationReason() { return this.terminationReason; }
}
