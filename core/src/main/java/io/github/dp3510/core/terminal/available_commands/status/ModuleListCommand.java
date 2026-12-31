package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.util.ArrayList;
import java.util.LinkedHashMap;
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.ModuleManagerModule;
import io.github.dp3510.core.core.ModuleRegistryEntry;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// "$ mod-list" — the loaded core-modules summary: one colored table
// row per ACTIVE module-registry entry (typed built-ins AND keyed
// additional modules — gpu-sdk/ui-sdk/app layers register through
// ModuleManager.addAdditionalModule and appear here under their
// kebab-case keys) plus the registered module-builder keys so the
// build plane is visible even for modules not yet placed. Status
// markers reuse Output.OutputStatus ANSI coloring; every registry
// entry in the snapshot is ACTIVE by construction (the snapshot
// filters REMOVED tombstones), and a module whose build failed
// simply has no entry — honest absence, never a fabricated row.
// Read-only report: no declared args, never reads stdin, so it
// explicitly overrides fetchInteractiveInput() to false (explicit
// for clarity — the LxCommandInt default is false since 2.0.0).
public class ModuleListCommand implements LxCommandInt {

    // CONSTRUCTORS
    public ModuleListCommand(

    ) {

    }

    // OTHER
    @Override
    public ProcessingResult<Boolean> processing(
        TerminalCommandInvocation invocation
    ) {
        try {
            ModuleManagerModule registry = ModuleManager.peekModuleRegistry();

            if (registry == null) {
                Output.printSection("Core modules",
                    "The module registry was never created — no modules are loaded.");

                return ProcessingResult.successWithoutOutput(LogStatus.INFO,
                    "The module list was printed (empty registry).", true);
            }

            printSummarySection(registry);
            printLoadedModulesTable(registry);
            printBuildersTable(registry);

            return ProcessingResult.successWithoutOutput(LogStatus.INFO,
                "The module list was printed.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while processing [ModuleListCommand].", e);
        }
    }

    // the single interactive-input slot is for commands that read stdin;
    // mod-list is a pure read-only report and must not occupy it
    @Override
    public boolean fetchInteractiveInput() {
        return false;
    }

    @Override
    public TerminalCommandDocs fetchCommandDocs() {
        return TerminalCommandDocs.of(
            "Status",
            "Lists every loaded core module with its kind and status.",
            "Prints the \"Core modules\" summary plus two colored tables: \"Loaded modules\" (one row per active module-registry entry — typed built-ins and keyed additional modules with kind [typed]/[keyed]/[fixed-root], owner and payload type, status [ACTIVE]) and \"Module builders\" (the registered builder keys on the build plane). Read-only; an absent registry or failed module build is reported honestly.",
            null,
            null,
            null
        );
    }

    private void printSummarySection(
        ModuleManagerModule registry
    ) {
        try {
            java.util.List<ModuleRegistryEntry> entries = registry.snapshotModules();

            int typedOnly = 0;
            int keyedOnly = 0;
            int fixedRoot = 0;

            for (ModuleRegistryEntry entry : entries) {
                boolean hasKey = entry.getKey() != null;
                boolean hasType = entry.getType() != null;

                if (hasKey && hasType)
                    fixedRoot++;
                else if (hasKey)
                    keyedOnly++;
                else
                    typedOnly++;
            }

            LinkedHashMap<String, Object> rows = new LinkedHashMap<>();
            rows.put("CORE_STATE", String.valueOf(
                ModuleManager.getCoreLifecycleState()));
            rows.put("APP_VERSION", ModuleManager.getAppVersion());
            rows.put("MODULE_REGISTRY_ENTRIES", entries.size());
            rows.put("TYPED_MODULES", typedOnly);
            rows.put("KEYED_MODULES", keyedOnly);
            rows.put("FIXED_ROOT_MODULES", fixedRoot);
            rows.put("REGISTERED_BUILDERS",
                registry.getBuilderRegistry() == null
                    ? 0 : registry.getBuilderRegistry().getBuilderKeys().size());

            Output.printSection("Core modules", rows);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while printing the core modules summary section.", e);
        }
    }

    private void printLoadedModulesTable(
        ModuleManagerModule registry
    ) {
        try {
            java.util.List<ModuleRegistryEntry> entries = registry.snapshotModules();

            ArrayList<String> headers = new ArrayList<>();
            headers.add("MODULE");
            headers.add("KIND");
            headers.add("OWNER");
            headers.add("TYPE");
            headers.add("STATUS");

            ArrayList<ArrayList<String>> rows = new ArrayList<>();
            for (ModuleRegistryEntry entry : entries) {
                ArrayList<String> row = new ArrayList<>();
                row.add(entry.getRegistryKey() == null
                    ? "<unknown>" : entry.getRegistryKey());
                row.add(kindOf(entry));
                row.add(entry.getOwner() == null ? "-" : entry.getOwner());
                row.add(typeNameOf(entry));
                row.add(Output.OutputStatus.ACTIVE.getColoredText());
                rows.add(row);
            }

            Output.printTable("Loaded modules", headers, rows);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while printing the loaded modules table.", e);
        }
    }

    private void printBuildersTable(
        ModuleManagerModule registry
    ) {
        try {
            if (registry.getBuilderRegistry() == null)
                return;

            java.util.Set<String> builderKeys =
                registry.getBuilderRegistry().getBuilderKeys();

            ArrayList<String> headers = new ArrayList<>();
            headers.add("BUILDER");
            headers.add("STATUS");

            ArrayList<ArrayList<String>> rows = new ArrayList<>();
            for (String key : builderKeys) {
                ArrayList<String> row = new ArrayList<>();
                row.add(key);
                row.add(Output.OutputStatus.LOADED.getColoredText());
                rows.add(row);
            }

            Output.printTable("Module builders", headers, rows);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while printing the module builders table.", e);
        }
    }

    private static String kindOf(
        ModuleRegistryEntry entry
    ) {
        boolean hasKey = entry.getKey() != null;
        boolean hasType = entry.getType() != null;

        if (hasKey && hasType)
            return "fixed-root";

        return hasKey ? "keyed" : "typed";
    }

    private static String typeNameOf(
        ModuleRegistryEntry entry
    ) {
        try {
            if (entry.getType() != null)
                return entry.getType().getSimpleName();

            Object module = entry.getModule();
            return module == null ? "-" : module.getClass().getSimpleName();
        }
        catch (Exception e) {
            return "-";
        }
    }
}
