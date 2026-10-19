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
            System.out.println("Removing all secrets from secret manager.");
            SecretManager secretManager = ModuleManager.getSecretManager();
            
            List<String> keys = new ArrayList<>(secretManager.keySet());
            System.out.println("Present secrets [" + keys.toString() + "].");

            for (int i = 0; i < keys.size(); i++) {
                secretManager.remove(keys.get(i));
            }

            System.out.println("Current secret manager map length is [" + secretManager.keySet().size() + "].");
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while trying to processing [RemoveSecretsCommand]", e);
        }
    }

}
