package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Set;
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxNonInteractiveCommandInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class AdditionalModulesStatsCommand implements LxNonInteractiveCommandInt {

    @Override
    public void processing() {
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
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [AdditionalModulesStatsCommand].", e);
        }
    }
}
