package core.loaders.env.secrets;
// java
import java.util.Arrays;
// own
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;
import core.tools.Parse;
import core.configs.Vault_Configurations;
import core.secrets.env.Vault_Secrets;

public class VaultSecrets_EnvLoader {
    private static void tryToLoad() {
        if (Vault_Configurations.WERE_LOADED && Vault_Configurations.VAULT_USE) {
            ProcessingResult<char[]> vaultSecretPathResult = Parse.toCharArray("VAULT_SECRET_PATH", System.getenv("VAULT_SECRET_PATH"));
            ProcessingResult<char[]> vaultSecretTokenResult = Parse.toCharArray("VAULT_SECRET_TOKEN", System.getenv("VAULT_SECRET_TOKEN"));
            
            if (vaultSecretPathResult.getSuccess())
                Vault_Secrets.setVAULT_SECRET_PATH(vaultSecretPathResult.getData());
            if (vaultSecretTokenResult.getSuccess())
                Vault_Secrets.setVAULT_SECRET_TOKEN(vaultSecretTokenResult.getData());
            
            Arrays.fill(vaultSecretPathResult.getData(), '\0');
            Arrays.fill(vaultSecretTokenResult.getData(), '\0');
        }
    }

    public static void processing() {
        try {
            tryToLoad();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while loading vault secrets", e);
        }
    }
}
