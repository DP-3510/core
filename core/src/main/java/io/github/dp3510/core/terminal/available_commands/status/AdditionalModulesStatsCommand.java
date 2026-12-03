package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.util.LinkedHashMap;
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
            int totalElements = 0;
            if (additionalModulesKeySet != null)
                totalElements = additionalModulesKeySet.size();

            LinkedHashMap<String, Object> outputRows = new LinkedHashMap<>();
            outputRows.put("TOTAL_ELEMENTS", totalElements);
            outputRows.put("ELEMENTS", additionalModulesKeySet);

            Output.printSection("Additional modules", outputRows);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [AdditionalModulesStatsCommand].", e);
        }
    }
}
