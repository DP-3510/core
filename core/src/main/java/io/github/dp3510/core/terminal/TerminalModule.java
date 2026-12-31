package io.github.dp3510.core.terminal;
// java
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Scanner;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxCommandControllerInt;
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.interfaces.commands.LxTerminalMetaFlagInt;
import io.github.dp3510.core.interfaces.lifecycle.LxStartableInt;
import io.github.dp3510.core.interfaces.lifecycle.LxStoppableInt;
import io.github.dp3510.core.interfaces.lifecycle.LxTeardownInt;
import io.github.dp3510.core.interfaces.lifecycle.TeardownOwnership;
import io.github.dp3510.core.interfaces.terminal.LxSecretInputInt;
import io.github.dp3510.core.interfaces.terminal.LxTerminalInputGateInt;
import io.github.dp3510.core.interfaces.terminal.LxTerminalInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.registry.RegistryModule;
import io.github.dp3510.core.setters.CommandSetterModule;
import io.github.dp3510.core.terminal.engine.TerminalApprovalControllerModule;
import io.github.dp3510.core.terminal.engine.TerminalApprovalControllerModule.ApprovalAnswerCaptureInt;
import io.github.dp3510.core.terminal.engine.TerminalApprovalControllerModule.ApprovalAnswerInputInt;
import io.github.dp3510.core.terminal.engine.TerminalApprovalControllerModule.HistorySuppressionInt;
import io.github.dp3510.core.terminal.engine.TerminalApprovalControllerModule.SegmentApproval;
import io.github.dp3510.core.terminal.engine.TerminalChainExecutorModule;
import io.github.dp3510.core.terminal.engine.TerminalCommandLineParserModule;
import io.github.dp3510.core.terminal.engine.metaflags.ChangeArgsMetaFlagModule;
import io.github.dp3510.core.terminal.engine.metaflags.HelpMetaFlagModule;
import io.github.dp3510.core.terminal.engine.metaflags.OptMetaFlagModule;
import io.github.dp3510.core.terminal.engine.metaflags.YesApprovalMetaFlagModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandChain;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.terminal.invocation.TerminalCommandSegment;
import io.github.dp3510.core.terminal.invocation.TerminalMetaFlagContext;
import io.github.dp3510.core.modules.TerminalConfigurationsModule;
import io.github.dp3510.core.terminal.tools.ConsoleControllerModule;
import io.github.dp3510.core.terminal.tools.InterruptibleInputStreamModule;
import io.github.dp3510.core.terminal.tools.TerminalCompletionProviderModule;
import io.github.dp3510.core.terminal.tools.TerminalInputGateModule;
import io.github.dp3510.core.terminal.tools.TerminalInputStreamModule;
import io.github.dp3510.core.terminal.tools.TerminalSessionTapModule;
import io.github.dp3510.core.terminal.tools.TerminalWidthWatcherModule;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.FileLoggingControllerModule;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.debugging.RuntimeDegradedModeModule;
import io.github.dp3510.core.tools.security.SecretScrubber;

// lifecycle-hardening b-03: implements LxTeardownInt so the shutdown
// teardown walk stops the operator surface on NON-exiting shutdowns.
// stop() was already re-entrant/idempotent (flag flip + stream close +
// thread interrupt, never a blocking join); the walk ordering is what
// was missing — teardownOrder +20 places the terminal AFTER the
// progress controller (+10, whose final frames still render through
// the live terminal) and BEFORE the metrics registry (+30, last core
// producer) and the log sinks (+90 band, which must outlive every
// producer including the terminal itself)
public class TerminalModule implements LxTerminalInt, LxStartableInt, LxStoppableInt, LxTeardownInt {

    // VARIABLES
    private static final String INPUT_PROMPT = "> ";
    // ur-07: the command registry runs on a dedicated NON-ROOT
    // universal-registry store (own MUTATION_LOCK domain, consumer-owned
    // and never LOCKed because command registration legitimately continues
    // after the core bootstrap window closes)
    private static final String COMMAND_STORE_ID = "core-terminal-command-registry";
    private static final String OWNER_TERMINAL_COMMANDS = "terminal-module";

    // canonical registry names are bare lowercase kebab-case
    // ([a-z0-9][a-z0-9-]*) — the "$" input alias is stripped by
    // normalizeCommandName before this pattern is applied
    // (command-contract.md §1.1)
    private static final Pattern COMMAND_NAME_PATTERN =
        Pattern.compile("[a-z0-9][a-z0-9-]*");

    private static final String CAPTURE_KIND_COMMAND = "command";
    private static final String CAPTURE_KIND_COMMAND_ANSWER = "command-answer";
    private static final String CAPTURE_KIND_INVALID = "invalid";
    // "approval-answer" lines are captured by the approval controller
    // itself through its ApprovalAnswerCaptureInt seam — the controller
    // passes the already-MASKED answer line, so secrets in change-args
    // answers never reach the session file (engine §4.3 / C2r2-2)
    private static final String CAPTURE_KIND_APPROVAL_ANSWER = "approval-answer";

    // c-05 secret input lane: a secret-lane answer is captured as THIS
    // marker only — the typed value never reaches the session file
    private static final String CAPTURE_SECRET_MARKER = "<secret>";
    // one-time warning when the masked secret lane reports itself
    // unavailable (custom LxSecretInputInt returning false — the
    // default SecretInputModule engages on piped/non-TTY input too);
    // the value may remain in String/byte[] residuals — see
    // docs/core/module-security.md
    private static final String SECRET_FALLBACK_WARNING =
        "Secret input is expected but the masked secret input lane is not available; "
            + "the secret will be read through the ordinary input path and may remain in String/byte[] residuals — see docs/core/module-security.md.";
    // live-defects-r2 C1: one-time warning when the session input
    // source has ENDED while a secret prompt is still pending — the
    // masked lane's read() can only fail instantly on a dead stream,
    // so it is skipped and gate-submitted secret answers become the
    // only masked path (pollPendingSecret runs every await cycle)
    private static final String SECRET_ENDED_WARNING =
        "The terminal input source has ended; the masked secret input lane cannot read. "
            + "Secret answers must be submitted through the terminal input gate.";

    // c-05 masked-lane wake: the parked-input poll cadence. The old
    // unbounded scanner.hasNextLine() block made the masked lane
    // unreachable on the normal prompt flow — the secret flag rises
    // ASYNCHRONOUSLY on the command thread AFTER the terminal thread
    // parked, and nothing woke it. Polling available() (non-blocking —
    // the shared pump buffer and OS pipe are both visible without
    // consuming) at this cadence re-checks the flag before every line
    // read so a prompt raised while parked engages the masked read
    private static final long TERMINAL_INPUT_POLL_MILLIS = 50;

    // outcome of one parked-input wait — the loop maps each to
    // continue/break/line-read without re-deriving stream state
    private enum TerminalInputWait {
        INPUT_READY,
        SECRET_HANDLED,
        INPUT_CLOSED
    }

    // engine line-output seam: approval prompts, --help bodies and other
    // flag-rendered text are interactive stream output — same convention
    // as the loop's own messages (ur-12 stream-level-only)
    private static final TerminalMetaFlagContext.LineOutputInt SYSTEM_LINE_OUTPUT =
        new TerminalMetaFlagContext.LineOutputInt() {
            @Override
            public void writeLine(
                String line
            ) {
                System.out.println(line);
            }
        };

    private final RegistryModule COMMAND_REGISTRY;
    private final LxCommandControllerInt COMMAND_CONTROLLER;
    private final TerminalCommandLineParserModule COMMAND_LINE_PARSER;
    private final TerminalApprovalControllerModule APPROVAL_CONTROLLER;
    private final TerminalChainExecutorModule CHAIN_EXECUTOR;
    // P2 terminal input gate: frontend-submitted lines/secrets are
    // enqueued here by arbitrary threads and drained into the live
    // input stream exclusively on the terminal thread (await cycle +
    // the approval-answer wait), so every private input semantic is
    // preserved. Constructed with THIS module's command controller so
    // the gate's secret routing sees the same flag the loop does
    private final TerminalInputGateModule INPUT_GATE;
    // meta-flag registry (command-contract §1.6): CopyOnWriteArrayList —
    // registration is rare, reads happen per parsed segment on the
    // terminal thread while consumers may register from any thread
    private final List<LxTerminalMetaFlagInt> META_FLAGS;
    // volatile: the keep-alive helper may flip the flag in place between
    // sessions (ensureNonDaemon), and start() reads it while holding the
    // module monitor — the volatile guarantees the upgrade is visible to
    // the next start() even if a caller bypassed the monitor
    private volatile boolean daemonThread;

    // volatile: the terminal thread reads consoleController/terminalInputStream
    // without synchronization while start()/stop() mutate them on the caller
    // thread, so every cross-thread field needs a safe-publication guarantee
    private volatile ConsoleControllerModule consoleController;
    private volatile boolean terminalEnabled;
    private volatile Thread terminalThread;
    private volatile InputStream terminalInputStream;
    // known-issues ws-b: the opt-in width watcher engaged by start()
    // when TERMINAL_WIDTH_WATCH_ENABLED is set; volatile because stop()
    // and the teardown walk may run on a different thread than start()
    private volatile TerminalWidthWatcherModule terminalWidthWatcher;

    // loop-level `\`-continuation accumulator (terminal-loop.md §1.2
    // ruling 5 / simple-mode parity): accessed ONLY on the terminal
    // thread inside processTerminalInput — plain fields, no
    // synchronization needed; reset at the top of every processing()
    // session so a stop mid-continuation cannot leak fragments into the
    // next session. BOUNDED (conc-L6): a pasted "\<LF>" flood cannot
    // grow the accumulator without limit — the fragment count and the
    // joined length are capped by the MAX_CONTINUATION_* constants
    // below; on overflow the pending line is dropped with a loud
    // warning (declared overflow policy: drop-all pending, keep the
    // newest fragment as the seed of a fresh accumulation)
    private static final int MAX_CONTINUATION_FRAGMENTS = 64;
    private static final int MAX_CONTINUATION_LINE_LENGTH = 16384;

    // SEC-A1/A3 capture-sanitize support: a dash-flag token
    // (--name / -n / --name=value) at a token boundary — the flag NAME
    // is checked against Output.isSensitiveName and a following value
    // is masked when it proves sensitive. The value alternatives mirror
    // SecretScrubber's conservative token classes
    private static final Pattern CAPTURE_FLAG_TOKEN = Pattern.compile(
        "(?<![^\\s])(--?[A-Za-z0-9][A-Za-z0-9_.\\-]*)");
    private static final String CAPTURE_MASK_TOKEN = "***";

    private String pendingContinuationLine;
    private int pendingContinuationFragments;

    // c-05: one-time masked-lane-unavailable fallback warning latch —
    // terminal thread only, reset at the top of every processing()
    // session
    private boolean secretFallbackWarned;

    // live-defects-r2 C1 gate-only liveness latches — terminal thread
    // only, reset at the top of every processing() session:
    //   terminalInputEndedLogged — one-time INFO when the input SOURCE
    //     reports ended and the loop keeps running on gate input alone
    //   secretEndedWarned — one-time WARNING when a pending secret
    //     prompt outlives the input source (masked lane skipped)
    private boolean terminalInputEndedLogged;
    private boolean secretEndedWarned;

    // CONSTRUCTORS
    // the terminal thread is a daemon by default: an interactive input loop
    // must never pin JVM exit on its own; hosts that need the old behavior
    // pass daemonThread=false explicitly (or initTerminal(false))
    @SuppressWarnings("this-escape")
    public TerminalModule() {
        this(true);
    }

    @SuppressWarnings("this-escape")
    public TerminalModule(
        boolean daemonThread
    ) {
        this(daemonThread, new TerminalCommandControllerModule(daemonThread));
    }

    @SuppressWarnings("this-escape")
    public TerminalModule(
        boolean daemonThread,
        LxCommandControllerInt commandController
    ) {
        COMMAND_REGISTRY = new RegistryModule(COMMAND_STORE_ID, false);
        COMMAND_CONTROLLER = commandController == null ? new TerminalCommandControllerModule(daemonThread) : commandController;
        this.daemonThread = daemonThread;
        this.META_FLAGS = new CopyOnWriteArrayList<>();

        consoleController = null;
        terminalEnabled = false;
        terminalThread = null;
        terminalWidthWatcher = null;
        // volatile (conc-L1): the HistorySuppressionInt seam reads this
        // field from the approval controller's call path which may run
        // off the start() thread — same safe-publication rule as the
        // other session fields above
        terminalInputStream = null;
        pendingContinuationLine = null;
        pendingContinuationFragments = 0;

        // command-line engine wiring (terminal-loop.md §2): the parser,
        // approval controller and chain executor all resolve THIS module
        // as their terminal facade so command/docs/meta-flag lookups see
        // the live registry — injected explicitly so hermetic tests that
        // never register the module in ModuleManager behave identically
        this.COMMAND_LINE_PARSER = new TerminalCommandLineParserModule(
            this, null, SYSTEM_LINE_OUTPUT);
        this.APPROVAL_CONTROLLER = new TerminalApprovalControllerModule(
            this,
            SYSTEM_LINE_OUTPUT,
            new ApprovalAnswerInputInt() {
                @Override
                public String fetchNextAnswerLine() {
                    return fetchApprovalAnswerLine();
                }
            },
            new ApprovalAnswerCaptureInt() {
                @Override
                public void captureApprovalAnswer(
                    String maskedAnswerLine
                ) {
                    // SEC-B2/B3 second layer: the controller already
                    // applied spec masking + SecretScrubber; routing the
                    // seam through sanitizeCaptureText adds the
                    // sensitive dash-flag value masking so a
                    // spec-undeclared "--password value" inside a
                    // --change-args answer cannot persist verbatim
                    recordSessionInput(sanitizeCaptureText(maskedAnswerLine),
                        CAPTURE_KIND_APPROVAL_ANSWER);
                }
            },
            // historySuppression seam (line-editor.md §2.5b /
            // terminal-loop §1.5 mechanism b — editor-04 sole owner per
            // ruling C3-B3): forwards the approval controller's
            // setHistorySuppressed calls to the live line editor. The
            // editor only exists after start(), so the session stream
            // is resolved lazily at call time — a simple-mode stream
            // (InterruptibleInputStreamModule, no editor/history) or a
            // not-yet-started session makes the call a no-op
            new HistorySuppressionInt() {
                @Override
                public void setHistorySuppressed(
                    boolean suppressed
                ) {
                    InputStream stream = terminalInputStream;
                    if (stream instanceof TerminalInputStreamModule)
                        ((TerminalInputStreamModule) stream)
                            .setHistorySuppressed(suppressed);
                }
            });
        this.CHAIN_EXECUTOR = new TerminalChainExecutorModule(
            COMMAND_CONTROLLER, this, null, daemonThread);
        this.INPUT_GATE = new TerminalInputGateModule(COMMAND_CONTROLLER);

        // the four core meta flags (engine-02 implementations);
        // loop-01 is the SOLE registration site (engine §3) — upper
        // layers register their own via placeMetaFlag
        placeMetaFlag(new YesApprovalMetaFlagModule());
        placeMetaFlag(new HelpMetaFlagModule());
        placeMetaFlag(new OptMetaFlagModule());
        placeMetaFlag(new ChangeArgsMetaFlagModule());

        new CommandSetterModule().setBuildInCommands(this);
    }

    // GETTERS
    public ConsoleControllerModule fetchConsoleController() { return this.consoleController; }

    @Override
    public boolean fetchTerminalEnabled() { return this.terminalEnabled; }

    public LxCommandControllerInt fetchCommandController() { return this.COMMAND_CONTROLLER; }

    /**
     * @return the command-line parser used by the input loop — exposed
     *         for tests/diagnostics; stateless apart from the
     *         last-parse outcome list (single-terminal-thread use)
     */
    public TerminalCommandLineParserModule fetchCommandLineParser() { return this.COMMAND_LINE_PARSER; }

    /**
     * @return the approval controller — exposes
     *         {@code isApprovalActive()} which editor-04's history
     *         suppression supplier reads at runtime (C4r3-F2)
     */
    public TerminalApprovalControllerModule fetchApprovalController() { return this.APPROVAL_CONTROLLER; }

    /**
     * @return the chain executor dispatching parsed command chains
     */
    public TerminalChainExecutorModule fetchChainExecutor() { return this.CHAIN_EXECUTOR; }

    /**
     * @return the P2 terminal input gate — the submission surface for
     *         non-stdin frontends (UI docks etc.). Broadcast semantics:
     *         one shared terminal lane, frontendId is attribution only
     */
    @Override
    public LxTerminalInputGateInt fetchInputGate() { return this.INPUT_GATE; }

    /**
     * Raw-key input lane — the keystroke-level counterpart of the P2
     * line gate for frontends that ARE a terminal keyboard (the
     * ui-sdk core-terminal component bound to the Core-stdio stream):
     * the bytes are appended to the ACTIVE session stream's input
     * ring and processed by the line editor as genuine typing —
     * prompt/echo redraws, BUFFER editing, history, TAB completion,
     * the '\' continuation accumulator, the secret echo mask and
     * every downstream command/approval/secret semantic apply exactly
     * like bytes arriving on physical stdin.
     *
     * <p>Resolution order mirrors {@link #start()}: the interactive
     * {@link TerminalInputStreamModule} editor when the console
     * controller is installed, the plain
     * {@link InterruptibleInputStreamModule} in simple mode. A
     * stopped/absent session or an unsupported stream type is an
     * honest error result — never a silent drop. Ordering against
     * gate-submitted LINES is stream FIFO: keystrokes land in the
     * editor's byte ring while gate lines take the pendingLine slot,
     * so a queued whole line can complete before bytes typed after
     * it — the same interleaving two typists on one terminal
     * produce.</p>
     *
     * @param bytes the keystroke bytes (UTF-8 text payloads and
     *        terminal control/CSI sequences alike)
     * @param offset first byte index
     * @param length byte count
     * @return the injection outcome; an error {@link ProcessingResult}
     *         on invalid arguments, no active session, an unsupported
     *         stream or a closed/full ring (fail-fast — the caller
     *         re-delivers, nothing is silently evicted)
     */
    public ProcessingResult<Boolean> injectTerminalKeyBytes(
        byte[] bytes,
        int offset,
        int length
    ) {
        try {
            InputStream input = this.terminalInputStream;

            if (input == null)
                return ProcessingResult.errorWithoutOutput(LogStatus.WARNING,
                    "Cannot inject terminal key bytes: no terminal input session is active.", false);

            if (input instanceof TerminalInputStreamModule)
                return ((TerminalInputStreamModule) input)
                    .injectKeyBytes(bytes, offset, length);

            if (input instanceof InterruptibleInputStreamModule)
                return ((InterruptibleInputStreamModule) input)
                    .injectInputBytes(bytes, offset, length);

            return ProcessingResult.errorWithoutOutput(LogStatus.WARNING,
                "Cannot inject terminal key bytes: the active input stream does not support key injection.", false);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while injecting terminal key bytes.", e);
        }
    }

    // ur-07: the universal-registry store backing the command registry; a
    // NON-ROOT consumer-owned registry that self-registers with the
    // registry-of-registries on the first command mutation. DANGEROUS-USE
    // CONTRACT (ur-16 hardening note): direct register/replace/remove calls
    // bypass the exists-guards, kebab-name validation and `$`-alias
    // normalization this module applies — and the meta-flag registry
    // shares the same normalization rules for its token matching —
    // test/bootstrap inspection only; production code must go through the
    // LxTerminalInt/LxCommandControllerInt methods
    public RegistryModule getRegistryStore() { return this.COMMAND_REGISTRY; }

    void setConsoleController(
        ConsoleControllerModule consoleController
    ) {
        this.consoleController = consoleController;
    }

    // VALIDATORS
    private boolean validateInputArgs(
        String commandName
    ) {
        try {
            if (commandName == null || commandName.trim().isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [commandName] is null or empty.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating input arguments.", e);
            return false;
        }
    }

    // OTHER
    @Override
    public LxCommandInt fetchCommand(String commandName) {
        String normalizedCommandName = normalizeCommandName(commandName);
        if (normalizedCommandName == null)
            return null;

        return this.COMMAND_REGISTRY.get(normalizedCommandName, LxCommandInt.class);
    }

    @Override
    public List<String> fetchCommandNames() {
        try {
            Set<String> registeredKeys = this.COMMAND_REGISTRY.getRegisteredKeys();

            List<String> names = new ArrayList<>(registeredKeys.size());
            for (String key : registeredKeys) {
                String normalized = normalizeCommandName(key);
                if (normalized != null && !normalized.isEmpty())
                    names.add(normalized);
            }

            Collections.sort(names);

            return Collections.unmodifiableList(names);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while fetching terminal command names.", e);
            return Collections.emptyList();
        }
    }

    @Override
    public ProcessingResult<Boolean> placeCommand(
        String commandName,
        LxCommandInt implementation
    ) {
        try {
            String normalizedCommandName = normalizeCommandName(commandName);
            if (normalizedCommandName == null || implementation == null
                || !isValidCommandName(normalizedCommandName))
                return ProcessingResult.error(LogStatus.ERROR,
                    "Invalid terminal command name [" + commandName
                        + "]; expected kebab-case [a-z0-9][a-z0-9-]* not colliding with a meta flag.");

            ModuleManager.registerConsumerRegistryStore(this.COMMAND_REGISTRY);

            // putIfAbsent semantics: an existing entry is kept silently —
            // the exists pre-check preserves it and a lost race degrades to
            // the store's WARNING rejection, never to a wrong overwrite
            if (!this.COMMAND_REGISTRY.exists(normalizedCommandName))
                this.COMMAND_REGISTRY.register(OWNER_TERMINAL_COMMANDS, normalizedCommandName, implementation);

            return ProcessingResult.success(LogStatus.INFO, "The terminal command [" + normalizedCommandName + "] was placed.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while placing terminal command [" + commandName + "].", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> replaceCommand(
        String commandName,
        LxCommandInt implementation
    ) {
        try {
            String normalizedCommandName = normalizeCommandName(commandName);
            if (normalizedCommandName == null || implementation == null
                || !isValidCommandName(normalizedCommandName))
                return ProcessingResult.error(LogStatus.ERROR,
                    "Invalid terminal command name [" + commandName
                        + "]; expected kebab-case [a-z0-9][a-z0-9-]* not colliding with a meta flag.");

            ModuleManager.registerConsumerRegistryStore(this.COMMAND_REGISTRY);

            // the universal replace() is an upsert; the update-only
            // ConcurrentHashMap.replace semantics (absent name -> nothing
            // stored) are kept by the exists pre-check, and the success
            // result is still reported unconditionally exactly like before
            if (this.COMMAND_REGISTRY.exists(normalizedCommandName))
                this.COMMAND_REGISTRY.replace(OWNER_TERMINAL_COMMANDS, normalizedCommandName, implementation);

            return ProcessingResult.success(LogStatus.INFO, "The terminal command [" + normalizedCommandName + "] was replaced.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while replacing terminal command [" + commandName + "].", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> removeCommand(
        String commandName
    ) {
        try {
            String normalizedCommandName = normalizeCommandName(commandName);
            if (normalizedCommandName == null)
                return ProcessingResult.error(LogStatus.ERROR, "Invalid input arguments.");

            ModuleManager.registerConsumerRegistryStore(this.COMMAND_REGISTRY);

            // the universal remove() rejects an absent entry with an ERROR
            // result; the former ConcurrentHashMap.remove was silent, so
            // existence is checked first to preserve it
            if (this.COMMAND_REGISTRY.exists(normalizedCommandName))
                this.COMMAND_REGISTRY.remove(normalizedCommandName);

            return ProcessingResult.success(LogStatus.INFO, "The terminal command [" + normalizedCommandName + "] was removed.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while removing terminal command [" + commandName + "].", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> invokeCommand(
        TerminalCommandInvocation invocation
    ) {
        try {
            if (invocation == null)
                return ProcessingResult.error(LogStatus.ERROR, "Variable [invocation] is null.");

            String commandName = invocation.fetchCommandName();

            LxCommandInt command = fetchCommand(commandName);
            if (command == null)
                return ProcessingResult.error(LogStatus.WARNING, "The terminal command [" + commandName + "] does not exist.");

            // TRUSTED PROGRAMMATIC BYPASS (terminal-loop.md §1.4 note):
            // invokeCommand dispatches the invocation AS GIVEN — it never
            // parses a command line and never runs the approval flow;
            // approval gates only typed input routed through
            // processTerminalInput. Callers are code, not user keystrokes.
            return COMMAND_CONTROLLER.startCommand(invocation, command);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while invoking terminal command.", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> placeMetaFlag(
        LxTerminalMetaFlagInt metaFlag
    ) {
        try {
            if (metaFlag == null)
                return ProcessingResult.error(LogStatus.ERROR, "Terminal meta flag must not be null.");

            List<String> tokens = metaFlag.fetchMetaFlagTokens();
            if (tokens == null || tokens.isEmpty())
                return ProcessingResult.error(LogStatus.ERROR,
                    "Terminal meta flag [" + describeMetaFlag(metaFlag) + "] declares no tokens.");

            // keep-existing-token semantics (same family as placeCommand):
            // an existing flag declaring any of the same tokens wins and
            // success is still reported
            for (LxTerminalMetaFlagInt existing : this.META_FLAGS) {
                if (existing == null)
                    continue;

                List<String> existingTokens = existing.fetchMetaFlagTokens();
                if (existingTokens == null)
                    continue;

                for (String token : tokens) {
                    if (token != null && existingTokens.contains(token))
                        return ProcessingResult.success(LogStatus.MESSAGE,
                            "Terminal meta flag token [" + token + "] is already registered; keeping the existing flag.", true);
                }
            }

            this.META_FLAGS.add(metaFlag);

            return ProcessingResult.success(LogStatus.MESSAGE,
                "The terminal meta flag [" + describeMetaFlag(metaFlag) + "] was placed.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while placing terminal meta flag.", e);
        }
    }

    @Override
    public List<LxTerminalMetaFlagInt> fetchMetaFlags() {
        try {
            return Collections.unmodifiableList(new ArrayList<>(this.META_FLAGS));
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while fetching terminal meta flags.", e);
            return Collections.emptyList();
        }
    }

    private static String describeMetaFlag(
        LxTerminalMetaFlagInt metaFlag
    ) {
        try {
            if (metaFlag == null)
                return "<null>";

            String syntax = metaFlag.fetchMetaFlagSyntax();
            return syntax != null ? syntax : metaFlag.getClass().getSimpleName();
        }
        catch (Exception e) {
            return metaFlag != null ? metaFlag.getClass().getSimpleName() : "<null>";
        }
    }

    @Override
    public ProcessingResult<Boolean> interruptActiveCommand() {
        try {
            return COMMAND_CONTROLLER.interruptActiveCommand();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while interrupting active terminal command.", e);
        }
    }

    @Override
    public boolean hasActiveInputCommand() {
        return COMMAND_CONTROLLER.hasActiveInputCommand();
    }

    @Override
    public synchronized ProcessingResult<Boolean> start() {
        try {
            // conc-L2: stop() does not join the terminal thread — a
            // start() issued while the OLD thread is still draining
            // reports "already running" and leaves no live terminal
            // until the old thread exits. Hosts needing a guaranteed
            // handover must call stopAndWait(timeout) before start();
            // the transient refusal is intentional (fail-fast, never
            // two read loops on one stream)
            if (terminalThread != null && terminalThread.isAlive())
                return ProcessingResult.success(LogStatus.INFO, "The terminal is already running.", false);

            // P1 terminal session output tap: installed BEFORE the console
            // controller so the tap stream becomes the console's
            // ORIGINAL_OUT/ORIGINAL_ERR target — every byte the physical
            // console sink receives (app writes, footer repaints, raw
            // writes) then flows through the tap exactly once, and raw
            // writes bypassing System.out are covered by the
            // emitDirectWriteQuietly hooks at the raw-write call sites.
            // A tap install failure is logged and never fails the start —
            // the terminal simply runs without observer coverage
            ProcessingResult<Boolean> tapInstallResult =
                TerminalSessionTapModule.getInstance().install();
            if (tapInstallResult != null && !tapInstallResult.getSuccess())
                ProcessingResult.error(LogStatus.WARNING,
                    "The terminal session output tap could not be installed; terminal output observers will see nothing.");

            InputStream inputStream = System.in;

            if (this.consoleController != null) {
                inputStream = this.consoleController.fetchTerminalInputStream();
            }
            else {
                ConsoleControllerModule consoleController = new ConsoleControllerModule();
                ProcessingResult<ConsoleControllerModule> consoleControllerInstallResult = consoleController.processing();

                if (consoleControllerInstallResult.getSuccess()) {
                    this.consoleController = consoleControllerInstallResult.getData();
                    inputStream = this.consoleController.fetchTerminalInputStream();
                }
            }

            // the scanner source must be unblockable so stop() can end the read loop:
            // the console input stream is reopened for the session, while a plain
            // stream is wrapped into a poll-based interruptible one
            if (inputStream instanceof TerminalInputStreamModule) {
                TerminalInputStreamModule terminalInputStreamModule =
                    (TerminalInputStreamModule) inputStream;
                terminalInputStreamModule.reopen();
                // TAB-completion seam (line-editor.md §2.1): the provider
                // resolves candidates against THIS module's live command
                // and meta-flag registries; streams wrapped into
                // InterruptibleInputStreamModule (simple mode) get no
                // editor and therefore no completion
                terminalInputStreamModule.setCompletionProvider(
                    new TerminalCompletionProviderModule(this));
                // history suppression supplier (line-editor.md §2.5a /
                // terminal-loop §1.5, ruling C3-B3 — editor-04 sole
                // owner): lines submitted while an interactive command
                // holds the input slot are command ANSWERS, not
                // commands, and must never enter line history; the
                // approval-active flag is read at RUNTIME through the
                // controller (no compile dep on engine-03, C4r3-F2) so
                // approval-prompt answers (`y`/`n`/`--change-args …`)
                // are suppressed even where the HistorySuppressionInt
                // seam cannot reach the editor
                terminalInputStreamModule.setInteractiveInputActiveSupplier(
                    new BooleanSupplier() {
                        @Override
                        public boolean getAsBoolean() {
                            return COMMAND_CONTROLLER.hasActiveInputCommand()
                                || APPROVAL_CONTROLLER.isApprovalActive();
                        }
                    });
            }
            else {
                inputStream = new InterruptibleInputStreamModule(inputStream);
            }

            this.terminalInputStream = inputStream;
            // P2 input gate: input queued for a previous (or no) session
            // is wiped, never replayed. This must happen HERE, before the
            // terminal thread exists — a wipe on that thread would race
            // and drop lines submitted right after start() returned
            this.INPUT_GATE.clear();
            // c-05: the command loop reads lines DIRECTLY from
            // terminalInputStream (readTerminalInputLine) — a Scanner
            // over this stream can pull FOLLOWING lines into its private
            // buffer via its hitEnd lookahead, invisible to the
            // masked-lane availability poll. The command-side scanner
            // below is a different stream and is unaffected
            ModuleManager.setScanner(new Scanner(COMMAND_CONTROLLER.fetchCommandInputStream()));

            terminalEnabled = true;
            terminalThread = new Thread(new Runnable() {
                @Override
                public void run() {
                    processing();
                }
            });
            terminalThread.setName("terminal-thread");
            terminalThread.setDaemon(daemonThread);
            terminalThread.start();

            // width watcher (known-issues ws-b): opt-in through
            // TERMINAL_WIDTH_WATCH_ENABLED — engaged only AFTER the
            // terminal thread is live and only when a real console
            // controller exists (simple/non-interactive mode has no
            // probed width to watch). A watcher failure is logged and
            // never fails the terminal start — resize tracking simply
            // stays host-driven through refreshTerminalWidth()
            maybeStartTerminalWidthWatcher();

            // sticky session marker (failsafe-survivable-modes): a REAL
            // start — not the "already running" early return — records a
            // normal terminal session only when the session will actually
            // pin the JVM (NON-daemon) and the keep-alive helper did not
            // engage the terminal first; the shutdown layer reads the
            // marker to tell bootstrap keep-alive sessions apart from app
            // sessions. A DAEMON session pins nothing, so it must NOT
            // close the failsafe suppression window (core-survivable-
            // liveness marker fix)
            if (!daemonThread && !ModuleManager.isKeepAliveTerminalEngaged())
                ModuleManager.setNormalTerminalSessionEstablished(true);

            return ProcessingResult.success(LogStatus.MESSAGE, "The terminal was started.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while starting the terminal.", e);
        }
    }

    @Override
    public synchronized ProcessingResult<Boolean> stop() {
        try {
            terminalEnabled = false;

            // closing the session input stream wakes the blocked read so the
            // read loop can exit; the underlying console input stays open
            InputStream inputStream = this.terminalInputStream;
            if (inputStream != null) {
                try {
                    inputStream.close();
                }
                catch (Exception e) {
                    ProcessingResult.error(LogStatus.EXCEPTION, "Exception while closing terminal input stream.", e);
                }
            }

            if (terminalThread != null)
                terminalThread.interrupt();

            // the width watcher is a session-scoped daemon — stop()
            // releases it together with the read loop (idempotent
            // LxStoppableInt, non-blocking)
            TerminalWidthWatcherModule widthWatcher = this.terminalWidthWatcher;
            this.terminalWidthWatcher = null;
            if (widthWatcher != null)
                widthWatcher.stop();

            // the session output tap is released with the session: the
            // wrappers deactivate to pass-through and the System streams
            // are restored where the tap is still the installed stream
            // (an outer console/capture wrapper keeps it inert inside the
            // chain — same restore discipline as the capture controller)
            TerminalSessionTapModule.getInstance().uninstall();

            // P2 input gate: queued frontend input is session-scoped —
            // a stopped terminal must never replay stale lines or deliver
            // a stale secret answer into the NEXT session; secret
            // char[] material is wiped by clear()
            this.INPUT_GATE.clear();

            return ProcessingResult.success(LogStatus.MESSAGE, "The terminal was stopped.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while stopping the terminal.", e);
        }
    }

    // lifecycle-hardening b-03 — teardown ownership: the terminal is
    // the operator surface — core infrastructure that stops LATE in
    // CORE_INFRA (after the progress controller whose final frames it
    // renders, before the metrics registry and the log sinks). The
    // file-logging controller keeps its explicit shutdown-step
    // position and is not walk-ordered against this value
    @Override
    public TeardownOwnership teardownOwnership() {
        return TeardownOwnership.CORE_INFRA;
    }

    @Override
    public int teardownOrder() {
        return 20;
    }

    public boolean stopAndWait(
        long timeoutMs
    ) {
        stop();

        Thread thread = terminalThread;
        if (thread == null)
            return true;

        try {
            thread.join(Math.max(0, timeoutMs));
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }

        return !thread.isAlive();
    }

    // engages the opt-in terminal width watcher (known-issues ws-b):
    // TERMINAL_WIDTH_WATCH_ENABLED gates it, the poll cadence comes from
    // TERMINAL_WIDTH_WATCH_POLL_INTERVAL_MS, and both resolve through
    // the latched TerminalConfigurationsModule with absent-module
    // defaults (disabled / 2000 ms) — the same lazy-resolution contract
    // every other terminal consumer follows, so `$ var-set` +
    // `$ rb-modules` applies to the NEXT start() without a restart
    private void maybeStartTerminalWidthWatcher() {
        try {
            ConsoleControllerModule controller = this.consoleController;
            if (controller == null)
                return;

            TerminalConfigurationsModule configurations =
                ModuleManager.getModule(TerminalConfigurationsModule.class);

            boolean watchEnabled = configurations != null
                && configurations.TERMINAL_WIDTH_WATCH_ENABLED;
            if (!watchEnabled)
                return;

            // defensive single-flight: a watcher orphaned by a read-loop
            // self-exit (INPUT_CLOSED/interrupt — paths that never call
            // stop()) is released before a new one is engaged, so a
            // restart can never leave two daemons polling
            TerminalWidthWatcherModule existingWatcher = this.terminalWidthWatcher;
            if (existingWatcher != null) {
                this.terminalWidthWatcher = null;
                existingWatcher.stop();
            }

            TerminalWidthWatcherModule watcher =
                new TerminalWidthWatcherModule(controller, configurations.TERMINAL_WIDTH_WATCH_POLL_INTERVAL_MS);
            ProcessingResult<Boolean> watchStartResult = watcher.start();

            if (watchStartResult != null
                && watchStartResult.getSuccess()
                && Boolean.TRUE.equals(watchStartResult.getData()))
            {
                this.terminalWidthWatcher = watcher;
            }
            else {
                ProcessingResult.error(LogStatus.WARNING, "The terminal width watcher could not be engaged; terminal resize tracking stays host-driven through refreshTerminalWidth().");
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.WARNING, "Exception while engaging the terminal width watcher; terminal resize tracking stays host-driven.", e);
        }
    }

    // pre-start daemon-mode upgrade (failsafe-survivable-modes): flips
    // daemonThread to false IN PLACE so an existing — possibly
    // command-registry-carrying — terminal module survives the keep-alive
    // engagement instead of being replaced. Rejected while the terminal
    // thread is alive: the daemon flag is only read inside start(), so a
    // running session cannot be re-moded anyway. Idempotent — an already
    // non-daemon terminal reports success without changes.
    public synchronized ProcessingResult<Boolean> ensureNonDaemon() {
        try {
            Thread thread = terminalThread;

            if (thread != null && thread.isAlive())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot change the daemon mode of a running terminal.");

            if (!this.daemonThread)
                return ProcessingResult.success(LogStatus.INFO, "The terminal is already in non-daemon mode.", true);

            this.daemonThread = false;

            return ProcessingResult.success(LogStatus.INFO, "The terminal was switched to non-daemon mode.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while ensuring the terminal non-daemon mode.", e);
        }
    }

    // TOOLS
    private void processing() {
        // session-confined state reset: a `\`-continuation accumulated in
        // a previous session must never join the first line of this one
        this.pendingContinuationLine = null;
        this.pendingContinuationFragments = 0;
        this.secretFallbackWarned = false;
        this.terminalInputEndedLogged = false;
        this.secretEndedWarned = false;

        try {
            Thread.sleep(500);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            terminalEnabled = false;
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while placing terminal thread on sleep for 500 ms.", e);
            releaseTerminalWidthWatcher();
            return;
        }

        // terminal lifecycle and input prompt stay on the stream (ur-12 stream-level-only)
        System.out.println("Terminal enabled.");

        while (terminalEnabled && !Thread.currentThread().isInterrupted()) {
            try {
                if (consoleController != null)
                    consoleController.setWaitingForCommand(true);
                else
                    System.out.print(INPUT_PROMPT);

                // c-05 secret lane: when the active interactive command
                // flagged its next answer as secret, the masked char[]
                // read runs INSTEAD of the line read so the value never
                // materializes as a String on this path.
                // awaitTerminalInput re-checks the flag at poll cadence
                // while parked — a flag raised asynchronously by the
                // command thread still engages the masked lane instead
                // of transiting the interactive-guard String fallback
                TerminalInputWait inputWait = awaitTerminalInput();
                if (inputWait == TerminalInputWait.SECRET_HANDLED)
                    continue;

                if (inputWait == TerminalInputWait.INPUT_CLOSED) {
                    ProcessingResult.error(LogStatus.ERROR, "Terminal input was closed; the terminal thread will be stopped.");
                    terminalEnabled = false;
                    break;
                }

                // INPUT_READY: the stream provably holds a complete
                // line (or end-of-input residuals) — the direct line
                // read cannot park the loop again, and no Scanner
                // buffer can hide unconsumed input from the poll.
                // s3 late-flag routing: read the line as BYTES first so
                // a secret answer can be delivered through the char[]
                // lane WITHOUT ever materializing it as a String. The
                // residual String path below is reached only for
                // genuinely non-secret lines (and the documented
                // late-flag micro-window where the flag rose after the
                // editor's last snapshot publish)
                byte[] lineBytes = readTerminalInputLineBytes();
                if (lineBytes == null) {
                    ProcessingResult.error(LogStatus.ERROR, "Terminal input was closed; the terminal thread will be stopped.");
                    terminalEnabled = false;
                    break;
                }

                // the editor's single-slot secret marker is consumed
                // UNCONDITIONALLY — it describes only the most recently
                // submitted line, and skipping it on a '$'-escaped line
                // would leak it into the NEXT line
                boolean wasSecretCommitted =
                    this.terminalInputStream instanceof TerminalInputStreamModule
                    && ((TerminalInputStreamModule) this.terminalInputStream)
                        .consumeLastLineSecretMarker();

                // '$' escape hatch FIRST — byte-level trim-parity check,
                // no String (mirrors processTerminalInput's
                // trimmedLogicalLine.startsWith("$")). The
                // hasActiveInputCommand() guard covers the stale-snapshot
                // edge: a command that terminated while its secret flag
                // was still pending leaves the editor snapshot true for
                // <1 poll interval, and routing that line into
                // writeSecretCommandInput would destroy it — the check
                // is a cheap COMMAND_LOCK field read with NO user
                // callback (same call pattern as the interactive guard
                // in processTerminalInput)
                boolean secretAnswer = !startsWithDollar(lineBytes)
                    && COMMAND_CONTROLLER.hasActiveInputCommand()
                    && (wasSecretCommitted
                        || COMMAND_CONTROLLER.isSecretInputExpected());

                if (secretAnswer) {
                    // char[] lane — the line never becomes a String on
                    // this path; writeSecretCommandInput
                    // consumes-and-destroys the array
                    char[] secretChars = decodeSecretLineChars(lineBytes);
                    COMMAND_CONTROLLER.writeSecretCommandInput(secretChars);
                    recordSessionInput(CAPTURE_SECRET_MARKER,
                        CAPTURE_KIND_COMMAND_ANSWER);
                    continue;
                }

                String input = new String(lineBytes, Charset.defaultCharset());
                processTerminalInput(input);
            }
            catch (OutOfMemoryError oom) {
                // ki-10/D4: bounded emergency report — the command loop
                // survives an OOM instead of the terminal thread dying
                RuntimeDegradedModeModule.reportOutOfMemory("processing terminal input", oom);
            }
            catch (Throwable t) {
                ProcessingResult.error(LogStatus.EXCEPTION, "Throwable while processing terminal command.", t);
            }
        }

        // the read loop exited WITHOUT stop() — INPUT_CLOSED break,
        // thread interrupt, or terminalEnabled flip are self-exit paths
        // that bypass the explicit stop() watcher release. The watcher
        // is session-scoped, so it is released here too; watcher.stop()
        // is idempotent, making a stop()-driven exit a no-op. Without
        // this the daemon would poll forever and a later start() would
        // orphan it by overwriting terminalWidthWatcher
        releaseTerminalWidthWatcher();
        // P2 input gate: a self-exited session can no longer deliver a
        // queued secret — never keep that material until the next reset
        this.INPUT_GATE.discardPendingSecrets();
    }

    // releases the session-scoped width watcher exactly once: clears the
    // field first so a concurrent start() cannot observe a half-stopped
    // watcher, then stops the captured instance (idempotent — a
    // stop()-driven exit reaches this as a no-op)
    private void releaseTerminalWidthWatcher() {
        TerminalWidthWatcherModule exitedWatcher = this.terminalWidthWatcher;
        this.terminalWidthWatcher = null;
        if (exitedWatcher != null)
            exitedWatcher.stop();
    }

    /**
     * Routes ONE submitted physical line (terminal-loop.md §1.4 explicit
     * order — the interactive guard runs BEFORE any parse/validation so
     * prompt answers can never be eaten as {@code invalid} or hijack
     * dispatch, critic C1r2-N1):
     *
     * <ol>
     *   <li>trailing-{@code \} continuation accumulation — fragments are
     *       buffered WITHOUT capture (SEC-A2: a raw fragment can carry
     *       a secret that masking cannot resolve yet); only the JOINED
     *       logical line is captured, once, through the normal route —
     *       masked for commands, scrubbed for invalid/answer kinds</li>
     *   <li>INTERACTIVE GUARD — {@code hasActiveInputCommand()} and the
     *       joined line is NOT {@code $}-prefixed →
     *       {@code writeCommandInput} + {@code "command-answer"} capture
     *       of the sanitized line (the command itself
     *       still receives the raw answer — SEC-A3), exactly today's
     *       behavior (ruling R4 conservative)</li>
     *   <li>empty → {@code "invalid"} capture + error message</li>
     *   <li>{@link TerminalCommandLineParserModule#parse} → chain;
     *       parse failure → {@code "invalid"} capture (scrubbed) +
     *       error message</li>
     *   <li>command path requires a non-empty chain whose FIRST segment
     *       resolves via {@link #fetchCommand} — else
     *       {@code "invalid"} capture (scrubbed) + unroutable
     *       message</li>
     *   <li>command-kind lines are captured as
     *       {@link #sanitizeCaptureText(String) sanitizeCaptureText(
     *       chain.maskedLine())} — sensitive arg values in ANY segment
     *       are already masked by spec (rulings R2 + C2r2-2) and the
     *       scrub pass covers the unresolvable-docs degradation edge
     *       (SEC-B3)</li>
     *   <li>approvals collected up-front on this thread, then
     *       {@link TerminalChainExecutorModule#execute} on its own
     *       daemon thread — the input loop never blocks on commands</li>
     * </ol>
     *
     * <p><b>Session-capture secret discipline (SEC-A1/A2/A3):</b> NO
     * capture kind may persist an unmasked secret. Resolvable command
     * lines go through spec masking ({@code maskedLine}); every other
     * kind — {@code invalid}, {@code command-answer} and the
     * controller-captured {@code approval-answer} — passes through
     * {@link #sanitizeCaptureText} before reaching
     * {@link #recordSessionInput}. Continuation fragments are never
     * captured individually: the joined logical line is captured once
     * at its terminal route, so a secret split across {@code \}
     * fragments is still masked/scrubbed as one line.
     */
    private void processTerminalInput(
        String input
    ) {
        try {
            if (input == null)
                return;

            // 0) continuation accumulation FIRST (fragments are physical
            //    lines, not logical commands — the interactive guard
            //    below still runs on the JOINED line, ruling 5). Fragments
            //    are NOT captured individually (SEC-A2): a fragment can
            //    carry a secret that spec masking cannot resolve yet —
            //    the JOINED logical line is captured exactly once at its
            //    terminal route (masked/scrubbed there)
            if (isContinuationFragment(input)) {
                appendContinuationFragment(input);
                return;
            }

            String logicalLine = resolveLogicalLine(input);
            String trimmedLogicalLine = logicalLine.trim();
            boolean dollarPrefixed = trimmedLogicalLine.startsWith("$");

            // 1) INTERACTIVE GUARD — BEFORE parse/validation/dispatch:
            //    an interactive command's answers are routed verbatim and
            //    are never parsed, never rejected as invalid and never
            //    hijack dispatch (C1r2-N1). "$"-prefixed lines bypass the
            //    guard — the escape hatch preserving "$ interrupt" while
            //    an interactive command runs (ruling R4)
            if (COMMAND_CONTROLLER.hasActiveInputCommand() && !dollarPrefixed) {
                // c-05 secret lane fallback: the line was already
                // materialized as a String (the masked pre-read was
                // unavailable or the secret flag rose after the loop's
                // check). Since the masked lane now engages on
                // piped/non-TTY input too, this branch is reached only
                // for custom LxSecretInputInt implementations reporting
                // false and for the late-flag race — piped secret
                // answers are consumed by readSecret BEFORE the line
                // read. It is STILL routed through the
                // consume-and-destroy char[] lane so every buffer is
                // wiped; the session capture gets the marker only —
                // the unavoidable String residual is the documented
                // JVM-erasure limit (c-07)
                if (COMMAND_CONTROLLER.isSecretInputExpected()) {
                    char[] secretChars = logicalLine.toCharArray();
                    COMMAND_CONTROLLER.writeSecretCommandInput(secretChars);
                    recordSessionInput(CAPTURE_SECRET_MARKER,
                        CAPTURE_KIND_COMMAND_ANSWER);
                    return;
                }

                // SEC-A3: the interactive command receives the RAW
                // answer (it may be a secret prompt response), but the
                // session capture gets the sanitized copy
                recordSessionInput(sanitizeCaptureText(logicalLine),
                    CAPTURE_KIND_COMMAND_ANSWER);
                COMMAND_CONTROLLER.writeCommandInput(logicalLine);
                return;
            }

            // 2) empty input keeps the legacy message
            if (trimmedLogicalLine.isEmpty()) {
                recordSessionInput(sanitizeCaptureText(logicalLine),
                    CAPTURE_KIND_INVALID);
                System.out.println("Input is empty.");
                return;
            }

            // 3) parse via the engine — pure call, failures are ERROR
            //    results rendered as "invalid" session input
            ProcessingResult<TerminalCommandChain> parseResult =
                this.COMMAND_LINE_PARSER.parse(logicalLine);

            TerminalCommandChain chain = parseResult != null
                && Boolean.TRUE.equals(parseResult.getSuccess())
                ? parseResult.getData()
                : null;

            if (chain == null) {
                // SEC-A1: a failed parse yields no spec knowledge, so
                // the invalid capture is sanitized — a
                // secret on a malformed line never reaches the file
                recordSessionInput(sanitizeCaptureText(logicalLine),
                    CAPTURE_KIND_INVALID);
                String parseMessage = parseResult != null
                    ? parseResult.getMessage() : null;
                // c-06: this direct console write bypasses the log
                // pipeline, so it gets the same gated SecretScrubber
                // pass the flattened print path applies — through the
                // SHARED LogOutputModule.scrubIfRedactionEnabled gate so
                // RUNTIME_RESILIENCE_SECRET_REDACTION_ENABLED=false
                // keeps this copy verbatim like every other channel
                // (review D2). The parser already scrubs user tokens;
                // this is defense-in-depth for message text built
                // elsewhere
                System.out.println(parseMessage != null && !parseMessage.isEmpty()
                    ? LogOutputModule.getInstance().scrubIfRedactionEnabled(parseMessage)
                    : "Input must start with a command name.");
                return;
            }

            List<TerminalCommandSegment> segments = chain.fetchSegments();
            TerminalCommandInvocation firstInvocation =
                segments != null && !segments.isEmpty()
                    && segments.get(0) != null
                    ? segments.get(0).fetchInvocation()
                    : null;

            // 4) command path: non-empty chain AND the FIRST segment
            //    resolves to a registered command — anything else is
            //    unroutable input (terminal-loop §1.4 step 4/5)
            if (firstInvocation == null
                || fetchCommand(firstInvocation.fetchCommandName()) == null) {
                // SEC-A1: unroutable input (unknown first command) has
                // no resolvable docs for the leading segment — scrub
                // before capture so "$ var-set DB_PASSWORD s3cr3t"
                // with a typo cannot leak the value
                recordSessionInput(sanitizeCaptureText(logicalLine),
                    CAPTURE_KIND_INVALID);
                if (segments == null || segments.isEmpty())
                    System.out.println("Input is empty.");
                else
                    System.out.println("Input must start with a registered command name.");
                return;
            }

            // command-kind capture is the MASKED logical line — the raw
            // typed line is never persisted for command input (R2);
            // the sanitize pass additionally covers the
            // unresolvable-docs degradation edge where maskedSegment
            // falls back to the raw segment text (SEC-B3)
            recordSessionInput(sanitizeCaptureText(chain.maskedLine()),
                CAPTURE_KIND_COMMAND);

            // 5) approvals are collected up-front, in segment order, on
            //    THIS thread (spec §5 — never holds COMMAND_LOCK); the
            //    parser's per-segment meta outcomes steer SHOW_HELP /
            //    REJECT segments to SKIPPED without prompting
            ProcessingResult<List<SegmentApproval>> approvalsResult =
                this.APPROVAL_CONTROLLER.approveChain(chain,
                    this.COMMAND_LINE_PARSER.fetchLastSegmentOutcomes());

            List<SegmentApproval> approvals = approvalsResult != null
                && Boolean.TRUE.equals(approvalsResult.getSuccess())
                ? approvalsResult.getData()
                : null;

            if (approvals != null) {
                this.CHAIN_EXECUTOR.execute(chain, approvals);
            }
            else {
                // approval collection failed outright — degrade to the
                // executor's no-prompt trigger-rule path (R1 without
                // prompting): it can only UNDER-dispatch (bare and
                // -y-approved invocations), never an unapproved
                // arg-bearing one; the controller already logged why
                this.CHAIN_EXECUTOR.execute(chain);
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing terminal input.", e);
        }
    }

    // CONTINUATION (terminal-loop.md §1.2 ruling 5 — simple-mode parity;
    // a no-op in raw mode where the editor defers the submit itself)
    private static boolean isContinuationFragment(
        String line
    ) {
        int end = line.length();
        while (end > 0 && Character.isWhitespace(line.charAt(end - 1)))
            end--;

        return end > 0 && line.charAt(end - 1) == '\\';
    }

    private void appendContinuationFragment(
        String fragment
    ) {
        // conc-L6 bound: cap BOTH the fragment count and the joined
        // length so a pasted "\<LF>" flood cannot grow one String
        // without limit. Overflow policy (declared): drop the pending
        // accumulation with a loud warning and re-seed it with the
        // CURRENT fragment — input is never silently merged into a
        // stale over-long line
        int projectedLength = this.pendingContinuationLine == null
            ? fragment.length()
            : this.pendingContinuationLine.length() + 1 + fragment.length();

        if (this.pendingContinuationLine != null
            && (this.pendingContinuationFragments >= MAX_CONTINUATION_FRAGMENTS
                || projectedLength > MAX_CONTINUATION_LINE_LENGTH)) {
            ProcessingResult.error(LogStatus.WARNING,
                "Terminal continuation input exceeded the bound ["
                    + MAX_CONTINUATION_FRAGMENTS + " fragments / "
                    + MAX_CONTINUATION_LINE_LENGTH
                    + " chars]; the pending line was discarded.");
            System.out.println("Continuation input limit exceeded; pending input discarded.");

            this.pendingContinuationLine = null;
            this.pendingContinuationFragments = 0;
            projectedLength = fragment.length();
        }

        this.pendingContinuationLine = this.pendingContinuationLine == null
            ? fragment
            : this.pendingContinuationLine + " " + fragment;
        this.pendingContinuationFragments++;
    }

    private String resolveLogicalLine(
        String finalFragment
    ) {
        if (this.pendingContinuationLine == null)
            return finalFragment;

        String logicalLine = this.pendingContinuationLine + " " + finalFragment;
        this.pendingContinuationLine = null;
        return logicalLine;
    }

    // c-05 SECRET INPUT LANE — runs on the terminal thread INSTEAD of
    // the scanner line read when the active interactive command flagged
    // its next answer as secret (LxCommandInt.fetchSecretInputExpected).
    // Returns true when the iteration was consumed by the secret path
    // (success OR failed read — the loop simply re-checks the flag
    // next iteration); false when no secret prompt is pending or the
    // masked lane is unavailable, in which case the ordinary scanner
    // path runs and the interactive guard still routes the typed line
    // through writeSecret(char[]) for buffer hygiene.
    private boolean processPendingSecretInput(
    ) {
        try {
            boolean secretExpected = COMMAND_CONTROLLER.isSecretInputExpected();
            // s3 late-flag routing: publish the just-computed flag onto
            // the line editor's volatile snapshot EVERY await cycle —
            // the editor's submitLine reads it to divert a committed
            // secret line without a String. Single-writer terminal
            // thread + volatile visibility makes this race-free (proof:
            // plan/secret-zero/sections/s3-late-flag-routing.md); if a
            // future refactor moves line reads off the terminal thread
            // the consume→republish ordering argument must be
            // re-verified
            publishSecretSnapshot(secretExpected);
            if (!secretExpected) {
                // P2 input gate: a queued gate secret answers a prompt
                // that no longer exists — wipe it rather than risk
                // delivering stale secret material to a LATER unrelated
                // prompt (pending LINES are untouched: they carry no
                // secret material and drain through the normal route)
                this.INPUT_GATE.discardPendingSecrets();
                return false;
            }

            // P2 input gate secret lane: a frontend-submitted secret
            // answer is delivered BEFORE the masked lane reads — it
            // mirrors the readSecret consume path exactly (write ->
            // consume-and-destroy -> "<secret>" marker capture ->
            // failure warning), so a gate answer and a masked read are
            // indistinguishable downstream
            char[] gatedSecretChars = this.INPUT_GATE.pollPendingSecret();
            if (gatedSecretChars != null) {
                ProcessingResult<Boolean> gatedWriteResult;
                try {
                    gatedWriteResult =
                        COMMAND_CONTROLLER.writeSecretCommandInput(gatedSecretChars);
                }
                finally {
                    // a throwing controller must not leave the material
                    Arrays.fill(gatedSecretChars, '\0');
                }

                recordSessionInput(CAPTURE_SECRET_MARKER,
                    CAPTURE_KIND_COMMAND_ANSWER);

                if (gatedWriteResult == null
                    || !Boolean.TRUE.equals(gatedWriteResult.getSuccess()))
                    System.out.println("The secret answer could not be delivered to the active command.");

                return true;
            }

            LxSecretInputInt secretInput = ModuleManager.getSecretInput();

            if (secretInput == null || !secretInput.isInteractiveSecretInputAvailable()) {
                // masked lane unavailable — warn ONCE per session. The
                // default SecretInputModule reports lane-readiness and
                // engages on piped/non-TTY input alike, so this branch
                // now fires only for custom LxSecretInputInt
                // implementations that genuinely cannot read; the
                // typed line still flows through the secret lane via
                // the interactive guard (buffers wiped), only the
                // masking is lost
                if (!this.secretFallbackWarned) {
                    this.secretFallbackWarned = true;
                    ProcessingResult.error(LogStatus.WARNING, SECRET_FALLBACK_WARNING);
                    System.out.println("WARNING: " + SECRET_FALLBACK_WARNING);
                }
                return false;
            }

            // live-defects-r2 C1 gate-only liveness: on an ENDED session
            // stream the masked lane's blocking read() can only return
            // -1/throw instantly — calling readSecret every poll cycle
            // would fail-spam and reprint "prompt remains active" at
            // poll cadence. The honest post-EOF contract: the masked
            // lane is skipped (warned once per session) while the GATE
            // secret lane above stays fully live — pollPendingSecret
            // runs BEFORE this point every await cycle — and plain
            // gate lines are still secret-routed downstream by
            // submitLine's own isSecretInputExpected check. Custom
            // LxSecretInputInt implementations bound to a DIFFERENT
            // live source are unaffected only when the session stream
            // itself is still alive; an ended session stream means the
            // shared pump source is dead for the default wiring too
            InputStream sessionInput = this.terminalInputStream;
            if (sessionInput != null && isTerminalInputEnded(sessionInput)) {
                if (!this.secretEndedWarned) {
                    this.secretEndedWarned = true;
                    ProcessingResult.error(LogStatus.WARNING, SECRET_ENDED_WARNING);
                    System.out.println("WARNING: " + SECRET_ENDED_WARNING);
                }
                return false;
            }

            int maxSecretLength = ModuleManager
                .getRuntimeResilienceConfigurations()
                .RUNTIME_RESILIENCE_TERMINAL_SECRET_INPUT_MAX_LENGTH;

            // the command already rendered its own prompt through the
            // command-output channel — pass no prompt text
            ProcessingResult<char[]> secretResult =
                secretInput.readSecret(null, maxSecretLength);

            if (secretResult == null
                || !Boolean.TRUE.equals(secretResult.getSuccess())
                || secretResult.getData() == null) {
                // the readSecret result already logged its reason;
                // fall through to the ordinary read so a closed input
                // still terminates the loop — any line the operator
                // types next is still secret-routed by the guard
                System.out.println("Secret input was not completed; the prompt remains active.");
                return false;
            }

            char[] secretChars = secretResult.getData();

            // consume-and-destroy: writeSecretCommandInput wipes the
            // array before returning — it must not be touched after
            ProcessingResult<Boolean> writeResult =
                COMMAND_CONTROLLER.writeSecretCommandInput(secretChars);

            // session capture gets the MARKER, never the value —
            // recorded regardless of the queue outcome (the operator
            // did submit a secret answer)
            recordSessionInput(CAPTURE_SECRET_MARKER,
                CAPTURE_KIND_COMMAND_ANSWER);

            if (writeResult == null || !Boolean.TRUE.equals(writeResult.getSuccess()))
                System.out.println("The secret answer could not be delivered to the active command.");

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while processing pending secret terminal input.", e);
            return false;
        }
    }

    // c-05 MASKED-LANE WAKE — replaces the unbounded
    // scanner.hasNextLine() block AND the Scanner itself on the command
    // loop. The secret flag rises ASYNCHRONOUSLY
    // on the command thread AFTER this thread parks waiting for input,
    // and neither the interruptible stream's read() poll nor the line
    // editor's keystroke loop observes the flag — so the wait itself
    // must poll. Each cycle re-checks the secret flag FIRST (a prompt
    // raised while parked engages the masked lane before any line read)
    // and then probes input readiness NON-BLOCKINGLY:
    //   InterruptibleInputStreamModule — available() covers the pump
    //     ring AND the OS pipe; readiness additionally requires a
    //     '\n' in the ring (hasCompleteLine) or stream end with
    //     residual bytes, so a partially typed line cannot park the
    //     read mid-token and re-open the same masked-lane miss
    //   TerminalInputStreamModule — available() counts only COMMITTED
    //     pending lines (0 while the operator is mid-edit), so the
    //     editor probes its INNER session stream instead: ANY
    //     undelivered keystroke makes the line ready because the
    //     editor's blocking read() parks inside readNewLine and
    //     processes keys live — while NOTHING is typed the poll keeps
    //     cycling so a rising secret flag still engages the masked
    //     lane first (the late-flag race itself is covered by s3's
    //     pushed snapshot + post-read check)
    //   unknown stream — treated as ready on any available() bytes;
    //     the pre-fix blocking behavior is retained as the residual.
    // Readiness is exact because the loop reads lines DIRECTLY via
    // readTerminalInputLine — no Scanner buffer can hide input from
    // this poll (Scanner's hitEnd lookahead over-reads following
    // lines into its private buffer). Runs on the terminal thread
    // only; terminalInputStream is volatile so a concurrent
    // start()/stop() swap is observed per cycle.
    private TerminalInputWait awaitTerminalInput(
    ) {
        while (terminalEnabled && !Thread.currentThread().isInterrupted()) {
            // P2 input gate: drain queued frontend lines into the live
            // stream BEFORE the secret poll each cycle — an injected
            // line makes the stream ready below, and a gated secret
            // answer is consumed inside processPendingSecretInput
            drainInputGate();

            if (processPendingSecretInput())
                return TerminalInputWait.SECRET_HANDLED;

            try {
                InputStream input = this.terminalInputStream;

                if (input == null)
                    return TerminalInputWait.INPUT_CLOSED;

                if (isTerminalInputReady(input))
                    return TerminalInputWait.INPUT_READY;

                if (isTerminalInputEnded(input)) {
                    // live-defects-r2 C1 gate-only liveness (D-1): an
                    // ended input SOURCE no longer kills the loop.
                    // stdin EOF is the normal state of packaged and
                    // headless launches, and the P2 input gate remains
                    // a live submission surface — drainInputGate()
                    // above still runs every cycle and injected lines
                    // make the stream ready again on the next poll.
                    // The loop now parks on the gate alone until
                    // terminalEnabled flips, the thread is interrupted
                    // or stop() closes the session — $ terminate and
                    // every other exit path are unchanged. Logged once
                    // per session; the transition is silent afterwards
                    logTerminalInputEndedOnce();
                }
            }
            catch (IOException e) {
                ProcessingResult.error(LogStatus.ERROR,
                    "Terminal input availability check failed; the terminal thread will be stopped.", e);
                return TerminalInputWait.INPUT_CLOSED;
            }

            try {
                Thread.sleep(TERMINAL_INPUT_POLL_MILLIS);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return TerminalInputWait.INPUT_CLOSED;
            }
        }

        return TerminalInputWait.INPUT_CLOSED;
    }

    // P2 INPUT GATE DRAIN — runs on the terminal thread (await cycle and
    // the approval-answer wait). Hands the ACTIVE session stream to the
    // gate, which injects queued lines through the stream-appropriate
    // seam (TerminalInputStreamModule.injectExternalLine pendingLine
    // slot / InterruptibleInputStreamModule.injectInputBytes ring
    // append). A busy stream keeps its lines queued — never dropped,
    // never reordered. Failures are logged once per call site cycle
    // through the normal result pipeline; they never break the loop
    private void drainInputGate() {
        try {
            InputStream input = this.terminalInputStream;
            if (input == null)
                return;

            this.INPUT_GATE.drainPendingLines(input);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while draining the terminal input gate.", e);
        }
    }

    // non-blocking "a full line is buffered" probe — see
    // awaitTerminalInput for the per-stream reasoning
    private boolean isTerminalInputReady(
        InputStream input
    ) throws IOException {
        // TerminalInputStreamModule.available() counts only COMMITTED
        // pending lines — 0 while the operator is mid-edit — so the
        // editor needs its own probe BEFORE the generic gate: any
        // undelivered keystroke in the inner session stream means the
        // blocking editor read() must run to process it (it parks
        // inside readNewLine until submit — the pre-fix Scanner
        // behavior); with nothing typed the poll keeps cycling so a
        // rising secret flag still engages the masked lane first
        if (input instanceof TerminalInputStreamModule) {
            TerminalInputStreamModule editor = (TerminalInputStreamModule) input;
            return editor.available() > 0 || editor.hasPendingInput();
        }

        if (input.available() <= 0)
            return false;

        if (input instanceof InterruptibleInputStreamModule) {
            InterruptibleInputStreamModule interruptible =
                (InterruptibleInputStreamModule) input;
            // stream end with residual bytes still counts: the direct
            // line read delivers a final unterminated line at
            // end-of-stream, matching the pre-fix Scanner ".+$" branch
            return interruptible.hasCompleteLine()
                || (interruptible.isEnded() && input.available() > 0);
        }

        // any other stream type gets the benefit of the doubt — a
        // pathological stream could still park the line read on a
        // partial line, which is no worse than the pre-fix behavior
        // (TerminalInputStreamModule is handled by the dedicated
        // branch above)
        return true;
    }

    // c-05 DIRECT LINE READ — replaces scanner.hasNextLine()/nextLine()
    // on the command loop and the approval-answer source. Consumes
    // bytes up to and including the first '\n' (a trailing '\r' of a
    // CRLF pair is stripped); returns null only when the stream ends
    // with nothing buffered. An IOException is treated like end of
    // input — the same sourceClosed semantics Scanner applied — so a
    // stored read failure cannot turn into an exception loop.
    //
    // Blocking contract: read() waits only for bytes the readiness
    // poll already proved exist (a complete line, or end-of-input
    // residuals) — the command loop therefore never parks here; the
    // approval-answer caller intentionally blocks for the operator's
    // answer exactly like the old hasNextLine did. A lone-'\r' line
    // separator is NOT split (Scanner handled it; pipe/tty input is
    // '\n'- or CRLF-terminated in practice — documented residual)
    //
    // s3: delegates to readTerminalInputLineBytes so the APPROVAL-
    // ANSWER caller keeps its String contract byte-identical; the
    // secret check lives ONLY at the command-loop call site — approval
    // answers can never take the secret branch
    private String readTerminalInputLine(
    ) {
        byte[] lineBytes = readTerminalInputLineBytes();
        return lineBytes == null
            ? null
            : new String(lineBytes, Charset.defaultCharset());
    }

    // s3 BYTE-FIRST LINE READ — exact byte-level mirror of the
    // pre-s3 readTerminalInputLine: same ByteArrayOutputStream
    // accumulation, '\n' terminator, trailing-'\r' strip and
    // IOException→buffered-bytes/null semantics, returning byte[]
    // instead of String so the command loop can route a secret answer
    // through the char[] lane without materializing it
    private byte[] readTerminalInputLineBytes(
    ) {
        InputStream input = this.terminalInputStream;
        if (input == null)
            return null;

        ByteArrayOutputStream lineBytes = new ByteArrayOutputStream(256);
        boolean sawByte = false;

        try {
            while (true) {
                int nextByte = input.read();
                if (nextByte == -1) {
                    if (!sawByte)
                        return null;
                    break;
                }

                sawByte = true;
                if (nextByte == '\n')
                    break;

                lineBytes.write(nextByte);
            }
        }
        catch (IOException e) {
            // stored read failure / interrupted read — behave like
            // Scanner's sourceClosed: deliver whatever was buffered
            if (!sawByte)
                return null;
        }

        byte[] bytes = lineBytes.toByteArray();
        int length = bytes.length;
        if (length > 0 && bytes[length - 1] == '\r')
            length--;

        return length == bytes.length
            ? bytes
            : Arrays.copyOf(bytes, length);
    }

    // s3 SECRET LINE DECODE — UTF-8 CharsetDecoder into a caller-owned
    // char[] (UTF-8 chosen deliberately for the secret lane, matching
    // SecretInputModule's discipline and the editor's pendingLine
    // encoding at TerminalInputStreamModule; the non-secret path keeps
    // Charset.defaultCharset()). REPLACE actions mirror the masked
    // lane's decoder so malformed input degrades to U+FFFD instead of
    // throwing; the source byte[] and the decoder scratch are wiped —
    // the returned array is caller-owned and
    // writeSecretCommandInput consumes-and-destroys it
    private char[] decodeSecretLineChars(
        byte[] lineBytes
    ) {
        if (lineBytes == null)
            return new char[0];

        CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPLACE)
            .onUnmappableCharacter(CodingErrorAction.REPLACE);

        // UTF-8 never expands one byte into more than one char, so the
        // byte length is a safe upper bound for the char count
        CharBuffer decodedChars = CharBuffer.allocate(lineBytes.length);

        // the 3-arg decode/flush return CoderResult (never throw with
        // REPLACE actions); the scratch is sized to the byte length —
        // an upper bound on the decoded char count — so OVERFLOW
        // cannot occur and the results are intentionally not inspected
        // (same discipline as SecretInputModule.decodeSequence)
        decoder.decode(ByteBuffer.wrap(lineBytes), decodedChars, true);
        decoder.flush(decodedChars);
        decoder.reset();

        decodedChars.flip();
        char[] secretChars = new char[decodedChars.remaining()];
        decodedChars.get(secretChars);

        // consume-and-destroy intermediates: the source bytes and the
        // decoder scratch are wiped before return; secretChars is
        // caller-owned (the secret lane wipes it on every exit)
        Arrays.fill(lineBytes, (byte) 0);
        if (decodedChars.hasArray())
            Arrays.fill(decodedChars.array(), '\0');

        return secretChars;
    }

    // s3 '$' escape hatch — TRIM-PARITY with String.trim(): trim()
    // strips chars <= U+0020, and every such char is a single byte
    // <= 0x20 in UTF-8 (multibyte sequences start >= 0xC2 and were
    // never trimmed anyway), so skipping bytes <= 0x20 and checking
    // '$' is identical to trimmedLogicalLine.startsWith("$") — and to
    // TerminalInputStreamModule.bufferStartsWithDollar(). Do NOT
    // widen to a Unicode whitespace check (it would diverge)
    private static boolean startsWithDollar(
        byte[] lineBytes
    ) {
        for (int i = 0; i < lineBytes.length; i++) {
            int byteValue = lineBytes[i] & 0xFF;
            if (byteValue > 0x20)
                return byteValue == '$';
        }

        return false;
    }

    // s3 late-flag routing publisher: pushes the flag value computed
    // by processPendingSecretInput onto the CURRENT line editor's
    // volatile snapshot — a plain volatile store, no lock, no callback.
    // Runs ONLY on the terminal thread inside the await cycle, so the
    // editor's submitLine always observes the value published by the
    // most recent completed poll; a swapped terminalInputStream
    // (restart) simply receives the publish on its next cycle and a
    // fresh editor correctly starts at false
    private void publishSecretSnapshot(
        boolean secretExpected
    ) {
        InputStream input = this.terminalInputStream;
        if (input instanceof TerminalInputStreamModule)
            ((TerminalInputStreamModule) input)
                .setSecretInputExpectedSnapshot(secretExpected);
    }

    private boolean isTerminalInputEnded(
        InputStream input
    ) {
        if (input instanceof InterruptibleInputStreamModule)
            return ((InterruptibleInputStreamModule) input).isEnded();

        if (input instanceof TerminalInputStreamModule)
            return ((TerminalInputStreamModule) input).isEnded();

        return false;
    }

    // live-defects-r2 C1: one-time INFO marker for the gate-only
    // transition — emitted from BOTH drain sites (the await cycle and
    // the approval-answer wait) but logged only on the first ended
    // observation of the session; terminal thread only
    private void logTerminalInputEndedOnce() {
        if (this.terminalInputEndedLogged)
            return;

        this.terminalInputEndedLogged = true;
        ProcessingResult.success(LogStatus.INFO,
            "The terminal input source ended; the terminal continues in gate-only mode — lines submitted through the input gate are still accepted.");
    }

    // CAPTURE SANITIZE (SEC-A1/A2/A3) — two layers before ANY kind
    // reaches recordSessionInput:
    //   1. maskSensitiveFlagValues: dash-flag values whose flag NAME is
    //      sensitive per Output.isSensitiveName are masked even when no
    //      arg spec could be resolved (unroutable/invalid lines,
    //      undeclared-arg degradation, malformed --change-args echoes).
    //      Over-redaction is acceptable; leaking is not.
    //   2. SecretScrubber.scrub: key=value / auth-scheme / URI-userinfo
    //      shapes regardless of flag syntax.
    // The interactive command still receives the RAW answer — only the
    // persisted capture is sanitized.
    private static String sanitizeCaptureText(
        String line
    ) {
        try {
            if (line == null || line.isEmpty())
                return line;

            return SecretScrubber.scrub(maskSensitiveFlagValues(line));
        }
        catch (Exception e) {
            // degrade to the scrub-only layer rather than persisting
            // anything unsanitized
            try {
                return SecretScrubber.scrub(line);
            }
            catch (Exception inner) {
                return "<capture sanitization failed>";
            }
        }
    }

    private static String maskSensitiveFlagValues(
        String line
    ) {
        Matcher flagMatcher = CAPTURE_FLAG_TOKEN.matcher(line);
        StringBuilder masked = null;
        int cursor = 0;

        while (flagMatcher.find()) {
            String flagName = flagMatcher.group(1).replaceFirst("^-+", "");
            if (!Output.isSensitiveName(flagName))
                continue;

            int valueStart = flagMatcher.end();
            boolean equalsForm = valueStart < line.length()
                && line.charAt(valueStart) == '=';
            int i = valueStart;
            if (equalsForm)
                i++;
            else {
                while (i < line.length()
                    && Character.isWhitespace(line.charAt(i)))
                    i++;
            }

            if (i >= line.length() || line.charAt(i) == '-')
                continue; // no inline value (end of line or next flag)

            int valueEnd;
            char first = line.charAt(i);
            if (first == '"' || first == '\'') {
                valueEnd = i + 1;
                while (valueEnd < line.length()
                    && line.charAt(valueEnd) != first
                    && line.charAt(valueEnd) != '\n')
                    valueEnd++;
                if (valueEnd < line.length())
                    valueEnd++; // include the closing quote
            }
            else {
                valueEnd = i;
                while (valueEnd < line.length()
                    && !Character.isWhitespace(line.charAt(valueEnd)))
                    valueEnd++;
            }

            if (valueEnd <= i)
                continue;

            if (masked == null)
                masked = new StringBuilder(line.length());
            masked.append(line, cursor, i);
            masked.append(CAPTURE_MASK_TOKEN);
            cursor = valueEnd;
            // resume scanning AFTER the masked value so flag-like text
            // inside the secret is never reinterpreted
            flagMatcher.region(valueEnd, line.length());
        }

        if (masked == null)
            return line;

        masked.append(line, cursor, line.length());
        return masked.toString();
    }

    // SESSION CAPTURE — every submitted line is mirrored exactly once
    // per route; kind strings are free-form ("command" /
    // "command-answer" / "invalid" / "approval-answer" via the approval
    // controller's own seam). CONTRACT (SEC-A1/A2/A3): callers MUST
    // pass text that has already passed through
    // {@link #sanitizeCaptureText} (spec-masked {@code chain.maskedLine()}
    // PLUS the flag-value/Scrubber layers); this method performs no
    // masking of its own so a future capture site cannot silently
    // bypass the discipline
    private void recordSessionInput(
        String line,
        String kind
    ) {
        try {
            FileLoggingControllerModule fileLoggingController =
                ModuleManager.getFileLoggingControllerModule();
            if (fileLoggingController != null)
                fileLoggingController.recordTerminalSessionInput(line, kind);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while recording terminal session input [" + kind + "].", e);
        }
    }

    // APPROVAL ANSWER SOURCE — approval prompts run synchronously on the
    // terminal thread inside processTerminalInput, so answers are simply
    // the NEXT logical lines off the same input boundary (identical in
    // raw and simple mode, engine §4.3); null = closed input → decline.
    // c-05: the direct line read is used here too — a Scanner
    // hasNextLine could pull the NEXT command line into its private
    // buffer while fetching the answer, hiding it from the command
    // loop's availability poll.
    //
    // P2 input gate: this wait runs OUTSIDE awaitTerminalInput, so the
    // gate drain must run HERE as well — a UI frontend's queued answer
    // would otherwise never reach the stream and the prompt would
    // deadlock. For the two known stream types the wait therefore polls
    // at TERMINAL_INPUT_POLL_MILLIS cadence: drain the gate, probe
    // readiness NON-BLOCKINGLY (same isTerminalInputReady contract the
    // command loop uses — a partial operator line still parks inside
    // the line read exactly like before), then take the direct line
    // read. Exotic stream types keep the legacy unconditional blocking
    // read — the gate cannot inject into them anyway.
    private String fetchApprovalAnswerLine(
    ) {
        try {
            while (true) {
                InputStream input = this.terminalInputStream;

                if (input == null)
                    return null;

                if (!(input instanceof TerminalInputStreamModule)
                    && !(input instanceof InterruptibleInputStreamModule))
                    return readTerminalInputLine();

                if (!terminalEnabled || Thread.currentThread().isInterrupted())
                    return null;

                drainInputGate();

                try {
                    if (isTerminalInputReady(input)) {
                        byte[] lineBytes = readTerminalInputLineBytes();
                        return lineBytes == null
                            ? null
                            : new String(lineBytes, Charset.defaultCharset());
                    }

                    if (isTerminalInputEnded(input)) {
                        // live-defects-r2 C1 gate-only liveness (D-1):
                        // source EOF must NOT auto-decline the prompt.
                        // Keep polling — drainInputGate() above still
                        // injects a gate-submitted answer into the
                        // stream every cycle and isTerminalInputReady
                        // above delivers it. The wait still ends on
                        // terminalEnabled=false, thread interrupt or
                        // stop() exactly as before; only a genuinely
                        // absent input (null stream / read failure)
                        // declines
                        logTerminalInputEndedOnce();
                    }
                }
                catch (IOException e) {
                    ProcessingResult.error(LogStatus.ERROR,
                        "Terminal input availability check failed while awaiting an approval answer.", e);
                    return null;
                }

                try {
                    Thread.sleep(TERMINAL_INPUT_POLL_MILLIS);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return null;
                }
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while reading the terminal approval answer.", e);
            return null;
        }
    }

    // REGISTRATION VALIDATION (command-contract.md §1.1): canonical
    // names must be kebab-case and must not collide with a registered
    // meta-flag token — placeCommand/replaceCommand reject violations;
    // lookups of invalid names simply miss the registry
    private boolean isValidCommandName(
        String normalizedCommandName
    ) {
        try {
            if (normalizedCommandName == null
                || !COMMAND_NAME_PATTERN.matcher(normalizedCommandName).matches())
                return false;

            for (LxTerminalMetaFlagInt metaFlag : fetchMetaFlags()) {
                if (metaFlag == null)
                    continue;

                List<String> tokens = metaFlag.fetchMetaFlagTokens();
                if (tokens != null && tokens.contains(normalizedCommandName))
                    return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while validating terminal command name.", e);
            return false;
        }
    }

    private String normalizeCommandName(
        String commandName
    ) {
        if (commandName == null)
            return null;

        String normalized = commandName.trim().toLowerCase(Locale.ROOT);
        if (normalized.isEmpty())
            return null;

        // ONE leading "$" (and any whitespace after it) is a cosmetic
        // legacy alias — canonical registry keys are the bare kebab name
        // (command-contract.md §1.1): "$ help", "$help", " help " and
        // "HELP" all resolve to "help"
        if (normalized.startsWith("$")) {
            normalized = normalized.substring(1).trim();
            if (normalized.isEmpty())
                return null;
        }

        return normalized;
    }
}
