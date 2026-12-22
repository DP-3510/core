package io.github.dp3510.core.terminal.engine.metaflags;
// java
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.interfaces.commands.LxTerminalMetaFlagInt;
import io.github.dp3510.core.interfaces.terminal.LxTerminalInt;
import io.github.dp3510.core.terminal.invocation.TerminalCommandArgSpec;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.terminal.invocation.TerminalMetaFlagContext;
import io.github.dp3510.core.terminal.invocation.TerminalMetaFlagOutcome;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

/**
 * Built-in {@code --change-args} meta flag (command-contract §1.5):
 * consumes a tail of {@code --arg value} / {@code --arg=value} /
 * {@code -a value} patch pairs and returns a CONTINUE outcome carrying a
 * patched immutable {@link TerminalCommandInvocation} whose argument map
 * has the pairs applied. Re-validation happens against the command's
 * declared {@link TerminalCommandArgSpec}s resolved through
 * {@link TerminalMetaFlagContext#fetchTerminal()} — an undeclared
 * argument name REJECTs the segment before approval.
 *
 * <p>On the command line the flag only rewrites the parsed argument map;
 * it NEVER self-approves — {@code approved} is copied unchanged so the
 * engine's approval flow still applies (command-line-engine §4:
 * "{@code --change-args} never self-approves"). The same pair grammar is
 * reused by the approval controller for prompt-time edits. A bare
 * {@code --change-args} with no pairs is a documented no-op (critic
 * C-contract-r3 resolution).
 *
 * <p>The flag stays dumb: arg-spec lookup goes through the context
 * terminal; when no specs can be resolved (absent terminal facade,
 * unregistered command, undeclared docs) the patch is applied with the
 * literal flag name (leading dashes stripped) as the argument key —
 * downstream engine validation still guards the final map.
 *
 * <p>Stateless and thread-safe; never throws.
 *
 * @since 2.0.0-beta
 */
public class ChangeArgsMetaFlagModule implements LxTerminalMetaFlagInt {

    // CONSTANTS
    private static final List<String> META_FLAG_TOKENS = List.of("--change-args");
    private static final String LONG_PREFIX = "--";

    // CONSTRUCTORS
    public ChangeArgsMetaFlagModule(

    ) {

    }

    // LxTerminalMetaFlagInt
    @Override
    public List<String> fetchMetaFlagTokens() {
        return META_FLAG_TOKENS;
    }

    @Override
    public String fetchMetaFlagSyntax() {
        return "--change-args --arg value ...";
    }

    @Override
    public String fetchMetaFlagDescription() {
        return "Patches command arguments before approval; never self-approves.";
    }

    @Override
    public boolean fetchMetaFlagTakesArguments() {
        return true;
    }

    @Override
    public ProcessingResult<TerminalMetaFlagOutcome> apply(
        TerminalCommandInvocation invocation,
        List<String> flagArguments,
        TerminalMetaFlagContext context
    ) {
        try {
            List<String> pairs = flagArguments != null
                ? flagArguments
                : List.of();

            if (pairs.isEmpty())
                return ProcessingResult.success(LogStatus.MESSAGE,
                    "Meta flag [--change-args] supplied no patch pairs; continuing unchanged.",
                    TerminalMetaFlagOutcome.continueOutcome(null));

            if (invocation == null)
                return ProcessingResult.success(LogStatus.WARNING,
                    "Meta flag [--change-args] applied without an invocation; rejecting.",
                    TerminalMetaFlagOutcome.reject(
                        "--change-args requires a command invocation to patch."));

            List<TerminalCommandArgSpec> argSpecs = resolveArgSpecs(invocation, context);

            Map<String, String> patchedArguments =
                new LinkedHashMap<>(invocation.fetchArguments());

            for (int i = 0; i < pairs.size(); i++) {
                String token = pairs.get(i);

                if (token == null || token.isBlank())
                    continue;

                if (token.startsWith("-")) {
                    int equalsIndex = token.indexOf('=');
                    String flagToken = equalsIndex >= 0
                        ? token.substring(0, equalsIndex)
                        : token;
                    String inlineValue = equalsIndex >= 0
                        ? token.substring(equalsIndex + 1)
                        : null;

                    String value;
                    if (inlineValue != null) {
                        value = inlineValue;
                    }
                    else {
                        if (i + 1 >= pairs.size())
                            return ProcessingResult.success(LogStatus.WARNING,
                                "Meta flag [--change-args] pair [" + flagToken
                                    + "] is missing its value.",
                                TerminalMetaFlagOutcome.reject(
                                    "Missing value for argument [" + flagToken + "]."));

                        value = pairs.get(++i);
                    }

                    String canonicalName = resolveCanonicalName(flagToken, argSpecs);

                    if (canonicalName == null)
                        return ProcessingResult.success(LogStatus.WARNING,
                            "Meta flag [--change-args] references undeclared argument ["
                                + flagToken + "].",
                            TerminalMetaFlagOutcome.reject(
                                "Unknown argument [" + flagToken + "] for command ["
                                    + invocation.fetchCommandName() + "]."));

                    patchedArguments.put(canonicalName, value);
                }
                else {
                    return ProcessingResult.success(LogStatus.WARNING,
                        "Meta flag [--change-args] received bare token [" + token
                            + "]; only --arg value / --arg=value / -a value pairs are accepted.",
                        TerminalMetaFlagOutcome.reject(
                            "Unexpected token [" + token
                                + "]; expected an argument patch pair."));
                }
            }

            TerminalCommandInvocation patchedInvocation =
                new TerminalCommandInvocation(
                    invocation.fetchInvocationId(),
                    invocation.fetchCommandName(),
                    patchedArguments,
                    invocation.fetchApproved(),
                    invocation.fetchRawSegment(),
                    invocation.fetchMaskedSegment()
                );

            return ProcessingResult.success(LogStatus.MESSAGE,
                "Meta flag [--change-args] patched " + patchedArguments.size()
                    + " argument(s) for invocation [" + invocation.fetchInvocationId() + "].",
                TerminalMetaFlagOutcome.continueOutcome(patchedInvocation));
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while applying meta flag [--change-args].", e);
        }
    }

    // resolves the command's declared arg specs through the context
    // terminal; returns null when any link of the chain is absent so
    // callers degrade to literal-name patching
    private static List<TerminalCommandArgSpec> resolveArgSpecs(
        TerminalCommandInvocation invocation,
        TerminalMetaFlagContext context
    ) {
        try {
            LxTerminalInt terminal = context != null
                ? context.fetchTerminal()
                : null;

            if (terminal == null)
                return null;

            LxCommandInt command = terminal.fetchCommand(
                invocation.fetchCommandName());

            if (command == null)
                return null;

            TerminalCommandDocs docs = command.fetchCommandDocs();

            if (docs == null)
                return null;

            return docs.fetchArgs();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while resolving arg specs for [--change-args].", e);
            return null;
        }
    }

    // maps a flag token ("--name", "-a") to the canonical declared arg
    // name; returns null when specs are available and nothing matches,
    // or the literal name (dashes stripped) when specs are unavailable
    private static String resolveCanonicalName(
        String flagToken,
        List<TerminalCommandArgSpec> argSpecs
    ) {
        if (argSpecs != null) {
            for (TerminalCommandArgSpec spec : argSpecs) {
                if (spec == null)
                    continue;

                if (matchesSpec(flagToken, spec))
                    return spec.fetchName();
            }

            // specs resolved but nothing matched — undeclared argument
            return null;
        }

        // no specs available — degrade to the literal flag name
        String literal = flagToken;
        while (literal.startsWith("-"))
            literal = literal.substring(1);

        return literal.isEmpty() ? null : literal;
    }

    private static boolean matchesSpec(
        String flagToken,
        TerminalCommandArgSpec spec
    ) {
        if (flagToken == null || spec == null)
            return false;

        // exact alias match ("-a", "--api-key", custom forms)
        List<String> aliases = spec.fetchAliases();
        if (aliases != null) {
            for (String alias : aliases) {
                if (flagToken.equals(alias))
                    return true;
            }
        }

        // canonical long form "--" + kebab name; the bare name is also
        // accepted defensively (parser normally rejects bare flags)
        String name = spec.fetchName();
        if (name != null) {
            if (flagToken.equals(LONG_PREFIX + name)
                || flagToken.equals(name))
                return true;
        }

        return false;
    }
}
