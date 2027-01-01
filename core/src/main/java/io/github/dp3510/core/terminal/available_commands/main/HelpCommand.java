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
import io.github.dp3510.core.core.LayerDescriptorRegistry;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.terminal.invocation.TerminalCommandArgSpec;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.terminal.tools.CommandDocsFormatterModule;
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// "$ help" — registry-driven command documentation (plan/terminal-rework
// builtin-commands.md §4, layer-grouped restructure). Bare "$ help"
// enumerates every registered command via LxTerminalInt.fetchCommandNames()
// and groups the rows BY SOURCE LAYER first — resolved through
// LayerOutput.resolveCommand (a command's declared fetchCommandLayer()
// wins verbatim; otherwise generic package inference — LAYER-AGNOSTIC,
// core ships no consumer layer names) — in deterministic order: "core"
// first, then descriptor-registered layers in LayerDescriptorRegistry
// registration order, then every other layer alphabetically, with the
// catch-all "app"/"unknown" buckets last. The layer display name comes
// from the registered descriptor's displayName (raw layer id when no
// descriptor declares one). Within each layer the commands
// are grouped into TABLES by category: every command whose canonical name
// ends in "-stats" lands in that layer's single "Statistics" table
// (regardless of the group its docs declare), and every other command lands
// under its TerminalCommandDocs.fetchGroup() label — an "other" category a
// command declares simply becomes its own table, nothing is dropped.
// Commands registered by upper layers appear automatically under their own
// layer section, so consumer "$ help" overlays keep working unchanged.
// "$ help <command>" renders the single command's full docs through the
// SHARED CommandDocsFormatterModule (engine-02) — the same renderer the
// "--help" meta flag uses; this class consumes it, it does not recreate it.
// Rows stay alphabetical inside a table because fetchCommandNames() is
// sorted. The command never reads stdin, so it explicitly overrides
// fetchInteractiveInput() to false (explicit for clarity — the
// LxCommandInt default is false since 2.0.0).
public class HelpCommand implements LxCommandInt {

    // ARGUMENT KEYS
    private static final String ARG_COMMAND = "command";

    // CATEGORIES — the universal stats-consolidation rule applies PER
    // LAYER now: a "*-stats" command lands in its own layer's Statistics
    // table no matter which group its docs declare
    private static final String STATS_CATEGORY = "Statistics";
    private static final String STATS_COMMAND_SUFFIX = "-stats";

    // LAYERS — the generic catch-all buckets; "core" plus the
    // descriptor-registration/alphabetical ordering rule live in
    // orderLayers() (layer-colored-output api-contract §7). These are
    // vocabulary buckets, not consumer names.
    private static final String LAYER_CORE = "core";
    private static final String LAYER_UNKNOWN = "unknown";
    private static final String LAYER_APP = "app";

    // CATEGORIES — fixed display order for the known core categories;
    // every other category (declared by any layer's commands) sorts
    // alphabetically after them, and the DEFAULT_GROUP "Application"
    // bucket stays last of the knowns — same deterministic policy the
    // pre-layer sections used
    private static final List<String> CATEGORY_DISPLAY_ORDER = List.of(
        "Main",
        STATS_CATEGORY,
        "Variables & configuration",
        "Modules",
        "Secrets",
        "Logging",
        "Status",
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
            "var"
        ));

        ArrayList<String> examples = new ArrayList<>();
        examples.add("$ help");
        examples.add("$ help var");

        ArrayList<String> notes = new ArrayList<>();
        notes.add("The listing is registry-driven and grouped by source layer — resolved through the command's declared layer id or generic package inference — with one table per command category inside each layer; every *-stats command is consolidated into its layer's Statistics table, all other commands group under their declared docs group. Each layer's tables are titled in that layer's style.");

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

            // rows bucket two levels deep: source layer (resolved from the
            // registered command instance's class package — the layer IS the
            // section, so no per-row Layer column is needed) then category
            // (the universal *-stats rule or the declared docs group)
            Map<String, Map<String, ArrayList<ArrayList<String>>>> rowsByLayer = new LinkedHashMap<>();
            for (String commandName : commandNames) {
                CommandListingEntry entry = fetchListingEntry(terminal, commandName);

                Map<String, ArrayList<ArrayList<String>>> rowsByCategory = rowsByLayer.get(entry.LAYER);
                if (rowsByCategory == null) {
                    rowsByCategory = new LinkedHashMap<>();
                    rowsByLayer.put(entry.LAYER, rowsByCategory);
                }

                ArrayList<ArrayList<String>> categoryRows = rowsByCategory.get(entry.CATEGORY);
                if (categoryRows == null) {
                    categoryRows = new ArrayList<>();
                    rowsByCategory.put(entry.CATEGORY, categoryRows);
                }

                categoryRows.add(helpRow("[$ " + commandName + "]", entry.DESCRIPTION));
            }

            StringBuilder listing = new StringBuilder("\n=== Commands ===\n\n");
            for (String layer : orderLayers(rowsByLayer.keySet())) {
                String layerDisplay = fetchLayerDisplayName(layer);
                Map<String, ArrayList<ArrayList<String>>> rowsByCategory = rowsByLayer.get(layer);

                for (String category : orderCategories(rowsByCategory.keySet())) {
                    String tableTitle = layerDisplay + " / " + category;
                    // the grouping layer id IS the style layer — the same
                    // generic ids LayerOutput produces everywhere
                    // (layer-colored-output s07): declared fetchCommandLayer()
                    // already won at grouping time, so title style and group
                    // share one id
                    listing.append(Output.formatTable(layer, tableTitle, headers, rowsByCategory.get(category)));
                }
            }

            return listing.toString();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while building the command list.", e);
            return "\n=== Commands ===\n\nCannot build the command list.\n";
        }
    }

    // resolves one registry name into its source layer + category +
    // short description; a command that cannot be resolved or whose docs
    // are absent still lists (contract-01 default: class simple name;
    // ultimate fallback: the command name itself) — one broken command
    // never hides the rest. A "*-stats" name ALWAYS lands in its layer's
    // Statistics category no matter which group its docs declare — that
    // is the universal stats-consolidation rule, applied per layer
    private CommandListingEntry fetchListingEntry(
        LxTerminalInt terminal,
        String commandName
    ) {
        try {
            LxCommandInt command = terminal.fetchCommand(commandName);
            TerminalCommandDocs docs = command == null ? null : command.fetchCommandDocs();

            String category = docs == null
                ? TerminalCommandDocs.DEFAULT_GROUP
                : docs.fetchGroup();

            String description = resolveShortDescription(command, docs, commandName);
            String layer = resolveCommandLayer(command);

            if (isStatsCommand(commandName))
                return new CommandListingEntry(layer, STATS_CATEGORY, description);

            return new CommandListingEntry(layer, category, description);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while resolving the documentation of command [" + commandName + "]; listing it with a fallback description.", e);
            if (isStatsCommand(commandName))
                return new CommandListingEntry(LAYER_UNKNOWN, STATS_CATEGORY, commandName);
            return new CommandListingEntry(LAYER_UNKNOWN, TerminalCommandDocs.DEFAULT_GROUP, commandName);
        }
    }

    // the stats type rule: the canonical kebab registry name decides —
    // "all-stats", "gpu-stats", "lab-stats", "designer-stats" etc. all end
    // in "-stats"; a bare "stats" name is not produced by the kebab
    // conventions but is accepted for completeness
    private static boolean isStatsCommand(
        String commandName
    ) {
        try {
            return commandName != null
                && (commandName.endsWith(STATS_COMMAND_SUFFIX)
                    || commandName.equals("stats"));
        }
        catch (Exception e) {
            return false;
        }
    }

    // source-layer attribution for the Statistics table. The command
    // registry stores bare LxCommandInt instances with no per-command
    // owner metadata (placeCommand has no layer parameter and every
    // registration shares the same registry owner), so the honest
    // provenance signal is LayerOutput's unified resolution: a command's
    // DECLARED fetchCommandLayer() wins verbatim, otherwise generic
    // package inference applies —
    //   io.github.dp3510.core.*   -> "core"
    //   io.github.dp3510.<seg>.*  -> "<seg>" kebab-cased (first segment)
    //   anything else             -> "app" (consumer/L2 application code)
    //   unresolvable              -> "unknown"
    // Package-private static so hermetic tests can exercise the mapping
    // without fabricating classloaders
    static String resolveCommandLayer(
        String packageName
    ) {
        try {
            return LayerOutput.resolvePackageName(packageName);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while resolving the command layer for package [" + packageName + "].", e);
            return LAYER_UNKNOWN;
        }
    }

    // the command-instance overload routes through LayerOutput.
    // resolveCommand — the fetchCommandLayer()-AWARE entry point
    // (layer-colored-output api-contract §1/§7, rev-4.1 F1): a declared
    // layer id wins for $ help GROUPING exactly as it wins for styling,
    // so no per-provenance divergence survives on the help surface
    private static String resolveCommandLayer(
        LxCommandInt command
    ) {
        try {
            return LayerOutput.resolveCommand(command);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while resolving the command layer for ["
                    + (command == null ? "null" : command.getClass().getName()) + "].", e);
            return LAYER_UNKNOWN;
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

    // layer section order (layer-colored-output api-contract §7, rev-4.1
    // F5 edge cases pinned): "core" first when present, then every layer
    // WITH a registered LayerDescriptorRegistry descriptor in REGISTRATION
    // order (= bootstrap/registration call order — deterministic per
    // composition), then all remaining resolved layers alphabetically,
    // and the catch-all "app"/"unknown" buckets always last — even when a
    // descriptor is registered for them (the descriptor still wins the
    // display name and style; ordering is a presentation bucket rule,
    // not a declaration veto). Descriptor ids absent from the resolved
    // command set are skipped.
    private List<String> orderLayers(
        Set<String> layers
    ) {
        try {
            ArrayList<String> ordered = new ArrayList<>();

            if (layers.contains(LAYER_CORE))
                ordered.add(LAYER_CORE);

            // descriptor-registered layers in registration order —
            // except the forced-last catch-all buckets and "core"
            // (already pinned first above)
            for (LayerDescriptorRegistry.Descriptor descriptor : fetchLayerDescriptors()) {
                String layerId = descriptor.layerId();

                if (layers.contains(layerId)
                    && !ordered.contains(layerId)
                    && !LAYER_APP.equals(layerId)
                    && !LAYER_UNKNOWN.equals(layerId))
                    ordered.add(layerId);
            }

            ArrayList<String> otherLayers = new ArrayList<>();
            for (String layer : layers) {
                if (!ordered.contains(layer)
                    && !LAYER_APP.equals(layer)
                    && !LAYER_UNKNOWN.equals(layer))
                    otherLayers.add(layer);
            }

            Collections.sort(otherLayers);
            ordered.addAll(otherLayers);

            if (layers.contains(LAYER_APP))
                ordered.add(LAYER_APP);
            if (layers.contains(LAYER_UNKNOWN))
                ordered.add(LAYER_UNKNOWN);

            return ordered;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while ordering the command layers.", e);
            return new ArrayList<>(layers);
        }
    }

    // display-name seam (layer-colored-output api-contract §7, rev-4.1
    // F4 — a PRIVATE scan, no new public API): the registered
    // descriptor's displayName when present, else the raw layer id —
    // until a consumer declares, a layer shows its generic id
    private static String fetchLayerDisplayName(
        String layerId
    ) {
        try {
            for (LayerDescriptorRegistry.Descriptor descriptor : fetchLayerDescriptors()) {
                if (layerId.equals(descriptor.layerId())
                    && descriptor.displayName() != null
                    && !descriptor.displayName().isBlank())
                    return descriptor.displayName();
            }

            return layerId;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while resolving the display name of layer [" + layerId + "].", e);
            return layerId;
        }
    }

    // detached descriptor snapshot — the ordering/display scan source;
    // LayerDescriptorRegistry.resolve() -> null is the honest absent-
    // registry contract and yields an empty register
    private static List<LayerDescriptorRegistry.Descriptor> fetchLayerDescriptors() {
        try {
            LayerDescriptorRegistry registry = LayerDescriptorRegistry.resolve();

            return registry == null ? List.of() : registry.snapshot();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while snapshotting the layer descriptor registry.", e);
            return List.of();
        }
    }

    // category table order inside one layer section: fixed order for the
    // known categories, then alphabetical for the rest
    private List<String> orderCategories(
        Set<String> categories
    ) {
        try {
            ArrayList<String> ordered = new ArrayList<>();

            // known categories in their fixed display order
            for (String knownCategory : CATEGORY_DISPLAY_ORDER) {
                if (categories.contains(knownCategory))
                    ordered.add(knownCategory);
            }

            // every other category alphabetically after them
            ArrayList<String> otherCategories = new ArrayList<>();
            for (String category : categories) {
                if (!CATEGORY_DISPLAY_ORDER.contains(category))
                    otherCategories.add(category);
            }

            Collections.sort(otherCategories);
            ordered.addAll(otherCategories);

            return ordered;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while ordering the command categories.", e);
            return new ArrayList<>(categories);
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

        public final String LAYER;
        public final String CATEGORY;
        public final String DESCRIPTION;

        public CommandListingEntry(
            String layer,
            String category,
            String description
        ) {
            this.LAYER = layer;
            this.CATEGORY = category;
            this.DESCRIPTION = description;
        }
    }
}
