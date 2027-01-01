package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.config.CoreVarBootstrap;
import io.github.dp3510.core.config.DotConfOverlay;
import io.github.dp3510.core.config.DotConfSpec;
import io.github.dp3510.core.config.DotConfSpecRegistry;
import io.github.dp3510.core.config.VarBootstrapReport;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.VariablesConfigurationsModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// "$ var-stats" — prints EVERY effective VARIABLES_* value: the
// knobs owned by VariablesConfigurationsModule (the
// variables/.conf machinery's own configurations module — residency
// bounds plus the default precedence order), PLUS the var-resolution
// OBSERVABILITY the knobs alone cannot answer: which var SOURCES are
// active (env/file/args), the effective precedence order, and the
// config FILE PATHS actually consulted — the latched
// CoreVarBootstrap VarBootstrapReport ("Var sources" section:
// --config-file entries, --config-manifest entries and the
// manifest-expanded file specs, all resolved to absolute paths) and
// every registered DotConfSpec's resolved shipped/overlay dirs with
// the .conf files present in each layer ("Config file layers"
// section). The module is resolved lazily through ModuleManager; an
// absent module falls back to its no-arg defaults (the
// absent-module-defaults pattern) and the section reports the module
// as INACTIVE so the operator can tell var-resolved values from
// hardcoded defaults. An absent bootstrap report likewise reports
// INACTIVE — env-only/System vars are then the only resolved source.
// Paths and source names only — variable VALUES are never printed.
// This command never reads interactive input, so it explicitly
// overrides fetchInteractiveInput() to false (explicit for clarity —
// the LxCommandInt default is false since 2.0.0).
public class VariablesStatsCommand implements LxCommandInt {

    // CONSTRUCTORS
    public VariablesStatsCommand(

    ) {

    }

    // OTHER
    @Override
    public ProcessingResult<Boolean> processing(
        TerminalCommandInvocation invocation
    ) {
        try {
            printVariablesConfigurationSection();
            printVarSourcesSection();
            printConfigFileLayersSection();

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The variables stats were printed.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [VariablesStatsCommand].", e);
        }
    }

    // the single interactive-input slot is for commands that read stdin;
    // var-stats is a pure arg-map stats dump and must not occupy it
    @Override
    public boolean fetchInteractiveInput() {
        return false;
    }

    @Override
    public TerminalCommandDocs fetchCommandDocs() {
        return TerminalCommandDocs.of(
            "Status",
            "Prints every effective VARIABLES_* configuration value plus the var-source and config-file observability report.",
            "Prints three sections: \"Variables configuration\" (every effective VARIABLES_* var knob — residency bounds and the default precedence order from VariablesConfigurationsModule — with module registration state and the ARE_SET flag), \"Var sources\" (the latched CoreVarBootstrap report: active env/file/args sources, the effective precedence order, --config-dir, explicit --config-file entries with resolved paths, every --config-manifest entry with its resolved path plus the file specs each manifest expanded to with their resolved paths, and the runtime.conf path — INACTIVE when bootstrap never ran), and \"Config file layers\" (a DOTCONF_SPECS summary section plus one layer-styled \"<app> config file layers\" section per registered DotConfSpec with its resolved shipped/overlay dirs, the .conf files present in each layer, and manifest files missing from both). Paths and source names only — never values. Every section and table title is styled by the owning layer.",
            null,
            null,
            null
        );
    }

    private void printVariablesConfigurationSection() {
        try {
            VariablesConfigurationsModule variablesConfigurationsModule =
                ModuleManager.getVariablesConfigurations();

            // getVariablesConfigurations() falls back to a shared
            // default instance when the module is absent — distinguish
            // the latched module from the fallback by checking the
            // registry entry itself (peek-based, never constructs it)
            io.github.dp3510.core.core.ModuleManagerModule registry =
                ModuleManager.peekModuleRegistry();
            boolean moduleRegistered = registry != null
                && registry.getModule(VariablesConfigurationsModule.class) != null;

            LinkedHashMap<String, Object> rows = new LinkedHashMap<>();
            rows.put("VARIABLES_CONFIGURATIONS_MODULE",
                moduleRegistered ? Output.OutputStatus.ACTIVE : Output.OutputStatus.INACTIVE);
            rows.put("VARIABLES_CONFIGURATIONS_ARE_SET", variablesConfigurationsModule.ARE_SET);
            rows.put("VARIABLES_MAX_FILE_PARSERS", variablesConfigurationsModule.VARIABLES_MAX_FILE_PARSERS);
            rows.put("VARIABLES_MAX_DOTCONF_SPECS", variablesConfigurationsModule.VARIABLES_MAX_DOTCONF_SPECS);
            rows.put("VARIABLES_MAX_SCAN_DEPTH", variablesConfigurationsModule.VARIABLES_MAX_SCAN_DEPTH);
            rows.put("VARIABLES_PRECEDENCE_ORDER", variablesConfigurationsModule.VARIABLES_PRECEDENCE_ORDER);

            // layer-colored-output s08: section titles carry this
            // command's resolved layer id ("core" via package inference)
            Output.printSection(LayerOutput.resolveCommand(this), "Variables configuration", rows);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while printing the variables configuration stats section.", e);
        }
    }

    // VAR SOURCES — the latched CoreVarBootstrap report: which var
    // sources were active at boot, the EFFECTIVE precedence chain,
    // and the config file locations consulted (explicit --config-file
    // entries, --config-manifest entries and their expanded file
    // specs — all resolved to absolute paths — --config-dir,
    // runtime.conf).
    // A null report means process() never ran in this JVM — the
    // section reports INACTIVE honestly instead of fabricating an
    // env-only story (env-only vars could also come from a bare
    // VariablesModule without bootstrap).
    private void printVarSourcesSection() {
        try {
            VarBootstrapReport report = CoreVarBootstrap.resolveReport();

            LinkedHashMap<String, Object> rows = new LinkedHashMap<>();
            rows.put("VAR_BOOTSTRAP",
                report != null ? Output.OutputStatus.ACTIVE : Output.OutputStatus.INACTIVE);

            if (report == null) {
                rows.put("DETAIL",
                    "CoreVarBootstrap.process() never resolved variables in this JVM;"
                        + " env-only/System vars are the only resolved source.");
            }
            else {
                rows.put("VAR_ACTIVE_SOURCES",
                    report.sources().isEmpty() ? "(none)" : String.join(",", report.sources()));
                rows.put("VAR_PRECEDENCE_ORDER",
                    report.order().isEmpty() ? "(none)" : String.join(",", report.order()));
                rows.put("VAR_CONFIG_DIR",
                    report.configDir() != null && !report.configDir().isBlank()
                        ? report.configDir() : "(unset — cwd)");
                rows.put("VAR_CONFIG_FILES", describeSpecPaths(report.fileSpecs(), report.resolvedFiles()));
                rows.put("VAR_CONFIG_MANIFESTS",
                    describeSpecPaths(report.manifestSpecs(), report.resolvedManifests()));
                rows.put("VAR_MANIFEST_FILES",
                    describeSpecPaths(report.manifestFileSpecs(), report.resolvedManifestFiles()));
                rows.put("VAR_RUNTIME_CONF",
                    report.runtimeConf() != null
                        ? report.runtimeConf().toString()
                        : "(none — no file source root; $ var-sync has nothing to write)");
            }

            Output.printSection(LayerOutput.resolveCommand(this), "Var sources", rows);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while printing the var sources stats section.", e);
        }
    }

    // the explicit file specs as "spec -> resolved (EXISTS|MISSING)"
    // lines — the resolved list is parallel to the spec list and only
    // populated when the file source was active; shared by
    // --config-file entries, --config-manifest entries and the
    // manifest-expanded file specs
    private List<String> describeSpecPaths(
        List<String> specs,
        List<Path> resolved
    ) {
        if (specs.isEmpty())
            return List.of("(none)");

        List<String> entries = new ArrayList<>();

        for (int i = 0; i < specs.size(); i++) {
            String spec = specs.get(i);

            if (i >= resolved.size() || resolved.get(i) == null) {
                entries.add(spec + " -> (unresolved path; file source inactive or bad spec)");
                continue;
            }

            Path path = resolved.get(i);
            String state = Files.isRegularFile(path) ? "EXISTS" : "MISSING";
            entries.add(spec + " -> " + path + " [" + state + "]");
        }

        return entries;
    }

    // CONFIG FILE LAYERS — every registered DotConfSpec's resolved
    // shipped dir (-D<configDirProperty>) and user overlay dir
    // (-D<overlayDirProperty> else the in-tree <app>/config-overlay
    // default; OFF when unresolvable), the *.conf files actually
    // present in each layer, and the manifest files missing from
    // BOTH layers. File names and paths only.
    //
    // layer-colored-output s08: the summary header stays ONE
    // command-layer section, but each spec's detail block is its OWN
    // printSection titled "<appName> config file layers" and styled
    // by the SPEC's layer id — a section body cannot tint individual
    // rows (Output.escapeText flattens ESC inside names and values),
    // so the per-spec TITLE is the honest per-layer styling channel.
    // The spec layer id is spec.appName() — the owner's declared
    // kebab-case id, which by the manifest-dir convention IS the
    // app's own layer dir ("<appName>/...").
    private void printConfigFileLayersSection() {
        try {
            List<DotConfSpec> specs = DotConfSpecRegistry.snapshot();

            LinkedHashMap<String, Object> rows = new LinkedHashMap<>();
            rows.put("DOTCONF_SPECS",
                specs.isEmpty() ? Output.OutputStatus.INACTIVE : specs.size());

            if (specs.isEmpty())
                rows.put("DETAIL", "no DotConfSpec registered; no app .conf layers exist.");

            Output.printSection(LayerOutput.resolveCommand(this), "Config file layers", rows);

            for (DotConfSpec spec : specs)
                printSpecConfigLayersSection(spec);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while printing the config file layers stats section.", e);
        }
    }

    // one spec's resolved dirs + per-layer file listings as its own
    // layer-styled section — row keys drop the "<app>." prefix because
    // the section title already carries the app name
    private void printSpecConfigLayersSection(
        DotConfSpec spec
    ) {
        try {
            Path shipped = DotConfOverlay.shippedDir(spec);
            Path overlay = DotConfOverlay.overlayDir(null, spec);

            LinkedHashMap<String, Object> rows = new LinkedHashMap<>();
            rows.put("shipped_dir",
                shipped != null ? shipped.toString() : Output.OutputStatus.INACTIVE);
            rows.put("overlay_dir",
                overlay != null ? overlay.toString() : "OFF (no in-tree anchor)");
            rows.put("shipped_files", describeLayerFiles(shipped));
            rows.put("overlay_files", describeLayerFiles(overlay));
            rows.put("manifest_missing",
                describeMissingManifestFiles(spec, shipped, overlay));

            Output.printSection(resolveSpecLayerId(spec),
                spec.appName() + " config file layers", rows);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while printing the config file layers of spec [" + spec.appName() + "].", e);
        }
    }

    // the spec owner's layer id — appName IS the declared kebab-case
    // layer identity and, by the manifest-dir convention, the app's
    // own ".conf" layer dir name; null/blank can never occur (the
    // DotConfSpec contract requires a non-blank appName) but degrade
    // to the unclaimed style honestly if a foreign spec violates it
    private String resolveSpecLayerId(
        DotConfSpec spec
    ) {
        try {
            String appName = spec.appName();
            return appName == null || appName.isBlank() ? null : appName;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while resolving the output layer of spec [" + spec + "].", e);
            return null;
        }
    }

    // the *.conf relative paths present in one layer dir — "(layer
    // off)" when the dir resolved to null, "(none)" for an empty or
    // absent dir, the joined relative paths otherwise; a scan failure
    // reports honestly instead of pretending emptiness
    private List<String> describeLayerFiles(
        Path dir
    ) {
        if (dir == null)
            return List.of("(layer off)");

        ProcessingResult<List<String>> listed = DotConfOverlay.listConfFiles(dir);

        if (listed == null || !listed.getSuccess() || listed.getData() == null)
            return List.of("(unavailable: "
                + (listed != null && listed.getMessage() != null
                    ? listed.getMessage() : "scan failed") + ")");

        if (listed.getData().isEmpty())
            return List.of("(none)");

        return listed.getData();
    }

    // manifest .conf paths absent from BOTH layers — a missing
    // manifest file is legal (absent = OS vars only) but worth
    // surfacing so a typo'd manifest entry is visible
    private List<String> describeMissingManifestFiles(
        DotConfSpec spec,
        Path shipped,
        Path overlay
    ) {
        List<String> missing = new ArrayList<>();

        for (String relPath : spec.filePrefixes().keySet()) {
            boolean present = (shipped != null && Files.isRegularFile(shipped.resolve(relPath)))
                || (overlay != null && Files.isRegularFile(overlay.resolve(relPath)));

            if (!present)
                missing.add(relPath);
        }

        if (missing.isEmpty())
            return List.of("(none)");

        return missing;
    }
}
