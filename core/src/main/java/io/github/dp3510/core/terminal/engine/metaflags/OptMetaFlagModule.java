package io.github.dp3510.core.terminal.engine.metaflags;
// java
import java.util.List;
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.interfaces.commands.LxTerminalMetaFlagInt;
import io.github.dp3510.core.interfaces.terminal.LxTerminalInt;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.terminal.invocation.TerminalMetaFlagContext;
import io.github.dp3510.core.terminal.invocation.TerminalMetaFlagOutcome;
import io.github.dp3510.core.terminal.tools.CommandDocsFormatterModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

/**
 * Built-in {@code --opt} meta flag (command-contract §1.5, sibling of
 * {@code --help}): renders the pending command's declared argument
 * summary through {@link CommandDocsFormatterModule#formatArgsSummary}
 * — a compact arg-name/description table with NO long description,
 * examples or notes — and returns a SHOW_HELP outcome: the segment is
 * NOT executed and never reaches approval. Only the long token
 * {@code --opt} is registered (no short alias, per the contract
 * decision).
 *
 * <p>The command/docs lookup goes through
 * {@link TerminalMetaFlagContext#fetchTerminal()} so the flag stays
 * dumb and hermetically testable; an absent terminal facade degrades
 * to an error {@link ProcessingResult} carrying a REJECT outcome, an
 * unresolvable command name degrades to a REJECT outcome, and absent
 * docs render the formatter's "no documentation" notice.
 *
 * <p>Stateless and thread-safe; never throws.
 *
 * @since 2.0.0-beta
 */
public class OptMetaFlagModule implements LxTerminalMetaFlagInt {

    // CONSTANTS
    private static final List<String> META_FLAG_TOKENS = List.of("--opt");

    // VARIABLES
    private final CommandDocsFormatterModule DOCS_FORMATTER;

    // CONSTRUCTORS
    public OptMetaFlagModule(

    ) {
        this.DOCS_FORMATTER = new CommandDocsFormatterModule();
    }

    // LxTerminalMetaFlagInt
    @Override
    public List<String> fetchMetaFlagTokens() {
        return META_FLAG_TOKENS;
    }

    @Override
    public String fetchMetaFlagSyntax() {
        return "--opt";
    }

    @Override
    public String fetchMetaFlagDescription() {
        return "Prints a short argument summary for the command instead of executing it.";
    }

    @Override
    public boolean fetchMetaFlagTakesArguments() {
        return false;
    }

    @Override
    public ProcessingResult<TerminalMetaFlagOutcome> apply(
        TerminalCommandInvocation invocation,
        List<String> flagArguments,
        TerminalMetaFlagContext context
    ) {
        try {
            LxTerminalInt terminal = context != null
                ? context.fetchTerminal()
                : null;

            if (terminal == null) {
                String message = "Meta flag [--opt] cannot render docs: no terminal facade in context.";
                return ProcessingResult.error(LogStatus.WARNING, message,
                    TerminalMetaFlagOutcome.reject(message));
            }

            String commandName = invocation != null
                ? invocation.fetchCommandName()
                : null;

            if (commandName == null || commandName.isBlank())
                return ProcessingResult.success(LogStatus.WARNING,
                    "Meta flag [--opt] applied without a command name; rejecting.",
                    TerminalMetaFlagOutcome.reject(
                        "--opt requires a command to describe."));

            LxCommandInt command = terminal.fetchCommand(commandName);

            if (command == null)
                return ProcessingResult.success(LogStatus.WARNING,
                    "Meta flag [--opt] cannot resolve command [" + commandName + "].",
                    TerminalMetaFlagOutcome.reject(
                        "Unknown command [" + commandName + "]."));

            TerminalCommandDocs docs = command.fetchCommandDocs();
            String summaryText = DOCS_FORMATTER.formatArgsSummary(commandName, docs);

            return ProcessingResult.success(LogStatus.MESSAGE,
                "Meta flag [--opt] rendered args summary for command [" + commandName + "].",
                TerminalMetaFlagOutcome.showHelp(summaryText));
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while applying meta flag [--opt].", e);
        }
    }
}
