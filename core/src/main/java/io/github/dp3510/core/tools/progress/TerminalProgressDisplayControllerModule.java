package io.github.dp3510.core.tools.progress;
// java
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
// mvn
// core
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.ProgressModule;
// own
import io.github.dp3510.core.interfaces.terminal.LxTerminalProgressBlockRendererInt;
import io.github.dp3510.core.interfaces.terminal.LxTerminalProgressRendererInt;
import io.github.dp3510.core.terminal.tools.TerminalFooterBlock;
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.terminal.tools.TerminalFooterLineValidator;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// composite display owner for nested terminal progress sessions: every
// per-session renderer facade routes its frames here, the controller keeps
// the ordered sessionId -> latest line map and rebuilds one
// TerminalFooterBlock (root->leaf, capped to MAX_VISIBLE_PROGRESS_ROWS)
// pushed through the single resolved backend renderer, so the console lease
// and the pre-terminal output wrapper stay single-owner as before
//
// lock discipline (audit H2): DISPLAY_LOCK guards only the session map,
// the finalized-id guard and the backendRenderer reference — every
// consumer-provided callback (lazy backend resolution, commitFinal,
// clearFooterBlock, renderFooterBlock, fetchTerminalWidth inside the
// collapsed-rows summary) runs OUTSIDE every monitor, serialized through
// the push coalescer below so backend invocations stay strictly ordered
// while a blocking renderer can never stall session state mutations
public class TerminalProgressDisplayControllerModule {

    // VARIABLES
    public static final int MAX_VISIBLE_PROGRESS_ROWS = 8;
    // bound on the finalized-session id guard (audit H1): display session
    // ids are allocated monotonically per controller, so the set only needs
    // to reject duplicates of RECENTLY finalized ids; eldest entries are
    // evicted past the cap so the guard stays O(cap) instead of
    // O(sessions ever)
    public static final int MAX_FINALIZED_SESSION_IDS = 1024;

    private static final String COLLAPSED_ROWS_SUMMARY_PREFIX = "… +";
    private static final String COLLAPSED_ROWS_SUMMARY_SUFFIX = " more";

    private final Object DISPLAY_LOCK;
    private final Object PUSH_LOCK;
    private final boolean AUTO_RESOLVE_BACKEND;

    // resolved lazily on first use and dropped again when the last session
    // finalizes, so every session generation gets a fresh backend renderer
    // exactly like the single-session resolver produced before; only
    // mutated under DISPLAY_LOCK or by the serialized push drain
    private LxTerminalProgressBlockRendererInt backendRenderer;

    // insertion order is the session stack order: root session first, leaf last
    private final LinkedHashMap<String, SessionFrame> SESSIONS;
    // insertion-ordered so the eldest finalized id can be evicted first
    // once MAX_FINALIZED_SESSION_IDS is exceeded
    private final Set<String> FINALIZED_SESSION_IDS;

    // push coalescer state (PUSH_LOCK): at most one thread runs the
    // snapshot->resolve->invoke drain at a time; concurrent mutators only
    // flag pushPending and return a coalesced success — their state change
    // is already visible to the drain's next snapshot, so no frame is lost,
    // only merged into the freshest block
    private boolean pushActive;
    private boolean pushPending;

    // pending last-session teardown commit, armed under DISPLAY_LOCK when
    // the final live session leaves SESSIONS and consumed exactly once by
    // the push drain; teardownFinalLine is null for the unregister path
    // (commitFinal(null)) and carries the caller's line for commitSessionFinal
    private boolean teardownPending;
    private TerminalFooterLine teardownFinalLine;

    // DISPLAY_LOCK: true while the backend may still be displaying a
    // pushed footer block — set only after a successful
    // renderFooterBlock and cleared by a successful commitFinal or
    // clearFooterBlock. A CLEAR push action is meaningful only then:
    // once the teardown commit consumed the footer lease, a later
    // drain pass over the emptied session map must NOT emit a stale
    // clearFooterBlock (it could wipe a footer owned by a subsequent
    // session generation), so the snapshot degrades to a no-op
    private boolean footerBlockVisible;

    // CONSTRUCTORS
    public TerminalProgressDisplayControllerModule(

    ) {
        this(true, null);
    }

    public TerminalProgressDisplayControllerModule(
        LxTerminalProgressBlockRendererInt backendRenderer
    ) {
        this(false, backendRenderer == null
            ? new SimpleTerminalProgressRendererModule(TerminalProgressLineBuilderModule.resolveDefaultTerminalWidth())
            : backendRenderer);
    }

    private TerminalProgressDisplayControllerModule(
        boolean autoResolveBackend,
        LxTerminalProgressBlockRendererInt backendRenderer
    ) {
        this.DISPLAY_LOCK = new Object();
        this.PUSH_LOCK = new Object();
        this.AUTO_RESOLVE_BACKEND = autoResolveBackend;
        this.backendRenderer = backendRenderer;

        this.SESSIONS = new LinkedHashMap<>();
        this.FINALIZED_SESSION_IDS = new LinkedHashSet<>();

        this.pushActive = false;
        this.pushPending = false;

        this.teardownPending = false;
        this.teardownFinalLine = null;

        this.footerBlockVisible = false;
    }

    // GETTERS
    // resolves the backend lazily OUTSIDE DISPLAY_LOCK (consumer resolver
    // code must never run under the display monitor); concurrent resolvers
    // are harmless — store-if-null keeps exactly one instance
    public LxTerminalProgressBlockRendererInt fetchBackendRenderer() {
        return ensureBackendRenderer();
    }

    public int fetchSessionCount() {
        synchronized (DISPLAY_LOCK) {
            return this.SESSIONS.size();
        }
    }

    // test/diagnostic seam — package-private so tests can observe the
    // bounded finalized-id guard without widening the public surface
    int fetchFinalizedSessionIdCount() {
        synchronized (DISPLAY_LOCK) {
            return this.FINALIZED_SESSION_IDS.size();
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

            boolean alreadyFinalized;

            synchronized (DISPLAY_LOCK) {
                alreadyFinalized = this.FINALIZED_SESSION_IDS.contains(sessionId);

                if (!alreadyFinalized && !this.SESSIONS.containsKey(sessionId))
                    this.SESSIONS.put(sessionId, new SessionFrame());
            }

            // the rejection ProcessingResult is built outside DISPLAY_LOCK:
            // result construction logs and must never run under the monitor
            if (alreadyFinalized)
                return ProcessingResult.error(LogStatus.WARNING, "Cannot register terminal progress session [" + sessionId + "] because it is already finalized.");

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

            synchronized (DISPLAY_LOCK) {
                this.SESSIONS.remove(sessionId);
                markSessionFinalized(sessionId);

                if (this.SESSIONS.isEmpty()) {
                    // no live session remains: arm the teardown commit so
                    // the footer lease and the pre-terminal stream wrapper
                    // are always released; the commit itself runs in the
                    // serialized push drain outside every lock
                    this.teardownPending = true;
                    this.teardownFinalLine = null;
                }
            }

            return pushDisplayUpdate();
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

            boolean alreadyFinalized;

            synchronized (DISPLAY_LOCK) {
                alreadyFinalized = this.FINALIZED_SESSION_IDS.contains(sessionId);

                if (!alreadyFinalized) {
                    SessionFrame sessionFrame = fetchOrCreateSessionUnsafe(sessionId);
                    sessionFrame.liveLine = footerLine;
                }
            }

            if (alreadyFinalized)
                return ProcessingResult.error(LogStatus.WARNING, "Cannot render terminal progress session [" + sessionId + "] because it is already finalized.");

            return pushDisplayUpdate();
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
            synchronized (DISPLAY_LOCK) {
                this.SESSIONS.remove(sessionId);
                markSessionFinalized(sessionId);

                if (this.SESSIONS.isEmpty()) {
                    // the last live session finalized: arm the teardown
                    // commit so the lease is released and the final line
                    // reaches scrollback; the commit runs serialized in the
                    // push drain so it can never interleave with a render
                    this.teardownPending = true;
                    this.teardownFinalLine = footerLine;
                }
            }

            return pushDisplayUpdate();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while committing terminal progress display session final frame.", e);
        }
    }

    // PUSH DRAIN — the ONLY place backend renderer callbacks run. At most
    // one thread drains at a time (pushActive under PUSH_LOCK); every
    // iteration snapshots the display state under DISPLAY_LOCK, resolves
    // and invokes the consumer renderer outside every monitor, then loops
    // once more when a concurrent mutation flagged pushPending — so pushes
    // stay strictly ordered (a stale block can never land after a newer
    // one) while a blocked renderer stalls only other pushes, never the
    // session state mutations. Callers coalesced behind an in-flight push
    // get an honest queued-success: their state change is already part of
    // the next snapshot, only the renderer outcome is not theirs to see
    private ProcessingResult<Boolean> pushDisplayUpdate() {
        boolean coalescedBehindInFlightPush;

        synchronized (this.PUSH_LOCK) {
            if (this.pushActive) {
                this.pushPending = true;
                coalescedBehindInFlightPush = true;
            }
            else {
                this.pushActive = true;
                coalescedBehindInFlightPush = false;
            }
        }

        // the coalesced result is built outside PUSH_LOCK: result
        // construction logs and must never run under a monitor (T-0002)
        if (coalescedBehindInFlightPush)
            return ProcessingResult.success(LogStatus.INFO, "Terminal progress display update was coalesced behind the in-flight push.", true);

        try {
            while (true) {
                DisplayPushAction action;
                ProcessingResult<Boolean> pushResult;

                try {
                    action = snapshotPushAction();
                    pushResult = executePushAction(action);
                }
                catch (Throwable t) {
                    // Throwable, not just Exception: an Error escaping the
                    // drain must still reach the flag reset below instead of
                    // leaving pushActive stuck and silently killing every
                    // future display push
                    pushResult = ProcessingResult.error(LogStatus.EXCEPTION, "Exception while pushing the terminal progress display update.", t);
                }

                synchronized (this.PUSH_LOCK) {
                    if (!this.pushPending) {
                        this.pushActive = false;
                        return pushResult;
                    }

                    this.pushPending = false;
                }
            }
        }
        catch (Exception e) {
            // defensive: the drain owner must never leave pushActive stuck;
            // a lost pushPending only delays the display until the next
            // session mutation, which is always followed by a fresh push
            synchronized (this.PUSH_LOCK) {
                this.pushActive = false;
                this.pushPending = false;
            }

            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while draining the terminal progress display push.", e);
        }
    }

    // must be called only under DISPLAY_LOCK — captures one consistent
    // display action; the teardown commit wins over a block rebuild because
    // it is armed only when no live session remains
    private DisplayPushAction snapshotPushAction() {
        synchronized (DISPLAY_LOCK) {
            if (this.teardownPending) {
                this.teardownPending = false;
                TerminalFooterLine commitLine = this.teardownFinalLine;
                this.teardownFinalLine = null;
                return DisplayPushAction.commit(commitLine);
            }

            List<TerminalFooterLine> orderedLines = new ArrayList<>();

            // LinkedHashMap iteration order IS the session stack order:
            // root session first, leaf last
            for (Map.Entry<String, SessionFrame> sessionEntry : this.SESSIONS.entrySet()) {
                SessionFrame sessionFrame = sessionEntry.getValue();
                if (sessionFrame != null && sessionFrame.liveLine != null)
                    orderedLines.add(sessionFrame.liveLine);
            }

            if (orderedLines.isEmpty())
                // a clear is only meaningful while a pushed footer block
                // may still be displayed; after the teardown commit (or a
                // prior clear, or a never-successful render) the backend
                // holds no footer this controller owns, so the drained
                // generation emits nothing instead of a stale clear
                return this.footerBlockVisible
                    ? DisplayPushAction.clear()
                    : DisplayPushAction.none();

            return DisplayPushAction.render(orderedLines);
        }
    }

    // runs entirely outside DISPLAY_LOCK and PUSH_LOCK: consumer renderer
    // resolution, footer-block construction (fetchTerminalWidth on the
    // backend for the collapsed-rows summary) and the backend callback
    // itself — none of it may execute under a central monitor
    private ProcessingResult<Boolean> executePushAction(
        DisplayPushAction action
    ) {
        try {
            if (action.isNoop())
                return ProcessingResult.success(LogStatus.INFO, "Terminal progress display push had no backend action for the current session state.", true);

            if (action.isCommit()) {
                LxTerminalProgressBlockRendererInt renderer = ensureBackendRenderer();
                ProcessingResult<Boolean> commitResult = renderer.commitFinal(action.getCommitLine());

                // drop the committed backend only AFTER the commit returned;
                // the next drain iteration resolves a fresh renderer for the
                // next generation, so a new session can never push through
                // the just-committed renderer. A successful commit also
                // releases the footer lease, so no pushed block can still be
                // displayed — the visibility flag drops with it (a failed
                // commit keeps the flag so a later clear stays possible)
                synchronized (DISPLAY_LOCK) {
                    if (this.AUTO_RESOLVE_BACKEND)
                        this.backendRenderer = null;

                    if (commitResult != null && Boolean.TRUE.equals(commitResult.getSuccess()))
                        this.footerBlockVisible = false;
                }

                return commitResult;
            }

            LxTerminalProgressBlockRendererInt renderer = ensureBackendRenderer();

            if (action.isClear()) {
                ProcessingResult<Boolean> clearResult = renderer.clearFooterBlock();

                // the footer is hidden only when the clear actually
                // succeeded; a failed clear keeps the flag so the next
                // empty-snapshot push retries it
                if (clearResult != null && Boolean.TRUE.equals(clearResult.getSuccess())) {
                    synchronized (DISPLAY_LOCK) {
                        this.footerBlockVisible = false;
                    }
                }

                return clearResult;
            }

            TerminalFooterBlock footerBlock = buildFooterBlock(action.getOrderedLines(), renderer);
            if (footerBlock == null || footerBlock.getLines().isEmpty())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot push terminal progress display block because the footer block could not be built.");

            ProcessingResult<Boolean> renderResult = renderer.renderFooterBlock(footerBlock);

            // the pushed block may now be displayed, so a later empty
            // snapshot may legitimately hide it again — only a successful
            // render arms that clear
            if (renderResult != null && Boolean.TRUE.equals(renderResult.getSuccess())) {
                synchronized (DISPLAY_LOCK) {
                    this.footerBlockVisible = true;
                }
            }

            return renderResult;
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while executing the terminal progress display push action.", e);
        }
    }

    // lazy backend resolution happens here — outside DISPLAY_LOCK — because
    // the resolver runs consumer-visible module code; store-if-null keeps a
    // single instance even when a getter races the push drain
    private LxTerminalProgressBlockRendererInt ensureBackendRenderer() {
        LxTerminalProgressBlockRendererInt renderer;

        synchronized (DISPLAY_LOCK) {
            renderer = this.backendRenderer;
        }

        if (renderer != null)
            return renderer;

        LxTerminalProgressBlockRendererInt resolvedRenderer = resolveBackendRenderer();

        synchronized (DISPLAY_LOCK) {
            if (this.backendRenderer == null)
                this.backendRenderer = resolvedRenderer;

            return this.backendRenderer;
        }
    }

    private TerminalFooterBlock buildFooterBlock(
        List<TerminalFooterLine> orderedLines,
        LxTerminalProgressBlockRendererInt renderer
    ) {
        try {
            int maxVisibleRows = resolveMaxVisibleRows();

            if (orderedLines.size() <= maxVisibleRows)
                return new TerminalFooterBlock(orderedLines);

            // the leaf-most rows always stay visible; excess ancestors collapse
            // into a single summary row so the block never exceeds the cap
            int hiddenRowCount = orderedLines.size() - (maxVisibleRows - 1);
            List<TerminalFooterLine> visibleLines = new ArrayList<>();

            TerminalFooterLine summaryLine = buildCollapsedRowsSummaryLine(hiddenRowCount, renderer);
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
        int hiddenRowCount,
        LxTerminalProgressBlockRendererInt renderer
    ) {
        try {
            String summaryText = COLLAPSED_ROWS_SUMMARY_PREFIX + hiddenRowCount + COLLAPSED_ROWS_SUMMARY_SUFFIX;

            int allocatedWidth = renderer == null ? TerminalProgressLineBuilderModule.resolveDefaultTerminalWidth() : renderer.fetchTerminalWidth();
            if (allocatedWidth < 1)
                allocatedWidth = TerminalProgressLineBuilderModule.resolveDefaultTerminalWidth();

            // the summary row is a synthetic zero-percent session frame so it
            // follows the same strict progress line grammar as every other row
            TerminalProgressState summaryState = new TerminalProgressState(
                "collapsed-progress-rows",
                summaryText,
                TerminalProgressMode.PERCENT,
                0,
                0,
                0,
                0,
                TerminalProgressStatus.RUNNING,
                false,
                0,
                System.nanoTime(),
                null,
                -1,
                0,
                System.nanoTime()
            );

            ProcessingResult<TerminalFooterLine> lineResult = new TerminalProgressLineBuilderModule().processing(summaryState, allocatedWidth);
            if (!lineResult.getSuccess() || lineResult.getData() == null)
                return null;

            return lineResult.getData();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the terminal progress display collapsed rows summary line.", e);
            return null;
        }
    }

    // TOOLS
    // progress-module env wiring: the visible-row cap is resolved lazily
    // from the latched ProgressModule
    // (TERMINAL_PROGRESS_MAX_VISIBLE_ROWS); an absent module reproduces
    // the built-in MAX_VISIBLE_PROGRESS_ROWS default
    private static int resolveMaxVisibleRows() {
        try {
            ProgressModule progressModule = ModuleManager.getModule(ProgressModule.class);

            if (progressModule != null && progressModule.TERMINAL_PROGRESS_MAX_VISIBLE_ROWS > 0)
                return progressModule.TERMINAL_PROGRESS_MAX_VISIBLE_ROWS;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the maximum visible progress rows.", e);
        }

        return MAX_VISIBLE_PROGRESS_ROWS;
    }

    // must be called only under DISPLAY_LOCK — bounds the finalized-id
    // guard: insertion order makes the eldest entry the eviction victim
    private void markSessionFinalized(
        String sessionId
    ) {
        this.FINALIZED_SESSION_IDS.add(sessionId);

        // eldest-first eviction: LinkedHashSet iterates in insertion order,
        // so the first element is always the oldest finalized id
        while (this.FINALIZED_SESSION_IDS.size() > MAX_FINALIZED_SESSION_IDS) {
            Iterator<String> eldestIterator = this.FINALIZED_SESSION_IDS.iterator();

            if (!eldestIterator.hasNext())
                return;

            this.FINALIZED_SESSION_IDS.remove(eldestIterator.next());
        }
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
            ProcessingResult<LxTerminalProgressRendererInt> rendererResolutionResult = new TerminalProgressRendererResolverModule().processing();

            if (rendererResolutionResult != null
                && rendererResolutionResult.getSuccess()
                && rendererResolutionResult.getData() instanceof LxTerminalProgressBlockRendererInt)
                return (LxTerminalProgressBlockRendererInt) rendererResolutionResult.getData();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the terminal progress display backend renderer.", e);
        }

        return new SimpleTerminalProgressRendererModule(TerminalProgressLineBuilderModule.resolveDefaultTerminalWidth());
    }

    // INTERNAL MODELS
    private static final class SessionFrame {

        // VARIABLES
        private TerminalFooterLine liveLine;

        // CONSTRUCTORS
        private SessionFrame(

        ) {
            this.liveLine = null;
        }
    }

    // one serialized display action produced under DISPLAY_LOCK and
    // executed outside every lock by the push drain: COMMIT carries the
    // final line (null for the unregister/deactivation path), CLEAR hides
    // the footer when no live row remains, RENDER carries the ordered
    // root->leaf live lines snapshot, NONE is the drained-generation
    // no-op emitted instead of a stale CLEAR once the footer lease is
    // already released
    private static final class DisplayPushAction {

        // VARIABLES
        private final boolean commit;
        private final boolean clear;
        private final boolean noop;
        private final TerminalFooterLine commitLine;
        private final List<TerminalFooterLine> orderedLines;

        // CONSTRUCTORS
        private DisplayPushAction(
            boolean commit,
            boolean clear,
            boolean noop,
            TerminalFooterLine commitLine,
            List<TerminalFooterLine> orderedLines
        ) {
            this.commit = commit;
            this.clear = clear;
            this.noop = noop;
            this.commitLine = commitLine;
            this.orderedLines = orderedLines;
        }

        // FACTORIES
        private static DisplayPushAction commit(
            TerminalFooterLine commitLine
        ) {
            return new DisplayPushAction(true, false, false, commitLine, null);
        }

        private static DisplayPushAction clear() {
            return new DisplayPushAction(false, true, false, null, null);
        }

        private static DisplayPushAction none() {
            return new DisplayPushAction(false, false, true, null, null);
        }

        private static DisplayPushAction render(
            List<TerminalFooterLine> orderedLines
        ) {
            return new DisplayPushAction(false, false, false, null, orderedLines);
        }

        // TOOLS
        private boolean isCommit() { return this.commit; }
        private boolean isClear() { return this.clear; }
        private boolean isNoop() { return this.noop; }
        private TerminalFooterLine getCommitLine() { return this.commitLine; }
        private List<TerminalFooterLine> getOrderedLines() { return this.orderedLines; }
    }
}
