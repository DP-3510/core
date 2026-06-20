package core.loaders;
// java
// spring
// own
import core.configs.*;
import core.loaders.env.configurations.*;
import core.loaders.env.secrets.*;
import core.loaders.remote.secrets.*;
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;

public class BaseDataLoadController {
    
    public static void tryLoadEnvConfigurations() {
        DebuggingConfigurations_EnvLoader.processing();
        MainConfigurations_EnvLoader.processing();
        
        if (Main_Configurations.WERE_LOADED) {
            VaultConfigurations_EnvLoader.processing();
            ClientsConfigurations_EnvLoader.processing();
            
            NetworkConfigurations_EnvLoader.processing();
            InfrastructureConfigurations_EnvLoader.processing();
            EndPointConfigurations_EnvLoader.processing();
        }
        else {
            ProcessingResult.error(LogStatus.ERROR, "Can`t proceed loading env configurations, main configurations were set wrongly.");
        }
    }

    public static void tryToLoadNetworkSecrets() {
        NetworkSecrets_Loader.processing();
        NetworkSecrets_EnvLoader.processing();
    }

    public static void tryToLoadInfrastructureSecrets() {
        InfrastructureSecrets_Loader.processing();
        InfrastructureSecrets_EnvLoader.processing();
    }

    public static void coreInitLoad() {
        MainConfigurations_EnvLoader.processing();
        DebuggingConfigurations_EnvLoader.processing();
    }


}
