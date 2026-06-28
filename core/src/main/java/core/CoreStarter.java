package core;
// java
// spring
// own
import core.configs.Debugging_Configurations;
import core.configs.Main_Configurations;
import core.loaders.DataLoadController;
import core.loaders.env.secrets.VaultSecrets_EnvLoader;
import core.tools.Main_Tool;
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;

public class CoreStarter {
    
    public void start() {
        ProcessingResult result;
        try {
            
            DataLoadController.coreInitLoad();
            Main_Tool.tryTobuildBasicTools();
            
            if (Main_Configurations.WERE_LOADED) {
                result = ProcessingResult.success(LogStatus.INFO, "Successfull core start.");
                if (!Debugging_Configurations.INFO_OUT_PUT) System.out.println(result.getLog());                

                if (Main_Configurations.CORE_AUTO_START) {
                    DataLoadController.tryLoadEnvConfigurations();
                    Main_Tool.tryToBuildHttpClients();
                    
                    VaultSecrets_EnvLoader.processing();
                    DataLoadController.tryToLoadNetworkSecrets();
                    DataLoadController.tryToLoadInfrastructureSecrets();                
                }
            }
            else {
                result = ProcessingResult.error(LogStatus.EXCEPTION, "Can`t start core, main configurations are supposed to be set.");
                throw new IllegalStateException();
            }
        }
        catch (Exception e) {
            result = ProcessingResult.error(LogStatus.EXCEPTION, "Failed start core", e);
        }
    }
}

