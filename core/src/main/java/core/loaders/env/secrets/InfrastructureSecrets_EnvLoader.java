package core.loaders.env.secrets;
// java
// spring
// own
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;
import core.tools.Parse_Tools;
import core.configs.Infrastructure_Configurations;
import core.configs.Vault_Configurations;
import core.secrets.Infrastructure_Secrets;

public class InfrastructureSecrets_EnvLoader {
    private static void tryToLoad() {
        ProcessingResult<char[]> appAuthClearKeyResult = Parse_Tools.toCharArray("APP_AUTH_CLEAR_KEY", System.getenv("APP_AUTH_CLEAR_KEY"));
        ProcessingResult<char[]> appAccessTokenResult = Parse_Tools.toCharArray("APP_ACCESS_TOKEN", System.getenv("APP_ACCESS_TOKEN"));
        
        if (appAuthClearKeyResult.getSuccess())
            Infrastructure_Secrets.setAPP_AUTH_CLEAR_KEY(appAuthClearKeyResult.getData());
        if (appAccessTokenResult.getSuccess())
            Infrastructure_Secrets.setAPP_ACCESS_TOKEN(appAccessTokenResult.getData());
    }

    private static void validate() {
        if (Infrastructure_Secrets.getARE_SET()) {
            ProcessingResult.success(LogStatus.INFO, "Infrastructure secrets were set successfully.");
        }
        else ProcessingResult.error(LogStatus.ERROR, "Failed load infrastructure secrets.");
    }

    public static void processing() {
        try {
            if (Vault_Configurations.VAULT_USE != null && Vault_Configurations.VAULT_USE)
                return;
    
            if (Infrastructure_Configurations.WERE_LOADED && Infrastructure_Configurations.REQUIRES_CREDENTIALS != null && 
                Infrastructure_Configurations.REQUIRES_CREDENTIALS
            ) {
                tryToLoad();
                validate();            
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while loading credentials configurations", e);
        }
    }
}
