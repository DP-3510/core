package io.github.dp3510.core.terminal;
// java
import java.io.InputStream;
import java.util.ArrayList;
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
import io.github.dp3510.core.terminal.tools.ConsoleControllerModule;
import io.github.dp3510.core.terminal.tools.InterruptibleInputStreamModule;
import io.github.dp3510.core.terminal.tools.TerminalCompletionProviderModule;
import io.github.dp3510.core.terminal.tools.TerminalInputStreamModule;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.FileLoggingControllerModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.debugging.RuntimeDegradedModeModule;
import io.github.dp3510.core.tools.security.SecretScrubber;

public class TerminalModule implements LxTerminalInt, LxStartableInt, LxStoppableInt {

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
    // meta-flag registry (command-contract §1.6): CopyOnWriteArrayList —
    // registration is rare, reads happen per parsed segment on the
    // terminal thread while consumers may register from any thread
    private final List<LxTerminalMetaFlagInt> META_FLAGS;
    // volatile: the keep-alive helper may flip the flag in place between
    // sessions (ensureNonDaemon), and start() reads it while holding the
    // module monitor — the volatile guarantees the upgrade is visible to
    // the next start() even if a caller bypassed the monitor
    private volatile boolean daemonThread;

    // volatile: the terminal thread reads consoleController/terminalScanner
    // without synchronization while start()/stop() mutate them on the caller
    // thread, so every cross-thread field needs a safe-publication guarantee
    private volatile ConsoleControllerModule consoleController;
    private volatile boolean terminalEnabled;
    private volatile Thread terminalThread;
    private volatile Scanner terminalScanner;
    private volatile InputStream terminalInputStream;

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
        terminalScanner = null;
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
            terminalScanner = new Scanner(inputStream);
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

            return ProcessingResult.success(LogStatus.MESSAGE, "The terminal was stopped.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while stopping the terminal.", e);
        }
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

        try {
            Thread.sleep(500);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            terminalEnabled = false;
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while placing terminal thread on sleep for 500 ms.", e);
            return;
        }

        // terminal lifecycle and input prompt stay on the stream (ur-12 stream-level-only)
        System.out.println("Terminal enabled.");

        Scanner scanner = terminalScanner;
        if (scanner == null) {
            ProcessingResult.error(LogStatus.ERROR, "Terminal scanner is null; the terminal thread will be stopped.");
            terminalEnabled = false;
            return;
        }

        while (terminalEnabled && !Thread.currentThread().isInterrupted()) {
            try {
                if (consoleController != null)
                    consoleController.setWaitingForCommand(true);
                else
                    System.out.print(INPUT_PROMPT);

                if (!scanner.hasNextLine()) {
                    ProcessingResult.error(LogStatus.ERROR, "Terminal input was closed; the terminal thread will be stopped.");
                    terminalEnabled = false;
                    break;
                }

                String input = scanner.nextLine();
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
                System.out.println(parseMessage != null && !parseMessage.isEmpty()
                    ? parseMessage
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
                // before capture so "$ env-edit DB_PASSWORD s3cr3t"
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
    // the NEXT logical lines off the same scanner boundary (identical in
    // raw and simple mode, engine §4.3); null = closed input → decline
    private String fetchApprovalAnswerLine(
    ) {
        try {
            Scanner scanner = terminalScanner;
            if (scanner == null)
                return null;

            if (!scanner.hasNextLine())
                return null;

            return scanner.nextLine();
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
