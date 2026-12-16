package io.github.dp3510.core.fault.modules;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.progress.LxProgressSessionInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.progress.TerminalProgressState;

// mat-09a fault-injection harness — recording LxProgressSessionInt
// stub: counts lifecycle calls. Extracted from
// NetworkRequestFailureClassificationTest and generalized with fault
// hooks:
//   forceResult(result)  -> every method returns the canned result
//   setThrowable(t)      -> every method throws (unchecked)
public class RecordingProgressSessionInt implements LxProgressSessionInt {

    // VARIABLES
    private volatile int advanceStepCalls;
    private volatile int completeCalls;
    private volatile int completeInterruptedCalls;
    private volatile int completeFailedCalls;
    private volatile ProcessingResult<TerminalProgressState> FORCED_RESULT;
    private volatile Throwable THROWABLE;

    // FAULT HOOKS
    public void forceResult(
        ProcessingResult<TerminalProgressState> result
    ) {
        this.FORCED_RESULT = result;
    }

    public void setThrowable(
        Throwable throwable
    ) {
        if (!(throwable instanceof RuntimeException) && !(throwable instanceof Error))
            throw new IllegalArgumentException("setThrowable requires an unchecked throwable, got [" + throwable.getClass().getName() + "].");

        this.THROWABLE = throwable;
    }

    // RECORDING
    public int getAdvanceStepCalls() {
        return this.advanceStepCalls;
    }

    public int getCompleteCalls() {
        return this.completeCalls;
    }

    public int getCompleteInterruptedCalls() {
        return this.completeInterruptedCalls;
    }

    public int getCompleteFailedCalls() {
        return this.completeFailedCalls;
    }

    // LxProgressSessionInt
    @Override
    public ProcessingResult<TerminalProgressState> updatePercent(
        int percent
    ) {
        return faultOrDefault(ProcessingResult.successWithoutOutput(LogStatus.INFO, "stub updatePercent.", null));
    }

    @Override
    public ProcessingResult<TerminalProgressState> updateSteps(
        long completedSteps
    ) {
        return faultOrDefault(ProcessingResult.successWithoutOutput(LogStatus.INFO, "stub updateSteps.", null));
    }

    @Override
    public ProcessingResult<TerminalProgressState> advanceStep() {
        this.advanceStepCalls++;
        return faultOrDefault(ProcessingResult.successWithoutOutput(LogStatus.INFO, "stub advanceStep.", null));
    }

    @Override
    public ProcessingResult<TerminalProgressState> advanceSteps(
        long steps
    ) {
        this.advanceStepCalls += (int) steps;
        return faultOrDefault(ProcessingResult.successWithoutOutput(LogStatus.INFO, "stub advanceSteps.", null));
    }

    @Override
    public ProcessingResult<TerminalProgressState> advanceSkippedSteps(
        long steps
    ) {
        return faultOrDefault(ProcessingResult.successWithoutOutput(LogStatus.INFO, "stub advanceSkippedSteps.", null));
    }

    @Override
    public ProcessingResult<TerminalProgressState> markInterrupted() {
        return faultOrDefault(ProcessingResult.successWithoutOutput(LogStatus.INFO, "stub markInterrupted.", null));
    }

    @Override
    public ProcessingResult<TerminalProgressState> complete() {
        this.completeCalls++;
        return faultOrDefault(ProcessingResult.successWithoutOutput(LogStatus.INFO, "stub complete.", null));
    }

    @Override
    public ProcessingResult<TerminalProgressState> completeInterrupted() {
        this.completeInterruptedCalls++;
        return faultOrDefault(ProcessingResult.successWithoutOutput(LogStatus.INFO, "stub completeInterrupted.", null));
    }

    @Override
    public ProcessingResult<TerminalProgressState> completeFailed() {
        this.completeFailedCalls++;
        return faultOrDefault(ProcessingResult.successWithoutOutput(LogStatus.INFO, "stub completeFailed.", null));
    }

    @Override
    public TerminalProgressState fetchState() {
        return null;
    }

    // TOOLS
    private ProcessingResult<TerminalProgressState> faultOrDefault(
        ProcessingResult<TerminalProgressState> fallback
    ) {
        Throwable throwable = this.THROWABLE;
        if (throwable != null)
            io.github.dp3510.core.fault.FaultPolicy.sneakyThrow(throwable);

        ProcessingResult<TerminalProgressState> forced = this.FORCED_RESULT;
        if (forced != null)
            return forced;

        return fallback;
    }
}
