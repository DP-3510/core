package io.github.dp3510.core.terminal.available_commands.modules_secrets_management;
// java
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxNonInteractiveCommandInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.environment.LxSecretStoreInt;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class RemoveSecretsCommand implements LxNonInteractiveCommandInt {

    @Override
    public void processing() {
        try {
            LxSecretStoreInt secretManager = ModuleManager.getSecretManager();
            if (secretManager == null) {
                ProcessingResult.error(LogStatus.ERROR, "Cannot remove secrets because the SECRET_MANAGER module is null.");
                return;
            }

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
