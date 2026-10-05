package core.terminal.available_commands.status;
import java.util.ArrayList;
// java
import java.util.List;
// mvn
import core.interfaces.LxCommandInt;
// own
import core.main.ModuleManager;

public class AdditionalModulesStatsCommand implements LxCommandInt {
    
    @Override
    public void processing() {
        String rowTemplate = "%-40s [%s]\n";
        StringBuilder sb = new StringBuilder();
        
        List<String> additionalModulesKeys = new ArrayList<>(ModuleManager.getAdditionalModulesKeySet());
        
        sb.append(String.format(rowTemplate, "ADDITIONAL MODULES:"));
        sb.append(String.format(rowTemplate, "TOTAL ELEMENTS:", additionalModulesKeys.size()));
        sb.append("\n");

        for (int i = 0; i < additionalModulesKeys.size(); i++) {
            sb.append(String.format(rowTemplate, "ELEMENT [" + i + "] : [", additionalModulesKeys.get(i) + "]"));
        }        
        sb.append("\n");

        System.out.println();
        System.out.print(sb.toString());
    }

}
