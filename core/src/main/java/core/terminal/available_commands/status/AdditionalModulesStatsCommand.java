package core.terminal.available_commands.status;
// java
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
// mvn
// own
import core.interfaces.LxCommandInt;
import core.main.ModuleManager;
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;

public class AdditionalModulesStatsCommand implements LxCommandInt {
    
    @Override
    public void processing() {
        try {
            String rowTemplate = "%-40s [%s]\n";
            StringBuilder sb = new StringBuilder();
            
            Set<?> additionalModulesKeySet = ModuleManager.getAdditionalModulesKeySet();
            List<String> additionalModulesKeys = new ArrayList<>();
            if (additionalModulesKeySet != null) {
                for (Object key : additionalModulesKeySet) {
                    additionalModulesKeys.add(String.valueOf(key));
                }
            }

            sb.append(String.format(rowTemplate, "ADDITIONAL MODULES:", ""));
            sb.append(String.format(rowTemplate, "TOTAL ELEMENTS:", String.valueOf(additionalModulesKeys.size())));
            sb.append("\n");

            for (int i = 0; i < additionalModulesKeys.size(); i++) {
                sb.append(String.format(rowTemplate, "ELEMENT [" + i + "]", additionalModulesKeys.get(i)));
            }
            sb.append("\n");

            System.out.println();
            System.out.print(sb.toString());
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while trying to processing [AdditionalModulesStatsCommand]", e);
        }
    }

}
