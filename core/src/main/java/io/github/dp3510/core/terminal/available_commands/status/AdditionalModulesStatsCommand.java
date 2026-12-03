package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Set;
// mvn
// own
import io.github.dp3510.core.interfaces.LxCommandInt;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class AdditionalModulesStatsCommand implements LxCommandInt {

    @Override
    public void processing() {
        try {
            Set<?> additionalModulesKeySet = ModuleManager.getAdditionalModulesKeySet();
            Set<Class<?>> typedModuleTypes = ModuleManager.getTypedModuleTypes();

            int totalElements = 0;
            if (additionalModulesKeySet != null)
                totalElements = additionalModulesKeySet.size();

            int totalTypedElements = 0;
            if (typedModuleTypes != null)
                totalTypedElements = typedModuleTypes.size();

            LinkedHashSet<String> typedModuleTypeNames = new LinkedHashSet<>();
            if (typedModuleTypes != null) {
                Iterator<Class<?>> typedModuleTypeIterator = typedModuleTypes.iterator();
                while (typedModuleTypeIterator.hasNext()) {
                    typedModuleTypeNames.add(typedModuleTypeIterator.next().getName());
                }
            }

            LinkedHashMap<String, Object> outputRows = new LinkedHashMap<>();
            outputRows.put("TOTAL_ELEMENTS", totalElements);
            outputRows.put("ELEMENTS", additionalModulesKeySet);
            outputRows.put("TOTAL_TYPED_ELEMENTS", totalTypedElements);
            outputRows.put("TYPED_ELEMENTS", typedModuleTypeNames);

            Output.printSection("Additional modules", outputRows);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [AdditionalModulesStatsCommand].", e);
        }
    }
}
