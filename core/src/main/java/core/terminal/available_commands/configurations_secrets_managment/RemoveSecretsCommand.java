package core.terminal.available_commands.configurations_secrets_managment;
// java
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
// mvn
// own
import core.interfaces.LxNonInteractiveCommandInt;
import core.main.ModuleManager;
import core.secrets.SecretManager;
import core.tools.Output;
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;

public class RemoveSecretsCommand implements LxNonInteractiveCommandInt {

    @Override
    public void processing() {
        try {
            SecretManager secretManager = ModuleManager.getSecretManager();

            List<String> keys = new ArrayList<>(secretManager.keySet());

            for (int i = 0; i < keys.size(); i++) {
                secretManager.remove(keys.get(i));
            }

            LinkedHashMap<String, Object> outputRows = new LinkedHashMap<>();
            outputRows.put("ACTION", "Removed all secrets from secret manager.");
            outputRows.put("REMOVED_SECRET_KEYS", keys);
            outputRows.put("REMAINING_SECRETS", secretManager.keySet().size());

            Output.printSection("Remove secrets", outputRows);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [RemoveSecretsCommand].", e);
        }
    }
}
