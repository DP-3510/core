package io.github.dp3510.core.fault.modules;
// java
import java.util.ArrayList;
import java.util.List;
// mvn
// own
import io.github.dp3510.core.interfaces.progress.LxProgressControllerInt;
import io.github.dp3510.core.interfaces.progress.LxProgressSessionInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.progress.TerminalProgressState;

// mat-09a fault-injection harness — recording LxProgressControllerInt
// stub: captures session-start arguments and hands out a
// RecordingProgressSessionInt. Extracted from
// NetworkRequestFailureClassificationTest and generalized with fault
// hooks for the mat-09d progress-controller fault legs:
//   forceResult(result)  -> every start* returns the canned result
//   setThrowable(t)      -> every start* throws (unchecked; use
//                           FaultPolicy.sneakyThrow semantics)
public class RecordingProgressController implements LxProgressControllerInt {

    // VARIABLES
    private final RecordingProgressSessionInt SESSION;
    private volatile String startedProgressName;
    private volatile long startedTotalSteps;
    private volatile ProcessingResult<LxProgressSessionInt> FORCED_RESULT;
    private volatile Throwable THROWABLE;

    // CONSTRUCTORS
    public RecordingProgressController(

    ) {
        this.SESSION = new RecordingProgressSessionInt();
    }

    // FAULT HOOKS
    public void forceResult(
        ProcessingResult<LxProgressSessionInt> result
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
    public RecordingProgressSessionInt getSession(

    ) {
        return this.SESSION;
    }

    public String getStartedProgressName(

    ) {
        return this.startedProgressName;
    }

    public long getStartedTotalSteps(

    ) {
        return this.startedTotalSteps;
    }

    // LxProgressControllerInt
    @Override
    public ProcessingResult<LxProgressSessionInt> startProgress(
        String progressName
    ) {
        return startProgress(progressName, null);
    }

    @Override
    public ProcessingResult<LxProgressSessionInt> startProgress(
        String progressName,
        String progressDescription
    ) {
        return startProgress(progressName, progressDescription, null);
    }

    @Override
    public ProcessingResult<LxProgressSessionInt> startStepProgress(
        String progressName,
        long totalSteps
    ) {
        return startStepProgress(progressName, totalSteps, null);
    }

    @Override
    public ProcessingResult<LxProgressSessionInt> startStepProgress(
        String progressName,
        long totalSteps,
        String progressDescription
    ) {
        return startStepProgress(progressName, totalSteps, progressDescription, null);
    }

    @Override
    public ProcessingResult<LxProgressSessionInt> startProgress(
        String progressName,
        String progressDescription,
        LxProgressSessionInt parentProgress
    ) {
        ProcessingResult<LxProgressSessionInt> forced = faultOrNull();
        if (forced != null)
            return forced;

        return ProcessingResult.successWithoutOutput(LogStatus.INFO, "stub progress started.", this.SESSION);
    }

    @Override
    public ProcessingResult<LxProgressSessionInt> startStepProgress(
        String progressName,
        long totalSteps,
        String progressDescription,
        LxProgressSessionInt parentProgress
    ) {
        ProcessingResult<LxProgressSessionInt> forced = faultOrNull();
        if (forced != null)
            return forced;

        this.startedProgressName = progressName;
        this.startedTotalSteps = totalSteps;
        return ProcessingResult.successWithoutOutput(LogStatus.INFO, "stub step progress started.", this.SESSION);
    }

    @Override
    public boolean hasActiveProgress() {
        return true;
    }

    @Override
    public TerminalProgressState fetchActiveState() {
        return null;
    }

    @Override
    public List<TerminalProgressState> fetchActiveStates() {
        return new ArrayList<>();
    }

    // TOOLS
    private ProcessingResult<LxProgressSessionInt> faultOrNull(

    ) {
        Throwable throwable = this.THROWABLE;
        if (throwable != null)
            io.github.dp3510.core.fault.FaultPolicy.sneakyThrow(throwable);

        return this.FORCED_RESULT;
    }
}
