package io.github.dp3510.core.tools.progress;
// java
import java.math.BigDecimal;
import java.math.RoundingMode;
// mvn
// own
import io.github.dp3510.core.interfaces.LxTerminalProgressContextualCompletionInt;
import io.github.dp3510.core.interfaces.LxTerminalProgressInt;
import io.github.dp3510.core.interfaces.LxTerminalProgressRendererInt;
import io.github.dp3510.core.terminal.tools.AnsiText;
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.tools.debugging.LogOutput;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class TerminalProgress implements LxTerminalProgressInt, LxTerminalProgressContextualCompletionInt {

    // VARIABLES
    private static final int COMPLETION_NORMAL = 1;
    private static final int COMPLETION_INTERRUPTED = 2;
    private static final int COMPLETION_FAILED = 3;
    private static final long BLINK_PERIOD_MILLIS = 500;

    private final Object STATE_LOCK;
    private final Object RENDER_LOCK;

    private final String PROGRESS_ID;
    private final String PROGRESS_NAME;
    private final TerminalProgressMode MODE;
    private final long TOTAL_STEPS;
    private final LxTerminalProgressRendererInt RENDERER;
    private final TerminalProgressLineBuilder LINE_BUILDER;
    private final long STARTED_AT_NANOS;
    private final String PROGRESS_DESCRIPTION;

    private volatile TerminalProgressState state;

    private boolean renderOperationActive;
    private long renderDriverEpoch;
    private TerminalFooterLine pendingFooterLine;
    private TerminalProgressState pendingRenderState;
    private boolean pendingRenderFinal;
    private String lastRenderedColoredText;
    private boolean finalRenderCommitted;
    private ProcessingResult<Boolean> finalRenderResult;

    // the frontier cell blink phase: toggled by the daemon blink driver while
    // the bar is live and read by every live frame build
    private volatile boolean frontierCellFilled;
    private boolean blinkDriverStarted;

    // the caption row is static for the whole session: it is rendered once
    // before the first live frame and cleared on every final path
    private boolean captionHandled;

    // CONSTRUCTORS
    TerminalProgress(
        String progressId,
        String progressName,
        TerminalProgressMode mode,
        long totalSteps,
        LxTerminalProgressRendererInt renderer,
        TerminalProgressLineBuilder lineBuilder,
        String progressDescription
    ) {
        this.STATE_LOCK = new Object();
        this.RENDER_LOCK = new Object();

        this.PROGRESS_ID = progressId;
        this.PROGRESS_NAME = progressName;
        this.MODE = mode;
        this.TOTAL_STEPS = mode == TerminalProgressMode.STEPS ? totalSteps : 0;
        this.RENDERER = renderer == null ? new SimpleTerminalProgressRenderer(TerminalProgressLineBuilder.DEFAULT_TERMINAL_WIDTH) : renderer;
        this.LINE_BUILDER = lineBuilder == null ? new TerminalProgressLineBuilder() : lineBuilder;
        this.STARTED_AT_NANOS = System.nanoTime();
        this.PROGRESS_DESCRIPTION = normalizeProgressDescription(progressDescription);

        this.state = new TerminalProgressState(progressId, progressName, mode, 0, 0, 0, this.TOTAL_STEPS, TerminalProgressStatus.RUNNING, false, 0, this.STARTED_AT_NANOS, this.PROGRESS_DESCRIPTION, -1, 0, this.STARTED_AT_NANOS);

        this.renderOperationActive = false;
        this.renderDriverEpoch = 0;
        this.pendingFooterLine = null;
        this.pendingRenderState = null;
        this.pendingRenderFinal = false;
        this.lastRenderedColoredText = null;
        this.finalRenderCommitted = false;
        this.finalRenderResult = null;
        this.captionHandled = false;
        this.frontierCellFilled = false;
        this.blinkDriverStarted = false;
    }

    // GETTERS
    @Override
    public TerminalProgressState fetchState() { return this.state; }

    // VALIDATORS
    private boolean validatePercentInputArgs(
        int percent
    ) {
        try {
            if (percent < 0 || percent > 100) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [percent] has an invalid value [" + percent + "].");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating terminal progress percent input arguments.", e);
            return false;
        }
    }

    private boolean validateCompletedStepsInputArgs(
        long completedSteps
    ) {
        try {
            if (completedSteps < 0) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [completedSteps] has an invalid value [" + completedSteps + "].");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating terminal progress completed-steps input arguments.", e);
            return false;
        }
    }

    private boolean validateStepsInputArgs(
        long steps
    ) {
        try {
            if (steps < 1) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [steps] has an invalid value [" + steps + "].");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating terminal progress steps input arguments.", e);
            return false;
        }
    }

    // IMPL
    @Override
    public ProcessingResult<TerminalProgressState> updatePercent(
        int percent
    ) {
        try {
            if (!validatePercentInputArgs(percent))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            TerminalProgressState currentState = null;
            TerminalProgressState nextState = null;
            boolean alreadyFinal = false;
            boolean wrongMode = false;

            synchronized (STATE_LOCK) {
                currentState = this.state;

                if (currentState.isFinal())
                    alreadyFinal = true;
                else if (this.MODE != TerminalProgressMode.PERCENT)
                    wrongMode = true;
                else {
                    nextState = buildNextState(currentState, percent, 0, 0, currentState.getInterrupted(), TerminalProgressStatus.RUNNING, currentState.getUpdateSequence() + 1);
                    this.state = nextState;
                }
            }

            if (alreadyFinal)
                return ProcessingResult.error(LogStatus.WARNING, "Terminal progress [" + this.PROGRESS_NAME + "] is already final.", currentState);

            if (wrongMode)
                return ProcessingResult.error(LogStatus.ERROR, "Terminal progress [" + this.PROGRESS_NAME + "] does not use PERCENT mode.", currentState);

            renderAcceptedState(nextState, false);
            return ProcessingResult.success(LogStatus.INFO, "Terminal progress [" + this.PROGRESS_NAME + "] percent was updated.", nextState);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while updating terminal progress percent.", e);
        }
    }

    @Override
    public ProcessingResult<TerminalProgressState> updateSteps(
        long completedSteps
    ) {
        try {
            if (!validateCompletedStepsInputArgs(completedSteps))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            TerminalProgressState currentState = null;
            TerminalProgressState nextState = null;
            boolean alreadyFinal = false;
            boolean wrongMode = false;
            boolean outOfRange = false;

            synchronized (STATE_LOCK) {
                currentState = this.state;

                if (currentState.isFinal())
                    alreadyFinal = true;
                else if (this.MODE != TerminalProgressMode.STEPS)
                    wrongMode = true;
                else if (completedSteps > this.TOTAL_STEPS - currentState.getSkippedSteps())
                    outOfRange = true;
                else {
                    int nextPercent = calculateStepPercent(completedSteps, currentState.getSkippedSteps(), this.TOTAL_STEPS);
                    nextState = buildNextState(currentState, nextPercent, completedSteps, currentState.getSkippedSteps(), currentState.getInterrupted(), TerminalProgressStatus.RUNNING, currentState.getUpdateSequence() + 1);
                    this.state = nextState;
                }
            }

            if (alreadyFinal)
                return ProcessingResult.error(LogStatus.WARNING, "Terminal progress [" + this.PROGRESS_NAME + "] is already final.", currentState);

            if (wrongMode)
                return ProcessingResult.error(LogStatus.ERROR, "Terminal progress [" + this.PROGRESS_NAME + "] does not use STEPS mode.", currentState);

            if (outOfRange)
                return ProcessingResult.error(LogStatus.ERROR, "Variable [completedSteps] exceeds the remaining terminal progress step range.", currentState);

            renderAcceptedState(nextState, false);
            return ProcessingResult.success(LogStatus.INFO, "Terminal progress [" + this.PROGRESS_NAME + "] steps were updated.", nextState);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while updating terminal progress steps.", e);
        }
    }

    @Override
    public ProcessingResult<TerminalProgressState> advanceStep() {
        return advanceSteps(1);
    }

    @Override
    public ProcessingResult<TerminalProgressState> advanceSteps(
        long steps
    ) {
        try {
            if (!validateStepsInputArgs(steps))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            TerminalProgressState currentState = null;
            TerminalProgressState nextState = null;
            boolean alreadyFinal = false;
            boolean wrongMode = false;
            boolean outOfRange = false;

            synchronized (STATE_LOCK) {
                currentState = this.state;

                if (currentState.isFinal())
                    alreadyFinal = true;
                else if (this.MODE != TerminalProgressMode.STEPS)
                    wrongMode = true;
                else if (steps > this.TOTAL_STEPS - currentState.getCompletedSteps() - currentState.getSkippedSteps())
                    outOfRange = true;
                else {
                    long nextCompletedSteps = currentState.getCompletedSteps() + steps;
                    int nextPercent = calculateStepPercent(nextCompletedSteps, currentState.getSkippedSteps(), this.TOTAL_STEPS);
                    nextState = buildNextState(currentState, nextPercent, nextCompletedSteps, currentState.getSkippedSteps(), currentState.getInterrupted(), TerminalProgressStatus.RUNNING, currentState.getUpdateSequence() + 1);
                    this.state = nextState;
                }
            }

            if (alreadyFinal)
                return ProcessingResult.error(LogStatus.WARNING, "Terminal progress [" + this.PROGRESS_NAME + "] is already final.", currentState);

            if (wrongMode)
                return ProcessingResult.error(LogStatus.ERROR, "Terminal progress [" + this.PROGRESS_NAME + "] does not use STEPS mode.", currentState);

            if (outOfRange)
                return ProcessingResult.error(LogStatus.ERROR, "Variable [steps] exceeds the remaining terminal progress step range.", currentState);

            renderAcceptedState(nextState, false);
            return ProcessingResult.success(LogStatus.INFO, "Terminal progress [" + this.PROGRESS_NAME + "] steps were advanced.", nextState);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while advancing terminal progress steps.", e);
        }
    }

    @Override
    public ProcessingResult<TerminalProgressState> advanceSkippedSteps(
        long steps
    ) {
        try {
            if (!validateStepsInputArgs(steps))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            TerminalProgressState currentState = null;
            TerminalProgressState nextState = null;
            boolean alreadyFinal = false;
            boolean wrongMode = false;
            boolean outOfRange = false;

            synchronized (STATE_LOCK) {
                currentState = this.state;

                if (currentState.isFinal())
                    alreadyFinal = true;
                else if (this.MODE != TerminalProgressMode.STEPS)
                    wrongMode = true;
                else if (steps > this.TOTAL_STEPS - currentState.getCompletedSteps() - currentState.getSkippedSteps())
                    outOfRange = true;
                else {
                    long nextSkippedSteps = currentState.getSkippedSteps() + steps;
                    int nextPercent = calculateStepPercent(currentState.getCompletedSteps(), nextSkippedSteps, this.TOTAL_STEPS);
                    nextState = buildNextState(currentState, nextPercent, currentState.getCompletedSteps(), nextSkippedSteps, currentState.getInterrupted(), TerminalProgressStatus.RUNNING, currentState.getUpdateSequence() + 1);
                    this.state = nextState;
                }
            }

            if (alreadyFinal)
                return ProcessingResult.error(LogStatus.WARNING, "Terminal progress [" + this.PROGRESS_NAME + "] is already final.", currentState);

            if (wrongMode)
                return ProcessingResult.error(LogStatus.ERROR, "Terminal progress [" + this.PROGRESS_NAME + "] does not use STEPS mode.", currentState);

            if (outOfRange)
                return ProcessingResult.error(LogStatus.ERROR, "Variable [skipped steps] exceeds the remaining terminal progress step range.", currentState);

            renderAcceptedState(nextState, false);
            return ProcessingResult.success(LogStatus.INFO, "Terminal progress [" + this.PROGRESS_NAME + "] skipped steps were advanced.", nextState);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while advancing terminal progress skipped steps.", e);
        }
    }

    @Override
    public ProcessingResult<TerminalProgressState> markInterrupted() {
        try {
            TerminalProgressState currentState = null;
            TerminalProgressState nextState = null;
            boolean alreadyFinal = false;
            boolean alreadyInterrupted = false;

            synchronized (STATE_LOCK) {
                currentState = this.state;

                if (currentState.isFinal())
                    alreadyFinal = true;
                else if (currentState.getInterrupted())
                    alreadyInterrupted = true;
                else {
                    nextState = buildNextState(currentState, currentState.getPercent(), currentState.getCompletedSteps(), currentState.getSkippedSteps(), true, TerminalProgressStatus.RUNNING, currentState.getUpdateSequence() + 1);
                    this.state = nextState;
                }
            }

            if (alreadyFinal)
                return ProcessingResult.error(LogStatus.WARNING, "Terminal progress [" + this.PROGRESS_NAME + "] is already final.", currentState);

            if (alreadyInterrupted)
                return ProcessingResult.success(LogStatus.INFO, "Terminal progress [" + this.PROGRESS_NAME + "] interruption is already marked.", currentState);

            renderAcceptedState(nextState, false);
            return ProcessingResult.success(LogStatus.INFO, "Terminal progress [" + this.PROGRESS_NAME + "] interruption was marked.", nextState);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while marking terminal progress interruption.", e);
        }
    }

    @Override
    public ProcessingResult<TerminalProgressState> complete() {
        return completeWithMode(COMPLETION_NORMAL, null);
    }

    @Override
    public ProcessingResult<TerminalProgressState> complete(
        TerminalProgressFinalMessageContext finalMessageContext
    ) {
        return completeWithMode(COMPLETION_NORMAL, finalMessageContext);
    }

    @Override
    public ProcessingResult<TerminalProgressState> completeInterrupted() {
        return completeWithMode(COMPLETION_INTERRUPTED, null);
    }

    @Override
    public ProcessingResult<TerminalProgressState> completeInterrupted(
        TerminalProgressFinalMessageContext finalMessageContext
    ) {
        return completeWithMode(COMPLETION_INTERRUPTED, finalMessageContext);
    }

    @Override
    public ProcessingResult<TerminalProgressState> completeFailed() {
        return completeWithMode(COMPLETION_FAILED, null);
    }

    @Override
    public ProcessingResult<TerminalProgressState> completeFailed(
        TerminalProgressFinalMessageContext finalMessageContext
    ) {
        return completeWithMode(COMPLETION_FAILED, finalMessageContext);
    }

    // IMPL INTERNAL
    ProcessingResult<TerminalProgressState> renderInitial() {
        try {
            TerminalProgressState initialState = this.state;
            renderAcceptedState(initialState, false);

            // the blink driver starts with the first live frame; a failure to
            // start it is non-fatal because the bar still renders without blink
            startBlinkDriver();

            return ProcessingResult.success(LogStatus.INFO, "Terminal progress [" + this.PROGRESS_NAME + "] initial frame was processed.", initialState);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while rendering initial terminal progress frame.", e);
        }
    }

    // TOOLS
    private ProcessingResult<TerminalProgressState> completeWithMode(
        int completionMode,
        TerminalProgressFinalMessageContext finalMessageContext
    ) {
        try {
            TerminalProgressState currentState = null;
            TerminalProgressState finalState = null;
            boolean alreadyFinal = false;

            synchronized (STATE_LOCK) {
                currentState = this.state;

                if (currentState.isFinal())
                    alreadyFinal = true;
                else {
                    boolean finalInterrupted = currentState.getInterrupted() || completionMode == COMPLETION_INTERRUPTED;
                    TerminalProgressStatus finalStatus;
                    int finalPercent = currentState.getPercent();
                    long finalCompletedSteps = currentState.getCompletedSteps();
                    long finalSkippedSteps = currentState.getSkippedSteps();

                    if (!finalInterrupted && completionMode == COMPLETION_NORMAL) {
                        finalStatus = TerminalProgressStatus.COMPLETED;
                        finalPercent = 100;

                        if (this.MODE == TerminalProgressMode.STEPS)
                            finalCompletedSteps = this.TOTAL_STEPS - finalSkippedSteps;
                    }
                    else if (finalInterrupted) {
                        finalStatus = TerminalProgressStatus.INTERRUPTED;
                    }
                    else {
                        finalStatus = TerminalProgressStatus.FAILED;
                    }

                    finalState = buildNextState(currentState, finalPercent, finalCompletedSteps, finalSkippedSteps, finalInterrupted, finalStatus, currentState.getUpdateSequence() + 1);
                    this.state = finalState;
                }
            }

            if (alreadyFinal)
                return ProcessingResult.error(LogStatus.WARNING, "Terminal progress [" + this.PROGRESS_NAME + "] is already final.", currentState);

            // the live frame must be deactivated before the final result is built;
            // fall back to the default-width line and finally to a lease-releasing
            // commit without a line so the console footer can never stay owned
            TerminalFooterLine commitFooterLine = null;
            ProcessingResult<TerminalFooterLine> footerLineResult = buildFooterLine(finalState, true);

            if (footerLineResult.getSuccess() && footerLineResult.getData() != null)
                commitFooterLine = footerLineResult.getData();
            else {
                TerminalFooterLine fallbackMessageLine = fetchFinalMessageLine(finalState, footerLineResult);
                if (fallbackMessageLine != null)
                    commitFooterLine = fallbackMessageLine;
            }

            if (commitFooterLine != null)
                renderState(finalState, true, commitFooterLine);
            else
                deactivateLiveFrameSafely();

            // every final path clears the caption row; renderers that already
            // released it inside commitFinal treat the repeat release as a no-op
            clearCaptionSafely();

            TerminalFooterLine finalMessageLine = fetchFinalMessageLine(finalState, footerLineResult);
            String finalColoredLine = finalMessageLine == null ? buildEmergencyFinalLine(finalState) : finalMessageLine.getColoredText();

            System.out.println(finalColoredLine);
            LogOutput.print(finalColoredLine, false, null, false);

            String finalComment = buildFinalComment(finalState, finalMessageContext);
            String finalBarMessage = buildFinalBarMessage(finalState);

            if (finalState.getStatus() == TerminalProgressStatus.COMPLETED) {
                ProcessingResult.success(LogStatus.MESSAGE, finalComment, finalState);

                return ProcessingResult.success(LogStatus.MESSAGE, finalBarMessage, finalState);
            }

            if (finalState.getStatus() == TerminalProgressStatus.INTERRUPTED) {
                ProcessingResult.error(LogStatus.WARNING, finalComment, finalState);

                return ProcessingResult.error(LogStatus.WARNING, finalBarMessage, finalState);
            }

            ProcessingResult.error(LogStatus.ERROR, finalComment, finalState);

            return ProcessingResult.error(LogStatus.ERROR, finalBarMessage, finalState);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while finalizing terminal progress.", e);
        }
    }

    private void renderAcceptedState(
        TerminalProgressState stateToRender,
        boolean finalFrame
    ) {
        ProcessingResult<TerminalFooterLine> footerLineResult = buildFooterLine(stateToRender, finalFrame);
        if (!footerLineResult.getSuccess())
            return;

        renderState(stateToRender, finalFrame, footerLineResult.getData());
    }

    private ProcessingResult<TerminalFooterLine> buildFooterLine(
        TerminalProgressState stateToBuild,
        boolean finalFrame
    ) {
        try {
            int terminalWidth = this.RENDERER.fetchTerminalWidth();

            // final frames are one-shot scrollback prints, so the frontier cell
            // is pinned to '#' there; live frames follow the blink phase
            boolean frontierCellFilled = finalFrame || this.frontierCellFilled;

            return LINE_BUILDER.processing(stateToBuild, terminalWidth, frontierCellFilled);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building terminal progress footer line.", e);
        }
    }

    private ProcessingResult<Boolean> startBlinkDriver() {
        try {
            synchronized (STATE_LOCK) {
                if (this.blinkDriverStarted)
                    return ProcessingResult.success(LogStatus.INFO, "Terminal progress blink driver was already started.", false);

                this.blinkDriverStarted = true;
            }

            Thread blinkThread = new Thread(new Runnable() {
                @Override
                public void run() {
                    driveBlinkLoop();
                }
            });
            blinkThread.setName("terminal-progress-blink-" + this.PROGRESS_ID);
            blinkThread.setDaemon(true);
            blinkThread.start();

            return ProcessingResult.success(LogStatus.INFO, "Terminal progress blink driver was started.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while starting the terminal progress blink driver.", e);
        }
    }

    private void driveBlinkLoop() {
        try {
            while (true) {
                try {
                    Thread.sleep(BLINK_PERIOD_MILLIS);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }

                TerminalProgressState currentState = this.state;

                if (currentState == null || currentState.isFinal())
                    break;

                if (this.RENDERER == null || !this.RENDERER.isLive())
                    break;

                // a busy render pipeline owns the next frame; the blink tick is
                // skipped instead of queueing behind in-flight renders
                synchronized (RENDER_LOCK) {
                    if (this.renderOperationActive || this.pendingFooterLine != null)
                        continue;
                }

                // a full bar has no frontier cell, so there is nothing to blink
                if (!hasFrontierCell(currentState))
                    continue;

                this.frontierCellFilled = !this.frontierCellFilled;
                renderAcceptedState(currentState, false);
            }
        }
        catch (Throwable t) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while driving the terminal progress blink loop.", t);
        }
    }

    private boolean hasFrontierCell(
        TerminalProgressState stateToCheck
    ) {
        try {
            if (stateToCheck == null)
                return false;

            // percentValue < 100 is equivalent to filledCells < barWidth, the
            // only condition under which the frontier cell exists
            BigDecimal percentValue = TerminalProgressLineBuilder.resolvePercentValue(stateToCheck);
            return percentValue.compareTo(BigDecimal.valueOf(100)) < 0;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while checking the terminal progress frontier cell.", e);
            return false;
        }
    }


    private String buildFinalComment(
        TerminalProgressState finalState,
        TerminalProgressFinalMessageContext finalMessageContext
    ) {
        String messagePrefix = null;

        if (finalMessageContext != null) {
            if (finalState.getStatus() == TerminalProgressStatus.COMPLETED)
                messagePrefix = finalMessageContext.getCompletedMessagePrefix();

            if (finalState.getStatus() == TerminalProgressStatus.INTERRUPTED)
                messagePrefix = finalMessageContext.getInterruptedMessagePrefix();

            if (finalState.getStatus() == TerminalProgressStatus.FAILED)
                messagePrefix = finalMessageContext.getFailedMessagePrefix();
        }

        if (messagePrefix != null && !messagePrefix.trim().isEmpty()) {
            if (!containsUnsafeControlCharacters(messagePrefix))
                return messagePrefix;

            ProcessingResult.error(LogStatus.WARNING, "Terminal progress [" + this.PROGRESS_NAME + "] final message prefix was rejected because it contains control characters.");
        }

        String safeProgressName = this.PROGRESS_NAME;
        if (safeProgressName == null || containsUnsafeControlCharacters(safeProgressName))
            safeProgressName = this.PROGRESS_ID;

        if (safeProgressName == null || containsUnsafeControlCharacters(safeProgressName))
            safeProgressName = "progress";

        String safeProgressDescription = this.PROGRESS_DESCRIPTION;
        if (safeProgressDescription == null || containsUnsafeControlCharacters(safeProgressDescription))
            safeProgressDescription = null;

        String elapsedDurationText = buildElapsedDurationText();

        StringBuilder finalCommentBuilder = new StringBuilder();
        finalCommentBuilder.append("Terminal progress [").append(safeProgressName).append("]");

        if (safeProgressDescription != null)
            finalCommentBuilder.append(" [").append(safeProgressDescription).append("]");

        if (finalState.getStatus() == TerminalProgressStatus.COMPLETED) {
            finalCommentBuilder.append(" completed");

            if (elapsedDurationText != null)
                finalCommentBuilder.append(" in ").append(elapsedDurationText);

            return finalCommentBuilder.append(".").toString();
        }

        if (finalState.getStatus() == TerminalProgressStatus.INTERRUPTED) {
            finalCommentBuilder.append(" interrupted");

            if (elapsedDurationText != null)
                finalCommentBuilder.append(" after ").append(elapsedDurationText);

            return finalCommentBuilder.append(".").toString();
        }

        finalCommentBuilder.append(" failed");

        if (elapsedDurationText != null)
            finalCommentBuilder.append(" after ").append(elapsedDurationText);

        return finalCommentBuilder.append(".").toString();
    }

    private String buildElapsedDurationText() {
        try {
            long elapsedNanos = System.nanoTime() - this.STARTED_AT_NANOS;
            if (elapsedNanos <= 0)
                return null;

            long elapsedSeconds = elapsedNanos / 1000000000L;
            return TerminalProgressLineBuilder.formatEtaDuration(elapsedSeconds);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building terminal progress elapsed duration text.", e);
            return null;
        }
    }

    private static String normalizeProgressDescription(
        String progressDescription
    ) {
        try {
            if (progressDescription == null)
                return null;

            String trimmedProgressDescription = progressDescription.trim();
            if (trimmedProgressDescription.isEmpty())
                return null;

            return trimmedProgressDescription;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while normalizing terminal progress description.", e);
            return null;
        }
    }

    private String buildFinalBarMessage(
        TerminalProgressState finalState
    ) {
        return "Final state: completed [" + finalState.getCompletedSteps() + "], skipped [" + finalState.getSkippedSteps() + "], total [" + finalState.getTotalSteps() + "].";
    }

    private TerminalFooterLine fetchFinalMessageLine(
        TerminalProgressState finalState,
        ProcessingResult<TerminalFooterLine> footerLineResult
    ) {
        if (footerLineResult != null && footerLineResult.getSuccess() && footerLineResult.getData() != null)
            return footerLineResult.getData();

        try {
            ProcessingResult<TerminalFooterLine> fallbackLineResult = LINE_BUILDER.processing(finalState, TerminalProgressLineBuilder.DEFAULT_TERMINAL_WIDTH, true);
            if (fallbackLineResult != null && fallbackLineResult.getSuccess())
                return fallbackLineResult.getData();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the fallback terminal progress line.", e);
        }

        return null;
    }

    private ProcessingResult<Boolean> renderState(
        TerminalProgressState stateToRender,
        boolean finalFrame,
        TerminalFooterLine footerLine
    ) {
        try {
            boolean shouldDriveRenderLoop = false;
            long renderEpochSnapshot = -1;
            boolean frameWasSkipped = false;
            String skipMessage = "Terminal progress frame was not rendered.";

            synchronized (RENDER_LOCK) {
                if (!finalFrame) {
                    if (stateToRender.getUpdateSequence() < this.state.getUpdateSequence()) {
                        frameWasSkipped = true;
                        skipMessage = "Terminal progress frame was skipped because a newer state exists.";
                    }
                    else if (this.pendingFooterLine == null && this.lastRenderedColoredText != null && this.lastRenderedColoredText.equals(footerLine.getColoredText())) {
                        frameWasSkipped = true;
                        skipMessage = "Terminal progress frame was skipped because its content did not change.";
                    }
                }

                if (!frameWasSkipped) {
                    if (finalFrame) {
                        this.pendingFooterLine = footerLine;
                        this.pendingRenderState = stateToRender;
                        this.pendingRenderFinal = true;
                    }
                    else if (!this.pendingRenderFinal) {
                        this.pendingFooterLine = footerLine;
                        this.pendingRenderState = stateToRender;
                        this.pendingRenderFinal = false;
                    }

                    if (!this.renderOperationActive) {
                        this.renderOperationActive = true;
                        this.renderDriverEpoch++;
                        renderEpochSnapshot = this.renderDriverEpoch;
                        shouldDriveRenderLoop = true;
                    }
                }
            }

            if (frameWasSkipped)
                return ProcessingResult.success(LogStatus.INFO, skipMessage, false);

            if (!shouldDriveRenderLoop) {
                if (finalFrame) {
                    boolean finalCommitCompleted = awaitFinalRenderCommit();
                    if (!finalCommitCompleted)
                        return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed because the final terminal progress render commit did not complete.");

                    synchronized (RENDER_LOCK) {
                        if (this.finalRenderResult != null)
                            return this.finalRenderResult;
                    }

                    return ProcessingResult.success(LogStatus.INFO, "Final terminal progress frame was committed.", true);
                }

                return ProcessingResult.success(LogStatus.INFO, "Terminal progress frame was queued.", false);
            }

            return driveRenderLoop(renderEpochSnapshot);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing terminal progress frame rendering.", e);
        }
    }

    private ProcessingResult<Boolean> driveRenderLoop(
        long renderEpochSnapshot
    ) {
        ProcessingResult<Boolean> lastRenderResult = null;

        try {
            while (true) {
                TerminalFooterLine footerLineToRender = null;
                TerminalProgressState stateToRender = null;
                boolean finalFrameToRender = false;
                boolean frameShouldRender = true;

                synchronized (RENDER_LOCK) {
                    if (this.pendingFooterLine == null) {
                        this.renderOperationActive = false;
                        RENDER_LOCK.notifyAll();
                        break;
                    }

                    footerLineToRender = this.pendingFooterLine;
                    stateToRender = this.pendingRenderState;
                    finalFrameToRender = this.pendingRenderFinal;

                    this.pendingFooterLine = null;
                    this.pendingRenderState = null;
                    this.pendingRenderFinal = false;

                    if (!finalFrameToRender) {
                        if (stateToRender.getUpdateSequence() < this.state.getUpdateSequence())
                            frameShouldRender = false;
                        else if (this.lastRenderedColoredText != null && this.lastRenderedColoredText.equals(footerLineToRender.getColoredText()))
                            frameShouldRender = false;
                    }
                }

                if (!frameShouldRender)
                    continue;

                ProcessingResult<Boolean> renderResult = invokeRenderer(finalFrameToRender, footerLineToRender);

                synchronized (RENDER_LOCK) {
                    if (finalFrameToRender) {
                        this.finalRenderCommitted = true;
                        this.finalRenderResult = renderResult;
                        RENDER_LOCK.notifyAll();
                    }
                    else if (renderResult.getSuccess()) {
                        this.lastRenderedColoredText = footerLineToRender.getColoredText();
                    }
                }

                lastRenderResult = renderResult;
            }
        }
        finally {
            // the render operation must always be released and a stranded final frame must
            // still be committed so waiting finalizers keep their commit ordering guarantee
            TerminalFooterLine strandedFinalLine = null;

            synchronized (RENDER_LOCK) {
                if (!this.finalRenderCommitted && this.pendingRenderFinal && this.pendingFooterLine != null) {
                    strandedFinalLine = this.pendingFooterLine;
                    this.pendingFooterLine = null;
                    this.pendingRenderState = null;
                    this.pendingRenderFinal = false;
                }

                // a newer driver may already own the render operation; only the
                // current epoch may release it
                if (this.renderDriverEpoch == renderEpochSnapshot)
                    this.renderOperationActive = false;

                RENDER_LOCK.notifyAll();
            }

            if (strandedFinalLine != null) {
                ProcessingResult<Boolean> strandedRenderResult = invokeRenderer(true, strandedFinalLine);

                synchronized (RENDER_LOCK) {
                    this.finalRenderCommitted = true;
                    this.finalRenderResult = strandedRenderResult;
                    RENDER_LOCK.notifyAll();
                }
            }
        }

        if (lastRenderResult != null)
            return lastRenderResult;

        return ProcessingResult.success(LogStatus.INFO, "No terminal progress frame required rendering.", false);
    }

    private ProcessingResult<Boolean> invokeRenderer(
        boolean finalFrame,
        TerminalFooterLine footerLine
    ) {
        try {
            if (this.RENDERER == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot render terminal progress frame because the renderer is null.");

            ProcessingResult<Boolean> renderResult;
            if (finalFrame)
                renderResult = this.RENDERER.commitFinal(footerLine);
            else {
                // the caption row is rendered once, just before the first live
                // frame; a caption failure never blocks the progress bar itself
                renderCaptionOnce();
                renderResult = this.RENDERER.render(footerLine);
            }

            if (renderResult == null)
                return ProcessingResult.error(LogStatus.ERROR, "Terminal progress renderer returned no result.");

            return renderResult;
        }
        catch (Throwable t) {
            if (t instanceof InterruptedException)
                Thread.currentThread().interrupt();

            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while writing terminal progress frame.", t);
        }
    }

    private ProcessingResult<Boolean> renderCaptionOnce() {
        try {
            TerminalFooterLine captionLineToRender = null;
            boolean captionWasHandled = false;

            synchronized (RENDER_LOCK) {
                if (this.captionHandled)
                    captionWasHandled = true;
                else {
                    // the flag is set before the renderer call so concurrent
                    // frame drivers can never emit the caption twice
                    this.captionHandled = true;
                    captionLineToRender = buildCaptionLine();
                }
            }

            if (captionWasHandled)
                return ProcessingResult.success(LogStatus.INFO, "Terminal progress caption was already handled.", false);

            if (captionLineToRender == null)
                return ProcessingResult.success(LogStatus.INFO, "Terminal progress has no caption line.", false);

            if (this.RENDERER == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot render terminal progress caption because the renderer is null.");

            return this.RENDERER.renderCaption(captionLineToRender);
        }
        catch (Throwable t) {
            if (t instanceof InterruptedException)
                Thread.currentThread().interrupt();

            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while rendering terminal progress caption.", t);
        }
    }

    private TerminalFooterLine buildCaptionLine() {
        try {
            // the caption is only shown while the session is live; final frames
            // never reach this builder because they skip the caption render path
            if (this.PROGRESS_DESCRIPTION == null)
                return null;

            if (this.RENDERER == null)
                return null;

            int terminalWidth = this.RENDERER.fetchTerminalWidth();
            if (terminalWidth < 1)
                terminalWidth = TerminalProgressLineBuilder.DEFAULT_TERMINAL_WIDTH;

            String captionText = this.PROGRESS_DESCRIPTION;

            // the caption occupies a single terminal row: an overlong description
            // is hard-truncated instead of wrapping into the progress bar row
            if (captionText.length() > terminalWidth) {
                captionText = captionText.substring(0, terminalWidth);

                // never leave a dangling high surrogate at the truncation edge
                if (captionText.length() > 0) {
                    char lastCaptionChar = captionText.charAt(captionText.length() - 1);
                    if (Character.isHighSurrogate(lastCaptionChar))
                        captionText = captionText.substring(0, captionText.length() - 1);
                }
            }

            if (captionText.isEmpty() || containsUnsafeControlCharacters(captionText))
                return null;

            return new TerminalFooterLine(captionText, captionText, captionText.length(), terminalWidth);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building terminal progress caption line.", e);
            return null;
        }
    }

    private void clearCaptionSafely() {
        try {
            if (this.RENDERER != null)
                this.RENDERER.clearCaption();
        }
        catch (Throwable t) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while clearing the terminal progress caption.", t);
        }
    }

    private void deactivateLiveFrameSafely() {
        try {
            if (this.RENDERER != null)
                this.RENDERER.commitFinal(null);
        }
        catch (Throwable t) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while deactivating the terminal progress live frame.", t);
        }
    }

    private boolean awaitFinalRenderCommit() {
        boolean waitWasInterrupted = false;

        synchronized (RENDER_LOCK) {
            while (!this.finalRenderCommitted) {
                try {
                    RENDER_LOCK.wait();
                }
                catch (InterruptedException e) {
                    // keep waiting so the final result is never emitted before the
                    // live frame deactivation commits; the interrupt is restored after
                    waitWasInterrupted = true;
                }
            }
        }

        if (waitWasInterrupted)
            Thread.currentThread().interrupt();

        return this.finalRenderCommitted;
    }

    private TerminalProgressState buildNextState(
        TerminalProgressState currentState,
        int percent,
        long completedSteps,
        long skippedSteps,
        boolean interrupted,
        TerminalProgressStatus status,
        long updateSequence
    ) {
        long updatedAtNanos = System.nanoTime();
        double previousPercent = TerminalProgressLineBuilder.resolvePercentValue(currentState).doubleValue();
        long previousUpdateNanos = currentState.getUpdatedAtNanos();

        return new TerminalProgressState(this.PROGRESS_ID, this.PROGRESS_NAME, this.MODE, percent, completedSteps, skippedSteps, this.TOTAL_STEPS, status, interrupted, updateSequence, this.STARTED_AT_NANOS, this.PROGRESS_DESCRIPTION, previousPercent, previousUpdateNanos, updatedAtNanos);
    }

    private int calculateStepPercent(
        long completedSteps,
        long skippedSteps,
        long totalSteps
    ) {
        BigDecimal resolvedSteps = BigDecimal.valueOf(completedSteps + skippedSteps);
        BigDecimal percentValue = resolvedSteps.multiply(BigDecimal.valueOf(100)).divide(BigDecimal.valueOf(totalSteps), 0, RoundingMode.DOWN);
        return percentValue.intValue();
    }

    private String buildEmergencyFinalLine(
        TerminalProgressState finalState
    ) {
        int emergencyBarWidth = Math.max(
            TerminalProgressLineBuilder.MIN_BAR_WIDTH,
            TerminalProgressLineBuilder.DEFAULT_TERMINAL_WIDTH - TerminalProgressLineBuilder.FIXED_VISIBLE_OVERHEAD - TerminalProgressLineBuilder.WRAP_SAFETY_MARGIN
        );

        return "[" + AnsiText.repeatChars('.', emergencyBarWidth) + "] " + TerminalProgressLineBuilder.formatPercentText(finalState) + " %";
    }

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
}
