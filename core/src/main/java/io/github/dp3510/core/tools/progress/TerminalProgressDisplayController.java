package io.github.dp3510.core.tools.progress;
// java
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
// mvn
// own
import io.github.dp3510.core.interfaces.LxTerminalProgressBlockRendererInt;
import io.github.dp3510.core.interfaces.LxTerminalProgressRendererInt;
import io.github.dp3510.core.terminal.tools.TerminalFooterBlock;
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.terminal.tools.TerminalFooterLineValidator;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// composite display owner for nested terminal progress sessions: every
// per-session renderer facade routes its frames here, the controller keeps
// the ordered sessionId -> latest line/caption map and rebuilds one
// TerminalFooterBlock (root->leaf, capped to MAX_VISIBLE_PROGRESS_ROWS)
// pushed through the single resolved backend renderer, so the console lease
// and the pre-terminal output wrapper stay single-owner as before
public class TerminalProgressDisplayController {

    // VARIABLES
    public static final int MAX_VISIBLE_PROGRESS_ROWS = 8;

    private static final String COLLAPSED_ROWS_SUMMARY_PREFIX = "… +";
    private static final String COLLAPSED_ROWS_SUMMARY_SUFFIX = " more";

    private final Object DISPLAY_LOCK;
    private final boolean AUTO_RESOLVE_BACKEND;

    // resolved lazily on first use and dropped again when the last session
    // finalizes, so every session generation gets a fresh backend renderer
    // exactly like the single-session resolver produced before
    private LxTerminalProgressBlockRendererInt backendRenderer;

    // insertion order is the session stack order: root session first, leaf last
    private final LinkedHashMap<String, SessionFrame> SESSIONS;
    private final Set<String> FINALIZED_SESSION_IDS;

    // only the innermost caption owns the caption row; ancestor captions are
    // suppressed while a descendant caption is live and are never resurrected
    private String captionOwnerSessionId;

    // CONSTRUCTORS
    public TerminalProgressDisplayController(

    ) {
        this(true, null);
    }

    public TerminalProgressDisplayController(
        LxTerminalProgressBlockRendererInt backendRenderer
    ) {
        this(false, backendRenderer == null
            ? new SimpleTerminalProgressRenderer(TerminalProgressLineBuilder.DEFAULT_TERMINAL_WIDTH)
            : backendRenderer);
    }

    private TerminalProgressDisplayController(
        boolean autoResolveBackend,
        LxTerminalProgressBlockRendererInt backendRenderer
    ) {
        this.DISPLAY_LOCK = new Object();
        this.AUTO_RESOLVE_BACKEND = autoResolveBackend;
        this.backendRenderer = backendRenderer;

        this.SESSIONS = new LinkedHashMap<>();
        this.FINALIZED_SESSION_IDS = new HashSet<>();
        this.captionOwnerSessionId = null;
    }

    // GETTERS
    public LxTerminalProgressBlockRendererInt fetchBackendRenderer() {
        synchronized (DISPLAY_LOCK) {
            return fetchBackendRendererUnsafe();
        }
    }

    public int fetchSessionCount() {
        synchronized (DISPLAY_LOCK) {
            return this.SESSIONS.size();
        }
    }

    // VALIDATORS
    private boolean validateSessionId(
        String sessionId
    ) {
        try {
            if (sessionId == null || sessionId.trim().isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [sessionId] is null or empty.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating terminal progress display session id input argument.", e);
            return false;
        }
    }

    private boolean validateFooterLineInputArg(
        TerminalFooterLine footerLine
    ) {
        try {
            if (footerLine == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [footerLine] is null.");
                return false;
            }

            return TerminalFooterLineValidator.validateStructure(footerLine);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating terminal progress display footer line input argument.", e);
            return false;
        }
    }

    // IMPL
    public ProcessingResult<Boolean> registerSession(
        String sessionId
    ) {
        try {
            if (!validateSessionId(sessionId))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            synchronized (DISPLAY_LOCK) {
                if (this.FINALIZED_SESSION_IDS.contains(sessionId))
                    return ProcessingResult.error(LogStatus.WARNING, "Cannot register terminal progress session [" + sessionId + "] because it is already finalized.");

                if (!this.SESSIONS.containsKey(sessionId))
                    this.SESSIONS.put(sessionId, new SessionFrame());
            }

            return ProcessingResult.success(LogStatus.INFO, "Terminal progress session [" + sessionId + "] was registered in the display.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while registering terminal progress display session.", e);
        }
    }

    public ProcessingResult<Boolean> unregisterSession(
        String sessionId
    ) {
        try {
            if (!validateSessionId(sessionId))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            boolean wasCaptionOwner = false;
            LxTerminalProgressBlockRendererInt backendRenderer = null;
            ProcessingResult<Boolean> teardownResult = null;

            synchronized (DISPLAY_LOCK) {
                this.SESSIONS.remove(sessionId);
                this.FINALIZED_SESSION_IDS.add(sessionId);

                wasCaptionOwner = sessionId.equals(this.captionOwnerSessionId);
                if (wasCaptionOwner)
                    this.captionOwnerSessionId = null;

                backendRenderer = fetchBackendRendererUnsafe();

                if (this.SESSIONS.isEmpty()) {
                    // no live session remains: the display ends exactly like
                    // the last final commit so the footer lease and the
                    // pre-terminal stream wrapper are always released; the
                    // commit and the backend drop happen under one lock so a
                    // new session can never grab the just-committed renderer
                    teardownResult = backendRenderer.commitFinal(null);

                    if (this.AUTO_RESOLVE_BACKEND)
                        this.backendRenderer = null;
                }
            }

            if (teardownResult != null)
                return teardownResult;

            if (wasCaptionOwner) {
                ProcessingResult<Boolean> clearCaptionResult = backendRenderer.clearCaption();
                if (!clearCaptionResult.getSuccess())
                    return ProcessingResult.error(LogStatus.ERROR, "Cannot unregister terminal progress session [" + sessionId + "] because the caption could not be cleared.");
            }

            return rebuildAndPushBlock();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while unregistering terminal progress display session.", e);
        }
    }

    public ProcessingResult<Boolean> renderSessionFrame(
        String sessionId,
        TerminalFooterLine footerLine
    ) {
        try {
            if (!validateSessionId(sessionId))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            if (!validateFooterLineInputArg(footerLine))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            synchronized (DISPLAY_LOCK) {
                if (this.FINALIZED_SESSION_IDS.contains(sessionId))
                    return ProcessingResult.error(LogStatus.WARNING, "Cannot render terminal progress session [" + sessionId + "] because it is already finalized.");

                SessionFrame sessionFrame = fetchOrCreateSessionUnsafe(sessionId);
                sessionFrame.liveLine = footerLine;
            }

            return rebuildAndPushBlock();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while rendering terminal progress display session frame.", e);
        }
    }

    public ProcessingResult<Boolean> commitSessionFinal(
        String sessionId,
        TerminalFooterLine footerLine
    ) {
        try {
            if (!validateSessionId(sessionId))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            // the final line may be null: the deactivation path commits without
            // a payload exactly like the single-session renderer contract
            boolean wasCaptionOwner = false;
            LxTerminalProgressBlockRendererInt backendRenderer = null;
            ProcessingResult<Boolean> teardownResult = null;

            synchronized (DISPLAY_LOCK) {
                this.SESSIONS.remove(sessionId);
                this.FINALIZED_SESSION_IDS.add(sessionId);

                wasCaptionOwner = sessionId.equals(this.captionOwnerSessionId);
                if (wasCaptionOwner)
                    this.captionOwnerSessionId = null;

                backendRenderer = fetchBackendRendererUnsafe();

                if (this.SESSIONS.isEmpty()) {
                    // the last live session finalized: commit the real footer
                    // once so the lease is released and the final line reaches
                    // scrollback; the commit and the backend drop happen under
                    // one lock so a new session can never grab the
                    // just-committed renderer
                    teardownResult = backendRenderer.commitFinal(footerLine);

                    if (this.AUTO_RESOLVE_BACKEND)
                        this.backendRenderer = null;
                }
            }

            if (teardownResult != null)
                return teardownResult;

            if (wasCaptionOwner) {
                ProcessingResult<Boolean> clearCaptionResult = backendRenderer.clearCaption();
                if (!clearCaptionResult.getSuccess())
                    return ProcessingResult.error(LogStatus.ERROR, "Cannot commit terminal progress session [" + sessionId + "] final frame because the caption could not be cleared.");
            }

            return rebuildAndPushBlock();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while committing terminal progress display session final frame.", e);
        }
    }

    public ProcessingResult<Boolean> renderSessionCaption(
        String sessionId,
        TerminalFooterLine captionLine
    ) {
        try {
            if (!validateSessionId(sessionId))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            if (!validateFooterLineInputArg(captionLine))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            LxTerminalProgressBlockRendererInt backendRenderer = null;

            synchronized (DISPLAY_LOCK) {
                if (this.FINALIZED_SESSION_IDS.contains(sessionId))
                    return ProcessingResult.error(LogStatus.WARNING, "Cannot render terminal progress session [" + sessionId + "] caption because it is already finalized.");

                SessionFrame sessionFrame = fetchOrCreateSessionUnsafe(sessionId);
                sessionFrame.captionLine = captionLine;

                // the caption of the session that most recently rendered one
                // owns the single caption row; ancestor captions stay
                // suppressed and are never re-emitted
                this.captionOwnerSessionId = sessionId;

                backendRenderer = fetchBackendRendererUnsafe();
            }

            return backendRenderer.renderCaption(captionLine);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while rendering terminal progress display session caption.", e);
        }
    }

    public ProcessingResult<Boolean> clearSessionCaption(
        String sessionId
    ) {
        try {
            if (!validateSessionId(sessionId))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            LxTerminalProgressBlockRendererInt backendRenderer = null;
            boolean wasCaptionOwner = false;

            synchronized (DISPLAY_LOCK) {
                SessionFrame sessionFrame = this.SESSIONS.get(sessionId);
                if (sessionFrame != null)
                    sessionFrame.captionLine = null;

                wasCaptionOwner = sessionId.equals(this.captionOwnerSessionId);
                if (wasCaptionOwner)
                    this.captionOwnerSessionId = null;

                if (wasCaptionOwner)
                    backendRenderer = fetchBackendRendererUnsafe();
            }

            if (!wasCaptionOwner)
                return ProcessingResult.success(LogStatus.INFO, "Terminal progress session [" + sessionId + "] owns no display caption.", false);

            return backendRenderer.clearCaption();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while clearing terminal progress display session caption.", e);
        }
    }

    // IMPL INTERNAL
    // collects the live lines in root->leaf order and pushes the rebuilt
    // block through the single backend channel; the whole collect+push runs
    // under DISPLAY_LOCK so concurrent session renders can never push a
    // stale block after a newer one
    private ProcessingResult<Boolean> rebuildAndPushBlock() {
        try {
            synchronized (DISPLAY_LOCK) {
                LxTerminalProgressBlockRendererInt backendRenderer = fetchBackendRendererUnsafe();

                List<TerminalFooterLine> orderedLines = new ArrayList<>();

                // the session map is snapshotted under the lock so the frame
                // collection sees one consistent stack order
                List<Map.Entry<String, SessionFrame>> sessionEntries = new ArrayList<>(this.SESSIONS.entrySet());
                for (int i = 0; i < sessionEntries.size(); i++) {
                    SessionFrame sessionFrame = sessionEntries.get(i).getValue();
                    if (sessionFrame != null && sessionFrame.liveLine != null)
                        orderedLines.add(sessionFrame.liveLine);
                }

                if (orderedLines.isEmpty())
                    return backendRenderer.clearFooterBlock();

                TerminalFooterBlock footerBlock = buildFooterBlock(orderedLines);
                if (footerBlock == null || footerBlock.getLines().isEmpty())
                    return ProcessingResult.error(LogStatus.ERROR, "Cannot push terminal progress display block because the footer block could not be built.");

                return backendRenderer.renderFooterBlock(footerBlock);
            }
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while rebuilding and pushing the terminal progress display block.", e);
        }
    }

    private TerminalFooterBlock buildFooterBlock(
        List<TerminalFooterLine> orderedLines
    ) {
        try {
            if (orderedLines.size() <= MAX_VISIBLE_PROGRESS_ROWS)
                return new TerminalFooterBlock(orderedLines);

            // the leaf-most rows always stay visible; excess ancestors collapse
            // into a single summary row so the block never exceeds the cap
            int hiddenRowCount = orderedLines.size() - (MAX_VISIBLE_PROGRESS_ROWS - 1);
            List<TerminalFooterLine> visibleLines = new ArrayList<>();

            TerminalFooterLine summaryLine = buildCollapsedRowsSummaryLine(hiddenRowCount);
            if (summaryLine == null)
                return null;

            visibleLines.add(summaryLine);

            for (int i = hiddenRowCount; i < orderedLines.size(); i++)
                visibleLines.add(orderedLines.get(i));

            return new TerminalFooterBlock(visibleLines);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the terminal progress display footer block.", e);
            return null;
        }
    }

    private TerminalFooterLine buildCollapsedRowsSummaryLine(
        int hiddenRowCount
    ) {
        try {
            String summaryText = COLLAPSED_ROWS_SUMMARY_PREFIX + hiddenRowCount + COLLAPSED_ROWS_SUMMARY_SUFFIX;

            int allocatedWidth = this.backendRenderer == null ? TerminalProgressLineBuilder.DEFAULT_TERMINAL_WIDTH : this.backendRenderer.fetchTerminalWidth();
            if (allocatedWidth < 1)
                allocatedWidth = TerminalProgressLineBuilder.DEFAULT_TERMINAL_WIDTH;

            return new TerminalFooterLine(summaryText, summaryText, summaryText.length(), allocatedWidth);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the terminal progress display collapsed rows summary line.", e);
            return null;
        }
    }

    // TOOLS
    // must be called only under DISPLAY_LOCK
    private LxTerminalProgressBlockRendererInt fetchBackendRendererUnsafe() {
        if (this.backendRenderer == null)
            this.backendRenderer = resolveBackendRenderer();

        return this.backendRenderer;
    }

    private SessionFrame fetchOrCreateSessionUnsafe(
        String sessionId
    ) {
        // must be called only under DISPLAY_LOCK
        SessionFrame sessionFrame = this.SESSIONS.get(sessionId);
        if (sessionFrame == null) {
            sessionFrame = new SessionFrame();
            this.SESSIONS.put(sessionId, sessionFrame);
        }

        return sessionFrame;
    }

    private static LxTerminalProgressBlockRendererInt resolveBackendRenderer() {
        try {
            ProcessingResult<LxTerminalProgressRendererInt> rendererResolutionResult = new TerminalProgressRendererResolver().processing();

            if (rendererResolutionResult != null
                && rendererResolutionResult.getSuccess()
                && rendererResolutionResult.getData() instanceof LxTerminalProgressBlockRendererInt)
                return (LxTerminalProgressBlockRendererInt) rendererResolutionResult.getData();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the terminal progress display backend renderer.", e);
        }

        return new SimpleTerminalProgressRenderer(TerminalProgressLineBuilder.DEFAULT_TERMINAL_WIDTH);
    }

    // INTERNAL MODELS
    private static final class SessionFrame {

        // VARIABLES
        private TerminalFooterLine liveLine;
        private TerminalFooterLine captionLine;

        // CONSTRUCTORS
        private SessionFrame(

        ) {
            this.liveLine = null;
            this.captionLine = null;
        }
    }
}
