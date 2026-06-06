package core.loaders.not_env.configurations;
// own
import core.tools.debugging.CallerUtil;
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;

public class InfrastructureConfig_Loader {
    public static void processing() {
        ProcessingResult.error(LogStatus.WARNING, "No implementation yet," + CallerUtil.getCaller());
    }    
}