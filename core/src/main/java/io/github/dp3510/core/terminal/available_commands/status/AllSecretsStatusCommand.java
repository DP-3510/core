package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.util.LinkedHashMap;
import java.util.Set;
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxNonInteractiveCommandInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.environment.LxSecretStoreInt;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class AllSecretsStatusCommand implements LxNonInteractiveCommandInt {
    @Override
    public void processing() {
        try {
            LxSecretStoreInt secretManager = ModuleManager.getSecretManager();

            if (secretManager == null) {
                LinkedHashMap<String, Object> missingRows = new LinkedHashMap<>();
                missingRows.put("SECRET_MANAGER", Output.OutputStatus.MISSING);
                Output.printSection("Loaded secrets", missingRows);
                return;
            }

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
