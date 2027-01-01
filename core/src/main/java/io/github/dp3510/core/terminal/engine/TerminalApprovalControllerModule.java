package io.github.dp3510.core.terminal.engine;
// java
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.interfaces.terminal.LxTerminalInt;
import io.github.dp3510.core.modules.TerminalConfigurationsModule;
import io.github.dp3510.core.terminal.engine.metaflags.ChangeArgsMetaFlagModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandArgSpec;
import io.github.dp3510.core.terminal.invocation.TerminalCommandChain;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.terminal.invocation.TerminalCommandSegment;
import io.github.dp3510.core.terminal.invocation.TerminalMetaFlagContext;
import io.github.dp3510.core.terminal.invocation.TerminalMetaFlagOutcome;
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.security.SecretScrubber;

/**
 * Terminal approval controller (command-line-engine.md §4): the
 * interactive approval flow run on the TERMINAL thread, synchronously,
 * BEFORE chain dispatch. Pure of stream access — answers arrive through
 * the injected {@link ApprovalAnswerInputInt} seam (the terminal loop
 * feeds it subsequent logical lines, identical in raw and simple mode),
 * rendered text leaves through {@link TerminalMetaFlagContext.LineOutputInt},
 * session capture goes through {@link ApprovalAnswerCaptureInt} and
 * history suppression through {@link HistorySuppressionInt}. The engine
 * never touches {@code System.in}/scanners itself.
 *
 * <p><b>Trigger rule (ruling R1):</b> a segment requires approval iff
 * its invocation carries {@code >= 1} SUPPLIED non-meta argument — i.e.
 * {@link TerminalCommandInvocation#fetchArguments()} is non-empty.
 * Meta flags are already stripped by the parser, so a bare invocation
 * of an arg-bearing command (interactive prompting is itself user
 * consent) never prompts; {@code -y}-approved invocations
 * ({@code fetchApproved()==true}) skip the prompt entirely.
 *
 * <p><b>Answer grammar (spec §4.2, Q3 resolved):</b> one logical line
 * per answer —
 * <ul>
 *   <li>{@code y}/{@code yes} → approved; the returned invocation is an
 *       immutable copy with {@code approved=true}.</li>
 *   <li>empty/{@code n}/{@code no}/{@code q} → declined (the segment is
 *       NOT-RUN for {@code &&} gating; {@code &&*} successors still
 *       run — executor semantics, engine-04a).</li>
 *   <li>{@code --change-args --arg value | --arg=value | -a value ...}
 *       → patches the argument map through the SAME pair parser as the
 *       command-line flag ({@link ChangeArgsMetaFlagModule}), re-renders
 *       and re-prompts. Requires at least one pair per use, is
 *       repeatable, and NEVER self-approves — {@code y} is still
 *       required afterwards.</li>
 *   <li>anything else → re-prompt; after
 *       {@code TERMINAL_APPROVAL_MAX_ATTEMPTS} (default 3, resolved
 *       lazily via {@code ModuleManager.getModule(
 *       TerminalConfigurationsModule.class)} with the absent-module
 *       default) invalid answers the segment is declined. Successful
 *       {@code --change-args} edits do not consume attempts; malformed
 *       edits count as invalid answers.</li>
 * </ul>
 * A {@code null} answer (input stream closed) is a fail-safe decline.
 *
 * <p><b>Secret masking (ruling R2 + C2r3-F1/C4r3-F1 + SEC-B2/B3):</b>
 * argument VALUES whose {@link TerminalCommandArgSpec#fetchSensitive()}
 * is {@code true} render as the fixed {@link #SENSITIVE_MASK_TOKEN} in the
 * approval args table, and the same masking is applied INSIDE every
 * captured {@code "approval-answer"} line before it reaches
 * {@link ApprovalAnswerCaptureInt} — a {@code --change-args} patch
 * carrying a sensitive value never reaches the session file verbatim.
 * Masking keys off the declared spec (never name heuristics); when the
 * command's docs cannot be resolved no spec is known and values render
 * verbatim — the same degradation the parser applies to
 * {@code maskedSegment}. As a second layer, EVERY captured answer line
 * additionally passes through {@link SecretScrubber#scrub(String)}:
 * spec masking only covers flag-prefixed {@code --name value}/
 * {@code --name=value} forms, so a bare sensitive value inside a
 * malformed {@code --change-args} answer (or an unresolvable-docs
 * degradation) is still redacted when it carries a recognizable
 * {@code key=value}/{@code key: value} secret shape (SEC-B2/B3).
 *
 * <p><b>Suppression contract (terminal-loop §1.5, C4r3-F2):</b> while a
 * prompt is active the controller (a) holds
 * {@link #isApprovalActive()} {@code == true} — read at RUNTIME by
 * editor-04's history-suppression supplier wiring (no compile
 * dependency) — and (b) calls the injected
 * {@link HistorySuppressionInt#setHistorySuppressed(boolean)} for the
 * duration of each prompt so approval answers are not stored in line
 * history.
 *
 * <p>Approval audit logs carry command name, invocation id and decision
 * ONLY — never argument values or raw answer lines (secrets discipline,
 * protocol §3).
 *
 * @since 2.0.0-beta
 */
public class TerminalApprovalControllerModule {

    // CONSTANTS
    /** Fixed mask token for sensitive argument values (parser convention). */
    public static final String SENSITIVE_MASK_TOKEN = "***";
    /** Default invalid-answer cap — spec §8 {@code TERMINAL_APPROVAL_MAX_ATTEMPTS}. */
    public static final int DEFAULT_MAX_APPROVAL_ATTEMPTS = 3;

    private static final String LONG_PREFIX = "--";
    private static final Pattern WHITESPACE_TOKEN = Pattern.compile("\\S+");

    // VARIABLES
    private final LxTerminalInt INJECTED_TERMINAL;
    private final TerminalMetaFlagContext.LineOutputInt LINE_OUTPUT;
    private final ApprovalAnswerInputInt ANSWER_INPUT;
    private final ApprovalAnswerCaptureInt ANSWER_CAPTURE;
    private final HistorySuppressionInt HISTORY_SUPPRESSION;
    private final ChangeArgsMetaFlagModule CHANGE_ARGS_FLAG =
        new ChangeArgsMetaFlagModule();
    private volatile boolean APPROVAL_ACTIVE;

    // CONSTRUCTORS
    /**
     * Production constructor: the terminal facade resolves lazily per
     * call via {@code ModuleManager.getTerminal()} and no seams are
     * wired — loop-01 MUST use the explicit constructor so answers,
     * capture and suppression actually reach the terminal.
     */
    public TerminalApprovalControllerModule(

    ) {
        this(null, null, null, null, null);
    }

    /**
     * Explicit constructor for wiring/tests.
     *
     * @param terminal the terminal facade for command/docs lookup;
     *        {@code null} resolves lazily via
     *        {@code ModuleManager.getTerminal()} per call
     * @param lineOutput output seam for the rendered approval prompt;
     *        {@code null} tolerated (the prompt is skipped silently —
     *        hermetic tests inject a recorder)
     * @param answerInput seam supplying the next logical answer line;
     *        {@code null} makes every approval-requiring segment decline
     *        (fail-safe — an unanswerable prompt never dispatches)
     * @param answerCapture seam receiving every masked answer line for
     *        {@code "approval-answer"} session capture; {@code null}
     *        tolerated (capture skipped)
     * @param historySuppression seam toggling editor history recording
     *        for the prompt duration; {@code null} tolerated
     */
    public TerminalApprovalControllerModule(
        LxTerminalInt terminal,
        TerminalMetaFlagContext.LineOutputInt lineOutput,
        ApprovalAnswerInputInt answerInput,
        ApprovalAnswerCaptureInt answerCapture,
        HistorySuppressionInt historySuppression
    ) {
        this.INJECTED_TERMINAL = terminal;
        this.LINE_OUTPUT = lineOutput;
        this.ANSWER_INPUT = answerInput;
        this.ANSWER_CAPTURE = answerCapture;
        this.HISTORY_SUPPRESSION = historySuppression;
    }

    // STATE
    /**
     * @return {@code true} while an approval prompt is actively
     *         collecting answers — the runtime flag editor-04's
     *         history-suppression supplier reads (terminal-loop §1.5,
     *         C4r3-F2); {@code volatile} so supplier threads see it
     *         without synchronization
     */
    public boolean isApprovalActive() {
        return this.APPROVAL_ACTIVE;
    }

    // APPROVAL — single invocation
    /**
     * Evaluates one invocation through the approval flow.
     *
     * @param invocation the parsed invocation to evaluate; must not be
     *        {@code null}
     * @return the {@link SegmentApproval} carrying the final invocation
     *         (approved/declined/patched) and its decision; an error
     *         {@link ProcessingResult} on invalid input or seam failure
     */
    public ProcessingResult<SegmentApproval> approveInvocation(
        TerminalCommandInvocation invocation
    ) {
        try {
            if (invocation == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot approve a null terminal command invocation.");

            // already approved on the command line (-y) — no prompt
            if (invocation.fetchApproved())
                return ProcessingResult.success(LogStatus.INFO,
                    "Invocation [" + invocation.fetchInvocationId()
                        + "] is already approved; skipping the prompt.",
                    new SegmentApproval(
                        invocation,
                        ApprovalDecision.APPROVED,
                        false));

            Map<String, String> suppliedArguments =
                invocation.fetchArguments();

            // trigger rule R1: zero SUPPLIED non-meta args → no approval
            // (interactive prompting is itself user consent)
            if (suppliedArguments == null || suppliedArguments.isEmpty())
                return ProcessingResult.success(LogStatus.INFO,
                    "Invocation [" + invocation.fetchInvocationId()
                        + "] supplies no arguments; approval not required.",
                    new SegmentApproval(
                        invocation,
                        ApprovalDecision.APPROVED,
                        false));

            if (this.ANSWER_INPUT == null)
                return ProcessingResult.success(LogStatus.WARNING,
                    "Invocation [" + invocation.fetchInvocationId()
                        + "] requires approval but no answer source is wired; declining (fail-safe).",
                    new SegmentApproval(
                        invocation,
                        ApprovalDecision.DECLINED,
                        false));

            return runApprovalLoop(invocation);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while approving terminal command invocation.", e);
        }
    }

    // APPROVAL — chain (approvals collected up-front, in order, spec §5)
    /**
     * Convenience overload: every segment is treated as a dispatchable
     * (CONTINUE) segment.
     */
    public ProcessingResult<List<SegmentApproval>> approveChain(
        TerminalCommandChain chain
    ) {
        return approveChain(chain, null);
    }

    /**
     * Runs the approval flow for EVERY segment of the chain, in order,
     * on the calling (terminal) thread — approvals are collected
     * up-front before the chain executor starts (spec §5, Q9). A
     * declined segment does NOT abort prompting of later segments:
     * each approval is independent and the executor applies the
     * {@code &&}/{@code &&*} gates.
     *
     * @param chain the parsed chain; must not be {@code null}
     * @param segmentOutcomes per-segment meta-flag outcome kinds aligned
     *        by index with {@code chain.fetchSegments()} (the parser's
     *        {@code fetchLastSegmentOutcomes()}); {@code null} or a
     *        shorter list treats missing entries as
     *        {@link TerminalMetaFlagOutcome.Kind#CONTINUE}. SHOW_HELP /
     *        REJECT segments are never prompted — they map to
     *        {@link ApprovalDecision#SKIPPED}.
     * @return unmodifiable {@link SegmentApproval} list aligned by index
     *         with the chain's segments; an error
     *         {@link ProcessingResult} on invalid input or seam failure
     */
    public ProcessingResult<List<SegmentApproval>> approveChain(
        TerminalCommandChain chain,
        List<TerminalMetaFlagOutcome.Kind> segmentOutcomes
    ) {
        try {
            if (chain == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot approve a null terminal command chain.");

            List<TerminalCommandSegment> segments = chain.fetchSegments();
            if (segments == null)
                segments = Collections.emptyList();

            List<SegmentApproval> approvals = new ArrayList<>(segments.size());

            for (int i = 0; i < segments.size(); i++) {
                TerminalCommandSegment segment = segments.get(i);
                TerminalCommandInvocation invocation = segment != null
                    ? segment.fetchInvocation()
                    : null;

                TerminalMetaFlagOutcome.Kind outcomeKind =
                    segmentOutcomes != null && i < segmentOutcomes.size()
                        ? segmentOutcomes.get(i)
                        : TerminalMetaFlagOutcome.Kind.CONTINUE;

                // --help / rejected segments never reach approval (spec §4)
                if (outcomeKind == TerminalMetaFlagOutcome.Kind.SHOW_HELP
                    || outcomeKind == TerminalMetaFlagOutcome.Kind.REJECT) {
                    approvals.add(new SegmentApproval(
                        invocation,
                        ApprovalDecision.SKIPPED,
                        false));
                    continue;
                }

                ProcessingResult<SegmentApproval> approved =
                    approveInvocation(invocation);

                if (approved == null
                    || !Boolean.TRUE.equals(approved.getSuccess())
                    || approved.getData() == null)
                    return ProcessingResult.error(LogStatus.ERROR,
                        approved != null ? approved.getMessage()
                            : "Failed to approve terminal command segment ["
                                + i + "].");

                approvals.add(approved.getData());
            }

            return ProcessingResult.success(LogStatus.INFO,
                "Collected " + approvals.size()
                    + " terminal approval decision(s) for the command chain.",
                Collections.unmodifiableList(approvals));
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while approving terminal command chain.", e);
        }
    }

    // PROMPT LOOP
    private ProcessingResult<SegmentApproval> runApprovalLoop(
        TerminalCommandInvocation invocation
    ) {
        LxTerminalInt terminal = resolveTerminal();
        TerminalCommandDocs docs = resolveCommandDocs(terminal, invocation);
        TerminalMetaFlagContext metaFlagContext =
            new TerminalMetaFlagContext(terminal, this.LINE_OUTPUT, null);

        int maxAttempts = resolveMaxApprovalAttempts();
        int invalidAttempts = 0;

        TerminalCommandInvocation current = invocation;

        this.APPROVAL_ACTIVE = true;
        setHistorySuppressed(true);

        try {
            while (true) {
                renderApprovalPrompt(current, docs);

                String answer;
                try {
                    answer = this.ANSWER_INPUT.fetchNextAnswerLine();
                }
                catch (Exception e) {
                    ProcessingResult.error(LogStatus.EXCEPTION,
                        "Exception while reading the terminal approval answer.", e);
                    answer = null;
                }

                // input closed mid-prompt — fail-safe decline
                if (answer == null) {
                    ProcessingResult.success(LogStatus.WARNING,
                        "Approval input closed for invocation ["
                            + current.fetchInvocationId()
                            + "]; declining (fail-safe).");
                    return ProcessingResult.success(LogStatus.INFO,
                        "Approval for invocation [" + current.fetchInvocationId()
                            + "] declined: input closed.",
                        new SegmentApproval(
                            current,
                            ApprovalDecision.DECLINED,
                            true));
                }

                // EVERY answer is captured as "approval-answer" with
                // sensitive --change-args values masked BEFORE capture
                // (C2r3-F1/C4r3-F1), then SecretScrubber-scrubbed as the
                // fallback layer for bare sensitive values and the
                // unresolvable-docs degradation (SEC-B2/B3)
                captureApprovalAnswer(SecretScrubber.scrub(
                    maskSensitiveValuesInAnswer(answer, docs)));

                String trimmed = answer.trim();
                String normalized = trimmed.toLowerCase(Locale.ROOT);

                if (normalized.equals("y") || normalized.equals("yes")) {
                    TerminalCommandInvocation approved =
                        copyWithApproval(current, true);

                    ProcessingResult.success(LogStatus.INFO,
                        "Approval granted for command ["
                            + current.fetchCommandName() + "] (invocation ["
                            + current.fetchInvocationId() + "]).");

                    return ProcessingResult.success(LogStatus.INFO,
                        "Invocation [" + current.fetchInvocationId()
                            + "] approved by the user.",
                        new SegmentApproval(
                            approved,
                            ApprovalDecision.APPROVED,
                            true));
                }

                if (normalized.isEmpty()
                    || normalized.equals("n")
                    || normalized.equals("no")
                    || normalized.equals("q")) {
                    ProcessingResult.success(LogStatus.INFO,
                        "Approval declined for command ["
                            + current.fetchCommandName() + "] (invocation ["
                            + current.fetchInvocationId() + "]).");

                    return ProcessingResult.success(LogStatus.INFO,
                        "Invocation [" + current.fetchInvocationId()
                            + "] declined by the user.",
                        new SegmentApproval(
                            current,
                            ApprovalDecision.DECLINED,
                            true));
                }

                if (isChangeArgsAnswer(trimmed)) {
                    ProcessingResult<TerminalMetaFlagOutcome> patch =
                        applyChangeArgsAnswer(current, trimmed,
                            metaFlagContext);

                    TerminalMetaFlagOutcome patchOutcome =
                        patch != null ? patch.getData() : null;

                    if (patchOutcome != null
                        && patchOutcome.fetchKind()
                            == TerminalMetaFlagOutcome.Kind.CONTINUE
                        && patchOutcome.fetchPatchedInvocation() != null) {
                        // successful edit — re-render + re-prompt;
                        // never self-approves (approved copied unchanged)
                        current = patchOutcome.fetchPatchedInvocation();
                        continue;
                    }

                    // malformed edit counts as an invalid answer
                    invalidAttempts++;
                    writeLine(patchOutcome != null
                        && patchOutcome.fetchMessage() != null
                        ? patchOutcome.fetchMessage()
                        : "Invalid [--change-args] answer; expected "
                            + "--arg value / --arg=value / -a value pairs.");
                }
                else {
                    invalidAttempts++;
                    writeLine("Unrecognized approval answer; expected [y/yes], "
                        + "[n/no/q] or [--change-args --arg value ...].");
                }

                if (invalidAttempts >= maxAttempts) {
                    ProcessingResult.success(LogStatus.WARNING,
                        "Approval attempts exhausted for invocation ["
                            + current.fetchInvocationId()
                            + "]; declining.");

                    return ProcessingResult.success(LogStatus.INFO,
                        "Invocation [" + current.fetchInvocationId()
                            + "] declined: approval attempts exhausted.",
                        new SegmentApproval(
                            current,
                            ApprovalDecision.DECLINED,
                            true));
                }
            }
        }
        finally {
            setHistorySuppressed(false);
            this.APPROVAL_ACTIVE = false;
        }
    }

    // --change-args answer handling (reuses the command-line flag's pair
    // parser — spec §4.2 "same parser rules, re-validated against arg
    // specs"; the flag resolves specs through the context terminal)
    private ProcessingResult<TerminalMetaFlagOutcome> applyChangeArgsAnswer(
        TerminalCommandInvocation invocation,
        String answer,
        TerminalMetaFlagContext metaFlagContext
    ) {
        try {
            List<String> tokens = tokenize(answer);

            // tokens[0] == "--change-args"; the rest are the patch pairs.
            // Q3: at least one pair is REQUIRED per use at the prompt
            if (tokens.size() < 2)
                return ProcessingResult.success(LogStatus.WARNING,
                    "Approval answer [--change-args] supplied no patch pairs.",
                    TerminalMetaFlagOutcome.reject(
                        "[--change-args] requires at least one "
                            + "--arg value / --arg=value / -a value pair."));

            List<String> pairs = new ArrayList<>(
                tokens.subList(1, tokens.size()));

            return this.CHANGE_ARGS_FLAG.apply(
                invocation, pairs, metaFlagContext);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while applying the [--change-args] approval answer.", e);
        }
    }

    private static boolean isChangeArgsAnswer(
        String trimmedAnswer
    ) {
        if (trimmedAnswer == null)
            return false;

        int spaceIndex = indexOfWhitespace(trimmedAnswer);
        String firstToken = spaceIndex >= 0
            ? trimmedAnswer.substring(0, spaceIndex)
            : trimmedAnswer;

        return "--change-args".equals(firstToken);
    }

    private static int indexOfWhitespace(
        String text
    ) {
        for (int i = 0; i < text.length(); i++) {
            if (Character.isWhitespace(text.charAt(i)))
                return i;
        }

        return -1;
    }

    private static List<String> tokenize(
        String text
    ) {
        List<String> tokens = new ArrayList<>();

        Matcher matcher = WHITESPACE_TOKEN.matcher(text);
        while (matcher.find())
            tokens.add(matcher.group());

        return tokens;
    }

    // RENDERING (spec §4.1 — command name + supplied args table;
    // sensitive=true values masked per ArgSpec, never name heuristics)
    private void renderApprovalPrompt(
        TerminalCommandInvocation invocation,
        TerminalCommandDocs docs
    ) {
        try {
            writeLine("Command [" + invocation.fetchCommandName()
                + "] requires approval (invocation ["
                + invocation.fetchInvocationId() + "]).");

            Map<String, TerminalCommandArgSpec> specByName =
                buildSpecLookup(docs);

            ArrayList<String> headers = new ArrayList<>();
            headers.add("Argument");
            headers.add("Value");

            ArrayList<ArrayList<String>> rows = new ArrayList<>();
            Map<String, String> arguments = invocation.fetchArguments();

            if (arguments != null) {
                for (Map.Entry<String, String> entry : arguments.entrySet()) {
                    if (entry == null)
                        continue;

                    TerminalCommandArgSpec spec = specByName.get(entry.getKey());
                    boolean sensitive = spec != null && spec.fetchSensitive();

                    ArrayList<String> row = new ArrayList<>();
                    row.add(entry.getKey() != null ? entry.getKey() : "");
                    row.add(sensitive
                        ? SENSITIVE_MASK_TOKEN
                        : (entry.getValue() != null ? entry.getValue() : ""));
                    rows.add(row);
                }
            }

            // redactSensitiveCells=false: masking is spec-driven above;
            // the cell redactor would also hide legitimate arg NAMES like
            // "api-key" via isSensitiveName heuristics
            // layer-colored-output s11: the approval-prompt table title
            // carries the engine's own layer (core) — the prompt is a
            // core terminal-engine surface, not command-owned output
            String table = Output.formatTable(
                LayerOutput.resolveCommand(this),
                "Arguments", headers, rows, false);

            writeBlock(table);
            writeLine("Approve [y/N/--change-args ...]?");
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while rendering the terminal approval prompt.", e);
        }
    }

    // ANSWER MASKING (C2r3-F1/C4r3-F1 — sensitive arg values inside
    // --change-args patches are masked BEFORE the answer reaches
    // session capture). Position-aware token walk keeps the rest of the
    // line verbatim; when docs/specs cannot be resolved the line is
    // returned unchanged (same degradation as parser maskedSegment).
    private static String maskSensitiveValuesInAnswer(
        String answer,
        TerminalCommandDocs docs
    ) {
        try {
            if (answer == null || answer.isEmpty() || docs == null)
                return answer;

            List<TerminalCommandArgSpec> specs = docs.fetchArgs();
            if (specs == null || specs.isEmpty())
                return answer;

            Map<String, String> aliasToCanonical = buildAliasLookup(docs);
            Map<String, TerminalCommandArgSpec> specByName =
                buildSpecLookup(docs);

            // collect non-whitespace tokens with their positions
            List<int[]> spans = new ArrayList<>();
            List<String> tokens = new ArrayList<>();
            Matcher matcher = WHITESPACE_TOKEN.matcher(answer);
            while (matcher.find()) {
                spans.add(new int[]{matcher.start(), matcher.end()});
                tokens.add(matcher.group());
            }

            // mark token indexes whose text must be replaced; value 0 =
            // keep, 1 = full-token mask, 2 = mask after '='
            int[] maskKind = new int[tokens.size()];

            int index = 0;
            while (index < tokens.size()) {
                String token = tokens.get(index);

                if (token.length() > 1 && token.startsWith("-")) {
                    int equalsIndex = token.indexOf('=');
                    String flagToken = equalsIndex >= 0
                        ? token.substring(0, equalsIndex)
                        : token;

                    String canonicalName = aliasToCanonical.get(flagToken);
                    TerminalCommandArgSpec spec = canonicalName != null
                        ? specByName.get(canonicalName)
                        : null;

                    if (spec != null && spec.fetchSensitive()) {
                        if (equalsIndex >= 0) {
                            maskKind[index] = 2;
                        }
                        else if (index + 1 < tokens.size()) {
                            maskKind[index + 1] = 1;
                            index++;
                        }
                    }
                }

                index++;
            }

            boolean anyMasked = false;
            for (int kind : maskKind) {
                if (kind != 0) {
                    anyMasked = true;
                    break;
                }
            }

            if (!anyMasked)
                return answer;

            StringBuilder masked = new StringBuilder(answer.length());
            int cursor = 0;
            for (int i = 0; i < tokens.size(); i++) {
                int[] span = spans.get(i);
                masked.append(answer, cursor, span[0]);

                if (maskKind[i] == 1) {
                    masked.append(SENSITIVE_MASK_TOKEN);
                }
                else if (maskKind[i] == 2) {
                    int equalsIndex = tokens.get(i).indexOf('=');
                    masked.append(tokens.get(i), 0, equalsIndex + 1)
                        .append(SENSITIVE_MASK_TOKEN);
                }
                else {
                    masked.append(tokens.get(i));
                }

                cursor = span[1];
            }
            masked.append(answer.substring(cursor));

            return masked.toString();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while masking sensitive approval answer values.", e);
            return answer;
        }
    }

    // SPEC LOOKUP (same alias resolution as the parser/ChangeArgs flag)
    private static Map<String, TerminalCommandArgSpec> buildSpecLookup(
        TerminalCommandDocs docs
    ) {
        Map<String, TerminalCommandArgSpec> lookup = new LinkedHashMap<>();

        if (docs == null)
            return lookup;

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

    private static Map<String, String> buildAliasLookup(
        TerminalCommandDocs docs
    ) {
        Map<String, String> lookup = new LinkedHashMap<>();

        if (docs == null)
            return lookup;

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

    private TerminalCommandDocs resolveCommandDocs(
        LxTerminalInt terminal,
        TerminalCommandInvocation invocation
    ) {
        try {
            if (terminal == null || invocation == null)
                return null;

            LxCommandInt command = terminal.fetchCommand(
                invocation.fetchCommandName());

            if (command == null)
                return null;

            return command.fetchCommandDocs();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while resolving command docs for approval.", e);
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
                "Exception while resolving the terminal facade for approval.", e);
            return null;
        }
    }

    // CAP (absent-module default per spec §8)
    static int resolveMaxApprovalAttempts(
    ) {
        try {
            TerminalConfigurationsModule configurations =
                ModuleManager.getModule(TerminalConfigurationsModule.class);

            if (configurations != null
                && configurations.TERMINAL_APPROVAL_MAX_ATTEMPTS > 0)
                return configurations.TERMINAL_APPROVAL_MAX_ATTEMPTS;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while resolving TERMINAL_APPROVAL_MAX_ATTEMPTS.", e);
        }

        return DEFAULT_MAX_APPROVAL_ATTEMPTS;
    }

    // SEAMS
    private void writeLine(
        String line
    ) {
        try {
            if (line == null || this.LINE_OUTPUT == null)
                return;

            this.LINE_OUTPUT.writeLine(line);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while writing the terminal approval prompt.", e);
        }
    }

    private void writeBlock(
        String block
    ) {
        try {
            if (block == null || this.LINE_OUTPUT == null)
                return;

            String[] lines = block.split("\\R");
            for (String line : lines) {
                if (line != null)
                    this.LINE_OUTPUT.writeLine(line);
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while writing the terminal approval table.", e);
        }
    }

    private void captureApprovalAnswer(
        String maskedAnswerLine
    ) {
        try {
            if (maskedAnswerLine == null || this.ANSWER_CAPTURE == null)
                return;

            this.ANSWER_CAPTURE.captureApprovalAnswer(maskedAnswerLine);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while capturing the terminal approval answer.", e);
        }
    }

    private void setHistorySuppressed(
        boolean suppressed
    ) {
        try {
            if (this.HISTORY_SUPPRESSION != null)
                this.HISTORY_SUPPRESSION.setHistorySuppressed(suppressed);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while toggling terminal history suppression.", e);
        }
    }

    private static TerminalCommandInvocation copyWithApproval(
        TerminalCommandInvocation invocation,
        boolean approved
    ) {
        try {
            return new TerminalCommandInvocation(
                invocation.fetchInvocationId(),
                invocation.fetchCommandName(),
                invocation.fetchArguments(),
                approved,
                invocation.fetchRawSegment(),
                invocation.fetchMaskedSegment()
            );
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while copying the approved invocation.", e);
            return invocation;
        }
    }

    // TYPES
    /**
     * Flow decision for one segment after the approval controller ran:
     * <ul>
     *   <li>{@link #APPROVED} — dispatch this segment with
     *       {@link #fetchInvocation()} (covers prompt-approved,
     *       {@code -y}-pre-approved and not-required bare invocations);
     *   <li>{@link #DECLINED} — user declined, input closed or attempts
     *       exhausted; the segment is NOT-RUN;</li>
     *   <li>{@link #SKIPPED} — the segment never reached approval
     *       (SHOW_HELP/REJECT meta outcome); also NOT-RUN.</li>
     * </ul>
     */
    public enum ApprovalDecision {
        APPROVED,
        DECLINED,
        SKIPPED
    }

    /**
     * Per-segment approval result: the final invocation to dispatch (or
     * the last-seen invocation for declined/skipped segments) plus the
     * decision and whether an interactive prompt actually ran.
     */
    public static final class SegmentApproval {

        // VARIABLES
        private final TerminalCommandInvocation INVOCATION;
        private final ApprovalDecision DECISION;
        private final boolean PROMPTED;

        // CONSTRUCTORS
        public SegmentApproval(
            TerminalCommandInvocation invocation,
            ApprovalDecision decision,
            boolean prompted
        ) {
            this.INVOCATION = invocation;
            this.DECISION = decision != null
                ? decision
                : ApprovalDecision.DECLINED;
            this.PROMPTED = prompted;
        }

        // GETTERS
        /**
         * @return the final invocation — approved copy, {@code --change-
         *         args}-patched copy, or the unchanged input for
         *         declined/skipped segments; may be {@code null} when the
         *         chain segment carried none
         */
        public TerminalCommandInvocation fetchInvocation() { return this.INVOCATION; }

        /**
         * @return the approval decision; never {@code null}
         */
        public ApprovalDecision fetchDecision() { return this.DECISION; }

        /**
         * @return {@code true} when an interactive prompt actually ran
         *         for this segment (audit/telemetry)
         */
        public boolean fetchPrompted() { return this.PROMPTED; }
    }

    /**
     * Answer-line seam: supplies the next logical approval answer.
     * Implementations return the raw line exactly as submitted (the
     * controller trims/masks it); {@code null} signals closed input and
     * is treated as a decline.
     */
    public interface ApprovalAnswerInputInt {

        /**
         * @return the next answer line, or {@code null} when the input
         *         source is closed
         */
        public String fetchNextAnswerLine();
    }

    /**
     * Session-capture seam: receives every approval answer line AFTER
     * sensitive-value masking — loop-01 wires this to
     * {@code FileLoggingControllerModule.recordTerminalSessionInput(
     * line, "approval-answer")}.
     */
    public interface ApprovalAnswerCaptureInt {

        /**
         * @param maskedAnswerLine the answer line with sensitive
         *        {@code --change-args} values already masked; never
         *        {@code null}
         */
        public void captureApprovalAnswer(
            String maskedAnswerLine
        );
    }

    /**
     * Editor history-suppression seam: toggles history recording for
     * the duration of each approval prompt (terminal-loop §1.5
     * mechanism b). loop-01 wires this to the line editor's
     * {@code setHistorySuppressed(boolean)} — engine-03 holds no
     * compile dependency on editor-04 classes.
     */
    public interface HistorySuppressionInt {

        /**
         * @param suppressed {@code true} while an approval prompt is
         *        active, {@code false} when it ends
         */
        public void setHistorySuppressed(
            boolean suppressed
        );
    }
}
