package io.github.dp3510.core.terminal.available_commands.main;
// java
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.interfaces.terminal.LxTerminalInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.terminal.invocation.TerminalCommandArgSpec;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.terminal.tools.CommandDocsFormatterModule;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// "$ help" — registry-driven command documentation (plan/terminal-rework
// builtin-commands.md §4). Bare "$ help" enumerates every registered
// command via LxTerminalInt.fetchCommandNames() and groups the rows by
// each command's TerminalCommandDocs.fetchGroup() — commands registered
// by upper layers appear automatically, so consumer "$ help" overlays
// keep working unchanged. "$ help <command>" renders the single
// command's full docs through the SHARED CommandDocsFormatterModule
// (engine-02) — the same renderer the "--help" meta flag uses; this
// class consumes it, it does not recreate it. Group order is fixed for
// the core groups (Main -> Status -> Modules & secrets management ->
// Application) with remaining groups alphabetical; rows stay
// alphabetical inside a group because fetchCommandNames() is sorted.
// The command never reads stdin, so it explicitly overrides
// fetchInteractiveInput() to false (the LxCommandInt default is true
// for backward compatibility — see contract-01).
public class HelpCommand implements LxCommandInt {

    // ARGUMENT KEYS
    private static final String ARG_COMMAND = "command";

    // GROUPS — fixed display order for the known groups; every other
    // group sorts alphabetically after them (spec §4: first-registered
    // order is fragile, fixed order then alphabetical is deterministic)
    private static final List<String> GROUP_DISPLAY_ORDER = List.of(
        "Main",
        "Status",
        "Modules & secrets management",
        TerminalCommandDocs.DEFAULT_GROUP
    );

    // VARIABLES
    private final CommandDocsFormatterModule docsFormatter = new CommandDocsFormatterModule();

    // CONSTRUCTORS
    public HelpCommand(

    ) {

    }

    // OTHER
    @Override
    public ProcessingResult<Boolean> processing(
        TerminalCommandInvocation invocation
    ) {
        try {
            LxTerminalInt terminal = ModuleManager.getTerminal();

            if (terminal == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot print the command help because the TERMINAL module is not available.", false);

            String targetCommand = fetchSuppliedCommandName(invocation);

            if (targetCommand != null)
                return printCommandDocs(terminal, targetCommand);

            return printCommandListing(terminal);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [HelpCommand].", e);
        }
    }

    // the single interactive-input slot is for commands that read stdin;
    // help is a pure arg-map command and must not occupy it
    @Override
    public boolean fetchInteractiveInput() {
        return false;
    }

    @Override
    public TerminalCommandDocs fetchCommandDocs() {
        ArrayList<TerminalCommandArgSpec> args = new ArrayList<>();
        args.add(new TerminalCommandArgSpec(
            ARG_COMMAND,
            null,
            false,
            true,
            false,
            "name of the command whose full documentation is shown; when omitted every registered command is listed",
            "env-var"
        ));

        ArrayList<String> examples = new ArrayList<>();
        examples.add("$ help");
        examples.add("$ help env-var");

        ArrayList<String> notes = new ArrayList<>();
        notes.add("The listing is registry-driven: commands registered by upper layers appear automatically under their declared docs group.");

        return TerminalCommandDocs.of(
            "Main",
            "outputs all available commands.",
            "Lists every registered terminal command grouped by documentation group, or shows the full documentation of a single command when the optional command argument is supplied.",
            args,
            examples,
            notes
        );
    }

    // legacy seam kept for upper-layer help overlays: consumer L1/L2
    // HelpCommand classes concatenate this text with their own sections.
    // The listing is now registry-driven, so the text is rendered lazily
    // against the live terminal registry instead of being precomputed in
    // the constructor; an absent terminal yields an empty string plus an
    // error log (the old static table no longer exists).
    public String fetchCommandText() {
        try {
            LxTerminalInt terminal = ModuleManager.getTerminal();

            if (terminal == null) {
                ProcessingResult.error(LogStatus.ERROR,
                    "Cannot render the command list because the TERMINAL module is not available.");
                return "";
            }

            return buildListingText(terminal);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while rendering the command list.", e);
            return "";
        }
    }

    // HELP <cmd>
    private ProcessingResult<Boolean> printCommandDocs(
        LxTerminalInt terminal,
        String commandName
    ) {
        try {
            LxCommandInt command = terminal.fetchCommand(commandName);

            if (command == null)
                return ProcessingResult.error(LogStatus.WARNING,
                    "Cannot show the documentation of [" + commandName + "] because the command is not registered.", false);

            TerminalCommandDocs docs = command.fetchCommandDocs();
            String rendered = this.docsFormatter.formatCommandDocs(
                normalizeDisplayName(commandName), docs);

            LogOutputModule.getInstance().printCommandOutput(rendered);

            return ProcessingResult.successWithoutOutput(LogStatus.INFO,
                "The command documentation was printed.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while printing the documentation of command [" + commandName + "].", e);
        }
    }

    // bare HELP — registry listing grouped by docs group
    private ProcessingResult<Boolean> printCommandListing(
        LxTerminalInt terminal
    ) {
        try {
            LogOutputModule.getInstance().printCommandOutput(buildListingText(terminal));

            return ProcessingResult.successWithoutOutput(LogStatus.INFO,
                "The command list was printed.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while printing the command list.", e);
        }
    }

    private String buildListingText(
        LxTerminalInt terminal
    ) {
        try {
            List<String> commandNames = terminal.fetchCommandNames();

            if (commandNames == null || commandNames.isEmpty())
                return "\n=== Commands ===\n\nNo commands are registered.\n";

            ArrayList<String> headers = new ArrayList<>();
            headers.add("Command");
            headers.add("Description");

            // fetchCommandNames() is an immutable sorted snapshot, so
            // appending rows in iteration order keeps every group
            // alphabetical internally
            Map<String, ArrayList<ArrayList<String>>> rowsByGroup = new LinkedHashMap<>();
            for (String commandName : commandNames) {
                CommandListingEntry entry = fetchListingEntry(terminal, commandName);

                ArrayList<ArrayList<String>> groupRows = rowsByGroup.get(entry.GROUP);
                if (groupRows == null) {
                    groupRows = new ArrayList<>();
                    rowsByGroup.put(entry.GROUP, groupRows);
                }

                groupRows.add(helpRow("[$ " + commandName + "]", entry.DESCRIPTION));
            }

            StringBuilder listing = new StringBuilder("\n=== Commands ===\n\n");
            for (String group : orderGroups(rowsByGroup.keySet()))
                listing.append(Output.formatTable(group, headers, rowsByGroup.get(group)));

            return listing.toString();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while building the command list.", e);
            return "\n=== Commands ===\n\nCannot build the command list.\n";
        }
    }

    // resolves one registry name into its docs group + short description;
    // a command that cannot be resolved or whose docs are absent still
    // lists (contract-01 default: class simple name; ultimate fallback:
    // the command name itself) — one broken command never hides the rest
    private CommandListingEntry fetchListingEntry(
        LxTerminalInt terminal,
        String commandName
    ) {
        try {
            LxCommandInt command = terminal.fetchCommand(commandName);
            TerminalCommandDocs docs = command == null ? null : command.fetchCommandDocs();

            String group = docs == null
                ? TerminalCommandDocs.DEFAULT_GROUP
                : docs.fetchGroup();

            String description = resolveShortDescription(command, docs, commandName);

            return new CommandListingEntry(group, description);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while resolving the documentation of command [" + commandName + "]; listing it with a fallback description.", e);
            return new CommandListingEntry(TerminalCommandDocs.DEFAULT_GROUP, commandName);
        }
    }

    private String resolveShortDescription(
        LxCommandInt command,
        TerminalCommandDocs docs,
        String commandName
    ) {
        try {
            if (docs != null
                && docs.fetchShortDescription() != null
                && !docs.fetchShortDescription().isBlank())
                return docs.fetchShortDescription();

            if (command != null)
                return command.getClass().getSimpleName();

            return commandName;
        }
        catch (Exception e) {
            return commandName;
        }
    }

    // fixed order for the known groups, then alphabetical for the rest
    private List<String> orderGroups(
        Set<String> groups
    ) {
        try {
            ArrayList<String> ordered = new ArrayList<>();

            // known groups in their fixed display order
            for (String knownGroup : GROUP_DISPLAY_ORDER) {
                if (groups.contains(knownGroup))
                    ordered.add(knownGroup);
            }

            // every other group alphabetically after them
            ArrayList<String> otherGroups = new ArrayList<>();
            for (String group : groups) {
                if (!GROUP_DISPLAY_ORDER.contains(group))
                    otherGroups.add(group);
            }

            Collections.sort(otherGroups);
            ordered.addAll(otherGroups);

            return ordered;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while ordering the command groups.", e);
            return new ArrayList<>(groups);
        }
    }

    // reads the optional positional "command" arg; null/blank means
    // "not supplied" and falls back to the full registry listing
    private String fetchSuppliedCommandName(
        TerminalCommandInvocation invocation
    ) {
        try {
            if (invocation == null)
                return null;

            String commandName = invocation.fetchArguments().get(ARG_COMMAND);
            if (commandName == null)
                return null;

            commandName = commandName.trim();
            if (commandName.isEmpty())
                return null;

            return commandName;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while reading the supplied command name argument.", e);
            return null;
        }
    }

    // the formatter prints "Usage: $ <name>" — strip a cosmetic "$"
    // prefix the user may have typed so the header stays canonical
    private String normalizeDisplayName(
        String commandName
    ) {
        try {
            String normalized = commandName.trim();

            if (normalized.startsWith("$"))
                normalized = normalized.substring(1).trim();

            return normalized.isEmpty() ? "command" : normalized;
        }
        catch (Exception e) {
            return "command";
        }
    }

    // TOOLS
    private static ArrayList<String> helpRow(
        String command,
        String description
    ) {
        ArrayList<String> row = new ArrayList<>();
        row.add(command);
        row.add(description);
        return row;
    }

    // INTERNAL TYPES
    private static class CommandListingEntry {

        public final String GROUP;
        public final String DESCRIPTION;

        public CommandListingEntry(
            String group,
            String description
        ) {
            this.GROUP = group;
            this.DESCRIPTION = description;
        }
    }
}
