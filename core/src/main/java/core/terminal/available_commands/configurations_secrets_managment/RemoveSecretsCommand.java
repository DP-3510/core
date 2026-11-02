package core.terminal.available_commands.configurations_secrets_managment;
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

public class RemoveSecretsCommand implements LxCommandInt {

    @Override
    public void processing() {
        try {
            StringBuilder sb = new StringBuilder();

            sb.append("\n=== Remove secrets ===\n\n");

            SecretManager secretManager = ModuleManager.getSecretManager();

            List<String> keys = new ArrayList<>(secretManager.keySet());
            sb.append("Removing all secrets from secret manager.\n");
            sb.append("Present secrets [" + keys.toString() + "].\n");

            for (int i = 0; i < keys.size(); i++) {
                secretManager.remove(keys.get(i));
            }

            sb.append("Current secret manager map length is [" + secretManager.keySet().size() + "].\n");
            sb.append("\n");

            System.out.print(sb.toString());
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while trying to processing [RemoveSecretsCommand]", e);
        }
    }
}
