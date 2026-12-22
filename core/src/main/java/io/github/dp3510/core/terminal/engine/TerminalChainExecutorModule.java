package io.github.dp3510.core.terminal.engine;
// java
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.commands.LxCommandControllerInt;
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.interfaces.terminal.LxTerminalInt;
import io.github.dp3510.core.modules.TerminalConfigurationsModule;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.terminal.engine.TerminalApprovalControllerModule.ApprovalDecision;
import io.github.dp3510.core.terminal.engine.TerminalApprovalControllerModule.SegmentApproval;
import io.github.dp3510.core.terminal.invocation.ChainGate;
import io.github.dp3510.core.terminal.invocation.TerminalCommandChain;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.terminal.invocation.TerminalCommandSegment;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

/**
 * Terminal chain executor (command-line-engine.md §5): dispatches one
 * parsed {@link TerminalCommandChain} segment-by-segment, in order, on
 * a dedicated per-chain daemon thread
 * {@code "terminal-command-chain-<n>"}. {@link #execute} returns
 * immediately after the thread starts — the TERMINAL thread keeps
 * reading input while chains run, and MULTIPLE chains may execute
 * concurrently (ruling R3); interactive-slot exclusivity stays governed
 * by the command controller's single-active-interactive-command rule
 * (a second interactive segment is REJECTED by
 * {@code startCommand} — immediate error, never a block).
 *
 * <p><b>Gating (spec §5):</b> BOTH {@code &&} ({@link ChainGate#ON_SUCCESS})
 * and {@code &&*} ({@link ChainGate#ALWAYS}) are sequential — each
 * dispatched segment still gets its own {@code terminal-command-<name>}
 * thread via {@code controller.startCommand} and the chain thread waits
 * for it via {@code controller.awaitCommandCompletion(invocation,
 * TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS)}. {@code &&} additionally gates on
 * the segment's truthful {@code ProcessingResult<Boolean>} outcome
 * ({@code data==true} = SUCCESS); {@code &&*} dispatches regardless.
 * A skipped (declined/gated/meta-outcome) or failed segment leaves the
 * chain in NOT-SUCCEEDED state, so {@code &&} successors cascade-skip
 * while {@code &&*} successors still run — bash-faithful
 * ({@code &&}≙bash {@code &&}, {@code &&*}≙bash {@code ;}).
 *
 * <p><b>Approvals:</b> decisions are collected UP-FRONT on the terminal
 * thread by {@code TerminalApprovalControllerModule.approveChain} and
 * handed to {@link #execute(TerminalCommandChain, List)} as an
 * index-aligned {@link SegmentApproval} list. {@link ApprovalDecision#APPROVED}
 * segments dispatch {@code approval.fetchInvocation()} — the approved
 * and/or {@code --change-args}-patched copy; {@link ApprovalDecision#DECLINED}
 * and {@link ApprovalDecision#SKIPPED} (SHOW_HELP/REJECT meta outcomes)
 * are NOT-RUN and never dispatched. The degraded
 * {@link #execute(TerminalCommandChain)} path (null approvals) applies
 * the trigger rule R1 without prompting: {@code approved==true} or an
 * empty argument map dispatches, anything else is NOT-RUN — fail-safe,
 * never dispatches an unapproved arg-bearing invocation.
 *
 * <p><b>Outcome seam (spec-silent — pinned here for engine-04b/loop-01):</b>
 * {@code awaitCommandCompletion} reports only completion, not the
 * command's {@code ProcessingResult<Boolean>}; that outcome lives in
 * the command controller's bounded invocationId→outcome map (contract
 * §1.7 / engine §6) which exposes NO contract fetch method. The
 * executor therefore declares {@link ChainSegmentOutcomeInt} — the
 * engine-04b controller satisfies it by implementing the interface (or
 * loop-01 injects an equivalent lambda). Resolution order: injected
 * constructor arg → resolved {@code LxCommandControllerInt instanceof
 * ChainSegmentOutcomeInt} → {@code null} = degraded mode where a
 * completed await maps to FAILURE-for-gating with a loud warning (the
 * executor NEVER runs {@code &&} successors on an unverified outcome).
 * A {@code null} outcome fetch likewise maps to FAILURE.
 *
 * <p><b>Failure isolation & observability (spec §9):</b> every segment
 * runs inside its own try/catch — a {@code Throwable} becomes a FAILED
 * segment and the chain continues per its gates; the chain thread
 * itself is wrapped so nothing escapes. One MESSAGE is emitted per
 * segment ({@code "chain segment [i/n] <name> dispatched|skipped|
 * failed"}) and a terminal summary line reports
 * dispatched/skipped/succeeded/failed counts — skipped segments are
 * counted and printed, never silent. An interrupted chain thread aborts
 * the remaining segments (counted skipped) with a WARNING.
 *
 * <p><b>Timeout:</b> {@code TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS}
 * (default 300000) is resolved lazily via
 * {@code ModuleManager.getModule(TerminalConfigurationsModule.class)}
 * with the absent-module default pattern; a timeout/evicted/untracked
 * await maps to FAILURE for {@code &&} gating (a hung command fails
 * its {@code &&} chain rather than blocking forever — spec §5).
 *
 * <p>Thread safety: the executor is stateless apart from the chain-id
 * {@link AtomicLong}; all mutable state lives on the single chain
 * thread. No {@code ProcessingResult} is constructed inside any
 * controller lock (T-0002) — the executor holds no locks at all.
 *
 * @since 2.0.0-beta
 */
public class TerminalChainExecutorModule {

    // CONSTANTS
    /** Default per-segment completion timeout — spec §8 {@code TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS}. */
    public static final long DEFAULT_CHAIN_SEGMENT_TIMEOUT_MS = 300000L;

    // VARIABLES
    private final LxCommandControllerInt INJECTED_COMMAND_CONTROLLER;
    private final LxTerminalInt INJECTED_TERMINAL;
    private final ChainSegmentOutcomeInt INJECTED_OUTCOME_SOURCE;
    private final boolean daemonThreads;
    private final AtomicLong CHAIN_SEQUENCE = new AtomicLong();

    // CONSTRUCTORS
    /**
     * Production constructor: controller, terminal facade and outcome
     * source are all resolved lazily per chain — the controller via
     * {@code ModuleManager.getTerminal().fetchCommandController()}, the
     * facade via {@code ModuleManager.getTerminal()}, the outcome source
     * via the {@code instanceof ChainSegmentOutcomeInt} check (or
     * degraded mode when the controller does not implement it). Chain
     * threads are DAEMONS by default — a transient chain must never pin
     * JVM exit.
     */
    public TerminalChainExecutorModule(

    ) {
        this(null, null, null, true);
    }

    /**
     * Explicit constructor for wiring/tests.
     *
     * @param commandController the dispatch controller
     *        ({@code startCommand}/{@code awaitCommandCompletion});
     *        {@code null} resolves lazily via
     *        {@code ModuleManager.getTerminal().fetchCommandController()}
     *        per chain
     * @param terminal the terminal facade for command lookup;
     *        {@code null} resolves lazily via
     *        {@code ModuleManager.getTerminal()} per chain
     * @param segmentOutcomeSource seam returning the per-dispatch
     *        {@code ProcessingResult<Boolean>} outcome; {@code null}
     *        falls back to the resolved controller when it implements
     *        {@link ChainSegmentOutcomeInt}, else degraded mode
     * @param daemonThreads {@code true} marks chain threads as daemon —
     *        mirrors {@code TerminalCommandControllerModule}'s ctor flag
     */
    public TerminalChainExecutorModule(
        LxCommandControllerInt commandController,
        LxTerminalInt terminal,
        ChainSegmentOutcomeInt segmentOutcomeSource,
        boolean daemonThreads
    ) {
        this.INJECTED_COMMAND_CONTROLLER = commandController;
        this.INJECTED_TERMINAL = terminal;
        this.INJECTED_OUTCOME_SOURCE = segmentOutcomeSource;
        this.daemonThreads = daemonThreads;
    }

    // EXECUTE — async dispatch (spec §5: the terminal thread returns to
    // the input loop immediately; the chain runs on its own thread)
    /**
     * Degraded entry point: executes the chain with NO collected
     * approvals — each segment's dispatchability is derived from
     * trigger rule R1 without prompting (see class javadoc). Production
     * callers MUST use
     * {@link #execute(TerminalCommandChain, List)} with
     * {@code TerminalApprovalControllerModule.approveChain} output.
     *
     * @param chain the parsed chain; must not be {@code null}
     * @return success when the chain thread was started; an error
     *         {@link ProcessingResult} on invalid input or thread-start
     *         failure
     */
    public ProcessingResult<Boolean> execute(
        TerminalCommandChain chain
    ) {
        return execute(chain, null);
    }

    /**
     * Starts the chain on a dedicated
     * {@code "terminal-command-chain-<n>"} thread and returns
     * immediately.
     *
     * @param chain the parsed chain; must not be {@code null} and must
     *        carry at least one segment
     * @param approvals index-aligned {@link SegmentApproval} decisions
     *        from {@code approveChain}; {@code null} (or a short list —
     *        missing entries degrade per-segment) engages the
     *        no-prompt trigger-rule fallback
     * @return success when the chain thread was started; an error
     *         {@link ProcessingResult} on invalid input or thread-start
     *         failure
     */
    public ProcessingResult<Boolean> execute(
        TerminalCommandChain chain,
        List<SegmentApproval> approvals
    ) {
        try {
            if (chain == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot execute a null terminal command chain.");

            List<TerminalCommandSegment> segments = chain.fetchSegments();
            if (segments == null || segments.isEmpty())
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot execute an empty terminal command chain.");

            // conc-M5/S1: every spawned chain thread must hold a
            // concurrency-gate permit (TERMINAL_MAX_CONCURRENT_COMMANDS,
            // shared with command threads) — fail-fast rejection, never
            // a queued wait; released in runChainSafely's finally
            if (!TerminalConcurrencyGateModule.tryAcquireCommandPermit())
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot execute the terminal command chain: the"
                        + " terminal command concurrency limit ["
                        + TerminalConcurrencyGateModule
                            .resolveMaxConcurrentCommands()
                        + "] (TERMINAL_MAX_CONCURRENT_COMMANDS) is saturated.");

            // from here on the permit is owned by THIS call until the
            // chain thread starts (then by the thread, released in
            // runChainSafely's finally); ANY failure before
            // chainThread.start() releases it here
            try {
                final long chainId = this.CHAIN_SEQUENCE.incrementAndGet();
                final String threadName = "terminal-command-chain-" + chainId;

                Thread chainThread = new Thread(new Runnable() {
                    @Override
                    public void run() {
                        runChainSafely(chain, approvals, threadName);
                    }
                });
                chainThread.setName(threadName);
                chainThread.setDaemon(this.daemonThreads);

                chainThread.start();

                return ProcessingResult.success(LogStatus.MESSAGE,
                    "Terminal command chain [" + threadName + "] started with "
                        + segments.size() + " segment(s).",
                    true);
            }
            catch (RuntimeException e) {
                TerminalConcurrencyGateModule.releaseCommandPermit();
                throw e;
            }
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while starting the terminal command chain.", e);
        }
    }

    // CHAIN RUN (executes on the chain thread)
    private void runChainSafely(
        TerminalCommandChain chain,
        List<SegmentApproval> approvals,
        String threadName
    ) {
        try {
            runChain(chain, approvals, threadName);
        }
        catch (Throwable t) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Throwable while executing terminal command chain ["
                    + threadName + "].", t);
        }
        finally {
            // conc-M5/S1: the chain thread's concurrency-gate permit is
            // released on EVERY exit path — the permit covers the
            // chain thread's whole lifetime, not just dispatch
            TerminalConcurrencyGateModule.releaseCommandPermit();
        }
    }

    private void runChain(
        TerminalCommandChain chain,
        List<SegmentApproval> approvals,
        String threadName
    ) {
        List<TerminalCommandSegment> segments = chain.fetchSegments();
        int total = segments != null ? segments.size() : 0;

        LxCommandControllerInt commandController = resolveCommandController();
        LxTerminalInt terminal = resolveTerminal();

        if (commandController == null) {
            ProcessingResult.error(LogStatus.ERROR,
                "Terminal command chain [" + threadName
                    + "] aborted: no command controller available; "
                    + total + " segment(s) not run.");
            return;
        }

        ChainSegmentOutcomeInt outcomeSource =
            resolveOutcomeSource(commandController);
        long segmentTimeoutMs = resolveChainSegmentTimeoutMillis();

        int dispatched = 0;
        int skipped = 0;
        int succeeded = 0;
        int failed = 0;
        boolean previousSucceeded = true;
        boolean aborted = false;

        for (int i = 0; i < total; i++) {
            // an interrupted chain thread aborts the remaining segments
            // rather than starting new work on a dead worker
            if (Thread.currentThread().isInterrupted()) {
                ProcessingResult.error(LogStatus.WARNING,
                    "Terminal command chain [" + threadName
                        + "] interrupted; remaining segment(s) skipped.");
                skipped += total - i;
                aborted = true;
                break;
            }

            TerminalCommandSegment segment = segments.get(i);
            SegmentApproval approval = approvals != null && i < approvals.size()
                ? approvals.get(i)
                : null;

            SegmentResult result;
            try {
                result = runSegment(
                    i, total, segment, approval,
                    commandController, terminal,
                    outcomeSource, segmentTimeoutMs,
                    previousSucceeded);
            }
            catch (Throwable t) {
                // per-segment failure isolation: one bad segment never
                // kills the chain thread; gates still apply
                ProcessingResult.error(LogStatus.EXCEPTION,
                    "Throwable while running terminal command chain segment ["
                        + (i + 1) + "/" + total + "].", t);
                result = SegmentResult.FAILED;
            }

            switch (result) {
                case SUCCEEDED:
                    dispatched++;
                    succeeded++;
                    previousSucceeded = true;
                    break;
                case FAILED:
                    dispatched++;
                    failed++;
                    previousSucceeded = false;
                    break;
                case SKIPPED:
                default:
                    skipped++;
                    previousSucceeded = false;
                    break;
            }
        }

        ProcessingResult.success(LogStatus.MESSAGE,
            "Terminal command chain [" + threadName + "] finished: "
                + dispatched + " dispatched, " + skipped + " skipped, "
                + succeeded + " succeeded, " + failed + " failed"
                + (aborted ? " (aborted by interrupt)" : "") + ".");
    }

    // ONE SEGMENT — decision → gate → resolve → dispatch → await → outcome
    private SegmentResult runSegment(
        int index,
        int total,
        TerminalCommandSegment segment,
        SegmentApproval approval,
        LxCommandControllerInt commandController,
        LxTerminalInt terminal,
        ChainSegmentOutcomeInt outcomeSource,
        long segmentTimeoutMs,
        boolean previousSucceeded
    ) {
        if (segment == null) {
            ProcessingResult.error(LogStatus.WARNING,
                "Terminal command chain segment [" + (index + 1) + "/"
                    + total + "] carries no segment; skipped.");
            return SegmentResult.SKIPPED;
        }

        TerminalCommandInvocation segmentInvocation = segment.fetchInvocation();
        TerminalCommandInvocation invocation = approval != null
            && approval.fetchInvocation() != null
            ? approval.fetchInvocation()
            : segmentInvocation;

        String commandName = invocation != null
            ? invocation.fetchCommandName()
            : null;
        String displayName = commandName != null && !commandName.isEmpty()
            ? commandName
            : "?";

        // 1) approval decision — APPROVED is required for dispatch;
        //    DECLINED/SKIPPED are NOT-RUN (declined counts as
        //    not-succeeded for && gating; &&* successors still run)
        ApprovalDecision decision = approval != null
            && approval.fetchDecision() != null
            ? approval.fetchDecision()
            : resolveDegradedDecision(invocation);

        if (decision != ApprovalDecision.APPROVED) {
            ProcessingResult.success(LogStatus.MESSAGE,
                "chain segment [" + (index + 1) + "/" + total + "] "
                    + displayName + " skipped ("
                    + (decision == ApprovalDecision.DECLINED
                        ? "declined/not approved" : "meta outcome")
                    + ").");
            return SegmentResult.SKIPPED;
        }

        // 2) gate — && dispatches only after a succeeded predecessor;
        //    &&* (ALWAYS) and FIRST are unconditional
        ChainGate gate = segment.fetchGate();
        if (gate == ChainGate.ON_SUCCESS && !previousSucceeded) {
            ProcessingResult.success(LogStatus.MESSAGE,
                "chain segment [" + (index + 1) + "/" + total + "] "
                    + displayName + " skipped (&& gate: predecessor"
                    + " did not succeed).");
            return SegmentResult.SKIPPED;
        }

        if (invocation == null) {
            ProcessingResult.error(LogStatus.ERROR,
                "chain segment [" + (index + 1) + "/" + total + "] "
                    + displayName + " failed: no invocation to dispatch.");
            return SegmentResult.FAILED;
        }

        // 3) resolve the command — unknown names fail THIS segment only
        LxCommandInt command = null;
        try {
            if (terminal != null && commandName != null)
                command = terminal.fetchCommand(commandName);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while resolving terminal command ["
                    + commandName + "] for chain dispatch.", e);
        }

        if (command == null) {
            ProcessingResult.error(LogStatus.ERROR,
                "chain segment [" + (index + 1) + "/" + total + "] "
                    + displayName + " failed: command is not registered.");
            return SegmentResult.FAILED;
        }

        // 4) dispatch on the command's own dedicated thread
        ProcessingResult<Boolean> startResult;
        try {
            startResult = commandController.startCommand(invocation, command);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while starting terminal command [" + commandName
                    + "] for chain segment [" + (index + 1) + "/" + total
                    + "].", e);
            return SegmentResult.FAILED;
        }

        if (startResult == null
            || !Boolean.TRUE.equals(startResult.getSuccess())
            || !Boolean.TRUE.equals(startResult.getData())) {
            ProcessingResult.error(LogStatus.WARNING,
                "chain segment [" + (index + 1) + "/" + total + "] "
                    + displayName + " failed to dispatch: "
                    + (startResult != null ? startResult.getMessage()
                        : "startCommand returned no result"));
            return SegmentResult.FAILED;
        }

        ProcessingResult.success(LogStatus.MESSAGE,
            "chain segment [" + (index + 1) + "/" + total + "] "
                + displayName + " dispatched (invocation ["
                + invocation.fetchInvocationId() + "]).");

        // 5) bounded wait for THIS segment's completion — timeout,
        //    cap-eviction, untracked/"programmatic" ids and interrupts
        //    all map to FAILURE for && gating
        boolean completed;
        try {
            completed = commandController.awaitCommandCompletion(
                invocation, segmentTimeoutMs);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while awaiting terminal command [" + commandName
                    + "] completion for chain segment [" + (index + 1)
                    + "/" + total + "].", e);
            return SegmentResult.FAILED;
        }

        if (!completed) {
            ProcessingResult.error(LogStatus.WARNING,
                "chain segment [" + (index + 1) + "/" + total + "] "
                    + displayName + " failed: command did not complete"
                    + " within " + segmentTimeoutMs + " ms (timeout,"
                    + " evicted, untracked or interrupted).");
            return SegmentResult.FAILED;
        }

        // 6) truthful outcome — data==true is the && gate signal
        ProcessingResult<Boolean> outcome = fetchSegmentOutcome(
            outcomeSource, invocation);

        if (outcome != null
            && Boolean.TRUE.equals(outcome.getSuccess())
            && Boolean.TRUE.equals(outcome.getData())) {
            ProcessingResult.success(LogStatus.MESSAGE,
                "chain segment [" + (index + 1) + "/" + total + "] "
                    + displayName + " succeeded.");
            return SegmentResult.SUCCEEDED;
        }

        ProcessingResult.error(LogStatus.WARNING,
            "chain segment [" + (index + 1) + "/" + total + "] "
                + displayName + " failed: command outcome was not"
                + " successful"
                + (outcome == null ? " (no outcome recorded)" : "")
                + ".");
        return SegmentResult.FAILED;
    }

    // OUTCOME SEAM — the dispatch outcome lives in the controller's
    // bounded invocationId→ProcessingResult map (contract §1.7); the
    // seam consumes/returns it. null outcome = unknown → FAILURE.
    private ProcessingResult<Boolean> fetchSegmentOutcome(
        ChainSegmentOutcomeInt outcomeSource,
        TerminalCommandInvocation invocation
    ) {
        if (outcomeSource == null) {
            ProcessingResult.error(LogStatus.WARNING,
                "No terminal chain segment outcome source is wired;"
                    + " treating the completed dispatch of ["
                    + invocation.fetchInvocationId()
                    + "] as NOT successful for && gating.");
            return null;
        }

        try {
            return outcomeSource.fetchSegmentOutcome(invocation);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while fetching the terminal command outcome for ["
                    + invocation.fetchInvocationId() + "].", e);
            return null;
        }
    }

    // DEGRADED APPROVAL DECISION — only used when no SegmentApproval was
    // supplied (execute(chain) / short approvals list): trigger rule R1
    // WITHOUT prompting — approved invocations and bare (zero supplied
    // arg) invocations are dispatchable; anything else is NOT-RUN.
    private static ApprovalDecision resolveDegradedDecision(
        TerminalCommandInvocation invocation
    ) {
        if (invocation == null)
            return ApprovalDecision.DECLINED;

        if (invocation.fetchApproved())
            return ApprovalDecision.APPROVED;

        Map<String, String> arguments = invocation.fetchArguments();
        if (arguments == null || arguments.isEmpty())
            return ApprovalDecision.APPROVED;

        return ApprovalDecision.DECLINED;
    }

    // RESOLUTION — lazy ModuleManager lookups with absent-module
    // degradation (same pattern as the approval controller's cap lookup)
    private LxCommandControllerInt resolveCommandController(
    ) {
        if (this.INJECTED_COMMAND_CONTROLLER != null)
            return this.INJECTED_COMMAND_CONTROLLER;

        try {
            TerminalModule terminalModule = ModuleManager.getTerminal();
            return terminalModule != null
                ? terminalModule.fetchCommandController()
                : null;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while resolving the terminal command controller.", e);
            return null;
        }
    }

    private LxTerminalInt resolveTerminal(
    ) {
        if (this.INJECTED_TERMINAL != null)
            return this.INJECTED_TERMINAL;

        try {
            return ModuleManager.getTerminal();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while resolving the terminal facade for chain dispatch.", e);
            return null;
        }
    }

    private ChainSegmentOutcomeInt resolveOutcomeSource(
        LxCommandControllerInt commandController
    ) {
        if (this.INJECTED_OUTCOME_SOURCE != null)
            return this.INJECTED_OUTCOME_SOURCE;

        if (commandController instanceof ChainSegmentOutcomeInt)
            return (ChainSegmentOutcomeInt) commandController;

        return null;
    }

    // CAP (absent-module default per spec §8)
    static long resolveChainSegmentTimeoutMillis(
    ) {
        try {
            TerminalConfigurationsModule configurations =
                ModuleManager.getModule(TerminalConfigurationsModule.class);

            if (configurations != null
                && configurations.TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS > 0)
                return configurations.TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while resolving TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS.", e);
        }

        return DEFAULT_CHAIN_SEGMENT_TIMEOUT_MS;
    }

    // TYPES
    /**
     * Per-segment dispatch result for gate accounting:
     * {@link #SUCCEEDED} — dispatched and outcome {@code data==true};
     * {@link #FAILED} — dispatched but failed (or dispatch/await
     * failed); {@link #SKIPPED} — NOT-RUN (declined, gated out, meta
     * outcome, null segment, abort). Only {@link #SUCCEEDED} satisfies
     * an {@code &&} successor.
     */
    private enum SegmentResult {
        SUCCEEDED,
        FAILED,
        SKIPPED
    }

    /**
     * Outcome seam: returns the {@link ProcessingResult}{@code <Boolean>}
     * captured for one dispatch, keyed by
     * {@link TerminalCommandInvocation#fetchInvocationId()} (UNIQUE per
     * dispatch — concurrent chains and duplicate command names never
     * collide). Implementations SHOULD consume (remove) the retained
     * entry — the controller's outcome map follows the pinned
     * cap + retention lifecycle (contract §1.7 / C2r2-3): retained
     * until awaited-or-consumed or cap-evicted; a cap-evicted entry
     * legitimately returns {@code null}.
     *
     * <p>engine-04b's {@code TerminalCommandControllerModule} is the
     * intended implementor; loop-01 wires it (or an equivalent lambda)
     * into the executor.
     */
    public interface ChainSegmentOutcomeInt {

        /**
         * @param invocation the dispatched invocation; the lookup key is
         *        {@link TerminalCommandInvocation#fetchInvocationId()}
         * @return the captured dispatch outcome —
         *         {@code data==true} means the command completed
         *         successfully; {@code null} when no outcome is retained
         *         (evicted/never recorded) — callers map {@code null} to
         *         FAILURE for {@code &&} gating
         */
        public ProcessingResult<Boolean> fetchSegmentOutcome(
            TerminalCommandInvocation invocation
        );
    }
}
