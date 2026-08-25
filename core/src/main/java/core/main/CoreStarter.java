package core.main;
import core.builders.ModuleBuilderController;
// java
// mvn
// own
import core.loaders.DataLoadController;
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;

public class CoreStarter {
    
    public void processing() {
        ProcessingResult result;
        try {
            
            ModuleBuilderController moduleBuilderControler = new ModuleBuilderController();
            moduleBuilderControler.builBasicConfigModules();
            moduleBuilderControler.buildBasicTools();

            result = ProcessingResult.success(LogStatus.INFO, "==================== L0 CORE STARTED. ====================>");
                if (!ModuleManager.getDebuggingConfigurations().INFO_OUT_PUT) System.out.println(result.getLog());

            if (ModuleManager.getMainConfigurations().CORE_AUTO_START) {
                
                moduleBuilderControler.buildAdditionalConfigModules();
                moduleBuilderControler.buildHttpClients();

                DataLoadController dataLoadController = new DataLoadController();
                dataLoadController.loadEnvSecrets();
                dataLoadController.loadRemoteSecrets();
                                
                moduleBuilderControler.buildHttpClients();
                
                ProcessingResult.success(LogStatus.WARNING, "<==================== L0 CORE LAYER LOGS ENDS HERE ====================>");

            }
        }
        catch (Exception e) {
            result = ProcessingResult.error(LogStatus.EXCEPTION, "Exception while starting core", e);
        }
    }
}

