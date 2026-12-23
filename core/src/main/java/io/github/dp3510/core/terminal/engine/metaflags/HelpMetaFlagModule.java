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
 * Built-in {@code --help} meta flag (command-contract §1.5): renders the
 * pending command's {@code fetchCommandDocs()} through the shared
 * {@link CommandDocsFormatterModule} and returns a SHOW_HELP outcome —
 * the segment is NOT executed and never reaches approval. Only the
 * long token {@code --help} is registered (no {@code -h} alias, per the
 * contract decision).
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
public class HelpMetaFlagModule implements LxTerminalMetaFlagInt {

    // CONSTANTS
    private static final List<String> META_FLAG_TOKENS = List.of("--help");

    // VARIABLES
    private final CommandDocsFormatterModule DOCS_FORMATTER;

    // CONSTRUCTORS
    public HelpMetaFlagModule(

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
        return "--help";
    }

    @Override
    public String fetchMetaFlagDescription() {
        return "Prints the command's help documentation instead of executing it.";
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
                String message = "Meta flag [--help] cannot render docs: no terminal facade in context.";
                return ProcessingResult.error(LogStatus.WARNING, message,
                    TerminalMetaFlagOutcome.reject(message));
            }

            String commandName = invocation != null
                ? invocation.fetchCommandName()
                : null;

            if (commandName == null || commandName.isBlank())
                return ProcessingResult.success(LogStatus.WARNING,
                    "Meta flag [--help] applied without a command name; rejecting.",
                    TerminalMetaFlagOutcome.reject(
                        "--help requires a command to describe."));

            LxCommandInt command = terminal.fetchCommand(commandName);

            if (command == null)
                return ProcessingResult.success(LogStatus.WARNING,
                    "Meta flag [--help] cannot resolve command [" + commandName + "].",
                    TerminalMetaFlagOutcome.reject(
                        "Unknown command [" + commandName + "]."));

            TerminalCommandDocs docs = command.fetchCommandDocs();
            String helpText = DOCS_FORMATTER.formatCommandDocs(commandName, docs);

            return ProcessingResult.success(LogStatus.MESSAGE,
                "Meta flag [--help] rendered docs for command [" + commandName + "].",
                TerminalMetaFlagOutcome.showHelp(helpText));
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while applying meta flag [--help].", e);
        }
    }
}
