package io.github.dp3510.core.terminal.tools;
// java
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.interfaces.commands.LxTerminalMetaFlagInt;
import io.github.dp3510.core.interfaces.terminal.LxTerminalCompletionProviderInt;
import io.github.dp3510.core.interfaces.terminal.LxTerminalInt;
import io.github.dp3510.core.modules.TerminalConfigurationsModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandArgSpec;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCompletionCandidate;
import io.github.dp3510.core.terminal.invocation.TerminalCompletionContext;
import io.github.dp3510.core.terminal.invocation.TerminalCompletionResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

/**
 * Registry-backed {@link LxTerminalCompletionProviderInt}: resolves TAB
 * candidates against the live {@link LxTerminalInt} command registry
 * ({@code fetchCommandNames()}/{@code fetchCommand()}/
 * {@code fetchCommandDocs()}) and meta-flag registry
 * ({@code fetchMetaFlags()}).
 *
 * <p>Context detection mirrors the command-line engine grammar
 * (command-line-engine.md §2) WITHOUT calling the parser — the provider
 * performs its own lightweight whitespace tokenization (~30 lines,
 * duplicated by design so tools never depends on the engine package):
 * whitespace-separated atomic tokens, {@code &&}/{@code &&*} checked as
 * whole tokens, no quoting. Meta flags may precede the command name;
 * a {@code fetchMetaFlagTakesArguments()} flag consumes the following
 * tokens as its tail until the next registered meta-flag token — the
 * same rule the engine's extractor applies — so flag tails are never
 * mistaken for the command name.
 *
 * <p>Candidate sources (line-editor.md §2.1):
 * <ul>
 *   <li>{@code COMMAND_NAME} — first token of the line: all registered
 *       command names prefix-matched; {@code displayText} is the
 *       command's {@code fetchCommandDocs().fetchShortDescription()};
 *       {@code appendSpace=true}.</li>
 *   <li>{@code CHAIN_COMMAND} — command-name position after a
 *       {@code &&}/{@code &&*} operator: same candidates as
 *       {@code COMMAND_NAME}.</li>
 *   <li>{@code ARGUMENT} — token after a resolvable command name: that
 *       command's declared arg specs emit {@code --<name>} plus every
 *       declared alias (e.g. {@code -n}), and registered meta-flag
 *       tokens are appended; {@code appendSpace=true} for value-taking
 *       flags, {@code fetchMetaFlagTakesArguments()} for meta flags.
 *       Argument VALUES are never completed (A-editor-2).</li>
 *   <li>{@code NONE} — unresolvable command name or any other position:
 *       empty list.</li>
 * </ul>
 *
 * <p>All results are bounded by {@code TERMINAL_COMPLETION_MAX_CANDIDATES}
 * (default {@value #DEFAULT_MAX_CANDIDATES}, resolved lazily through
 * {@code ModuleManager.getModule(TerminalConfigurationsModule.class)}
 * with the absent-module default — the same pattern as
 * {@code TerminalCommandLineParserModule.resolveMaxChainSegments()}).
 * A leading {@code '$'} sigil on the typed token is ignored for
 * prefix matching (cosmetic legacy alias, command-contract §1.1);
 * matching is case-insensitive because the parser normalizes case.
 *
 * <p>Thread-safety: stateless apart from the final terminal facade
 * reference; every registry read returns an immutable snapshot. The
 * editor calls {@link #fetchCandidates} while holding the console
 * controller monitor — implementations stay cheap and MUST NOT block.
 *
 * @since 2.0.0-beta
 */
public class TerminalCompletionProviderModule implements LxTerminalCompletionProviderInt {

    // VARIABLES
    private static final int DEFAULT_MAX_CANDIDATES = 64;
    private static final String CHAIN_ALWAYS = "&&*";
    private static final String CHAIN_ON_SUCCESS = "&&";

    private final LxTerminalInt TERMINAL;

    // CONSTRUCTORS
    public TerminalCompletionProviderModule(
        LxTerminalInt terminal
    ) {
        this.TERMINAL = terminal;
    }

    // LxTerminalCompletionProviderInt
    @Override
    public ProcessingResult<TerminalCompletionResult> fetchCandidates(
        String linePrefix,
        int cursorOffset
    ) {
        try {
            if (this.TERMINAL == null)
                return ProcessingResult.success(TerminalCompletionResult.none());

            // linePrefix is the text before the cursor; cursorOffset is
            // redundant but honored defensively when it disagrees
            int effectiveLength = linePrefix == null ? 0 : linePrefix.length();
            if (cursorOffset >= 0 && cursorOffset < effectiveLength)
                effectiveLength = cursorOffset;

            String prefix = effectiveLength == 0
                ? ""
                : linePrefix.substring(0, effectiveLength);

            // whitespace tokenization — engine §2 rule 1 mirror (no
            // quoting, whitespace runs are separators)
            List<String> tokens = new ArrayList<>();
            int scanIndex = 0;
            while (scanIndex < prefix.length()) {
                while (scanIndex < prefix.length()
                    && Character.isWhitespace(prefix.charAt(scanIndex)))
                    scanIndex++;

                int tokenStart = scanIndex;
                while (scanIndex < prefix.length()
                    && !Character.isWhitespace(prefix.charAt(scanIndex)))
                    scanIndex++;

                if (scanIndex > tokenStart)
                    tokens.add(prefix.substring(tokenStart, scanIndex));
            }

            boolean endsWithWhitespace = prefix.length() > 0
                && Character.isWhitespace(prefix.charAt(prefix.length() - 1));

            // the token being completed: empty when the cursor sits on a
            // fresh token boundary, otherwise the last token of the prefix
            String currentToken;
            int currentTokenIndex;
            if (endsWithWhitespace || tokens.isEmpty()) {
                currentToken = "";
                currentTokenIndex = tokens.size();
            }
            else {
                currentToken = tokens.get(tokens.size() - 1);
                currentTokenIndex = tokens.size() - 1;
            }

            // segment start: the token after the LAST chain operator
            // before the current token ("&&*" and "&&" are atomic
            // whitespace-separated tokens — engine §2 rule 3)
            int segmentStart = 0;
            for (int i = 0; i < currentTokenIndex; i++) {
                String token = tokens.get(i);
                if (CHAIN_ALWAYS.equals(token) || CHAIN_ON_SUCCESS.equals(token))
                    segmentStart = i + 1;
            }

            // meta-flag snapshot fetched once per query — the registry
            // returns immutable copies but the scan below would
            // otherwise re-copy it per token
            List<LxTerminalMetaFlagInt> metaFlags = fetchMetaFlagsSafely();

            // command-name position scan: the first non-flag token of the
            // segment that is not swallowed by a meta-flag argument tail
            int commandTokenIndex = -1;
            boolean insideMetaFlagTail = false;
            for (int i = segmentStart; i < currentTokenIndex; i++) {
                String token = tokens.get(i);

                if (insideMetaFlagTail && !isMetaFlagToken(token, metaFlags))
                    continue;

                insideMetaFlagTail = false;

                if (isMetaFlagToken(token, metaFlags)) {
                    if (fetchMetaFlagTakesArguments(token, metaFlags))
                        insideMetaFlagTail = true;
                    continue;
                }

                if (token.startsWith("-"))
                    continue;

                commandTokenIndex = i;
                break;
            }

            if (commandTokenIndex == -1) {
                // no command token precedes the current token — the
                // current token occupies the command-name position of
                // its segment (COMMAND_NAME for the first segment,
                // CHAIN_COMMAND after a chain operator)
                TerminalCompletionContext context = segmentStart == 0
                    ? TerminalCompletionContext.COMMAND_NAME
                    : TerminalCompletionContext.CHAIN_COMMAND;

                List<TerminalCompletionCandidate> candidates =
                    buildCommandNameCandidates(currentToken);

                return ProcessingResult.success(
                    TerminalCompletionResult.of(context, candidates));
            }

            if (currentTokenIndex > commandTokenIndex) {
                // current token sits after the command name — argument
                // position; unresolvable names yield NONE (empty)
                String commandName = tokens.get(commandTokenIndex);
                LxCommandInt command = this.TERMINAL.fetchCommand(commandName);

                if (command == null)
                    return ProcessingResult.success(TerminalCompletionResult.none());

                List<TerminalCompletionCandidate> candidates =
                    buildArgumentCandidates(command, currentToken, metaFlags);

                return ProcessingResult.success(
                    TerminalCompletionResult.of(
                        TerminalCompletionContext.ARGUMENT, candidates));
            }

            // unreachable: commandTokenIndex < currentTokenIndex by
            // construction (the scan only covers tokens before current)
            return ProcessingResult.success(TerminalCompletionResult.none());
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while fetching terminal completion candidates.", e);
            return ProcessingResult.success(TerminalCompletionResult.none());
        }
    }

    // CANDIDATE BUILDERS
    private List<TerminalCompletionCandidate> buildCommandNameCandidates(
        String currentToken
    ) {
        List<TerminalCompletionCandidate> candidates = new ArrayList<>();
        int maxCandidates = resolveMaxCandidates();

        List<String> commandNames = this.TERMINAL.fetchCommandNames();
        if (commandNames == null)
            return candidates;

        for (String commandName : commandNames) {
            if (candidates.size() >= maxCandidates)
                break;

            if (commandName == null || !matchesPrefix(commandName, currentToken))
                continue;

            candidates.add(TerminalCompletionCandidate.of(
                commandName,
                fetchCommandShortDescription(commandName),
                true));
        }

        return candidates;
    }

    private List<TerminalCompletionCandidate> buildArgumentCandidates(
        LxCommandInt command,
        String currentToken,
        List<LxTerminalMetaFlagInt> metaFlags
    ) {
        // LinkedHashMap dedups by insertText while preserving declaration
        // order: declared arg flags first, then meta-flag tokens
        Map<String, TerminalCompletionCandidate> candidatesByInsertText =
            new LinkedHashMap<>();

        TerminalCommandDocs docs = null;
        try {
            docs = command.fetchCommandDocs();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while fetching command docs for terminal completion.", e);
        }

        if (docs != null && docs.fetchArgs() != null) {
            for (TerminalCommandArgSpec argSpec : docs.fetchArgs()) {
                if (argSpec == null)
                    continue;

                String description = argSpec.fetchDescription();
                String argName = argSpec.fetchName();

                // long flag for every declared arg — positional specs get
                // the same --<name> hint (engine §2 binds --name for any
                // declared spec, positional or not)
                if (argName != null && !argName.isEmpty()) {
                    String longFlag = "--" + argName;
                    candidatesByInsertText.putIfAbsent(longFlag,
                        TerminalCompletionCandidate.of(longFlag, description, true));
                }

                // declared aliases (e.g. -n, --name) verbatim
                List<String> aliases = argSpec.fetchAliases();
                if (aliases != null) {
                    for (String alias : aliases) {
                        if (alias == null || alias.isEmpty())
                            continue;

                        candidatesByInsertText.putIfAbsent(alias,
                            TerminalCompletionCandidate.of(alias, description, true));
                    }
                }
            }
        }

        // registered meta flags — tokens verbatim, description from the
        // flag itself, trailing space only when the flag takes arguments
        for (LxTerminalMetaFlagInt metaFlag : metaFlags) {
            if (metaFlag == null)
                continue;

            List<String> tokens = metaFlag.fetchMetaFlagTokens();
            if (tokens == null)
                continue;

            for (String token : tokens) {
                if (token == null || token.isEmpty()
                    || candidatesByInsertText.containsKey(token))
                    continue;

                candidatesByInsertText.put(token,
                    TerminalCompletionCandidate.of(
                        token,
                        metaFlag.fetchMetaFlagDescription(),
                        metaFlag.fetchMetaFlagTakesArguments()));
            }
        }

        // prefix filter + provider-side bound
        List<TerminalCompletionCandidate> candidates = new ArrayList<>();
        int maxCandidates = resolveMaxCandidates();

        for (TerminalCompletionCandidate candidate : candidatesByInsertText.values()) {
            if (candidates.size() >= maxCandidates)
                break;

            if (matchesPrefix(candidate.fetchInsertText(), currentToken))
                candidates.add(candidate);
        }

        return candidates;
    }

    // META-FLAG LOOKUPS over the per-query snapshot (used by the
    // command-name position scan; both tolerate absent/throwing flags)
    private static boolean isMetaFlagToken(
        String token,
        List<LxTerminalMetaFlagInt> metaFlags
    ) {
        if (token == null || metaFlags == null)
            return false;

        for (LxTerminalMetaFlagInt metaFlag : metaFlags) {
            if (metaFlag == null)
                continue;

            List<String> tokens = metaFlag.fetchMetaFlagTokens();
            if (tokens != null && tokens.contains(token))
                return true;
        }

        return false;
    }

    private static boolean fetchMetaFlagTakesArguments(
        String token,
        List<LxTerminalMetaFlagInt> metaFlags
    ) {
        if (token == null || metaFlags == null)
            return false;

        for (LxTerminalMetaFlagInt metaFlag : metaFlags) {
            if (metaFlag == null)
                continue;

            List<String> tokens = metaFlag.fetchMetaFlagTokens();
            if (tokens != null && tokens.contains(token)) {
                try {
                    return metaFlag.fetchMetaFlagTakesArguments();
                }
                catch (Exception e) {
                    ProcessingResult.error(LogStatus.EXCEPTION,
                        "Exception while fetching meta flag takes-arguments.", e);
                    return false;
                }
            }
        }

        return false;
    }

    private List<LxTerminalMetaFlagInt> fetchMetaFlagsSafely(
    ) {
        try {
            List<LxTerminalMetaFlagInt> metaFlags = this.TERMINAL.fetchMetaFlags();
            return metaFlags != null ? metaFlags : new ArrayList<>();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while fetching terminal meta flags for completion.", e);
            return new ArrayList<>();
        }
    }

    // MATCHING — case-insensitive prefix match (the parser normalizes
    // case); a single leading '$' sigil is ignored (cosmetic alias)
    private static boolean matchesPrefix(
        String candidateText,
        String currentToken
    ) {
        if (candidateText == null)
            return false;

        String matchToken = stripLeadingDollar(currentToken);
        if (matchToken.isEmpty())
            return true;

        return candidateText.regionMatches(
            true, 0, matchToken, 0, matchToken.length());
    }

    private static String stripLeadingDollar(
        String token
    ) {
        if (token != null && token.startsWith("$"))
            return token.substring(1);

        return token == null ? "" : token;
    }

    private String fetchCommandShortDescription(
        String commandName
    ) {
        try {
            LxCommandInt command = this.TERMINAL.fetchCommand(commandName);
            if (command == null)
                return null;

            TerminalCommandDocs docs = command.fetchCommandDocs();
            return docs != null ? docs.fetchShortDescription() : null;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while fetching command docs for completion display.", e);
            return null;
        }
    }

    // CONFIG CAPS (absent-module defaults per spec §3 — same lazy
    // resolution pattern as TerminalCommandLineParserModule)
    private static int resolveMaxCandidates(
    ) {
        try {
            TerminalConfigurationsModule configurations =
                ModuleManager.getModule(TerminalConfigurationsModule.class);

            if (configurations != null
                && configurations.TERMINAL_COMPLETION_MAX_CANDIDATES > 0)
                return configurations.TERMINAL_COMPLETION_MAX_CANDIDATES;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while resolving TERMINAL_COMPLETION_MAX_CANDIDATES.", e);
        }

        return DEFAULT_MAX_CANDIDATES;
    }
}
