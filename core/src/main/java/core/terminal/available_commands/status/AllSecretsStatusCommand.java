package core.terminal.available_commands.status;
// java
import java.util.ArrayList;
import java.util.List;
// mvn
// own
import core.interfaces.LxCommandInt;
import core.main.ModuleManager;
import core.secrets.SecretManager;
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;

public class AllSecretsStatusCommand implements LxCommandInt {
    @Override
    public void processing() {
        try {
            String rowTemplate = "%-40s [%s]\n";
            StringBuilder sb = new StringBuilder();

            SecretManager secretManager = ModuleManager.getSecretManager();
            List<String> keys = new ArrayList<>(secretManager.keySet());

            sb.append("\n=== Loaded secrets ===\n\n");

            sb.append(String.format(rowTemplate, "TOTAL ELEMENTS:", keys.size()));
            sb.append("\n");

            for (int i = 0; i < keys.size(); i++) {
                sb.append(String.format(rowTemplate, "SECRET [" + i + "]:", keys.get(i)));
            }
            sb.append("\n");

            System.out.print(sb.toString());
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while trying to processing [AllSecretsStatusCommand]", e);
        }
    }
}
