package io.github.dp3510.core.terminal.engine;
// java
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Pattern;
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.interfaces.commands.LxTerminalMetaFlagInt;
import io.github.dp3510.core.interfaces.terminal.LxTerminalInt;
import io.github.dp3510.core.modules.TerminalConfigurationsModule;
import io.github.dp3510.core.terminal.invocation.ChainGate;
import io.github.dp3510.core.terminal.invocation.TerminalCommandArgSpec;
import io.github.dp3510.core.terminal.invocation.TerminalCommandChain;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.terminal.invocation.TerminalCommandSegment;
import io.github.dp3510.core.terminal.invocation.TerminalMetaFlagContext;
import io.github.dp3510.core.terminal.invocation.TerminalMetaFlagOutcome;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.security.SecretScrubber;

/**
 * Command-line parser (command-line-engine.md §2): a pure,
 * I/O-free function turning ONE logical input line into a
 * {@link ProcessingResult}{@code <TerminalCommandChain>} of
 * {@link TerminalCommandSegment}s — never throws, failures are ERROR
 * results rendered downstream as {@code "invalid"} session input.
 *
 * <p>Pipeline per line:
 *
 * <ol>
 *   <li>{@code \}-continuation tolerance — a {@code \} immediately
 *       followed by whitespace (or at end of line) is a joiner that
 *       collapses to a single space, so pasted/simple-mode fragments
 *       that reach the parser still yield one logical line AND token
 *       separation is preserved ({@code cmd1 &&\<newline>cmd2} keeps
 *       {@code &&} an atomic chain operator); raw-mode lines arrive
 *       pre-joined by the editor and loop-level accumulation covers
 *       simple mode.</li>
 *   <li>Whitespace tokenization (space/tab runs; NO quoting or
 *       escaping — confirmed non-goal).</li>
 *   <li>Chain split on the atomic tokens {@code &&} (ON_SUCCESS) and
 *       {@code &&*} (ALWAYS, checked first per spec §2.3); operators
 *       must be whitespace-separated — {@code cmd1&&cmd2} stays one
 *       token and fails command-name validation.</li>
 *   <li>Per-segment caps: {@code TERMINAL_MAX_SEGMENT_TOKENS} raw
 *       tokens and {@code TERMINAL_MAX_CHAIN_SEGMENTS} segments,
 *       resolved lazily via
 *       {@code ModuleManager.getModule(TerminalConfigurationsModule.class)}
 *       with the spec defaults when the module is absent.</li>
 *   <li>Per segment: meta-flag extraction via
 *       {@link TerminalMetaFlagControllerModule} (flags routed through
 *       {@link LxTerminalMetaFlagInt} — never hardcoded), {@code $}
 *       sigil normalization, kebab-name validation, argument binding
 *       against the resolved command's {@code fetchCommandDocs().args}
 *       (ordered {@link LinkedHashMap} raw string values), then ordered
 *       meta-flag {@code apply} dispatch.</li>
 * </ol>
 *
 * <p>Argument grammar per segment (no quoting): {@code --name value},
 * {@code --name=value}, {@code -n value}, {@code -n=value} where the
 * flag token resolves through the declared
 * {@link TerminalCommandArgSpec#fetchAliases()} or the canonical
 * {@code "--" + name} long form; bare tokens fill
 * {@code positional=true} specs in declaration order. Unknown
 * dash-tokens, positional overflow, missing values and missing
 * {@code required} args are parse REJECTs. A {@code --name} flag
 * consumes the NEXT token literally as its value (values are raw
 * strings — they may legitimately start with {@code -}).
 *
 * <p>Resolution policy: when the terminal facade resolves the command,
 * argument validation runs against its declared specs; when the
 * command is NOT registered (or no terminal facade is available —
 * hermetic tests), the segment still parses and args bind generically
 * (dash-tokens keyed by stripped lowercase name, bare tokens under
 * {@code arg<N>} placeholder keys) so per-segment dispatch failure —
 * not whole-line parse rejection — reports the unknown command. This
 * keeps {@code &&*}/{@code &&} per-segment failure isolation intact.
 *
 * <p>Meta-flag outcomes: a SHOW_HELP segment stays in the chain (so
 * {@link TerminalCommandChain#maskedLine()} keeps the full typed line)
 * and its kind is exposed via {@link #fetchLastSegmentOutcomes()} —
 * aligned by index with {@code chain.fetchSegments()} — for the
 * routing layer (loop-01) to print docs inline and skip dispatch. A
 * REJECT outcome fails the whole parse. SHOW_HELP short-circuits the
 * segment BEFORE argument-validation errors are reported, so
 * {@code cmd --help --bogus} still prints help.
 *
 * <p>{@code maskedSegment} masking (ruling R2): after meta-flag
 * application the parser rebuilds each segment invocation with a
 * {@code maskedSegment} equal to the raw segment text where every
 * VALUE of a {@code sensitive=true}
 * {@link TerminalCommandArgSpec} — resolved against the FINAL argument
 * map, so {@code --change-args} patch values are covered too — is
 * replaced by the {@code "***"} mask token. Matching is token-exact:
 * a whole-token value becomes {@code ***} and an inline
 * {@code --name=value} form keeps its flag with the value masked.
 * Over-masking (a sensitive value coinciding with an unrelated token)
 * is accepted — under-masking is not.
 *
 * <p>Thread safety: the invocation-id sequence is an
 * {@link AtomicLong}; {@link #fetchLastSegmentOutcomes()} reflects the
 * most recent {@link #parse(String)} call and is meant for the
 * single-threaded terminal loop.
 *
 * @since 2.0.0-beta
 */
public class TerminalCommandLineParserModule {

    // CONSTANTS
    /** Default chain-length cap — spec §8 {@code TERMINAL_MAX_CHAIN_SEGMENTS}. */
    public static final int DEFAULT_MAX_CHAIN_SEGMENTS = 16;
    /** Default per-segment token cap — spec §8 {@code TERMINAL_MAX_SEGMENT_TOKENS}. */
    public static final int DEFAULT_MAX_SEGMENT_TOKENS = 64;

    private static final Pattern COMMAND_NAME_PATTERN =
        Pattern.compile("[a-z0-9][a-z0-9-]*");
    private static final String CHAIN_OPERATOR_ON_SUCCESS = "&&";
    private static final String CHAIN_OPERATOR_ALWAYS = "&&*";
    private static final String LONG_PREFIX = "--";

    // VARIABLES
    private final LxTerminalInt INJECTED_TERMINAL;
    private final TerminalMetaFlagControllerModule META_FLAG_CONTROLLER;
    private final TerminalMetaFlagContext.LineOutputInt LINE_OUTPUT;
    private final AtomicLong INVOCATION_SEQUENCE = new AtomicLong();
    private volatile List<TerminalMetaFlagOutcome.Kind> LAST_SEGMENT_OUTCOMES =
        Collections.emptyList();

    // CONSTRUCTORS
    /**
     * Production constructor: the terminal facade is resolved lazily per
     * parse via {@code ModuleManager.getTerminal()} (absent-module
     * default pattern), meta flags come from
     * {@link TerminalMetaFlagControllerModule#fetchMetaFlags(LxTerminalInt)}
     * and no line output is wired.
     */
    public TerminalCommandLineParserModule(

    ) {
        this(null, new TerminalMetaFlagControllerModule(), null);
    }

    /**
     * Explicit constructor for wiring/tests.
     *
     * @param terminal the terminal facade for command/docs and meta-flag
     *        registry lookup; {@code null} resolves lazily via
     *        {@code ModuleManager.getTerminal()} per parse
     * @param metaFlagController the meta-flag controller; {@code null}
     *        creates a fresh one
     * @param lineOutput optional output seam used to print SHOW_HELP
     *        {@code helpText} payloads; {@code null} tolerated (the
     *        flag implementations render through the context themselves
     *        when they choose to)
     */
    public TerminalCommandLineParserModule(
        LxTerminalInt terminal,
        TerminalMetaFlagControllerModule metaFlagController,
        TerminalMetaFlagContext.LineOutputInt lineOutput
    ) {
        this.INJECTED_TERMINAL = terminal;
        this.META_FLAG_CONTROLLER = metaFlagController != null
            ? metaFlagController
            : new TerminalMetaFlagControllerModule();
        this.LINE_OUTPUT = lineOutput;
    }

    // GETTERS
    /**
     * @return the meta-flag outcome kind of every segment of the LAST
     *         {@link #parse(String)} call, aligned by index with
     *         {@code chain.fetchSegments()}; {@code CONTINUE} for
     *         ordinary segments, {@code SHOW_HELP} for {@code --help}
     *         segments (kept in the chain but never dispatched).
     *         Empty before the first parse or after a failed parse.
     *         <p>
     *         Returns a defensive snapshot of the volatile reference —
     *         the list is immutable, but callers must treat the returned
     *         view as belonging to the parse that produced the chain they
     *         hold: {@code parse()} is documented for the single
     *         terminal-loop thread, and a concurrent {@code parse()} on
     *         this shared module can re-point the field between
     *         {@code parse()} and approval so the returned kinds no
     *         longer align with an earlier chain (conc-L3). Do not call
     *         {@code parse()} concurrently.
     */
    public List<TerminalMetaFlagOutcome.Kind> fetchLastSegmentOutcomes() {
        List<TerminalMetaFlagOutcome.Kind> outcomes = this.LAST_SEGMENT_OUTCOMES;
        return outcomes.isEmpty()
            ? Collections.emptyList()
            : Collections.unmodifiableList(new ArrayList<>(outcomes));
    }

    // PARSE
    /**
     * Parses one logical command line into a
     * {@link TerminalCommandChain}.
     *
     * @param logicalLine the assembled line (continuations already
     *        joined by the editor/loop accumulator; stray {@code \}
     *        joiners are still tolerated); may be {@code null}
     * @return the parsed chain, or an error {@link ProcessingResult}
     *         describing the first parse/validation failure — never
     *         throws
     */
    public ProcessingResult<TerminalCommandChain> parse(
        String logicalLine
    ) {
        try {
            this.LAST_SEGMENT_OUTCOMES = Collections.emptyList();

            String prepared = prepareLogicalLine(logicalLine);
            if (prepared == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Terminal command line must not be null.");

            List<String> tokens = tokenize(prepared);
            if (tokens.isEmpty())
                return ProcessingResult.success(LogStatus.MESSAGE,
                    "Terminal command line is empty.",
                    new TerminalCommandChain(Collections.<TerminalCommandSegment>emptyList()));

            LxTerminalInt terminal = resolveTerminal();
            int maxChainSegments = resolveMaxChainSegments();
            int maxSegmentTokens = resolveMaxSegmentTokens();

            List<RawSegment> rawSegments = splitChain(tokens);
            if (rawSegments == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Terminal command chain is malformed: operator without commands.");

            if (rawSegments.size() > maxChainSegments)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Terminal command chain exceeds the segment cap ["
                        + rawSegments.size() + " > " + maxChainSegments + "].");

            for (RawSegment rawSegment : rawSegments) {
                if (rawSegment.fetchTokens().size() > maxSegmentTokens)
                    return ProcessingResult.error(LogStatus.ERROR,
                        "Terminal command segment exceeds the token cap ["
                            + rawSegment.fetchTokens().size() + " > "
                            + maxSegmentTokens + "] for command ["
                            // SEC-A1: first token is user input — scrub
                            + SecretScrubber.scrub(rawSegment.describe())
                            + "].");
            }

            List<LxTerminalMetaFlagInt> metaFlags =
                this.META_FLAG_CONTROLLER.fetchMetaFlags(terminal);
            TerminalMetaFlagContext metaFlagContext =
                buildMetaFlagContext(terminal);

            List<TerminalCommandSegment> segments = new ArrayList<>();
            List<TerminalMetaFlagOutcome.Kind> outcomes = new ArrayList<>();

            for (RawSegment rawSegment : rawSegments) {
                ProcessingResult<SegmentBuild> built = buildSegment(
                    rawSegment,
                    terminal,
                    metaFlags,
                    metaFlagContext
                );

                if (built == null || !Boolean.TRUE.equals(built.getSuccess())
                    || built.getData() == null)
                    return ProcessingResult.error(LogStatus.ERROR,
                        built != null ? built.getMessage()
                            : "Failed to parse terminal command segment.");

                SegmentBuild segmentBuild = built.getData();
                segments.add(segmentBuild.fetchSegment());
                outcomes.add(segmentBuild.fetchOutcomeKind());
            }

            this.LAST_SEGMENT_OUTCOMES =
                Collections.unmodifiableList(outcomes);

            return ProcessingResult.success(LogStatus.MESSAGE,
                "Parsed terminal command chain with " + segments.size()
                    + " segment(s).",
                new TerminalCommandChain(segments));
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while parsing terminal command line.", e);
        }
    }

    // SEGMENT BUILD
    private ProcessingResult<SegmentBuild> buildSegment(
        RawSegment rawSegment,
        LxTerminalInt terminal,
        List<LxTerminalMetaFlagInt> metaFlags,
        TerminalMetaFlagContext metaFlagContext
    ) {
        try {
            List<String> segmentTokens = rawSegment.fetchTokens();
            String rawSegmentText = String.join(" ", segmentTokens);

            // 1. meta-flag extraction — flags are stripped BEFORE arg
            //    validation and never enter the argument map
            ProcessingResult<TerminalMetaFlagControllerModule.Extraction> extracted =
                this.META_FLAG_CONTROLLER.extract(segmentTokens, metaFlags);

            if (extracted == null
                || !Boolean.TRUE.equals(extracted.getSuccess())
                || extracted.getData() == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    extracted != null ? extracted.getMessage()
                        : "Failed to extract terminal meta flags.");

            TerminalMetaFlagControllerModule.Extraction extraction =
                extracted.getData();

            // 2. command name: first non-flag token, "$" sigil stripped
            List<String> argumentTokens =
                new ArrayList<>(extraction.fetchArgumentTokens());
            String nameToken = extraction.fetchCommandNameToken();

            if (nameToken == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Terminal command segment has no command name.");

            String commandName = normalizeCommandName(nameToken);

            if (commandName.isEmpty()
                && nameToken.startsWith("$")
                && !argumentTokens.isEmpty()) {
                // "$ help" form — the sigil was a standalone token and
                // the real name is the first argument token
                commandName = normalizeCommandName(argumentTokens.remove(0));
            }

            if (commandName.isEmpty())
                return ProcessingResult.error(LogStatus.ERROR,
                    "Terminal command segment has no command name.");

            if (!COMMAND_NAME_PATTERN.matcher(commandName).matches())
                // SEC-A1: the rejected token is USER INPUT — scrub
                // before echoing it into a logged error (a malformed
                // "password=x" command position must not leak)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Invalid terminal command name ["
                        + SecretScrubber.scrub(commandName)
                        + "]; expected kebab-case [a-z0-9][a-z0-9-]*.");

            // 3. resolve command + docs for arg validation (null-safe:
            //    unresolved commands or missing docs bind args
            //    generically — see class javadoc)
            LxCommandInt command = fetchCommand(terminal, commandName);
            TerminalCommandDocs docs = fetchCommandDocs(command);

            // 4. argument binding — errors are COLLECTED, not thrown,
            //    so a SHOW_HELP meta outcome can still win over a
            //    validation failure (spec §2 rule 6)
            BindResult bind = bindArguments(argumentTokens, docs, commandName);

            String invocationId = nextInvocationId();
            TerminalCommandInvocation baseInvocation =
                new TerminalCommandInvocation(
                    invocationId,
                    commandName,
                    bind.fetchArguments(),
                    false,
                    rawSegmentText,
                    rawSegmentText
                );

            // 5. ordered meta-flag apply dispatch
            ProcessingResult<TerminalMetaFlagOutcome> applied =
                this.META_FLAG_CONTROLLER.apply(
                    extraction.fetchApplications(),
                    baseInvocation,
                    metaFlagContext
                );

            if (applied == null
                || !Boolean.TRUE.equals(applied.getSuccess())
                || applied.getData() == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    applied != null ? applied.getMessage()
                        : "Failed to apply terminal meta flags.");

            TerminalMetaFlagOutcome outcome = applied.getData();
            TerminalMetaFlagOutcome.Kind kind = outcome.fetchKind();

            if (kind == TerminalMetaFlagOutcome.Kind.REJECT)
                return ProcessingResult.error(LogStatus.ERROR,
                    outcome.fetchMessage() != null
                        ? outcome.fetchMessage()
                        : "Terminal meta flag rejected the command segment.");

            if (kind == TerminalMetaFlagOutcome.Kind.SHOW_HELP) {
                writeHelpText(outcome.fetchHelpText());

                return ProcessingResult.success(LogStatus.MESSAGE,
                    "Segment [" + commandName + "] resolved to SHOW_HELP.",
                    new SegmentBuild(
                        new TerminalCommandSegment(
                            rebuildWithMaskedSegment(baseInvocation,
                                rawSegmentText, docs,
                                bind.fetchSensitiveValues(),
                                extraction.fetchApplications()),
                            rawSegment.fetchGate()),
                        TerminalMetaFlagOutcome.Kind.SHOW_HELP
                    ));
            }

            // CONTINUE — adopt the patched invocation, then report any
            // collected argument-validation failure
            TerminalCommandInvocation invocation =
                outcome.fetchPatchedInvocation() != null
                    ? outcome.fetchPatchedInvocation()
                    : baseInvocation;

            if (bind.fetchError() != null)
                return ProcessingResult.error(LogStatus.ERROR,
                    bind.fetchError());

            return ProcessingResult.success(LogStatus.MESSAGE,
                "Parsed terminal command segment [" + commandName + "].",
                new SegmentBuild(
                    new TerminalCommandSegment(
                        rebuildWithMaskedSegment(invocation,
                            rawSegmentText, docs,
                            bind.fetchSensitiveValues(),
                            extraction.fetchApplications()),
                        rawSegment.fetchGate()),
                    TerminalMetaFlagOutcome.Kind.CONTINUE
                ));
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while building terminal command segment.", e);
        }
    }

    // ARGUMENT BINDING
    private BindResult bindArguments(
        List<String> argumentTokens,
        TerminalCommandDocs docs,
        String commandName
    ) {
        Map<String, String> arguments = new LinkedHashMap<>();
        Set<String> sensitiveValues = new HashSet<>();
        String error = null;

        if (docs == null) {
            bindArgumentsGenerically(argumentTokens, arguments);
            return new BindResult(arguments, null, sensitiveValues);
        }

        Map<String, String> aliasToCanonical = buildAliasLookup(docs);
        Map<String, TerminalCommandArgSpec> specByName =
            buildSpecLookup(docs);
        List<TerminalCommandArgSpec> specs = docs.fetchArgs();

        int index = 0;
        while (index < argumentTokens.size() && error == null) {
            String token = argumentTokens.get(index);
            index++;

            if (token == null)
                continue;

            if (token.length() > 1 && token.startsWith("-")) {
                int equalsIndex = token.indexOf('=');
                String flagToken = equalsIndex >= 0
                    ? token.substring(0, equalsIndex)
                    : token;
                String inlineValue = equalsIndex >= 0
                    ? token.substring(equalsIndex + 1)
                    : null;

                String canonicalName = aliasToCanonical.get(flagToken);

                if (canonicalName == null) {
                    error = "Unknown argument [" + flagToken
                        + "] for command [" + commandName + "].";
                    break;
                }

                String value;
                if (inlineValue != null) {
                    value = inlineValue;
                }
                else {
                    if (index >= argumentTokens.size()) {
                        error = "Missing value for argument [" + flagToken + "].";
                        break;
                    }

                    value = argumentTokens.get(index);
                    index++;
                }

                arguments.put(canonicalName, value);
                recordSensitiveValue(specByName, canonicalName, value,
                    sensitiveValues);
            }
            else {
                // bare token — fills the next unfilled positional spec
                // in declaration order
                TerminalCommandArgSpec positional =
                    nextUnfilledPositional(specs, arguments);

                if (positional == null) {
                    // SEC-A1: the rejected bare token is USER INPUT and
                    // may itself be a secret — scrub before the error
                    // message is logged
                    error = "Unexpected argument ["
                        + SecretScrubber.scrub(token)
                        + "]; the command declares no free positional slot.";
                    break;
                }

                arguments.put(positional.fetchName(), token);
                recordSensitiveValue(specByName, positional.fetchName(),
                    token, sensitiveValues);
            }
        }

        if (error == null)
            error = fetchMissingRequiredError(specs, arguments);

        return new BindResult(arguments, error, sensitiveValues);
    }

    private static void recordSensitiveValue(
        Map<String, TerminalCommandArgSpec> specByName,
        String canonicalName,
        String value,
        Set<String> sensitiveValues
    ) {
        try {
            if (value == null || value.isEmpty() || specByName == null)
                return;

            TerminalCommandArgSpec spec = specByName.get(canonicalName);
            if (spec != null && spec.fetchSensitive())
                sensitiveValues.add(value);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while recording sensitive argument value.", e);
        }
    }

    private static Map<String, TerminalCommandArgSpec> buildSpecLookup(
        TerminalCommandDocs docs
    ) {
        Map<String, TerminalCommandArgSpec> lookup = new LinkedHashMap<>();

        List<TerminalCommandArgSpec> specs = docs.fetchArgs();
        if (specs == null)
            return lookup;

        for (TerminalCommandArgSpec spec : specs) {
            if (spec == null || spec.fetchName() == null)
                continue;

            lookup.put(spec.fetchName(), spec);
        }

        return lookup;
    }

    private static void bindArgumentsGenerically(
        List<String> argumentTokens,
        Map<String, String> arguments
    ) {
        // unresolved command / absent terminal — args are inert (the
        // segment can never dispatch), bound only so the supplied-args
        // audit trail stays truthful
        int bareOrdinal = 0;

        for (String token : argumentTokens) {
            if (token == null)
                continue;

            if (token.length() > 1 && token.startsWith("-")) {
                int equalsIndex = token.indexOf('=');
                String flagToken = equalsIndex >= 0
                    ? token.substring(0, equalsIndex)
                    : token;
                String value = equalsIndex >= 0
                    ? token.substring(equalsIndex + 1)
                    : "";

                String key = flagToken;
                while (key.startsWith("-"))
                    key = key.substring(1);

                if (!key.isEmpty())
                    arguments.put(key.toLowerCase(Locale.ROOT), value);
            }
            else {
                bareOrdinal++;
                arguments.put("arg" + bareOrdinal, token);
            }
        }
    }

    private static Map<String, String> buildAliasLookup(
        TerminalCommandDocs docs
    ) {
        Map<String, String> lookup = new LinkedHashMap<>();

        List<TerminalCommandArgSpec> specs = docs.fetchArgs();
        if (specs == null)
            return lookup;

        for (TerminalCommandArgSpec spec : specs) {
            if (spec == null)
                continue;

            String name = spec.fetchName();
            if (name != null && !name.isEmpty())
                lookup.put(LONG_PREFIX + name, name);

            List<String> aliases = spec.fetchAliases();
            if (aliases != null) {
                for (String alias : aliases) {
                    if (alias != null && !alias.isEmpty())
                        lookup.put(alias, name);
                }
            }
        }

        return lookup;
    }

    private static TerminalCommandArgSpec nextUnfilledPositional(
        List<TerminalCommandArgSpec> specs,
        Map<String, String> arguments
    ) {
        if (specs == null)
            return null;

        for (TerminalCommandArgSpec spec : specs) {
            if (spec == null || !spec.fetchPositional())
                continue;

            String name = spec.fetchName();
            if (name == null || arguments.containsKey(name))
                continue;

            return spec;
        }

        return null;
    }

    private static String fetchMissingRequiredError(
        List<TerminalCommandArgSpec> specs,
        Map<String, String> arguments
    ) {
        if (specs == null)
            return null;

        List<String> missing = new ArrayList<>();
        for (TerminalCommandArgSpec spec : specs) {
            if (spec == null || !spec.fetchRequired())
                continue;

            String name = spec.fetchName();
            if (name == null || arguments.containsKey(name))
                continue;

            missing.add(name);
        }

        if (missing.isEmpty())
            return null;

        return "Missing required argument(s) for command: "
            + String.join(", ", missing) + ".";
    }

    // MASKING (ruling R2 — sensitive arg values never reach captures)
    private static TerminalCommandInvocation rebuildWithMaskedSegment(
        TerminalCommandInvocation invocation,
        String rawSegmentText,
        TerminalCommandDocs docs,
        Set<String> boundSensitiveValues,
        List<TerminalMetaFlagControllerModule.FlagApplication> applications
    ) {
        String maskedSegment = resolveMaskedSegment(
            rawSegmentText,
            invocation.fetchArguments(),
            docs,
            boundSensitiveValues,
            applications
        );

        if (maskedSegment == null
            || maskedSegment.equals(invocation.fetchMaskedSegment()))
            return invocation;

        return new TerminalCommandInvocation(
            invocation.fetchInvocationId(),
            invocation.fetchCommandName(),
            invocation.fetchArguments(),
            invocation.fetchApproved(),
            invocation.fetchRawSegment(),
            maskedSegment
        );
    }

    private static String resolveMaskedSegment(
        String rawSegmentText,
        Map<String, String> arguments,
        TerminalCommandDocs docs,
        Set<String> boundSensitiveValues,
        List<TerminalMetaFlagControllerModule.FlagApplication> applications
    ) {
        try {
            if (rawSegmentText == null || docs == null)
                return rawSegmentText;

            List<TerminalCommandArgSpec> specs = docs.fetchArgs();
            if (specs == null || specs.isEmpty())
                return rawSegmentText;

            Map<String, TerminalCommandArgSpec> specByName =
                buildSpecLookup(docs);
            Map<String, String> aliasToCanonical =
                buildAliasLookup(docs);

            // sensitive values come from three sources: the FINAL
            // argument map (covers --change-args patch results), every
            // value bound during parsing for a sensitive spec (covers
            // overwritten duplicates), and the argument tails of
            // takesArguments meta flags (covers --change-args pairs)
            Set<String> sensitiveValues = new HashSet<>();

            if (boundSensitiveValues != null)
                sensitiveValues.addAll(boundSensitiveValues);

            if (arguments != null) {
                for (TerminalCommandArgSpec spec : specs) {
                    if (spec == null || !spec.fetchSensitive())
                        continue;

                    String name = spec.fetchName();
                    String value = name != null
                        ? arguments.get(name) : null;
                    if (value != null && !value.isEmpty())
                        sensitiveValues.add(value);
                }
            }

            collectTailSensitiveValues(
                applications, aliasToCanonical, specByName, sensitiveValues);

            if (sensitiveValues.isEmpty())
                return rawSegmentText;

            String[] tokens = rawSegmentText.split("\\s+");
            StringBuilder masked = new StringBuilder(rawSegmentText.length());

            for (int i = 0; i < tokens.length; i++) {
                if (i > 0)
                    masked.append(' ');

                String token = tokens[i];

                if (sensitiveValues.contains(token)) {
                    masked.append("***");
                    continue;
                }

                int equalsIndex = token.indexOf('=');
                if (equalsIndex > 0
                    && sensitiveValues.contains(
                        token.substring(equalsIndex + 1))) {
                    masked.append(token, 0, equalsIndex + 1)
                        .append("***");
                    continue;
                }

                masked.append(token);
            }

            return masked.toString();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while masking sensitive terminal argument values.", e);
            return rawSegmentText;
        }
    }

    // scans takesArguments meta-flag tails (--change-args --arg value /
    // --arg=value pairs) for values of sensitive specs so patched
    // secrets are masked even when a later pair overwrites them in the
    // final argument map
    private static void collectTailSensitiveValues(
        List<TerminalMetaFlagControllerModule.FlagApplication> applications,
        Map<String, String> aliasToCanonical,
        Map<String, TerminalCommandArgSpec> specByName,
        Set<String> sensitiveValues
    ) {
        try {
            if (applications == null)
                return;

            for (TerminalMetaFlagControllerModule.FlagApplication application
                : applications) {
                if (application == null)
                    continue;

                List<String> tail = application.fetchArguments();
                if (tail == null)
                    continue;

                int index = 0;
                while (index < tail.size()) {
                    String token = tail.get(index);
                    index++;

                    if (token == null || token.length() <= 1
                        || !token.startsWith("-"))
                        continue;

                    int equalsIndex = token.indexOf('=');
                    String flagToken = equalsIndex >= 0
                        ? token.substring(0, equalsIndex)
                        : token;

                    String canonicalName = aliasToCanonical.get(flagToken);
                    if (canonicalName == null)
                        continue;

                    TerminalCommandArgSpec spec = specByName.get(canonicalName);
                    if (spec == null || !spec.fetchSensitive())
                        continue;

                    String value;
                    if (equalsIndex >= 0) {
                        value = token.substring(equalsIndex + 1);
                    }
                    else {
                        if (index >= tail.size())
                            break;

                        value = tail.get(index);
                        index++;
                    }

                    if (value != null && !value.isEmpty())
                        sensitiveValues.add(value);
                }
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while collecting sensitive meta-flag tail values.", e);
        }
    }

    // LINE PREPARATION
    private static String prepareLogicalLine(
        String logicalLine
    ) {
        if (logicalLine == null)
            return null;

        // "\" + whitespace is a continuation joiner (spec §2.2): the
        // pair collapses to ONE space so the backslash never deletes a
        // token separator — "cmd1 &&\<newline>cmd2" must still yield
        // "&&" as an atomic chain operator and "foo\<newline>bar" two
        // tokens, never "foobar"/"&&cmd2". A trailing "\" at end of
        // line is stripped the same way.
        String prepared = logicalLine
            .replaceAll("\\\\\\s+", " ")
            .replaceAll("\\\\\\s*$", "");

        return prepared;
    }

    private static List<String> tokenize(
        String prepared
    ) {
        String trimmed = prepared.trim();
        if (trimmed.isEmpty())
            return Collections.emptyList();

        String[] parts = trimmed.split("\\s+");
        List<String> tokens = new ArrayList<>(parts.length);
        for (String part : parts) {
            if (part != null && !part.isEmpty())
                tokens.add(part);
        }

        return tokens;
    }

    // CHAIN SPLIT
    private static List<RawSegment> splitChain(
        List<String> tokens
    ) {
        List<RawSegment> segments = new ArrayList<>();
        List<String> current = new ArrayList<>();
        ChainGate nextGate = ChainGate.FIRST;

        for (String token : tokens) {
            ChainGate operatorGate = null;

            // "&&*" is checked BEFORE "&&" per spec §2.3 (the 3-char
            // token wins over the 2-char prefix)
            if (CHAIN_OPERATOR_ALWAYS.equals(token))
                operatorGate = ChainGate.ALWAYS;
            else if (CHAIN_OPERATOR_ON_SUCCESS.equals(token))
                operatorGate = ChainGate.ON_SUCCESS;

            if (operatorGate != null) {
                if (current.isEmpty())
                    return null;

                segments.add(new RawSegment(current, nextGate));
                current = new ArrayList<>();
                nextGate = operatorGate;
                continue;
            }

            current.add(token);
        }

        if (current.isEmpty())
            return null;

        segments.add(new RawSegment(current, nextGate));

        return segments;
    }

    // RESOLUTION HELPERS
    private LxTerminalInt resolveTerminal(
    ) {
        if (this.INJECTED_TERMINAL != null)
            return this.INJECTED_TERMINAL;

        try {
            return ModuleManager.getTerminal();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while resolving the terminal facade for parsing.", e);
            return null;
        }
    }

    private static LxCommandInt fetchCommand(
        LxTerminalInt terminal,
        String commandName
    ) {
        if (terminal == null)
            return null;

        try {
            return terminal.fetchCommand(commandName);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while fetching command [" + commandName + "].", e);
            return null;
        }
    }

    private static TerminalCommandDocs fetchCommandDocs(
        LxCommandInt command
    ) {
        if (command == null)
            return null;

        try {
            return command.fetchCommandDocs();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while fetching command docs.", e);
            return null;
        }
    }

    private TerminalMetaFlagContext buildMetaFlagContext(
        LxTerminalInt terminal
    ) {
        return new TerminalMetaFlagContext(
            terminal,
            this.LINE_OUTPUT,
            new InvocationIdAllocator()
        );
    }

    private String nextInvocationId(
    ) {
        return "terminal-invocation-" + this.INVOCATION_SEQUENCE.incrementAndGet();
    }

    private void writeHelpText(
        String helpText
    ) {
        try {
            if (helpText == null || helpText.isEmpty()
                || this.LINE_OUTPUT == null)
                return;

            String[] lines = helpText.split("\\R");
            for (String line : lines) {
                if (line != null)
                    this.LINE_OUTPUT.writeLine(line);
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while writing terminal help text.", e);
        }
    }

    // CONFIG CAPS (absent-module defaults per spec §8)
    static int resolveMaxChainSegments(
    ) {
        try {
            TerminalConfigurationsModule configurations =
                ModuleManager.getModule(TerminalConfigurationsModule.class);

            if (configurations != null
                && configurations.TERMINAL_MAX_CHAIN_SEGMENTS > 0)
                return configurations.TERMINAL_MAX_CHAIN_SEGMENTS;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while resolving TERMINAL_MAX_CHAIN_SEGMENTS.", e);
        }

        return DEFAULT_MAX_CHAIN_SEGMENTS;
    }

    static int resolveMaxSegmentTokens(
    ) {
        try {
            TerminalConfigurationsModule configurations =
                ModuleManager.getModule(TerminalConfigurationsModule.class);

            if (configurations != null
                && configurations.TERMINAL_MAX_SEGMENT_TOKENS > 0)
                return configurations.TERMINAL_MAX_SEGMENT_TOKENS;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while resolving TERMINAL_MAX_SEGMENT_TOKENS.", e);
        }

        return DEFAULT_MAX_SEGMENT_TOKENS;
    }

    // NAME NORMALIZATION ("$" cosmetic sigil per command-contract §1.1)
    private static String normalizeCommandName(
        String token
    ) {
        if (token == null)
            return "";

        String normalized = token.trim().toLowerCase(Locale.ROOT);

        if (normalized.startsWith("$"))
            normalized = normalized.substring(1).trim();

        return normalized;
    }

    // TYPES
    private static final class RawSegment {

        // VARIABLES
        private final List<String> TOKENS;
        private final ChainGate GATE;

        // CONSTRUCTORS
        private RawSegment(
            List<String> tokens,
            ChainGate gate
        ) {
            this.TOKENS = Collections.unmodifiableList(new ArrayList<>(tokens));
            this.GATE = gate;
        }

        // GETTERS
        private List<String> fetchTokens() { return this.TOKENS; }
        private ChainGate fetchGate() { return this.GATE; }

        // TOOLS
        private String describe(
        ) {
            return this.TOKENS.isEmpty() ? "<empty>" : this.TOKENS.get(0);
        }
    }

    private static final class BindResult {

        // VARIABLES
        private final Map<String, String> ARGUMENTS;
        private final String ERROR;
        private final Set<String> SENSITIVE_VALUES;

        // CONSTRUCTORS
        private BindResult(
            Map<String, String> arguments,
            String error,
            Set<String> sensitiveValues
        ) {
            this.ARGUMENTS = arguments;
            this.ERROR = error;
            this.SENSITIVE_VALUES = sensitiveValues != null
                ? sensitiveValues
                : Collections.<String>emptySet();
        }

        // GETTERS
        private Map<String, String> fetchArguments() { return this.ARGUMENTS; }
        private String fetchError() { return this.ERROR; }
        private Set<String> fetchSensitiveValues() { return this.SENSITIVE_VALUES; }
    }

    private static final class SegmentBuild {

        // VARIABLES
        private final TerminalCommandSegment SEGMENT;
        private final TerminalMetaFlagOutcome.Kind OUTCOME_KIND;

        // CONSTRUCTORS
        private SegmentBuild(
            TerminalCommandSegment segment,
            TerminalMetaFlagOutcome.Kind outcomeKind
        ) {
            this.SEGMENT = segment;
            this.OUTCOME_KIND = outcomeKind;
        }

        // GETTERS
        private TerminalCommandSegment fetchSegment() { return this.SEGMENT; }
        private TerminalMetaFlagOutcome.Kind fetchOutcomeKind() { return this.OUTCOME_KIND; }
    }

    private final class InvocationIdAllocator
        implements TerminalMetaFlagContext.InvocationIdAllocatorInt {

        @Override
        public String fetchNextInvocationId(
        ) {
            return nextInvocationId();
        }
    }
}
