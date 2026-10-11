package core.main;
// java
// mvn
// own
import core.loaders.DataLoadController;
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;
import core.builders.ModuleBuilderController;

public class CoreStarter {
    
    public void processing() {
        try {
            
            ModuleBuilderController moduleBuilderControler = new ModuleBuilderController();
            moduleBuilderControler.builBasicConfigModules();
            moduleBuilderControler.buildBasicTools();

            ProcessingResult.success(LogStatus.MESSAGE, "<=== L0 CORE STARTED ===>");

            if (ModuleManager.getMainConfigurations().CORE_AUTO_START) {
                
                moduleBuilderControler.buildAdditionalConfigModules();
                moduleBuilderControler.buildHttpClients();

                DataLoadController dataLoadController = new DataLoadController();
                dataLoadController.loadEnvSecrets();
                dataLoadController.loadRemoteSecrets();
                                
                moduleBuilderControler.buildHttpClients();
                
                ProcessingResult.success(LogStatus.WARNING, "<=== L0 CORE LAYER LOGS ENDS HERE ===>");
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while starting core", e);
        }
    }
}

