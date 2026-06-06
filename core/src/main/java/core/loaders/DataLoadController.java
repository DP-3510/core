package core.loaders;
import core.configs.Main_Configurations;
import core.configs.Vault_Configurations;
import core.loaders.env.configurations.*;
import core.loaders.env.secrets.*;
import core.loaders.not_env.secrets.*;
// own
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;
import core.secrets.env.Vault_Secrets;

public class DataLoadController {
    
    public static void tryLoadEnvConfigurations() {
        DebuggingConfigurations_EnvLoader.processing();
        MainConfigurations_EnvLoader.processing();
        
        if (Main_Configurations.WERE_LOADED) {
            NetworkConfigurations_EnvLoader.processing();
            ClientsConfigurations_EnvLoader.processing();
            VaultConfigurations_EnvLoader.processing();
            
            InfrastructureConfigurations_EnvLoader.processing();
        }
        else {
            ProcessingResult.error(LogStatus.WARNING, "Can`t proceed loading env configurations, main configurations were set wrongly.");
        }
    }

    public static void tryLoadEnvSecrets() {
        if (!Main_Configurations.WERE_LOADED)
            return;
        if (Vault_Configurations.WERE_LOADED && Vault_Configurations.VAULT_USE)
            return;
        
        ProcessingResult.success(LogStatus.WARNING, "Using env scripts to load secrets.");
        
        NetworkSecrets_EnvLoader.processing();
        InfrastructureSecrets_EnvLoader.processing();
    }

    public static void tryToLoadSecrets() {
        if (!Vault_Configurations.WERE_LOADED)
            return;
        if (!Vault_Configurations.VAULT_USE)
            return;

        VaultSecrets_EnvLoader.processing();
        if (Vault_Secrets.getARE_SET()) {
            NetworkSecrets_Loader.processing();
            InfrastructureSecrets_Loader.processing();
        }
    }

    public static void coreInitLoad() {
        MainConfigurations_EnvLoader.processing();
        DebuggingConfigurations_EnvLoader.processing();
    }


}
