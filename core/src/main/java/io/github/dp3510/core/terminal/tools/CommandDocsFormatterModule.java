package io.github.dp3510.core.terminal.tools;
// java
import java.util.ArrayList;
import java.util.List;
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.interfaces.terminal.LxTerminalInt;
import io.github.dp3510.core.terminal.invocation.TerminalCommandArgSpec;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

/**
 * Shared renderer for {@link TerminalCommandDocs}: produces the full
 * per-command help text consumed by BOTH the {@code --help} meta flag
 * (engine-02) and the registry-driven {@code help <cmd>} command
 * (builtin-commands.md §4). Standalone — it has NO dependency on the
 * engine parser/controller classes so either consumer can use it.
 *
 * <p>Output follows the strict terminal conventions: section headers render
 * through {@link Output#formatSectionHeader} — the shared decorated-title
 * path ({@code === name ===} plus the visible-width ruler, layer-styled by
 * the DOCUMENTED command's resolved layer id) — and the declared-argument
 * table renders through {@link Output#formatTable} (fixed-width columns,
 * {@code ~} truncation). The formatter is stateless and safe to share.
 *
 * <p>Sensitive arguments ({@link TerminalCommandArgSpec#fetchSensitive()}
 * {@code == true}) never expose example values: the Example column
 * renders the fixed {@code "***"} mask token — the same token the
 * parser uses for {@code maskedSegment} (ruling R2 / contract §1.4).
 *
 * @since 2.0.0-beta
 */
public class CommandDocsFormatterModule {

    // CONSTRUCTORS
    public CommandDocsFormatterModule(

    ) {

    }

    // TOOLS
    /**
     * Renders the complete help text for one command: header with the
     * canonical command name, usage line, short/long description, the
     * declared-argument table (only when args are declared), then
     * examples and notes sections (only when present).
     *
     * @param commandName normalized bare command name (e.g.
     *        {@code "var"}); {@code null}/empty degrades to
     *        {@code "command"}
     * @param docs the command's declared docs; {@code null} renders a
     *        "no documentation" notice instead of throwing
     * @return the rendered help text; never {@code null}
     */
    public String formatCommandDocs(
        String commandName,
        TerminalCommandDocs docs
    ) {
        try {
            String resolvedName = resolveCommandName(commandName);
            String layerId = resolveDocsLayer(commandName);

            if (docs == null)
                return Output.formatSectionHeader(layerId, resolvedName)
                    + "No documentation is declared for command ["
                    + resolvedName + "].\n";

            StringBuilder rendered = new StringBuilder();

            rendered.append(Output.formatSectionHeader(layerId, resolvedName));
            rendered.append("Usage: $ ").append(resolvedName);
            if (!docs.fetchArgs().isEmpty())
                rendered.append(" [arguments]");
            rendered.append('\n');

            appendDescription(rendered, docs);
            appendArgumentsTable(rendered, layerId, docs);
            appendListSection(rendered, layerId, "Examples", docs.fetchExamples());
            appendListSection(rendered, layerId, "Notes", docs.fetchNotes());

            return rendered.toString();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while formatting command docs [" + commandName + "].", e);
            return Output.formatSectionHeader(null, "command")
                + "Cannot format the command documentation.\n";
        }
    }

    /**
     * Renders the SHORT argument summary consumed by the {@code --opt}
     * meta flag: a header line with the command name plus a compact
     * argument table — argument cell and description ONLY. NO usage
     * line, NO short/long description, NO examples and NO notes
     * sections (the compact variant of {@link #formatCommandDocs}).
     *
     * <p>The argument cell folds the markers the full Arguments table
     * renders as separate columns into one cell: {@code name}, then
     * {@code (aliases: a, b)} when aliases are declared, then
     * {@code [required]} / {@code [positional]} markers — the same
     * primitives ({@link #formatAliases}, required/positional flags)
     * the full table uses.
     *
     * @param commandName normalized bare command name (e.g.
     *        {@code "var"}); {@code null}/empty degrades to
     *        {@code "command"}
     * @param docs the command's declared docs; {@code null} renders a
     *        "no documentation" notice instead of throwing
     * @return the rendered summary text; never {@code null}
     */
    public String formatArgsSummary(
        String commandName,
        TerminalCommandDocs docs
    ) {
        try {
            String resolvedName = resolveCommandName(commandName);
            String layerId = resolveDocsLayer(commandName);

            if (docs == null)
                return Output.formatSectionHeader(layerId, resolvedName)
                    + "No documentation is declared for command ["
                    + resolvedName + "].\n";

            StringBuilder rendered = new StringBuilder();

            rendered.append(Output.formatSectionHeader(layerId, resolvedName));

            List<TerminalCommandArgSpec> args = docs.fetchArgs();
            if (args == null || args.isEmpty()) {
                rendered.append("This command declares no arguments.\n");
                return rendered.toString();
            }

            ArrayList<String> headers = new ArrayList<>();
            headers.add("Argument");
            headers.add("Description");

            ArrayList<ArrayList<String>> rows = new ArrayList<>();
            for (TerminalCommandArgSpec arg : args) {
                if (arg == null)
                    continue;

                ArrayList<String> row = new ArrayList<>();
                row.add(formatArgumentSummaryCell(arg));
                row.add(nullToEmpty(arg.fetchDescription()));
                rows.add(row);
            }

            // formatTable emits its own decorated "Arguments" header
            rendered.append(Output.formatTable(layerId, "Arguments", headers, rows));

            return rendered.toString();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while formatting args summary [" + commandName + "].", e);
            return Output.formatSectionHeader(null, "command")
                + "Cannot format the command documentation.\n";
        }
    }

    private static String resolveCommandName(
        String commandName
    ) {
        if (commandName == null || commandName.isBlank())
            return "command";

        return commandName.trim();
    }

    // the documented command's layer owns its help-doc section styling
    // (layer-colored-output api-contract: a help-doc section belongs to
    // the COMMAND's layer, not the formatter's own core package):
    // resolve the registry command by name through the SAME
    // LayerOutput.resolveCommand entry point $ help grouping and title
    // styling use — a declared fetchCommandLayer() wins, else generic
    // package inference. An absent terminal, an unregistered name, or a
    // null command yields null -> the Output layer overloads' plain-
    // title opt-out; we never guess "core" for a doc we cannot
    // attribute. fetchCommand accepts the bare kebab name and the
    // legacy "$"-prefixed alias, so both caller shapes resolve.
    private static String resolveDocsLayer(
        String commandName
    ) {
        try {
            if (commandName == null || commandName.isBlank())
                return null;

            LxTerminalInt terminal = ModuleManager.getTerminal();
            if (terminal == null)
                return null;

            LxCommandInt command = terminal.fetchCommand(commandName);
            if (command == null)
                return null;

            return LayerOutput.resolveCommand(command);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while resolving the docs layer of command [" + commandName + "].", e);
            return null;
        }
    }

    private static void appendDescription(
        StringBuilder rendered,
        TerminalCommandDocs docs
    ) {
        String shortDescription = docs.fetchShortDescription();
        if (shortDescription != null && !shortDescription.isBlank())
            rendered.append(shortDescription.trim()).append('\n');

        String longDescription = docs.fetchLongDescription();
        if (longDescription != null && !longDescription.isBlank()) {
            rendered.append('\n').append(longDescription.trim()).append('\n');
        }
    }

    private static void appendArgumentsTable(
        StringBuilder rendered,
        String layerId,
        TerminalCommandDocs docs
    ) {
        List<TerminalCommandArgSpec> args = docs.fetchArgs();
        if (args == null || args.isEmpty())
            return;

        ArrayList<String> headers = new ArrayList<>();
        headers.add("Argument");
        headers.add("Aliases");
        headers.add("Req");
        headers.add("Positional");
        headers.add("Description");
        headers.add("Example");

        ArrayList<ArrayList<String>> rows = new ArrayList<>();
        for (TerminalCommandArgSpec arg : args) {
            if (arg == null)
                continue;

            ArrayList<String> row = new ArrayList<>();
            row.add(nullToEmpty(arg.fetchName()));
            row.add(formatAliases(arg.fetchAliases()));
            row.add(arg.fetchRequired() ? "yes" : "");
            row.add(arg.fetchPositional() ? "yes" : "");
            row.add(nullToEmpty(arg.fetchDescription()));
            row.add(formatExample(arg));
            rows.add(row);
        }

        // formatTable emits its own decorated "Arguments" header
        rendered.append(Output.formatTable(layerId, "Arguments", headers, rows));
    }

    private static void appendListSection(
        StringBuilder rendered,
        String layerId,
        String sectionName,
        List<String> entries
    ) {
        if (entries == null || entries.isEmpty())
            return;

        rendered.append(Output.formatSectionHeader(layerId, sectionName));
        for (String entry : entries) {
            if (entry == null)
                continue;

            rendered.append("- ").append(entry.trim()).append('\n');
        }
    }

    // compact single-cell form of the full args-table columns for the
    // --opt summary: name, declared aliases, required/positional markers
    private static String formatArgumentSummaryCell(
        TerminalCommandArgSpec arg
    ) {
        StringBuilder cell = new StringBuilder(nullToEmpty(arg.fetchName()));

        String aliases = formatAliases(arg.fetchAliases());
        if (!"-".equals(aliases))
            cell.append(" (aliases: ").append(aliases).append(')');

        if (arg.fetchRequired())
            cell.append(" [required]");

        if (arg.fetchPositional())
            cell.append(" [positional]");

        return cell.toString();
    }

    private static String formatAliases(
        List<String> aliases
    ) {
        if (aliases == null || aliases.isEmpty())
            return "-";

        StringBuilder joined = new StringBuilder();
        for (String alias : aliases) {
            if (alias == null || alias.isBlank())
                continue;

            if (joined.length() > 0)
                joined.append(", ");

            joined.append(alias.trim());
        }

        return joined.length() > 0 ? joined.toString() : "-";
    }

    // sensitive args never expose example values — the fixed "***" mask
    // token matches the parser's maskedSegment convention (ruling R2)
    private static String formatExample(
        TerminalCommandArgSpec arg
    ) {
        if (arg.fetchSensitive())
            return "***";

        return nullToEmpty(arg.fetchExample());
    }

    private static String nullToEmpty(
        String value
    ) {
        return value == null ? "" : value;
    }
}
