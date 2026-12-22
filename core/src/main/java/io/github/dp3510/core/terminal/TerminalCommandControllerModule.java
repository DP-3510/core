package io.github.dp3510.core.terminal;
// java
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Scanner;
import java.util.Set;
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.commands.LxCommandControllerInt;
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.modules.TerminalConfigurationsModule;
import io.github.dp3510.core.terminal.engine.TerminalChainExecutorModule.ChainSegmentOutcomeInt;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.terminal.tools.CommandInputStreamModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

/**
 * Terminal command controller (command-contract.md §1.7, engine §6):
 * dispatches {@link LxCommandInt} instances onto dedicated
 * {@code "terminal-command-<name>"} threads, tracks EVERY dispatch
 * (interactive and non-interactive) in bounded invocationId-keyed maps
 * for {@link #awaitCommandCompletion}, tracks the single active
 * interactive command, and routes interactive input.
 *
 * <p><b>New contract:</b> {@link #startCommand} takes the immutable
 * {@link TerminalCommandInvocation} snapshot; interactive classification
 * comes from {@link LxCommandInt#fetchInteractiveInput()} (default
 * {@code true}) — the removed {@code LxNonInteractiveCommandInt} /
 * {@code LxInterruptibleCommandInt} markers are gone. Interactive
 * commands ({@code fetchInteractiveInput()==true}) install a fresh
 * {@link Scanner} over {@link #fetchCommandInputStream()} and occupy the
 * single interactive-input slot; non-interactive commands may run
 * concurrently and never touch the slot.
 *
 * <p><b>Tracking lifecycle (contract §1.7, pinned):</b> both the
 * invocationId→Thread dispatch map and the invocationId→
 * {@link ProcessingResult} outcome map are bounded by
 * {@code TERMINAL_COMMAND_TRACKER_MAX_ENTRIES} (default 64,
 * {@link TerminalConfigurationsModule}, absent-module default; eviction
 * is oldest-inserted-first). A completed entry is RETAINED until awaited
 * (thread map) or consumed via {@link #fetchSegmentOutcome} (outcome
 * map) or cap-evicted — completion never loses a racing awaiter. The
 * outcome is stored BEFORE the command thread terminates, so a
 * successful {@link #awaitCommandCompletion} (thread join) always
 * observes it — store-then-signal ordering. At most one await per
 * invocationId is in flight (single-awaiter); a consumed id reports
 * completed on re-await. {@code "programmatic"}/empty/untracked ids
 * never block: await returns {@code false} immediately and such
 * dispatches are not required to register.
 *
 * <p>Implements {@link ChainSegmentOutcomeInt} so
 * {@code TerminalChainExecutorModule} can resolve the truthful
 * {@code ProcessingResult<Boolean>} outcome for {@code &&} gating
 * without extra wiring (engine-04a hand-off).
 *
 * <p>Thread safety: the interactive slot is guarded by
 * {@code COMMAND_LOCK}; the tracking maps by {@code TRACKER_LOCK}.
 * {@link ProcessingResult}-producing calls and command callbacks
 * ({@code processing}, {@code interrupt}, {@code fetchInteractiveInput})
 * are NEVER invoked inside either monitor (T-0002 / protocol §3); the
 * only nesting is {@code COMMAND_LOCK → TRACKER_LOCK} during dispatch
 * registration, and no path acquires them in the opposite order.
 *
 * @since 1.5.0
 */
public class TerminalCommandControllerModule implements LxCommandControllerInt,
    ChainSegmentOutcomeInt {

    // CONSTANTS
    /** Default bound for the invocationId tracking maps — spec §8 {@code TERMINAL_COMMAND_TRACKER_MAX_ENTRIES}. */
    public static final int DEFAULT_TRACKER_MAX_ENTRIES = 64;

    /** Invocation id used by {@link TerminalCommandInvocation#EMPTY} programmatic dispatches. */
    private static final String PROGRAMMATIC_INVOCATION_ID = "programmatic";

    // VARIABLES
    private final Object COMMAND_LOCK;
    private final Object TRACKER_LOCK;
    private final CommandInputStreamModule COMMAND_INPUT_STREAM;
    private final boolean daemonThreads;

    private Thread activeInputCommandThread;
    private String activeInputCommandName;
    private LxCommandInt activeInputCommand;

    // bounded invocationId-keyed dispatch tracking (insertion order =
    // eviction order, oldest-inserted-first per contract §1.7)
    private final Map<String, Thread> TRACKED_COMMANDS;
    private final Map<String, ProcessingResult<Boolean>> COMMAND_OUTCOMES;
    // single-awaiter markers: residency is O(concurrent awaiters) —
    // entries live only for the duration of one join+consume and are
    // released on every exit path, so no explicit cap is needed (O1)
    private final Set<String> AWAIT_IN_FLIGHT;
    private final Set<String> AWAIT_CONSUMED;

    // CONSTRUCTORS
    public TerminalCommandControllerModule() {
        this(false);
    }

    public TerminalCommandControllerModule(
        boolean daemonThreads
    ) {
        this.COMMAND_LOCK = new Object();
        this.TRACKER_LOCK = new Object();
        this.COMMAND_INPUT_STREAM = new CommandInputStreamModule();
        this.daemonThreads = daemonThreads;

        this.activeInputCommandThread = null;
        this.activeInputCommandName = null;
        this.activeInputCommand = null;

        this.TRACKED_COMMANDS = new LinkedHashMap<>();
        this.COMMAND_OUTCOMES = new LinkedHashMap<>();
        this.AWAIT_IN_FLIGHT = new LinkedHashSet<>();
        this.AWAIT_CONSUMED = new LinkedHashSet<>();
    }

    // GETTERS
    @Override
    public CommandInputStreamModule fetchCommandInputStream() { return this.COMMAND_INPUT_STREAM; }

    @Override
    public boolean hasActiveInputCommand() {
        synchronized (COMMAND_LOCK) {
            return this.activeInputCommandThread != null && this.activeInputCommandThread.isAlive();
        }
    }

    @Override
    public String fetchActiveInputCommandName() {
        synchronized (COMMAND_LOCK) {
            return this.activeInputCommandName;
        }
    }

    // VALIDATORS
    private boolean validateInputArgs(
        TerminalCommandInvocation invocation,
        LxCommandInt command
    ) {
        try {
            if (invocation == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [invocation] is null.");
                return false;
            }

            if (command == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [command] is null.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating input arguments.", e);
            return false;
        }
    }

    /**
     * {@code true} when the invocation id participates in completion
     * tracking: non-null, non-empty and not the {@code "programmatic"}
     * id of {@link TerminalCommandInvocation#EMPTY}. Programmatic
     * dispatches are exempt from registration and never block awaits.
     */
    private static boolean isTrackedInvocationId(
        String invocationId
    ) {
        return invocationId != null
            && !invocationId.isEmpty()
            && !PROGRAMMATIC_INVOCATION_ID.equals(invocationId);
    }

    /**
     * Lazily resolves {@code TERMINAL_COMMAND_TRACKER_MAX_ENTRIES} via
     * {@code ModuleManager.getModule(TerminalConfigurationsModule.class)}
     * with the absent-module default (same pattern as the chain
     * executor's timeout resolution — reload picks up the latched module).
     */
    private static int resolveTrackerMaxEntries() {
        try {
            TerminalConfigurationsModule configurations =
                ModuleManager.getModule(TerminalConfigurationsModule.class);

            if (configurations != null
                && configurations.TERMINAL_COMMAND_TRACKER_MAX_ENTRIES >= 1)
                return configurations.TERMINAL_COMMAND_TRACKER_MAX_ENTRIES;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while resolving TERMINAL_COMMAND_TRACKER_MAX_ENTRIES.", e);
        }

        return DEFAULT_TRACKER_MAX_ENTRIES;
    }

    /**
     * Inserts {@code key→value} evicting oldest-inserted entries first
     * while the map is at/over {@code maxEntries}. MUST be called inside
     * {@code TRACKER_LOCK}. An existing key is refreshed to the newest
     * position (defensive — invocationIds are unique per dispatch).
     */
    private static <K, V> void putBoundedEntry(
        Map<K, V> map,
        K key,
        V value,
        int maxEntries
    ) {
        map.remove(key);

        while (map.size() >= maxEntries) {
            Iterator<K> eldest = map.keySet().iterator();
            if (!eldest.hasNext())
                break;
            eldest.next();
            eldest.remove();
        }

        map.put(key, value);
    }

    private static void addBoundedId(
        Set<String> set,
        String id,
        int maxEntries
    ) {
        set.remove(id);

        while (set.size() >= maxEntries) {
            Iterator<String> eldest = set.iterator();
            if (!eldest.hasNext())
                break;
            eldest.next();
            eldest.remove();
        }

        set.add(id);
    }

    // DISPATCH
    @Override
    public ProcessingResult<Boolean> startCommand(
        TerminalCommandInvocation invocation,
        LxCommandInt command
    ) {
        String commandName = null;
        String invocationId = null;
        try {
            if (!validateInputArgs(invocation, command))
                return ProcessingResult.error(LogStatus.ERROR, "Invalid input arguments.");

            commandName = invocation.fetchCommandName();
            invocationId = invocation.fetchInvocationId();
            final TerminalCommandInvocation invocationToExecute = invocation;
            final LxCommandInt commandToExecute = command;

            // interactive classification is a command callback — resolved
            // OUTSIDE every monitor; a throwing override degrades
            // conservatively to interactive (occupies the single slot)
            boolean interactiveCommand = true;
            try {
                interactiveCommand = command.fetchInteractiveInput();
            }
            catch (Exception e) {
                ProcessingResult.error(LogStatus.EXCEPTION,
                    "Exception while resolving fetchInteractiveInput for terminal command ["
                        + commandName + "]; treating it as interactive.", e);
            }

            final boolean interactive = interactiveCommand;
            final boolean tracked = isTrackedInvocationId(invocationId);
            final String trackedId = invocationId;
            // resolved OUTSIDE the monitors (O2): the absent-module
            // fallback path constructs a ProcessingResult, which must
            // never happen inside a lock (T-0002)
            final int trackerMaxEntries = tracked
                ? resolveTrackerMaxEntries()
                : DEFAULT_TRACKER_MAX_ENTRIES;

            boolean commandStartDenied = false;
            String conflictingCommandName = null;
            RuntimeException threadStartFailure = null;

            // COMMAND_LOCK covers the interactive-slot check-and-set and
            // the command-thread start (check-then-act: hasActiveInputCommand
            // alone cannot see an unstarted thread); TRACKER_LOCK is nested
            // inside it ONLY for the bounded-map registration — the global
            // lock order is COMMAND_LOCK → TRACKER_LOCK and no path takes
            // them in reverse. No ProcessingResult is constructed inside
            // either monitor (T-0002 lock-audit rule).
            synchronized (COMMAND_LOCK) {
                if (interactive && hasActiveInputCommand()) {
                    commandStartDenied = true;
                    conflictingCommandName = activeInputCommandName;
                }
                else {
                    Thread commandThread = new Thread(new Runnable() {
                        @Override
                        public void run() {
                            executeCommand(invocationToExecute, commandToExecute, interactive);
                        }
                    });
                    commandThread.setName("terminal-command-" + normalizeThreadName(commandName));
                    commandThread.setDaemon(daemonThreads);

                    if (interactive) {
                        COMMAND_INPUT_STREAM.clear();
                        ModuleManager.setScanner(new Scanner(COMMAND_INPUT_STREAM));

                        activeInputCommandThread = commandThread;
                        activeInputCommandName = commandName;
                        activeInputCommand = command;
                    }

                    if (tracked) {
                        synchronized (TRACKER_LOCK) {
                            putBoundedEntry(TRACKED_COMMANDS, trackedId, commandThread,
                                trackerMaxEntries);
                        }
                    }

                    try {
                        commandThread.start();
                    }
                    catch (RuntimeException e) {
                        // rollback: never leave a registered-but-dead
                        // dispatch or a claimed interactive slot behind
                        if (tracked) {
                            synchronized (TRACKER_LOCK) {
                                TRACKED_COMMANDS.remove(trackedId);
                            }
                        }

                        if (interactive) {
                            activeInputCommandThread = null;
                            activeInputCommandName = null;
                            activeInputCommand = null;
                        }

                        threadStartFailure = e;
                    }
                }
            }

            if (commandStartDenied)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot start the terminal command [" + commandName + "] because the terminal command [" + conflictingCommandName + "] is already active. Use [$ interrupt] to interrupt it.");

            if (threadStartFailure != null)
                return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while starting terminal command [" + commandName + "].", threadStartFailure);

            return ProcessingResult.success(LogStatus.INFO, "The terminal command [" + commandName + "] was started.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while starting terminal command [" + commandName + "].", e);
        }
    }

    // COMPLETION TRACKING
    @Override
    public boolean awaitCommandCompletion(
        TerminalCommandInvocation invocation,
        long timeoutMs
    ) {
        try {
            String invocationId = invocation != null
                ? invocation.fetchInvocationId()
                : null;

            // "programmatic"/untracked ids never block (contract §1.7)
            if (!isTrackedInvocationId(invocationId))
                return false;

            Thread commandThread;
            synchronized (TRACKER_LOCK) {
                // single-awaiter: a second await while one is in flight
                // returns immediately instead of double-consuming
                if (AWAIT_IN_FLIGHT.contains(invocationId))
                    return false;

                // an already-consumed id reports completed
                if (AWAIT_CONSUMED.contains(invocationId))
                    return true;

                commandThread = TRACKED_COMMANDS.get(invocationId);
                if (commandThread == null)
                    return false;

                // self-await can never complete — fail fast
                if (commandThread == Thread.currentThread())
                    return false;

                AWAIT_IN_FLIGHT.add(invocationId);
            }

            // the marker is released on EVERY exit path — normally
            // inside the consume/timeout blocks below, or here on an
            // unexpected failure so a leaked marker can never wedge
            // future awaits on this id
            try {
                boolean completed;
                try {
                    commandThread.join(Math.max(0, timeoutMs));
                    completed = !commandThread.isAlive();
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    completed = false;
                }

                if (!completed) {
                    synchronized (TRACKER_LOCK) {
                        AWAIT_IN_FLIGHT.remove(invocationId);
                    }
                    return false;
                }

                // CONSUME-HANDOFF (review F1): the in-flight marker is
                // held UNTIL this consume decision — releasing it before
                // re-acquiring TRACKER_LOCK would let a second awaiter
                // slip into the gap, join the already-dead thread
                // instantly, consume the retained entry and leave THIS
                // genuine joiner reporting false after a
                // completed-within-timeout wait. With the marker held,
                // no other awaiter can interpose; the join already
                // proved OUR thread finished within timeoutMs, so
                // completion is truthful even if the retained entry was
                // cap-evicted in the meantime (the outcome map follows
                // its own retention rule).
                int trackerMaxEntries = resolveTrackerMaxEntries();
                synchronized (TRACKER_LOCK) {
                    AWAIT_IN_FLIGHT.remove(invocationId);

                    if (TRACKED_COMMANDS.get(invocationId) == commandThread) {
                        TRACKED_COMMANDS.remove(invocationId);
                        addBoundedId(AWAIT_CONSUMED, invocationId, trackerMaxEntries);
                    }

                    return true;
                }
            }
            finally {
                synchronized (TRACKER_LOCK) {
                    AWAIT_IN_FLIGHT.remove(invocationId);
                }
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while awaiting terminal command completion.", e);
            return false;
        }
    }

    /**
     * {@link ChainSegmentOutcomeInt} implementation (engine-04a
     * hand-off): consumes and returns the retained
     * invocationId→{@link ProcessingResult} outcome for one dispatch —
     * single-consumer lifecycle, a cap-evicted or never-recorded id
     * legitimately returns {@code null} (callers map it to FAILURE for
     * {@code &&} gating).
     */
    @Override
    public ProcessingResult<Boolean> fetchSegmentOutcome(
        TerminalCommandInvocation invocation
    ) {
        try {
            String invocationId = invocation != null
                ? invocation.fetchInvocationId()
                : null;

            if (!isTrackedInvocationId(invocationId))
                return null;

            synchronized (TRACKER_LOCK) {
                return COMMAND_OUTCOMES.remove(invocationId);
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while fetching the terminal command outcome.", e);
            return null;
        }
    }

    // INTERRUPT
    @Override
    public ProcessingResult<Boolean> interruptActiveCommand() {
        try {
            Thread threadToInterrupt = null;
            String commandNameToInterrupt = null;
            LxCommandInt commandToInterrupt = null;
            boolean noActiveCommand = false;

            // no ProcessingResult is constructed inside the monitor
            // (T-0002 lock-audit rule); the deny result is built after
            // the release below
            synchronized (COMMAND_LOCK) {
                if (activeInputCommandThread == null || !activeInputCommandThread.isAlive())
                    noActiveCommand = true;
                else {
                    threadToInterrupt = activeInputCommandThread;
                    commandNameToInterrupt = activeInputCommandName;
                    commandToInterrupt = activeInputCommand;
                }
            }

            if (noActiveCommand)
                return ProcessingResult.error(LogStatus.WARNING, "There is no active terminal command to interrupt.");

            threadToInterrupt.interrupt();

            // unconditional interrupt hook (contract §1.7): the default
            // LxCommandInt.interrupt() is a no-op success; a null, thrown
            // or failed result still leaves the thread interruption
            // requested — the hook outcome is reported, never escapes
            ProcessingResult<Boolean> interruptHookResult;
            try {
                interruptHookResult = commandToInterrupt.interrupt();
            }
            catch (Exception hookException) {
                interruptHookResult = ProcessingResult.error(LogStatus.EXCEPTION,
                    "Exception while running the interrupt hook for terminal command ["
                        + commandNameToInterrupt + "].", hookException);
            }

            if (interruptHookResult == null
                || !Boolean.TRUE.equals(interruptHookResult.getSuccess()))
                return ProcessingResult.error(LogStatus.ERROR, "The interrupt hook for terminal command [" + commandNameToInterrupt + "] failed; thread interruption was still requested.");

            return ProcessingResult.success(LogStatus.MESSAGE, "Interrupt was requested for the terminal command [" + commandNameToInterrupt + "].", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while interrupting active terminal command.", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> writeCommandInput(
        String input
    ) {
        try {
            if (input == null)
                return ProcessingResult.error(LogStatus.ERROR, "Variable [terminal command input] is null.");

            if (!hasActiveInputCommand())
                return ProcessingResult.error(LogStatus.WARNING, "Cannot write terminal command input because there is no active terminal command.");

            return COMMAND_INPUT_STREAM.writeLine(input);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while writing terminal command input.", e);
        }
    }

    @Override
    public boolean waitForActiveCommand(
        long timeoutMs
    ) {
        Thread thread;

        synchronized (COMMAND_LOCK) {
            thread = activeInputCommandThread;
        }

        if (thread == null)
            return true;

        if (thread == Thread.currentThread())
            return false;

        try {
            thread.join(Math.max(0, timeoutMs));
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }

        return !thread.isAlive();
    }

    // COMMAND EXECUTION (runs on the dedicated command thread)
    private void executeCommand(
        TerminalCommandInvocation invocation,
        LxCommandInt command,
        boolean interactiveCommand
    ) {
        String commandName = invocation != null ? invocation.fetchCommandName() : null;
        String invocationId = invocation != null ? invocation.fetchInvocationId() : null;
        // null only when BOTH the command body and the catch-path
        // reporting failed — such a dispatch stores no outcome and
        // fetchSegmentOutcome legitimately returns null (FAILURE)
        ProcessingResult<Boolean> outcome = null;

        try {
            outcome = command.processing(invocation);

            if (outcome == null)
                outcome = ProcessingResult.error(LogStatus.EXCEPTION,
                    "The terminal command [" + commandName + "] returned a null ProcessingResult.");
        }
        catch (Throwable t) {
            if (Thread.currentThread().isInterrupted())
                outcome = ProcessingResult.error(LogStatus.WARNING, "The terminal command [" + commandName + "] was interrupted.", t);
            else
                outcome = ProcessingResult.error(LogStatus.EXCEPTION, "Throwable while processing terminal command [" + commandName + "].", t);
        }
        finally {
            // STORE-THEN-SIGNAL (engine-04a hand-off): the truthful
            // invocationId→ProcessingResult outcome is persisted BEFORE
            // this thread terminates, so awaitCommandCompletion's join —
            // the only await-visible completion signal — can never
            // observe completion ahead of the outcome. Stored for EVERY
            // tracked dispatch (interactive and non-interactive); the
            // entry lives until fetchSegmentOutcome consumes it or the
            // cap evicts it.
            if (outcome != null && isTrackedInvocationId(invocationId)) {
                // resolved OUTSIDE the monitor (O2): the absent-module
                // fallback constructs a ProcessingResult — logging I/O
                // must never run inside TRACKER_LOCK (T-0002)
                int trackerMaxEntries = resolveTrackerMaxEntries();
                synchronized (TRACKER_LOCK) {
                    putBoundedEntry(COMMAND_OUTCOMES, invocationId, outcome,
                        trackerMaxEntries);
                }
            }

            if (interactiveCommand) {
                synchronized (COMMAND_LOCK) {
                    if (activeInputCommandThread == Thread.currentThread()) {
                        activeInputCommandThread = null;
                        activeInputCommandName = null;
                        activeInputCommand = null;
                    }

                    COMMAND_INPUT_STREAM.clear();
                }
            }
        }
    }

    private String normalizeThreadName(
        String commandName
    ) {
        if (commandName == null)
            return "unknown";

        String normalized = commandName.trim().replaceAll("[^a-zA-Z0-9._-]", "-");
        if (normalized.isEmpty())
            return "unknown";

        return normalized;
    }
}
