package core.loaders.env.configurations;
// java
// spring
// own
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;
import core.tools.Parse_Tools;
import core.configs.Vault_Configurations;

public class VaultConfigurations_EnvLoader {
    private static void tryToLoad() {
        ProcessingResult<Boolean> vaultUseResult = Parse_Tools.toBoolean("VAULT_USE", System.getenv("VAULT_USE"));
        if (vaultUseResult.getSuccess()) {
            Vault_Configurations.VAULT_USE = vaultUseResult.getData();
            
            if (Vault_Configurations.VAULT_USE != null && Vault_Configurations.VAULT_USE) {
                ProcessingResult<String> vaultTlsVersionResult = Parse_Tools.toString("VAULT_TLS_VERSION", System.getenv("VAULT_TLS_VERSION"));
                ProcessingResult<String> vaultProtocolResult = Parse_Tools.toString("VAULT_PROTOCOL", System.getenv("VAULT_PROTOCOL"));
                ProcessingResult<String> vaultHostResult = Parse_Tools.toString("VAULT_HOST", System.getenv("VAULT_HOST"));
                ProcessingResult<Integer> vaultPortResult = Parse_Tools.toPort("VAULT_PORT", System.getenv("VAULT_PORT"));

                if (vaultTlsVersionResult.getSuccess())
                    Vault_Configurations.VAULT_TLS_VERSION = vaultTlsVersionResult.getData();
                
                if (vaultProtocolResult.getSuccess())
                    Vault_Configurations.VAULT_PROTOCOL = vaultProtocolResult.getData();
                if (vaultHostResult.getSuccess())
                    Vault_Configurations.VAULT_HOST = vaultHostResult.getData();
                if (vaultPortResult.getSuccess())
                    Vault_Configurations.VAULT_PORT = vaultPortResult.getData();    
            }
        }
    }

    private static void validate() {
        boolean result = true;

        if (Vault_Configurations.VAULT_USE == null) {
            result = false;
        }
        else if (Vault_Configurations.VAULT_USE) {
            if (Vault_Configurations.VAULT_TLS_VERSION == null)
                result = false;
            if (Vault_Configurations.VAULT_PROTOCOL == null)
                result = false;
            
            if (Vault_Configurations.VAULT_HOST == null)
                result = false;
            if (Vault_Configurations.VAULT_PORT == null)
                result = false;
            
            if (result) {
                Vault_Configurations.VAULT_ADDR = 
                Vault_Configurations.VAULT_PROTOCOL + "://" +
                Vault_Configurations.VAULT_HOST + ":" +
                Vault_Configurations.VAULT_PORT;
            }
        }
        
        Vault_Configurations.WERE_LOADED = result;
    }

    public static void processing() {
        try {
            tryToLoad();
            validate();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while loading vault configurations", e);
        }
    }
}
