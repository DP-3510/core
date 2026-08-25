package core.loaders.env.secrets;
// java
// mvn
// own
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;
import core.tools.Parse;
import core.secrets.SecretManager;
import core.main.ModuleManager;

public class VaultSecretsEnvLoader {
    
    private void tryToLoad() {
        
        SecretManager secretsManager = ModuleManager.getSecretManager();

        if (ModuleManager.getNetworkConfigurations() != null && ModuleManager.getNetworkConfigurations().SSL_ENABLED) {            
            ProcessingResult<char[]> vaultNtwSecretPathResult = Parse.toCharArray("NTW_VAULT_SECRET_PATH", System.getenv("NTW_VAULT_SECRET_PATH"));
            ProcessingResult<char[]> vaultNtwSecretTokenResult = Parse.toCharArray("NTW_VAULT_SECRET_TOKEN", System.getenv("NTW_VAULT_SECRET_TOKEN"));
            
            if (vaultNtwSecretPathResult.getSuccess() && vaultNtwSecretTokenResult.getSuccess()) {
                secretsManager.put("NTW_VAULT_SECRET_PATH", vaultNtwSecretPathResult.getData());
                secretsManager.put("NTW_VAULT_SECRET_TOKEN", vaultNtwSecretTokenResult.getData());
            }
            else ProcessingResult.error(LogStatus.ERROR, "Failed load NTW_VAULT_SECRETS.");
        }
    }

    public void processing() {
        try {
            tryToLoad();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while loading VAULT_SECRETS", e);
        }
    }
}
