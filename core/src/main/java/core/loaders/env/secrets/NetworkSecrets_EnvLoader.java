package core.loaders.env.secrets;
// java
// spring
// own
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;
import core.tools.Main_Tools;
import core.tools.Parse_Tools;
import core.configs.Network_Configurations;
import core.configs.Vault_Configurations;
import core.secrets.Network_Secrets;

public class NetworkSecrets_EnvLoader {
    private static void tryToLoad() {
        ProcessingResult<char[]> keyStorePwdResult = Parse_Tools.toCharArray("KEY_STORE_PWD", System.getenv("KEY_STORE_PWD"));
        ProcessingResult<char[]> trustStorePwdResult = Parse_Tools.toCharArray("TRUST_STORE_PWD", System.getenv("TRUST_STORE_PWD"));
        
        if (keyStorePwdResult.getSuccess())
            Network_Secrets.setKEY_STORE_PWD(keyStorePwdResult.getData());
        if (trustStorePwdResult.getSuccess())
            Network_Secrets.setTRUST_STORE_PWD(trustStorePwdResult.getData());
    }

    public static void validate() {
        if (Network_Secrets.getARE_SET()) {
            ProcessingResult.success(LogStatus.INFO, "Network secrets were set successfully.");
        }
        else ProcessingResult.error(LogStatus.ERROR, "Failed set network secrets.");
    }

    public static void processing() {
        try {
            if (Vault_Configurations.VAULT_USE != null && Vault_Configurations.VAULT_USE)
                return;
    
            if (Network_Configurations.WERE_LOADED && Network_Configurations.SSL_ENABLED) {
                tryToLoad();
                validate();
                Main_Tools.tryToBuildHttpClients();
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while loading vault secrets", e);
        }
    }
}