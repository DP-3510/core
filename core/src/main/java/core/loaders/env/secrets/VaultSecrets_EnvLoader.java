package core.loaders.env.secrets;
// java
// spring
// own
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;
import core.tools.Parse_Tools;
import core.configs.Vault_Configurations;
import core.configs.Network_Configurations;
import core.configs.Infrastructure_Configurations;
import core.secrets.Vault_Secrets;

public class VaultSecrets_EnvLoader {
    private static void tryToLoad() {
        if (Network_Configurations.WERE_LOADED && Network_Configurations.SSL_ENABLED != null && Network_Configurations.SSL_ENABLED) {
            ProcessingResult<char[]> vaultNtwSecretPathResult = Parse_Tools.toCharArray("NTW_VAULT_SECRET_PATH", System.getenv("NTW_VAULT_SECRET_PATH"));
            ProcessingResult<char[]> vaultNtwSecretTokenResult = Parse_Tools.toCharArray("NTW_VAULT_SECRET_TOKEN", System.getenv("NTW_VAULT_SECRET_TOKEN"));
            
            if (vaultNtwSecretPathResult.getSuccess())
                Vault_Secrets.setNTW_VAULT_SECRET_PATH(vaultNtwSecretPathResult.getData());
            if (vaultNtwSecretTokenResult.getSuccess())
                Vault_Secrets.setNTW_VAULT_SECRET_TOKEN(vaultNtwSecretTokenResult.getData());
        }
        
        if (Infrastructure_Configurations.WERE_LOADED && Infrastructure_Configurations.REQUIRES_CREDENTIALS != null && Infrastructure_Configurations.REQUIRES_CREDENTIALS) {
            ProcessingResult<char[]> vaultInfrSecretPathResult = Parse_Tools.toCharArray("INFR_VAULT_SECRET_PATH", System.getenv("INFR_VAULT_SECRET_PATH"));
            ProcessingResult<char[]> vaultInfrSecretTokenResult = Parse_Tools.toCharArray("INFR_VAULT_SECRET_TOKEN", System.getenv("INFR_VAULT_SECRET_TOKEN"));
            

            if (vaultInfrSecretPathResult.getSuccess())
                Vault_Secrets.setINFR_VAULT_SECRET_PATH(vaultInfrSecretPathResult.getData());
            if (vaultInfrSecretTokenResult.getSuccess())
                Vault_Secrets.setINFR_VAULT_SECRET_TOKEN(vaultInfrSecretTokenResult.getData());
        } 
    }

    private static void validate() {
        if (Network_Configurations.SSL_ENABLED != null && Network_Configurations.SSL_ENABLED) {
            if (Vault_Secrets.getNTW_SECRETS_ARE_SET()) {
                ProcessingResult.success(LogStatus.INFO, "Vault network secrets were set successfully.");
            }
            else ProcessingResult.error(LogStatus.ERROR, "Failed set vault network secrets.");
        }
        if (Infrastructure_Configurations.REQUIRES_CREDENTIALS != null && Infrastructure_Configurations.REQUIRES_CREDENTIALS) {
            if (Vault_Secrets.getINFR_SECRETS_ARE_SET()) {
                ProcessingResult.success(LogStatus.INFO, "Vault infrastructure secrets were set successfully.");
            }
            else ProcessingResult.error(LogStatus.ERROR, "Failed set vault infrastructure secrets.");
        }
    }

    public static void processing() {
        try {
            if (Vault_Configurations.WERE_LOADED && Vault_Configurations.VAULT_USE != null && Vault_Configurations.VAULT_USE) {
                tryToLoad();
                validate();
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while loading vault secrets", e);
        }
    }
}
