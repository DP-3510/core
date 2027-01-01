package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Set;
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// "$ mod-stats" — prints the "Additional modules" section (summary counts
// plus every key of the additional-modules map and every registered
// typed-module class name). Pure arg-map stats dump: no declared args,
// never reads stdin, so it explicitly overrides fetchInteractiveInput()
// to false (the LxCommandInt default is false since 2.0.0).
//
// Layer coloring (plan/layer-colored-output adoption-map §modules):
// section/table TITLES carry the command's resolved layer; each row's
// NAME cell carries the row owner's GENERIC package-derived layer style
// (typed modules: the Class's package; additional modules: the stored
// instance's class package — a non-class/unresolvable owner renders the
// unclaimed style). The lists render as bordered tables because section
// rows cannot carry ANSI names (Output escapes names and pads by raw
// length); table cells are ANSI-safe by contract. The STATUS cell keeps
// its OutputStatus semantic color — layer style and status color are
// separate semantics on separate cells, never double-wrapped.
public class AdditionalModulesStatsCommand implements LxCommandInt {

    @Override
    public ProcessingResult<Boolean> processing(
        TerminalCommandInvocation invocation
    ) {
        try {
            Set<String> additionalModulesKeySet = ModuleManager.getAdditionalModulesKeySet();
            Set<Class<?>> typedModuleTypes = ModuleManager.getTypedModuleTypes();

            int totalElements = additionalModulesKeySet == null ? 0 : additionalModulesKeySet.size();
            int totalTypedElements = typedModuleTypes == null ? 0 : typedModuleTypes.size();

            LinkedHashMap<String, Object> summaryRows = new LinkedHashMap<>();
            summaryRows.put("TOTAL_ELEMENTS", totalElements);
            summaryRows.put("TOTAL_TYPED_ELEMENTS", totalTypedElements);

            LinkedHashMap<String, Object> outputRows = new LinkedHashMap<>();
            outputRows.put("Summary", summaryRows);

            String commandLayer = LayerOutput.resolveCommand(this);

            Output.printSection(commandLayer, "Additional modules", outputRows);
            printModuleKeyTable(commandLayer, "Additional module keys",
                additionalModulesKeySet, true);
            printModuleKeyTable(commandLayer, "Typed module classes",
                typedModuleTypes, false);

            return fetchPrintedResult();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [AdditionalModulesStatsCommand].", e);
        }
    }

    // one NAME/STATUS table per module list; keyed=true resolves each
    // row's layer from the stored module INSTANCE's class package,
    // keyed=false from the typed Class's package — both through the
    // generic LayerOutput.resolvePackageName rule (no consumer names)
    private void printModuleKeyTable(
        String commandLayer,
        String title,
        Set<?> entries,
        boolean keyed
    ) {
        try {
            ArrayList<String> headers = new ArrayList<>();
            headers.add("NAME");
            headers.add("STATUS");

            ArrayList<ArrayList<String>> rows = new ArrayList<>();
            if (entries != null) {
                Iterator<?> iterator = entries.iterator();
                while (iterator.hasNext()) {
                    Object entry = iterator.next();
                    // typed rows carry the Class itself — its NAME is the
                    // FQN (Class.toString would prepend "class ")
                    String name = !keyed && entry instanceof Class<?>
                        ? ((Class<?>) entry).getName()
                        : String.valueOf(entry);
                    String rowLayer = fetchRowLayerId(entry, keyed);

                    ArrayList<String> row = new ArrayList<>();
                    row.add(LayerOutput.applyStyle(rowLayer, name));
                    row.add(Output.OutputStatus.LOADED.getColoredText());
                    rows.add(row);
                }
            }

            Output.printTable(commandLayer, title, headers, rows);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while printing the module table [" + title + "].", e);
        }
    }

    // generic per-row layer provenance: keyed rows resolve the stored
    // additional-module instance's class package; typed rows resolve the
    // Class's own package. Anything unresolvable returns null -> the
    // unclaimed style (adoption-map: "each distinct layer id gets its
    // deterministic/configured style", unresolvable -> unclaimed)
    private static String fetchRowLayerId(
        Object entry,
        boolean keyed
    ) {
        try {
            if (entry == null)
                return null;

            if (keyed) {
                Object module = ModuleManager.getAdditionalModules(String.valueOf(entry));
                if (module != null)
                    return LayerOutput.resolvePackageName(
                        module.getClass().getPackageName());

                return null;
            }

            if (entry instanceof Class<?> type)
                return LayerOutput.resolvePackageName(type.getPackageName());
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while resolving the layer of a module row [" + entry + "].", e);
        }

        return null;
    }

    // the single interactive-input slot is for commands that read stdin;
    // a stats dump must not occupy it
    @Override
    public boolean fetchInteractiveInput() {
        return false;
    }

    @Override
    public TerminalCommandDocs fetchCommandDocs() {
        return TerminalCommandDocs.of(
            "Status",
            "shows all keys in the additional modules map.",
            "Prints the \"Additional modules\" section: summary counts, then the \"Additional module keys\" and \"Typed module classes\" tables listing every key of the additional-modules map and every registered typed-module class name — each row styled by its owner's package-derived layer. Every section and table title is styled by the owning layer.",
            null,
            null,
            null
        );
    }

    private ProcessingResult<Boolean> fetchPrintedResult() {
        return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The additional modules stats were printed.", true);
    }
}
