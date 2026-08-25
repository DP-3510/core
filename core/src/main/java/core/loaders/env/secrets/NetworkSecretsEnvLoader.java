package core.loaders.env.secrets;
// java
// mvn
// own
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;
import core.tools.Parse;
import core.main.ModuleManager;
import core.secrets.SecretManager;
import core.configs.NetworkConfigurations;
import core.configs.VaultConfigurations;

public class NetworkSecretsEnvLoader {
    
    private void tryToLoad() {            
        SecretManager secretsManager = ModuleManager.getSecretManager();
        NetworkConfigurations networkConfigurations = ModuleManager.getNetworkConfigurations();

        if (networkConfigurations == null) {
            ProcessingResult.error(LogStatus.WARNING, "Cannot load network secrets cause, network configurations module wasn`t build yet.");
            return;
        }

        if (!networkConfigurations.SSL_ENABLED) {
            ProcessingResult.error(LogStatus.WARNING, "Cannot load network secrets cause, ssl signed as disabled.");
            return;
        }            
        
        if (!secretsManager.exist("KEY_STORE_PWD")) {
            ProcessingResult<char[]> keyStorePwdResult = Parse.toCharArray("KEY_STORE_PWD", System.getenv("KEY_STORE_PWD"));
            
            if (keyStorePwdResult.getSuccess())
                secretsManager.put("KEY_STORE_PWD", keyStorePwdResult.getData());
        }
        if (!secretsManager.exist("TRUST_STORE_PWD")) {
            ProcessingResult<char[]> trustStorePwdResult = Parse.toCharArray("TRUST_STORE_PWD", System.getenv("TRUST_STORE_PWD"));

            if (trustStorePwdResult.getSuccess())
                secretsManager.put("TRUST_STORE_PWD", trustStorePwdResult.getData());
        }                
    }

    public void processing() {
        try {
            VaultConfigurations vaultConfigurations = ModuleManager.getVaultConfigurations();
            
            if (vaultConfigurations != null && vaultConfigurations.VAULT_USE)
                return;
            
            tryToLoad();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while loading NETWORK_SECRETS", e);
        }
    }
}
