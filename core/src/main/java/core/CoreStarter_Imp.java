package core;
import core.configs.Main_Configurations;
// own
import core.interfaces.CoreStarter_Int;
import core.loaders.DataLoadController;
import core.tools.Main_Tools;
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;
import core.terminal.Terminal;

public class CoreStarter_Imp implements CoreStarter_Int{
    @Override
    public void start() {
        ProcessingResult result;
        try {
            
            DataLoadController.coreInitLoad();
            Main_Tools.tryTobuildBasicTools();
            
            if (Main_Configurations.WERE_LOADED) {
                result = ProcessingResult.success(LogStatus.INFO, "Successfull start.");
                System.out.println(result.getLog());
                
                if (Main_Configurations.CORE_AUTO_START) {
                    DataLoadController.tryLoadEnvConfigurations();
                }
            }
            else {
                result = ProcessingResult.error(LogStatus.EXCEPTION, "Can`t start core, main configurations are supposed to be set.");
                throw new IllegalStateException();
            }

            Terminal.processing();
        }
        catch (Exception e) {
            result = ProcessingResult.error(LogStatus.EXCEPTION, "Failed start core.", e);
        }
    }
}
