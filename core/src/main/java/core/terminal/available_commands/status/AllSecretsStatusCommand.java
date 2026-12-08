package core.terminal.available_commands.status;
// java
import java.util.LinkedHashMap;
import java.util.Set;
// mvn
// own
import core.interfaces.LxNonInteractiveCommandInt;
import core.main.ModuleManager;
import core.secrets.SecretManager;
import core.tools.Output;
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;

public class AllSecretsStatusCommand implements LxNonInteractiveCommandInt {
    @Override
    public void processing() {
        try {
            SecretManager secretManager = ModuleManager.getSecretManager();
            Set<String> keys = secretManager.keySet();

            LinkedHashMap<String, Object> outputRows = new LinkedHashMap<>();
            outputRows.put("TOTAL_ELEMENTS", keys.size());
            outputRows.put("SECRET_KEYS", keys);

            Output.printSection("Loaded secrets", outputRows);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [AllSecretsStatusCommand].", e);
        }
    }
}
