package io.github.dp3510.core.tools.progress;
// java
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.concurrent.TimeUnit;
// mvn
// core
// own
import io.github.dp3510.core.interfaces.progress.LxProgressContextualCompletionInt;
import io.github.dp3510.core.interfaces.progress.LxProgressSessionInt;
import io.github.dp3510.core.interfaces.terminal.LxTerminalProgressRendererInt;
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class TerminalProgressModule implements LxProgressSessionInt, LxProgressContextualCompletionInt, TerminalProgressBlinkClockModule.BlinkSubscriber {

    // VARIABLES
    private static final int COMPLETION_NORMAL = 1;
    private static final int COMPLETION_INTERRUPTED = 2;
    private static final int COMPLETION_FAILED = 3;

    // bounded wait for the final render commit: a stalled renderer must
    // never hang shutdown forever, but the final result still must not be
    // emitted before the live-frame deactivation commits
    private static final long FINAL_RENDER_COMMIT_TIMEOUT_MILLIS = 30_000L;

    private final Object STATE_LOCK;
    private final Object RENDER_LOCK;

    private final String PROGRESS_ID;
    private final String PROGRESS_NAME;
    private final TerminalProgressMode MODE;
    private final long TOTAL_STEPS;
    private final LxTerminalProgressRendererInt RENDERER;
    private final TerminalProgressLineBuilderModule LINE_BUILDER;
    private final long STARTED_AT_NANOS;
    private final String PROGRESS_DESCRIPTION;
    // per-step quiet results reuse these precomputed messages: the
    // progress name is immutable, so the per-call concatenation was dead
    // allocation on the advanceSteps hot path
    private final String ADVANCE_STEPS_MESSAGE;
    private final String ADVANCE_SKIPPED_STEPS_MESSAGE;

    private volatile TerminalProgressState state;

    private boolean renderOperationActive;
    private long renderDriverEpoch;
    private TerminalFooterLine pendingFooterLine;
    private TerminalProgressState pendingRenderState;
    private boolean pendingRenderFinal;
    private String lastRenderedColoredText;
    private RenderFrameSignature lastQueuedRenderSignature;
    private boolean finalRenderCommitted;
    private ProcessingResult<Boolean> finalRenderResult;

    // CONSTRUCTORS
    TerminalProgressModule(
        String progressId,
        String progressName,
        TerminalProgressMode mode,
        long totalSteps,
        LxTerminalProgressRendererInt renderer,
        TerminalProgressLineBuilderModule lineBuilder,
        String progressDescription
    ) {
        this.STATE_LOCK = new Object();
        this.RENDER_LOCK = new Object();

        this.PROGRESS_ID = progressId;
        this.PROGRESS_NAME = progressName;
        this.MODE = mode;
        this.TOTAL_STEPS = mode == TerminalProgressMode.STEPS ? totalSteps : 0;
        this.RENDERER = renderer == null ? new SimpleTerminalProgressRendererModule(TerminalProgressLineBuilderModule.resolveDefaultTerminalWidth()) : renderer;
        this.LINE_BUILDER = lineBuilder == null ? new TerminalProgressLineBuilderModule() : lineBuilder;
        this.STARTED_AT_NANOS = System.nanoTime();
        this.PROGRESS_DESCRIPTION = normalizeProgressDescription(progressDescription);
        this.ADVANCE_STEPS_MESSAGE = "Terminal progress [" + this.PROGRESS_NAME + "] steps were advanced.";
        this.ADVANCE_SKIPPED_STEPS_MESSAGE = "Terminal progress [" + this.PROGRESS_NAME + "] skipped steps were advanced.";

        this.state = new TerminalProgressState(progressId, progressName, mode, 0, 0, 0, this.TOTAL_STEPS, TerminalProgressStatus.RUNNING, false, 0, this.STARTED_AT_NANOS, this.PROGRESS_DESCRIPTION, -1, 0, this.STARTED_AT_NANOS);

        this.renderOperationActive = false;
        this.renderDriverEpoch = 0;
        this.pendingFooterLine = null;
        this.pendingRenderState = null;
        this.pendingRenderFinal = false;
        this.lastRenderedColoredText = null;
        this.lastQueuedRenderSignature = null;
        this.finalRenderCommitted = false;
        this.finalRenderResult = null;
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
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, this.ADVANCE_STEPS_MESSAGE, nextState);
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
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, this.ADVANCE_SKIPPED_STEPS_MESSAGE, nextState);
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

            // the session subscribes to the shared blink clock with the first
            // live frame; a failure to subscribe is non-fatal because the bar
            // still renders without blink
            TerminalProgressBlinkClockModule.shared().subscribe(this.PROGRESS_ID, this);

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
                renderState(finalState, true, commitFooterLine, null);
            else
                deactivateLiveFrameSafely();

            // the session is final: drop it from the shared blink clock so the
            // subscriber map cannot leak; the clock would also reap it on the
            // next tick via isBlinkSubscriberAlive()
            unsubscribeBlinkClock();

            TerminalFooterLine finalMessageLine = fetchFinalMessageLine(finalState, footerLineResult);
            String finalColoredLine = finalMessageLine == null ? buildEmergencyFinalLine(finalState) : finalMessageLine.getColoredText();

            // ANSI final line stays stream-level (ur-12): it must not be escaped by
            // Output.format; the file route gets the same line via the flattened print below
            // c-06: this direct console write bypasses the flattened
            // print() scrub below it — apply the same gated scrub so
            // the live frame and the file-routed copy stay consistent;
            // routed through the SHARED
            // LogOutputModule.scrubIfRedactionEnabled gate so
            // RUNTIME_RESILIENCE_SECRET_REDACTION_ENABLED=false keeps
            // both copies verbatim (review D2)
            System.out.println(LogOutputModule.getInstance().scrubIfRedactionEnabled(finalColoredLine));
            LogOutputModule.getInstance().print(finalColoredLine, false, null, false);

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
        // hot-path dedupe: an accepted update that cannot change the
        // rendered line must not pay the full footer-line build. The
        // signature covers every input the line builder reads (resolved
        // percent, blink phase, effective width budget incl. the var
        // knobs, name/description budgets, ETA second bucket, status and
        // interruption), so an equal signature provably produces the
        // identical colored text. The comparison runs under RENDER_LOCK
        // against the newest queued frame signature — identical content
        // already owned by the pipeline makes the build dead work. A
        // null signature (resolution failure) disables dedupe for that
        // call and the build path reports errors honestly.
        RenderFrameSignature frameSignature = null;

        if (!finalFrame) {
            frameSignature = resolveRenderSignature(stateToRender);

            if (frameSignature != null) {
                synchronized (RENDER_LOCK) {
                    if (frameSignature.equals(this.lastQueuedRenderSignature))
                        return;
                }
            }
        }

        ProcessingResult<TerminalFooterLine> footerLineResult = buildFooterLine(stateToRender, finalFrame, frameSignature);
        if (!footerLineResult.getSuccess())
            return;

        renderState(stateToRender, finalFrame, footerLineResult.getData(), frameSignature);
    }

    private RenderFrameSignature resolveRenderSignature(
        TerminalProgressState stateToSign
    ) {
        try {
            if (stateToSign == null || this.RENDERER == null)
                return null;

            int terminalWidth = this.RENDERER.fetchTerminalWidth();
            boolean frontierCellFilled = TerminalProgressBlinkClockModule.shared().fetchPhase();
            BigDecimal percentValue = TerminalProgressLineBuilderModule.resolvePercentValue(stateToSign);
            int effectiveWidth = TerminalProgressLineBuilderModule.resolveEffectiveWidth(terminalWidth);
            long etaRemainingSeconds = TerminalProgressLineBuilderModule.resolveEtaRemainingSeconds(stateToSign, percentValue);

            return new RenderFrameSignature(
                percentValue,
                effectiveWidth,
                TerminalProgressLineBuilderModule.resolveNameMaxLength(),
                TerminalProgressLineBuilderModule.resolveDescriptionMaxLength(),
                frontierCellFilled,
                stateToSign.getStatus(),
                stateToSign.getInterrupted(),
                etaRemainingSeconds,
                terminalWidth
            );
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the terminal progress render signature.", e);
            return null;
        }
    }

    private ProcessingResult<TerminalFooterLine> buildFooterLine(
        TerminalProgressState stateToBuild,
        boolean finalFrame
    ) {
        return buildFooterLine(stateToBuild, finalFrame, null);
    }

    private ProcessingResult<TerminalFooterLine> buildFooterLine(
        TerminalProgressState stateToBuild,
        boolean finalFrame,
        RenderFrameSignature frameSignature
    ) {
        try {
            int terminalWidth;
            boolean frontierCellFilled;

            if (frameSignature != null) {
                // reuse the exact render inputs the dedupe signature
                // sampled so the built line provably matches it
                terminalWidth = frameSignature.fetchTerminalWidth();
                frontierCellFilled = frameSignature.fetchFrontierCellFilled();
            }
            else {
                terminalWidth = this.RENDERER.fetchTerminalWidth();

                // final frames are one-shot scrollback prints, so the
                // frontier cell is pinned to '#' there; live frames sample
                // the shared blink clock phase so every nested bar flips
                // in the same tick
                frontierCellFilled = finalFrame || TerminalProgressBlinkClockModule.shared().fetchPhase();
            }

            return LINE_BUILDER.processing(stateToBuild, terminalWidth, frontierCellFilled);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building terminal progress footer line.", e);
        }
    }

    // BLINK SUBSCRIBER (shared clock contract)
    // the shared clock calls onBlinkTick once per tick with the new phase;
    // the phase itself is read lazily by buildFooterLine via fetchPhase(),
    // so a tick only needs to trigger a fresh frame build
    @Override
    public void onBlinkTick(
        boolean frontierCellFilled
    ) {
        try {
            TerminalProgressState currentState = this.state;

            if (currentState == null || currentState.isFinal())
                return;

            if (this.RENDERER == null || !this.RENDERER.isLive())
                return;

            // a busy render pipeline owns the next frame; the blink tick is
            // skipped instead of queueing behind in-flight renders
            synchronized (RENDER_LOCK) {
                if (this.renderOperationActive || this.pendingFooterLine != null)
                    return;
            }

            // a full bar has no frontier cell, so there is nothing to blink
            if (!hasFrontierCell(currentState))
                return;

            renderAcceptedState(currentState, false);
        }
        catch (Throwable t) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while handling a shared terminal progress blink tick.", t);
        }
    }

    @Override
    public boolean isBlinkSubscriberAlive() {
        try {
            TerminalProgressState currentState = this.state;

            return currentState != null
                && !currentState.isFinal()
                && this.RENDERER != null
                && this.RENDERER.isLive();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while checking the terminal progress blink subscriber liveness.", e);
            return false;
        }
    }

    private void unsubscribeBlinkClock() {
        try {
            TerminalProgressBlinkClockModule.shared().unsubscribe(this.PROGRESS_ID);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while unsubscribing the terminal progress session from the shared blink clock.", e);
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
            BigDecimal percentValue = TerminalProgressLineBuilderModule.resolvePercentValue(stateToCheck);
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
            return TerminalProgressLineBuilderModule.formatEtaDuration(elapsedSeconds);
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
            ProcessingResult<TerminalFooterLine> fallbackLineResult = LINE_BUILDER.processing(finalState, TerminalProgressLineBuilderModule.resolveDefaultTerminalWidth(), false);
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
        TerminalFooterLine footerLine,
        RenderFrameSignature frameSignature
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
                        // the signature of the newest content the pipeline
                        // owns; a null signature (resolution failure or a
                        // final frame) honestly disables pre-build dedupe
                        // until the next signed frame is queued
                        this.lastQueuedRenderSignature = frameSignature;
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
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, skipMessage, false);

            if (!shouldDriveRenderLoop) {
                if (finalFrame) {
                    ProcessingResult<Boolean> finalCommitResult = awaitFinalRenderCommit();
                    if (!finalCommitResult.getSuccess())
                        return finalCommitResult;

                    synchronized (RENDER_LOCK) {
                        if (this.finalRenderResult != null)
                            return this.finalRenderResult;
                    }

                    return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Final terminal progress frame was committed.", true);
                }

                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Terminal progress frame was queued.", false);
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

        return ProcessingResult.successWithoutOutput(LogStatus.INFO, "No terminal progress frame required rendering.", false);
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
            else
                renderResult = this.RENDERER.render(footerLine);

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

    private void deactivateLiveFrameSafely() {
        try {
            if (this.RENDERER != null)
                this.RENDERER.commitFinal(null);
        }
        catch (Throwable t) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while deactivating the terminal progress live frame.", t);
        }
        finally {
            // the live frame is gone, so the session no longer needs blink
            // ticks; unsubscribe is idempotent with the completeWithMode path
            unsubscribeBlinkClock();
        }
    }

    private ProcessingResult<Boolean> awaitFinalRenderCommit() {
        boolean waitWasInterrupted = false;
        boolean committed = false;
        long deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(FINAL_RENDER_COMMIT_TIMEOUT_MILLIS);

        synchronized (RENDER_LOCK) {
            while (!this.finalRenderCommitted) {
                long remainingNanos = deadlineNanos - System.nanoTime();

                if (remainingNanos <= 0L)
                    break;

                try {
                    RENDER_LOCK.wait(TimeUnit.NANOSECONDS.toMillis(remainingNanos) + 1L);
                }
                catch (InterruptedException e) {
                    // keep waiting until the deadline so the final result is
                    // never emitted before the live frame deactivation
                    // commits; the wait is bounded, so the interrupt cannot
                    // starve the timeout and is restored after
                    waitWasInterrupted = true;
                }
            }

            committed = this.finalRenderCommitted;
        }

        if (waitWasInterrupted)
            Thread.currentThread().interrupt();

        if (committed)
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Final terminal progress render commit completed.", true);

        return ProcessingResult.error(LogStatus.ERROR, "Timed out after [" + FINAL_RENDER_COMMIT_TIMEOUT_MILLIS + "] ms waiting for the final terminal progress render commit; the renderer did not finish deactivating the live frame.");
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
        double previousPercent = TerminalProgressLineBuilderModule.resolvePercentValue(currentState).doubleValue();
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
        try {
            // the emergency line is the last resort when the regular final line
            // could not be built; it goes through the same strict line builder
            // so the printed grammar never degrades to the legacy format
            ProcessingResult<TerminalFooterLine> emergencyLineResult = LINE_BUILDER.processing(finalState, TerminalProgressLineBuilderModule.resolveDefaultTerminalWidth(), false);

            if (emergencyLineResult != null && emergencyLineResult.getSuccess() && emergencyLineResult.getData() != null)
                return emergencyLineResult.getData().getColoredText();

            // the injected builder itself may be the failure source, so the
            // emergency line retries once through a fresh default builder
            ProcessingResult<TerminalFooterLine> defaultLineResult = new TerminalProgressLineBuilderModule().processing(finalState, TerminalProgressLineBuilderModule.resolveDefaultTerminalWidth(), false);

            if (defaultLineResult != null && defaultLineResult.getSuccess() && defaultLineResult.getData() != null)
                return defaultLineResult.getData().getColoredText();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the emergency terminal progress final line.", e);
        }

        return "Terminal progress final line could not be built.";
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

    // cheap pre-build render fingerprint: every input the line builder
    // reads that can change the rendered colored text, captured once per
    // accepted update so identical-progress steps skip the full footer
    // line build entirely. percentValue is compared by value (compareTo)
    // because the builder resolves it through BigDecimal division;
    // terminalWidth is carried for the build reuse but excluded from
    // equality because only the clamped effectiveWidth reaches the line.
    // Instances are immutable; equality is only ever evaluated under
    // RENDER_LOCK against lastQueuedRenderSignature.
    private static final class RenderFrameSignature {

        private final BigDecimal percentValue;
        private final int effectiveWidth;
        private final int nameMaxLength;
        private final int descriptionMaxLength;
        private final boolean frontierCellFilled;
        private final TerminalProgressStatus status;
        private final boolean interrupted;
        private final long etaRemainingSeconds;
        private final int terminalWidth;

        private RenderFrameSignature(
            BigDecimal percentValue,
            int effectiveWidth,
            int nameMaxLength,
            int descriptionMaxLength,
            boolean frontierCellFilled,
            TerminalProgressStatus status,
            boolean interrupted,
            long etaRemainingSeconds,
            int terminalWidth
        ) {
            this.percentValue = percentValue;
            this.effectiveWidth = effectiveWidth;
            this.nameMaxLength = nameMaxLength;
            this.descriptionMaxLength = descriptionMaxLength;
            this.frontierCellFilled = frontierCellFilled;
            this.status = status;
            this.interrupted = interrupted;
            this.etaRemainingSeconds = etaRemainingSeconds;
            this.terminalWidth = terminalWidth;
        }

        private int fetchTerminalWidth() { return this.terminalWidth; }
        private boolean fetchFrontierCellFilled() { return this.frontierCellFilled; }

        @Override
        public boolean equals(
            Object other
        ) {
            if (this == other)
                return true;

            if (!(other instanceof RenderFrameSignature))
                return false;

            RenderFrameSignature that = (RenderFrameSignature) other;

            return this.percentValue.compareTo(that.percentValue) == 0
                && this.effectiveWidth == that.effectiveWidth
                && this.nameMaxLength == that.nameMaxLength
                && this.descriptionMaxLength == that.descriptionMaxLength
                && this.frontierCellFilled == that.frontierCellFilled
                && this.status == that.status
                && this.interrupted == that.interrupted
                && this.etaRemainingSeconds == that.etaRemainingSeconds;
        }

        @Override
        public int hashCode() {
            // consistent with equals: compareTo-equal percent values share
            // the same doubleValue, so the numeric hash cannot diverge
            int result = Double.hashCode(this.percentValue.doubleValue());
            result = 31 * result + this.effectiveWidth;
            result = 31 * result + this.nameMaxLength;
            result = 31 * result + this.descriptionMaxLength;
            result = 31 * result + (this.frontierCellFilled ? 1 : 0);
            result = 31 * result + (this.status == null ? 0 : this.status.hashCode());
            result = 31 * result + (this.interrupted ? 1 : 0);
            result = 31 * result + (int) (this.etaRemainingSeconds ^ (this.etaRemainingSeconds >>> 32));
            return result;
        }
    }
}
