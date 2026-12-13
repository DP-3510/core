package io.github.dp3510.core.tools.progress;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.LxTerminalProgressControllerInt;
import io.github.dp3510.core.interfaces.LxTerminalProgressInt;
import io.github.dp3510.core.interfaces.LxTerminalProgressTaskInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class TerminalProgressRunner {

    // VARIABLES
    private final LxTerminalProgressControllerInt PROGRESS_CONTROLLER;

    // CONSTRUCTORS
    public TerminalProgressRunner(
        LxTerminalProgressControllerInt progressController
    ) {
        this.PROGRESS_CONTROLLER = progressController;
    }

    // VALIDATORS
    private boolean validateInputArgs(
        String progressName,
        long totalSteps,
        LxTerminalProgressTaskInt task
    ) {
        try {
            if (progressName == null || progressName.trim().isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [progressName] is null or empty.");
                return false;
            }

            if (containsUnsafeControlCharacters(progressName)) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [progressName] contains control characters.");
                return false;
            }

            if (totalSteps < 1) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [totalSteps] has an invalid value [" + totalSteps + "].");
                return false;
            }

            if (this.PROGRESS_CONTROLLER == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [progressController] is null.");
                return false;
            }

            if (task == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [task] is null.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating terminal progress runner input arguments.", e);
            return false;
        }
    }

    // IMPL
    public ProcessingResult<Boolean> processing(
        String progressName,
        long totalSteps,
        LxTerminalProgressTaskInt task
    ) {
        return processing(progressName, totalSteps, null, task);
    }

    public ProcessingResult<Boolean> processing(
        String progressName,
        long totalSteps,
        String progressDescription,
        LxTerminalProgressTaskInt task
    ) {
        try {
            if (!validateInputArgs(progressName, totalSteps, task))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            ProcessingResult<LxTerminalProgressInt> progressStartResult = PROGRESS_CONTROLLER.startStepProgress(progressName, totalSteps, progressDescription);
            if (!progressStartResult.getSuccess() || progressStartResult.getData() == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed, failed to start terminal progress.");

            LxTerminalProgressInt progress = progressStartResult.getData();
            ProcessingResult<Boolean> taskResult = null;
            boolean finalizationWasCompleted = false;

            try {
                taskResult = task.processing(progress);
            }
            catch (Exception e) {
                taskResult = ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing terminal progress task.", e);
            }
            finally {
                finalizationWasCompleted = finalizeProgress(progress, taskResult);
            }

            if (!finalizationWasCompleted)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed, failed to finalize terminal progress.");

            if (taskResult == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed because the terminal progress task returned no result.");

            return taskResult;
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while running terminal progress task.", e);
        }
    }

    // TOOLS
    private static boolean containsUnsafeControlCharacters(
        String text
    ) {
        if (text == null)
            return false;

        for (int i = 0; i < text.length(); i++) {
            char currentChar = text.charAt(i);
            if (currentChar < 32 || currentChar == 127)
                return true;
        }

        return false;
    }

    private boolean finalizeProgress(
        LxTerminalProgressInt progress,
        ProcessingResult<Boolean> taskResult
    ) {
        try {
            if (progress == null)
                return false;

            TerminalProgressState currentState = progress.fetchState();
            boolean interruptionWasRequested = Thread.currentThread().isInterrupted();
            if (currentState != null && currentState.getInterrupted())
                interruptionWasRequested = true;

            if (interruptionWasRequested)
                progress.completeInterrupted();
            else if (taskResult == null || !taskResult.getSuccess())
                progress.completeFailed();
            else
                progress.complete();

            TerminalProgressState finalState = progress.fetchState();
            return finalState != null && finalState.isFinal();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while finalizing terminal progress runner session.", e);
            return false;
        }
    }
}
