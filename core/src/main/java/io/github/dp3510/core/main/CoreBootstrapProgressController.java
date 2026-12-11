package io.github.dp3510.core.main;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.LxTerminalProgressContextualCompletionInt;
import io.github.dp3510.core.interfaces.LxTerminalProgressControllerInt;
import io.github.dp3510.core.interfaces.LxTerminalProgressInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.progress.TerminalProgressFinalMessageContext;
import io.github.dp3510.core.tools.progress.TerminalProgressState;

public class CoreBootstrapProgressController {

    // VARIABLES
    private static final String PROGRESS_NAME = "core-bootstrap";
    private static final long TOTAL_STEPS = 13;
    private static final long FULL_BOOTSTRAP_SKIPPED_STEPS = 6;
    private static final TerminalProgressFinalMessageContext FINAL_MESSAGE_CONTEXT = new TerminalProgressFinalMessageContext(
        "Core bootstrap progress completed.",
        "Core bootstrap progress was interrupted.",
        "Core bootstrap progress failed before completion."
    );

    private static final int COMPLETION_NORMAL = 1;
    private static final int COMPLETION_INTERRUPTED = 2;
    private static final int COMPLETION_FAILED = 3;

    private final Object PROGRESS_LOCK;
    private final LxTerminalProgressInt INJECTED_PROGRESS;

    private volatile LxTerminalProgressInt progress;
    private volatile boolean startWasAttempted;
    private volatile boolean completionWasFinalized;

    // CONSTRUCTORS
    public CoreBootstrapProgressController() {
        this(null);
    }

    public CoreBootstrapProgressController(
        LxTerminalProgressInt progress
    ) {
        this.PROGRESS_LOCK = new Object();
        this.INJECTED_PROGRESS = progress;

        this.progress = null;
        this.startWasAttempted = false;
        this.completionWasFinalized = false;
    }

    // IMPL
    public void start() {
        try {
            boolean shouldStart = false;

            synchronized (PROGRESS_LOCK) {
                if (!this.startWasAttempted) {
                    this.startWasAttempted = true;
                    shouldStart = true;
                }
            }

            if (!shouldStart)
                return;

            if (this.INJECTED_PROGRESS != null) {
                this.progress = this.INJECTED_PROGRESS;
                return;
            }

            ModuleManager.initTerminalProgressController();
            LxTerminalProgressControllerInt progressController = ModuleManager.getTerminalProgressController();

            if (progressController == null) {
                ProcessingResult.error(LogStatus.ERROR, "Cannot start core bootstrap progress because the TERMINAL_PROGRESS_CONTROLLER module is null.");
                return;
            }

            ProcessingResult<LxTerminalProgressInt> progressStartResult = progressController.startStepProgress(PROGRESS_NAME, TOTAL_STEPS);
            if (progressStartResult.getSuccess() && progressStartResult.getData() != null)
                this.progress = progressStartResult.getData();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while starting core bootstrap progress.", e);
        }
    }

    public void advance() {
        try {
            LxTerminalProgressInt progressSnapshot = this.progress;
            if (progressSnapshot == null)
                return;

            progressSnapshot.advanceStep();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while advancing core bootstrap progress.", e);
        }
    }

    public void skipFullBootstrapUnits() {
        try {
            LxTerminalProgressInt progressSnapshot = this.progress;
            if (progressSnapshot == null)
                return;

            progressSnapshot.advanceSkippedSteps(FULL_BOOTSTRAP_SKIPPED_STEPS);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while skipping full core bootstrap progress units.", e);
        }
    }

    public ProcessingResult<TerminalProgressState> completeNormally() {
        return completeProgress(COMPLETION_NORMAL);
    }

    public ProcessingResult<TerminalProgressState> completeInterrupted() {
        return completeProgress(COMPLETION_INTERRUPTED);
    }

    public ProcessingResult<TerminalProgressState> completeFailed() {
        return completeProgress(COMPLETION_FAILED);
    }

    // TOOLS
    private ProcessingResult<TerminalProgressState> completeProgress(
        int completionMode
    ) {
        try {
            LxTerminalProgressInt progressSnapshot;
            boolean shouldFinalize = false;

            synchronized (PROGRESS_LOCK) {
                progressSnapshot = this.progress;

                if (progressSnapshot != null && !this.completionWasFinalized) {
                    this.completionWasFinalized = true;
                    shouldFinalize = true;
                }
            }

            if (progressSnapshot == null)
                return ProcessingResult.success(LogStatus.INFO, "Core bootstrap progress is not active.", null);

            if (!shouldFinalize)
                return ProcessingResult.error(LogStatus.WARNING, "Core bootstrap progress is already final.", progressSnapshot.fetchState());

            if (progressSnapshot instanceof LxTerminalProgressContextualCompletionInt) {
                LxTerminalProgressContextualCompletionInt contextualCompletion = (LxTerminalProgressContextualCompletionInt) progressSnapshot;

                if (completionMode == COMPLETION_INTERRUPTED)
                    return contextualCompletion.completeInterrupted(FINAL_MESSAGE_CONTEXT);

                if (completionMode == COMPLETION_FAILED)
                    return contextualCompletion.completeFailed(FINAL_MESSAGE_CONTEXT);

                return contextualCompletion.complete(FINAL_MESSAGE_CONTEXT);
            }

            if (completionMode == COMPLETION_INTERRUPTED)
                return progressSnapshot.completeInterrupted();

            if (completionMode == COMPLETION_FAILED)
                return progressSnapshot.completeFailed();

            return progressSnapshot.complete();
        }
        catch (Exception e) {
            // the finalization flag must not stay optimistically set when the
            // completion call itself failed, so a later completion can be retried
            this.completionWasFinalized = false;
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while finalizing core bootstrap progress.", e);
        }
    }
}
