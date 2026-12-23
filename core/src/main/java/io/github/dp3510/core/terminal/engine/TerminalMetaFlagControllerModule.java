package io.github.dp3510.core.terminal.engine;
// java
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxTerminalMetaFlagInt;
import io.github.dp3510.core.interfaces.terminal.LxTerminalInt;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.terminal.invocation.TerminalMetaFlagContext;
import io.github.dp3510.core.terminal.invocation.TerminalMetaFlagOutcome;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

/**
 * Terminal meta-flag controller (command-line-engine.md §3): the
 * registry of {@link LxTerminalMetaFlagInt} instances plus the
 * token-scan and {@code apply} dispatch used by
 * {@link TerminalCommandLineParserModule}.
 *
 * <p>Two cooperating operations, both pure (no I/O — output goes through
 * the injected {@link TerminalMetaFlagContext} seams):
 *
 * <ul>
 *   <li>{@link #extract(List, List)} — scans one segment's raw tokens
 *       left-to-right, removes every token equal to a registered meta
 *       flag token (plus the flag's argument tail when
 *       {@link LxTerminalMetaFlagInt#fetchMetaFlagTakesArguments()} is
 *       {@code true}) and returns the remaining command-name token,
 *       argument tokens and the ordered flag applications. Meta flags
 *       may appear anywhere in the segment, including before the
 *       command name.</li>
 *   <li>{@link #apply(List, TerminalCommandInvocation,
 *       TerminalMetaFlagContext)} — replays the collected applications
 *       in order against the fully-bound invocation, adopting each
 *       CONTINUE outcome's patched invocation. SHOW_HELP and REJECT
 *       short-circuit the segment.</li>
 * </ul>
 *
 * <p>Registry: {@link #placeMetaFlag(LxTerminalMetaFlagInt)} maintains a
 * local list used by hermetic tests and by flags that are not (yet)
 * reachable through the terminal facade; {@link #fetchMetaFlags(
 * LxTerminalInt)} merges the terminal registry (single source of truth
 * per spec §3 — consulted FIRST so its registrations win token
 * conflicts) with the local list. The three core flags
 * ({@code -y}, {@code --help}, {@code --change-args}) are registered on
 * {@code TerminalModule} by loop-01 via
 * {@code LxTerminalInt.placeMetaFlag}; this class never hardcodes them.
 *
 * <p>Thread safety: the local registry is a
 * {@link CopyOnWriteArrayList}; extraction/apply work on per-call
 * collections only.
 *
 * @since 2.0.0-beta
 */
public class TerminalMetaFlagControllerModule {

    // VARIABLES
    private final List<LxTerminalMetaFlagInt> LOCAL_META_FLAGS =
        new CopyOnWriteArrayList<>();

    // CONSTRUCTORS
    public TerminalMetaFlagControllerModule(

    ) {

    }

    // REGISTRY
    /**
     * Registers a meta flag in the controller-local registry. Mirrors
     * the {@code LxTerminalInt.placeMetaFlag} keep-existing semantics:
     * when a local flag already declares an overlapping token the
     * existing registration is kept and success is still reported.
     *
     * @param metaFlag the flag to register; must not be {@code null}
     * @return {@code true} when accepted; an error
     *         {@link ProcessingResult} on invalid arguments
     */
    public ProcessingResult<Boolean> placeMetaFlag(
        LxTerminalMetaFlagInt metaFlag
    ) {
        try {
            if (metaFlag == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Terminal meta flag must not be null.");

            List<String> tokens = metaFlag.fetchMetaFlagTokens();
            if (tokens == null || tokens.isEmpty())
                return ProcessingResult.error(LogStatus.ERROR,
                    "Terminal meta flag [" + describe(metaFlag)
                        + "] declares no tokens.");

            for (LxTerminalMetaFlagInt existing : this.LOCAL_META_FLAGS) {
                if (existing == null)
                    continue;

                List<String> existingTokens = existing.fetchMetaFlagTokens();
                if (existingTokens == null)
                    continue;

                for (String token : tokens) {
                    if (token != null && existingTokens.contains(token))
                        return ProcessingResult.success(LogStatus.MESSAGE,
                            "Terminal meta flag token [" + token
                                + "] already registered; keeping existing flag.",
                            true);
                }
            }

            this.LOCAL_META_FLAGS.add(metaFlag);

            return ProcessingResult.success(LogStatus.MESSAGE,
                "Registered terminal meta flag [" + describe(metaFlag) + "].",
                true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while placing terminal meta flag.", e);
        }
    }

    /**
     * @return snapshot of the controller-local meta flags only
     *         (unmodifiable)
     */
    public List<LxTerminalMetaFlagInt> fetchMetaFlags(

    ) {
        try {
            return Collections.unmodifiableList(
                new ArrayList<>(this.LOCAL_META_FLAGS)
            );
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while fetching local terminal meta flags.", e);
            return Collections.emptyList();
        }
    }

    /**
     * Merged flag list for one parse: the terminal registry's flags
     * first (single source of truth — wins token conflicts), then the
     * controller-local flags. A {@code null} terminal or a failing
     * {@code fetchMetaFlags} degrades to the local list only.
     *
     * @param terminal the terminal facade; may be {@code null}
     * @return unmodifiable merged flag list
     */
    public List<LxTerminalMetaFlagInt> fetchMetaFlags(
        LxTerminalInt terminal
    ) {
        try {
            List<LxTerminalMetaFlagInt> merged = new ArrayList<>();

            if (terminal != null) {
                try {
                    List<LxTerminalMetaFlagInt> registered =
                        terminal.fetchMetaFlags();
                    if (registered != null)
                        merged.addAll(registered);
                }
                catch (Exception e) {
                    ProcessingResult.error(LogStatus.EXCEPTION,
                        "Exception while fetching terminal meta flags; using local registry only.", e);
                }
            }

            merged.addAll(this.LOCAL_META_FLAGS);

            return Collections.unmodifiableList(merged);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while merging terminal meta flags.", e);
            return fetchMetaFlags();
        }
    }

    // EXTRACTION
    /**
     * Scans one segment's raw tokens left-to-right. A token exactly
     * equal to a registered flag token is consumed as a meta flag; when
     * the flag {@link LxTerminalMetaFlagInt#fetchMetaFlagTakesArguments()
     * takes arguments} the following tokens are consumed as its tail
     * until the next token matching ANY registered flag token (or the
     * end of the segment). The first non-flag token becomes the command
     * name token; every later non-flag token becomes an argument token.
     *
     * <p>Extraction is purely lexical — it does NOT call
     * {@link LxTerminalMetaFlagInt#apply}; applications are replayed by
     * {@link #apply(List, TerminalCommandInvocation,
     * TerminalMetaFlagContext)} once the invocation is fully bound.
     *
     * @param segmentTokens the segment's whitespace-split tokens
     *        (command name + args + meta flags), never {@code null}
     * @param metaFlags the merged flag list from
     *        {@link #fetchMetaFlags(LxTerminalInt)}; may be empty
     * @return {@link Extraction} carrying the name token (possibly
     *         {@code null} when the segment held flags only), the
     *         argument tokens and the ordered applications; an error
     *         {@link ProcessingResult} on invalid input
     */
    public ProcessingResult<Extraction> extract(
        List<String> segmentTokens,
        List<LxTerminalMetaFlagInt> metaFlags
    ) {
        try {
            if (segmentTokens == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Terminal command segment tokens must not be null.");

            List<LxTerminalMetaFlagInt> flags = metaFlags != null
                ? metaFlags
                : Collections.<LxTerminalMetaFlagInt>emptyList();

            String commandNameToken = null;
            List<String> argumentTokens = new ArrayList<>();
            List<FlagApplication> applications = new ArrayList<>();

            int index = 0;
            while (index < segmentTokens.size()) {
                String token = segmentTokens.get(index);
                index++;

                LxTerminalMetaFlagInt flag =
                    matchMetaFlag(token, flags);

                if (flag != null) {
                    List<String> tail = new ArrayList<>();

                    if (flag.fetchMetaFlagTakesArguments()) {
                        while (index < segmentTokens.size()
                            && matchMetaFlag(segmentTokens.get(index), flags) == null) {
                            tail.add(segmentTokens.get(index));
                            index++;
                        }
                    }

                    applications.add(new FlagApplication(flag, tail));
                    continue;
                }

                if (commandNameToken == null)
                    commandNameToken = token;
                else
                    argumentTokens.add(token);
            }

            return ProcessingResult.success(LogStatus.MESSAGE,
                "Extracted " + applications.size()
                    + " terminal meta flag(s) from segment.",
                new Extraction(commandNameToken, argumentTokens, applications));
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while extracting terminal meta flags.", e);
        }
    }

    /**
     * Convenience overload using only the controller-local registry.
     */
    public ProcessingResult<Extraction> extract(
        List<String> segmentTokens
    ) {
        return extract(segmentTokens, fetchMetaFlags());
    }

    // APPLY DISPATCH
    /**
     * Replays the extracted flag applications in order against the
     * fully-bound invocation. Each CONTINUE outcome's
     * {@link TerminalMetaFlagOutcome#fetchPatchedInvocation()} (when
     * non-{@code null}) replaces the working invocation, so later flags
     * observe earlier patches (e.g. {@code -y} approval survives a
     * following {@code --change-args} arg rewrite).
     *
     * <p>A flag's {@link ProcessingResult} is honored by its DATA, not
     * its success flag: implementations may return an error-status
     * result that still carries a valid REJECT outcome (the built-in
     * {@code --help} flag does exactly that when no terminal facade is
     * available). A flag result with no outcome data is a hard failure.
     *
     * @param applications ordered applications from
     *        {@link #extract(List, List)}; may be empty
     * @param invocation the bound invocation to patch; must not be
     *        {@code null}
     * @param context services for the flags (terminal facade, output,
     *        id allocator); may carry {@code null} services — flags
     *        must tolerate them
     * @return the short-circuit {@link TerminalMetaFlagOutcome}
     *         (SHOW_HELP/REJECT) or a CONTINUE outcome carrying the
     *         final patched invocation; an error
     *         {@link ProcessingResult} when a flag fails outright
     */
    public ProcessingResult<TerminalMetaFlagOutcome> apply(
        List<FlagApplication> applications,
        TerminalCommandInvocation invocation,
        TerminalMetaFlagContext context
    ) {
        try {
            if (invocation == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot apply terminal meta flags without an invocation.");

            TerminalCommandInvocation current = invocation;
            int applied = 0;

            if (applications != null) {
                for (FlagApplication application : applications) {
                    if (application == null)
                        continue;

                    LxTerminalMetaFlagInt flag = application.fetchFlag();
                    if (flag == null)
                        continue;

                    ProcessingResult<TerminalMetaFlagOutcome> flagResult;
                    try {
                        flagResult = flag.apply(
                            current,
                            application.fetchArguments(),
                            context
                        );
                    }
                    catch (Exception e) {
                        return ProcessingResult.error(LogStatus.EXCEPTION,
                            "Exception while applying terminal meta flag ["
                                + describe(flag) + "].", e);
                    }

                    if (flagResult == null || flagResult.getData() == null)
                        return ProcessingResult.error(LogStatus.ERROR,
                            "Terminal meta flag [" + describe(flag)
                                + "] returned no outcome.");

                    TerminalMetaFlagOutcome outcome = flagResult.getData();
                    if (outcome == null)
                        return ProcessingResult.error(LogStatus.ERROR,
                            "Terminal meta flag [" + describe(flag)
                                + "] returned a null outcome.");

                    TerminalMetaFlagOutcome.Kind kind = outcome.fetchKind();

                    if (kind == TerminalMetaFlagOutcome.Kind.SHOW_HELP
                        || kind == TerminalMetaFlagOutcome.Kind.REJECT) {
                        return ProcessingResult.success(LogStatus.MESSAGE,
                            "Terminal meta flag [" + describe(flag)
                                + "] short-circuited the segment with ["
                                + kind + "].",
                            outcome);
                    }

                    if (outcome.fetchPatchedInvocation() != null)
                        current = outcome.fetchPatchedInvocation();

                    applied++;
                }
            }

            return ProcessingResult.success(LogStatus.MESSAGE,
                "Applied " + applied + " terminal meta flag(s).",
                TerminalMetaFlagOutcome.continueOutcome(current));
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while applying terminal meta flags.", e);
        }
    }

    // TOOLS
    private static LxTerminalMetaFlagInt matchMetaFlag(
        String token,
        List<LxTerminalMetaFlagInt> flags
    ) {
        try {
            if (token == null || flags == null)
                return null;

            for (LxTerminalMetaFlagInt flag : flags) {
                if (flag == null)
                    continue;

                List<String> tokens = flag.fetchMetaFlagTokens();
                if (tokens == null)
                    continue;

                for (String flagToken : tokens) {
                    if (token.equals(flagToken))
                        return flag;
                }
            }

            return null;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while matching terminal meta flag token.", e);
            return null;
        }
    }

    private static String describe(
        LxTerminalMetaFlagInt flag
    ) {
        try {
            if (flag == null)
                return "<null>";

            String syntax = flag.fetchMetaFlagSyntax();
            return syntax != null ? syntax : flag.getClass().getSimpleName();
        }
        catch (Exception e) {
            return flag != null ? flag.getClass().getSimpleName() : "<null>";
        }
    }

    // TYPES
    /**
     * One ordered meta-flag application collected by
     * {@link #extract(List, List)}: the flag instance plus the raw tail
     * tokens it consumed (empty when the flag takes no arguments).
     */
    public static final class FlagApplication {

        // VARIABLES
        private final LxTerminalMetaFlagInt FLAG;
        private final List<String> ARGUMENTS;

        // CONSTRUCTORS
        public FlagApplication(
            LxTerminalMetaFlagInt flag,
            List<String> arguments
        ) {
            this.FLAG = flag;
            this.ARGUMENTS = arguments != null
                ? Collections.unmodifiableList(new ArrayList<>(arguments))
                : Collections.emptyList();
        }

        // GETTERS
        public LxTerminalMetaFlagInt fetchFlag() { return this.FLAG; }
        public List<String> fetchArguments() { return this.ARGUMENTS; }
    }

    /**
     * Result of {@link #extract(List, List)}: the raw command-name token
     * (the first non-flag token — may be the {@code "$"} sigil or a
     * {@code "$"}-prefixed name; normalization is the parser's job), the
     * remaining argument tokens and the ordered flag applications.
     */
    public static final class Extraction {

        // VARIABLES
        private final String COMMAND_NAME_TOKEN;
        private final List<String> ARGUMENT_TOKENS;
        private final List<FlagApplication> APPLICATIONS;

        // CONSTRUCTORS
        public Extraction(
            String commandNameToken,
            List<String> argumentTokens,
            List<FlagApplication> applications
        ) {
            this.COMMAND_NAME_TOKEN = commandNameToken;
            this.ARGUMENT_TOKENS = argumentTokens != null
                ? Collections.unmodifiableList(new ArrayList<>(argumentTokens))
                : Collections.emptyList();
            this.APPLICATIONS = applications != null
                ? Collections.unmodifiableList(new ArrayList<>(applications))
                : Collections.emptyList();
        }

        // GETTERS
        /**
         * @return first non-flag token of the segment, or {@code null}
         *         when the segment contained only meta flags
         */
        public String fetchCommandNameToken() { return this.COMMAND_NAME_TOKEN; }

        /**
         * @return unmodifiable argument tokens (everything after the
         *         command name that was not consumed as a meta flag)
         */
        public List<String> fetchArgumentTokens() { return this.ARGUMENT_TOKENS; }

        /**
         * @return unmodifiable ordered flag applications in segment
         *         order
         */
        public List<FlagApplication> fetchApplications() { return this.APPLICATIONS; }
    }
}
