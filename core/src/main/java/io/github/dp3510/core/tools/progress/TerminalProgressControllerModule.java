package io.github.dp3510.core.tools.progress;
// java
import java.util.ArrayList;
import java.util.List;
// mvn
// own
import io.github.dp3510.core.interfaces.lifecycle.LxTeardownInt;
import io.github.dp3510.core.interfaces.lifecycle.TeardownOwnership;
import io.github.dp3510.core.interfaces.progress.LxProgressControllerInt;
import io.github.dp3510.core.interfaces.progress.LxProgressSessionInt;
import io.github.dp3510.core.interfaces.terminal.LxTerminalProgressRendererInt;
import io.github.dp3510.core.interfaces.terminal.LxTerminalProgressRendererResolverInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// lifecycle-hardening b-03: implements LxTeardownInt so the shutdown
// teardown walk closes every still-open progress session on
// NON-exiting shutdowns — each session is driven through its existing
// completeInterrupted() abort path (final frame + blink unsubscribe +
// state latch), never a second teardown invented here.
public class TerminalProgressControllerModule implements LxProgressControllerInt, LxTeardownInt {

    // VARIABLES
    private final Object CONTROLLER_LOCK;
    private final LxTerminalProgressRendererResolverInt RENDERER_RESOLVER;
    private final TerminalProgressLineBuilderModule LINE_BUILDER;

    // sessions stay in start order which is always ancestor-before-
    // descendant, so the list order doubles as the root->leaf stack order;
    // final sessions are removed lazily on the next registry access so the
    // registry never leaks completed sessions
    //
    // ur-08c disposition: NOT-A-REGISTRY (concurrency structure, documented
    // in plan/universal-registry/research/ur-08-disposition.md). SESSIONS is
    // an ordered live-session stack, not a named-key store: sessions are
    // resolved by object identity and by max depth, the lazy purge needs a
    // real removal (a RegistryModule remove() leaves a REMOVED tombstone
    // that retains the session payload for the registry lifetime — a RAM
    // leak on this hot path), and every access must stay serialized on
    // CONTROLLER_LOCK for parent-resolution atomicity. No consumer
    // RegistryModule store is registered for this list.
    private final List<ProgressSession> SESSIONS;

    // every session this controller spawns shares the one composite display;
    // it is created lazily and resolves its single real backend renderer on
    // first use, exactly like the old per-session resolver did
    private TerminalProgressDisplayControllerModule displayController;

    private long nextProgressId;

    // lifecycle-hardening b-03: set under CONTROLLER_LOCK by stop()
    // after the open-session sweep; a repeated call is a success no-op
    private volatile boolean STOPPED;

    // CONSTRUCTORS
    public TerminalProgressControllerModule() {
        this(new TerminalProgressRendererResolverModule(), new TerminalProgressLineBuilderModule());
    }

    public TerminalProgressControllerModule(
        LxTerminalProgressRendererResolverInt rendererResolver,
        TerminalProgressLineBuilderModule lineBuilder
    ) {
        this(rendererResolver, lineBuilder, null);
    }

    public TerminalProgressControllerModule(
        LxTerminalProgressRendererResolverInt rendererResolver,
        TerminalProgressLineBuilderModule lineBuilder,
        TerminalProgressDisplayControllerModule displayController
    ) {
        this.CONTROLLER_LOCK = new Object();
        this.RENDERER_RESOLVER = rendererResolver == null ? new TerminalProgressRendererResolverModule() : rendererResolver;
        this.LINE_BUILDER = lineBuilder == null ? new TerminalProgressLineBuilderModule() : lineBuilder;

        this.SESSIONS = new ArrayList<>();
        this.displayController = displayController;
        this.nextProgressId = 0;
        this.STOPPED = false;
    }

    // VALIDATORS
    private boolean validateInputArgs(
        String progressName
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

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating terminal progress controller input arguments.", e);
            return false;
        }
    }

    private boolean validateInputArgs(
        String progressName,
        long totalSteps
    ) {
        try {
            if (!validateInputArgs(progressName))
                return false;

            if (totalSteps < 1) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [totalSteps] has an invalid value [" + totalSteps + "].");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating terminal progress controller step input arguments.", e);
            return false;
        }
    }

    private boolean validateInputArgs(
        String progressName,
        String progressDescription
    ) {
        try {
            if (!validateInputArgs(progressName))
                return false;

            if (!validateProgressDescriptionInputArg(progressDescription))
                return false;

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating terminal progress controller description input arguments.", e);
            return false;
        }
    }

    private boolean validateInputArgs(
        String progressName,
        long totalSteps,
        String progressDescription
    ) {
        try {
            if (!validateInputArgs(progressName, totalSteps))
                return false;

            if (!validateProgressDescriptionInputArg(progressDescription))
                return false;

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating terminal progress controller step description input arguments.", e);
            return false;
        }
    }

    private boolean validateProgressDescriptionInputArg(
        String progressDescription
    ) {
        try {
            if (progressDescription == null)
                return true;

            if (progressDescription.trim().isEmpty())
                return true;

            if (containsUnsafeControlCharacters(progressDescription)) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [progressDescription] contains control characters.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating terminal progress description input argument.", e);
            return false;
        }
    }

    // IMPL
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
        try {
            if (!validateInputArgs(progressName, progressDescription))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            return startProgressInternal(progressName, TerminalProgressMode.PERCENT, 0, progressDescription, null);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while starting terminal progress.", e);
        }
    }

    @Override
    public ProcessingResult<LxProgressSessionInt> startStepProgress(
        String progressName,
        long totalSteps
    ) {
        return startStepProgress(progressName, totalSteps, null);
    }

    @Override
    public ProcessingResult<LxProgressSessionInt> startProgress(
        String progressName,
        String progressDescription,
        LxProgressSessionInt parentProgress
    ) {
        try {
            if (!validateInputArgs(progressName, progressDescription))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            return startProgressInternal(progressName, TerminalProgressMode.PERCENT, 0, progressDescription, parentProgress);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while starting nested terminal progress.", e);
        }
    }

    @Override
    public ProcessingResult<LxProgressSessionInt> startStepProgress(
        String progressName,
        long totalSteps,
        String progressDescription
    ) {
        try {
            if (!validateInputArgs(progressName, totalSteps, progressDescription))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            return startProgressInternal(progressName, TerminalProgressMode.STEPS, totalSteps, progressDescription, null);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while starting terminal step progress.", e);
        }
    }

    @Override
    public ProcessingResult<LxProgressSessionInt> startStepProgress(
        String progressName,
        long totalSteps,
        String progressDescription,
        LxProgressSessionInt parentProgress
    ) {
        try {
            if (!validateInputArgs(progressName, totalSteps, progressDescription))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            return startProgressInternal(progressName, TerminalProgressMode.STEPS, totalSteps, progressDescription, parentProgress);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while starting nested terminal step progress.", e);
        }
    }

    @Override
    public boolean hasActiveProgress() {
        synchronized (CONTROLLER_LOCK) {
            purgeFinalSessionsUnsafe();
            return !this.SESSIONS.isEmpty();
        }
    }

    @Override
    public TerminalProgressState fetchActiveState() {
        synchronized (CONTROLLER_LOCK) {
            purgeFinalSessionsUnsafe();

            ProgressSession innermostSession = fetchInnermostSessionUnsafe();
            if (innermostSession == null)
                return null;

            return innermostSession.progress.fetchState();
        }
    }

    @Override
    public List<TerminalProgressState> fetchActiveStates() {
        List<TerminalProgressState> activeStates = new ArrayList<>();

        synchronized (CONTROLLER_LOCK) {
            purgeFinalSessionsUnsafe();

            for (int i = 0; i < this.SESSIONS.size(); i++)
                activeStates.add(this.SESSIONS.get(i).progress.fetchState());
        }

        return activeStates;
    }

    // package-private diagnostic seam for tests: purges final sessions and
    // returns the live registry size so lazy removal stays observable
    int fetchLiveSessionCount() {
        synchronized (CONTROLLER_LOCK) {
            purgeFinalSessionsUnsafe();
            return this.SESSIONS.size();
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

    private ProcessingResult<LxProgressSessionInt> startProgressInternal(
        String progressName,
        TerminalProgressMode mode,
        long totalSteps,
        String progressDescription,
        LxProgressSessionInt parentProgress
    ) {
        String trimmedProgressName = progressName.trim();
        String normalizedProgressDescription = normalizeProgressDescription(progressDescription);

        TerminalProgressDisplayControllerModule controllerDisplay = fetchDisplayController();
        LxTerminalProgressRendererInt renderer = resolveRenderer(controllerDisplay);

        // only facades bound to this controller's own display take part in the
        // composite block; resolvers that ignore the display-aware overload
        // keep producing standalone renderers exactly like before
        String displaySessionId = null;
        if (renderer instanceof NestedTerminalProgressSessionRendererModule) {
            NestedTerminalProgressSessionRendererModule sessionRenderer = (NestedTerminalProgressSessionRendererModule) renderer;

            if (sessionRenderer.fetchDisplayController() == controllerDisplay)
                displaySessionId = sessionRenderer.fetchSessionId();
        }

        TerminalProgressModule createdProgress = null;

        synchronized (CONTROLLER_LOCK) {
            purgeFinalSessionsUnsafe();

            ProgressSession parentSession = null;

            if (parentProgress == null) {
                // implicit parent: the innermost (deepest) live session, so a
                // plain second start nests as a child with no signature change
                parentSession = fetchInnermostSessionUnsafe();
            }
            else {
                parentSession = fetchSessionByProgressUnsafe(parentProgress);

                if (parentSession == null)
                    return ProcessingResult.error(LogStatus.WARNING, "Cannot start terminal progress [" + trimmedProgressName + "] because the parent progress is not a live session of this controller.");
            }

            this.nextProgressId++;
            createdProgress = new TerminalProgressModule("terminal-progress-" + this.nextProgressId, trimmedProgressName, mode, totalSteps, renderer, LINE_BUILDER, normalizedProgressDescription);

            // the display session is registered before the first frame so the
            // composite block keeps the root->leaf row order pinned at start
            // order even when renders race on different threads
            if (displaySessionId != null) {
                ProcessingResult<Boolean> registerSessionResult = controllerDisplay.registerSession(displaySessionId);

                if (!registerSessionResult.getSuccess())
                    return ProcessingResult.error(LogStatus.ERROR, "Cannot start terminal progress [" + trimmedProgressName + "] because its display session could not be registered.");
            }

            this.SESSIONS.add(new ProgressSession(createdProgress, parentSession, parentSession == null ? 0 : parentSession.depth + 1));
        }

        createdProgress.renderInitial();

        if (normalizedProgressDescription != null)
            return ProcessingResult.success(LogStatus.INFO, "Terminal progress [" + trimmedProgressName + "] was started: " + normalizedProgressDescription + ".", createdProgress);

        return ProcessingResult.success(LogStatus.INFO, "Terminal progress [" + trimmedProgressName + "] was started.", createdProgress);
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

    private TerminalProgressDisplayControllerModule fetchDisplayController() {
        synchronized (CONTROLLER_LOCK) {
            if (this.displayController == null)
                this.displayController = new TerminalProgressDisplayControllerModule();

            return this.displayController;
        }
    }

    private LxTerminalProgressRendererInt resolveRenderer(
        TerminalProgressDisplayControllerModule displayController
    ) {
        ProcessingResult<LxTerminalProgressRendererInt> rendererResolutionResult = null;

        try {
            rendererResolutionResult = RENDERER_RESOLVER.processing(displayController);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving terminal progress renderer.", e);
        }

        if (rendererResolutionResult != null && rendererResolutionResult.getSuccess() && rendererResolutionResult.getData() != null)
            return rendererResolutionResult.getData();

        if (rendererResolutionResult != null && rendererResolutionResult.getSuccess())
            ProcessingResult.error(LogStatus.ERROR, "The terminal progress renderer resolver returned a null renderer.");

        return new SimpleTerminalProgressRendererModule(TerminalProgressLineBuilderModule.resolveDefaultTerminalWidth());
    }

    // must be called only under CONTROLLER_LOCK; every remaining session is
    // non-final, so the deepest entry is the innermost live session and the
    // latest one wins depth ties
    private ProgressSession fetchInnermostSessionUnsafe() {
        ProgressSession innermostSession = null;

        for (int i = 0; i < this.SESSIONS.size(); i++) {
            ProgressSession candidateSession = this.SESSIONS.get(i);

            if (innermostSession == null || candidateSession.depth >= innermostSession.depth)
                innermostSession = candidateSession;
        }

        return innermostSession;
    }

    // must be called only under CONTROLLER_LOCK; the parent must be a session
    // this controller spawned and still live, anything else is rejected
    private ProgressSession fetchSessionByProgressUnsafe(
        LxProgressSessionInt parentProgress
    ) {
        for (int i = 0; i < this.SESSIONS.size(); i++) {
            if (this.SESSIONS.get(i).progress == parentProgress)
                return this.SESSIONS.get(i);
        }

        return null;
    }

    // must be called only under CONTROLLER_LOCK
    private void purgeFinalSessionsUnsafe() {
        for (int i = this.SESSIONS.size() - 1; i >= 0; i--) {
            TerminalProgressState sessionState = this.SESSIONS.get(i).progress.fetchState();

            if (sessionState != null && sessionState.isFinal())
                this.SESSIONS.remove(i);
        }
    }

    // lifecycle-hardening b-03 — teardown ownership: the progress
    // controller is core infrastructure; teardownOrder +10 places the
    // session sweep AFTER the execution engine (manager -1, pool 0) so
    // drain-straggler workers can still emit progress while the walk
    // tears down, and BEFORE the terminal surface (+20) which renders
    // the final frames these completions produce
    @Override
    public TeardownOwnership teardownOwnership() {
        return TeardownOwnership.CORE_INFRA;
    }

    @Override
    public int teardownOrder() {
        return 10;
    }

    // lifecycle-hardening b-03 — shutdown teardown: snapshots the live
    // session list under CONTROLLER_LOCK, then drives EVERY still-open
    // session through its existing completeInterrupted() abort path —
    // the same close used for interrupted runs, so final-frame render,
    // blink-clock unsubscribe and the isFinal latch all reuse proven
    // code (no second teardown invented). Per-session failures are
    // isolated and counted; the registry is cleared afterwards so no
    // session object survives the walk. Idempotent: the STOPPED flag
    // under the same monitor makes a second call a success no-op.
    @Override
    public ProcessingResult<Boolean> stop() {
        List<ProgressSession> openSessions;

        synchronized (CONTROLLER_LOCK) {
            if (this.STOPPED)
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The terminal progress controller was already stopped.", true);

            this.STOPPED = true;
            // purge completed sessions BEFORE the snapshot: a session
            // that already reached a final state needs no interruption,
            // and completeInterrupted() on it is NOT idempotent — it
            // returns the "already final" WARNING and would be counted
            // as a failed session (observed: [ui-sdk-bootstrap] reported
            // failed at every shutdown)
            purgeFinalSessionsUnsafe();
            openSessions = new ArrayList<>(this.SESSIONS);
        }

        int interruptedSessions = 0;
        int failedSessions = 0;

        for (int i = 0; i < openSessions.size(); i++) {
            ProgressSession session = openSessions.get(i);

            try {
                ProcessingResult<TerminalProgressState> completionResult = session.progress.completeInterrupted();

                if (completionResult != null && completionResult.getSuccess())
                    interruptedSessions++;
                else {
                    // a racing completer may have finalized the session
                    // between the purge and this call — completeInterrupted
                    // then reports "already final"; a final-state session is
                    // closed, not failed
                    TerminalProgressState racedState = session.progress.fetchState();

                    if (racedState != null && racedState.isFinal())
                        interruptedSessions++;
                    else
                        failedSessions++;
                }
            }
            catch (Exception e) {
                failedSessions++;
                ProcessingResult.error(LogStatus.EXCEPTION, "Exception while interrupting terminal progress session [" + i + "] during shutdown.", e);
            }
        }

        synchronized (CONTROLLER_LOCK) {
            this.SESSIONS.clear();
        }

        if (failedSessions > 0)
            return ProcessingResult.success(LogStatus.WARNING, "The terminal progress controller stopped; interrupted sessions [" + interruptedSessions + "], failed sessions [" + failedSessions + "].", true);

        return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The terminal progress controller stopped; interrupted sessions [" + interruptedSessions + "].", true);
    }

    // INTERNAL MODELS
    private static final class ProgressSession {

        // VARIABLES
        private final TerminalProgressModule progress;
        private final ProgressSession parent;
        private final int depth;

        // CONSTRUCTORS
        private ProgressSession(
            TerminalProgressModule progress,
            ProgressSession parent,
            int depth
        ) {
            this.progress = progress;
            this.parent = parent;
            this.depth = depth;
        }
    }
}
