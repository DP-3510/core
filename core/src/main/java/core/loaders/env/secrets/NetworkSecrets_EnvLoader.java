package core.loaders.env.secrets;
// java
import java.util.Arrays;
// own
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;
import core.tools.Parse;
import core.configs.Network_Configurations;
import core.secrets.not_env.Network_Secrets;;

public class NetworkSecrets_EnvLoader {
    private static void tryToLoad() {
        if (Network_Configurations.WERE_LOADED && Network_Configurations.SSL_ENABLED) {
            ProcessingResult<char[]> keyStorePwdResult = Parse.toCharArray("KEY_STORE_PWD", System.getenv("KEY_STORE_PWD"));
            ProcessingResult<char[]> trustStorePwdResult = Parse.toCharArray("TRUST_STORE_PWD", System.getenv("TRUST_STORE_PWD"));
            
            if (keyStorePwdResult.getSuccess())
                Network_Secrets.setKEY_STORE_PWD(keyStorePwdResult.getData());
            if (trustStorePwdResult.getSuccess())
                Network_Secrets.setTRUST_STORE_PWD(trustStorePwdResult.getData());
        
            Arrays.fill(keyStorePwdResult.getData(), '\0');
            Arrays.fill(trustStorePwdResult.getData(), '\0');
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