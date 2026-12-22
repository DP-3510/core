package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Set;
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// "$ mod-stats" — prints the "Additional modules" section (key sets of the
// additional-modules map and the typed-module registry). Pure arg-map
// stats dump: no declared args, never reads stdin, so it explicitly
// overrides fetchInteractiveInput() to false (the LxCommandInt default is
// true for backward compatibility — see contract-01).
public class AdditionalModulesStatsCommand implements LxCommandInt {

    @Override
    public ProcessingResult<Boolean> processing(
        TerminalCommandInvocation invocation
    ) {
        try {
            Set<?> additionalModulesKeySet = ModuleManager.getAdditionalModulesKeySet();
            Set<Class<?>> typedModuleTypes = ModuleManager.getTypedModuleTypes();

            int totalElements = additionalModulesKeySet == null ? 0 : additionalModulesKeySet.size();
            int totalTypedElements = typedModuleTypes == null ? 0 : typedModuleTypes.size();

            LinkedHashMap<String, Object> summaryRows = new LinkedHashMap<>();
            summaryRows.put("TOTAL_ELEMENTS", totalElements);
            summaryRows.put("TOTAL_TYPED_ELEMENTS", totalTypedElements);

            LinkedHashMap<String, Object> additionalModuleRows = new LinkedHashMap<>();
            if (additionalModulesKeySet != null) {
                Iterator<?> additionalModuleIterator = additionalModulesKeySet.iterator();
                while (additionalModuleIterator.hasNext()) {
                    additionalModuleRows.put(String.valueOf(additionalModuleIterator.next()), Output.OutputStatus.LOADED);
                }
            }

            LinkedHashMap<String, Object> typedModuleRows = new LinkedHashMap<>();
            if (typedModuleTypes != null) {
                Iterator<Class<?>> typedModuleTypeIterator = typedModuleTypes.iterator();
                while (typedModuleTypeIterator.hasNext()) {
                    typedModuleRows.put(typedModuleTypeIterator.next().getName(), Output.OutputStatus.LOADED);
                }
            }

            LinkedHashMap<String, Object> outputRows = new LinkedHashMap<>();
            outputRows.put("Summary", summaryRows);
            outputRows.put("Additional modules", additionalModuleRows);
            outputRows.put("Typed modules", typedModuleRows);

            Output.printSection("Additional modules", outputRows);

            return fetchPrintedResult();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [AdditionalModulesStatsCommand].", e);
        }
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
            "Prints the \"Additional modules\" section: summary counts plus every key of the additional-modules map and every registered typed-module class name.",
            null,
            null,
            null
        );
    }

    private ProcessingResult<Boolean> fetchPrintedResult() {
        return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The additional modules stats were printed.", true);
    }
}
