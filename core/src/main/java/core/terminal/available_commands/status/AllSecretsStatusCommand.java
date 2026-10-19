package core.terminal.available_commands.status;
// java
import java.util.ArrayList;
import java.util.List;
// mvn
// own
import core.interfaces.LxCommandInt;
import core.main.ModuleManager;
import core.secrets.*;
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;

public class AllSecretsStatusCommand implements LxCommandInt {
    @Override
    public void processing() {
        try {
            String rowTemplate = "%-40s [%s]\n";
            StringBuilder sb = new StringBuilder();

            sb.append("Loaded secrets:\n");
            
            SecretManager secretManager = ModuleManager.getSecretManager();
            List<String> keys = new ArrayList<>(secretManager.keySet());

            for (int i = 0; i < keys.size(); i++) {
                sb.append(String.format(rowTemplate, "", keys.get(i)));    
            }

            System.out.println();
            System.out.print(sb.toString());
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while trying to processing [AllSecretsStatusCommand]", e);
        }
    }    
}
