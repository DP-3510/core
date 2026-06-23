package core.loaders.env.configurations;
// java
// spring
// own
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;
import core.tools.Parse_Tools;
import core.configs.Main_Configurations;

public class MainConfigurations_EnvLoader {
    
    private static void tryToLoad() {
        ProcessingResult<Boolean> coreAutoStartResult = Parse_Tools.toBoolean("CORE_AUTO_START", System.getenv("CORE_AUTO_START"));
        ProcessingResult<String> appNameResult = Parse_Tools.toString("APP_NAME", System.getenv("APP_NAME"));
        ProcessingResult<String> appVersionResult = Parse_Tools.toString("APP_VERSION", System.getenv("APP_VERSION"));
        ProcessingResult<Boolean> isActiveResult = Parse_Tools.toBoolean("IS_APP_ACTIVE", System.getenv("IS_APP_ACTIVE"));
        

        if (coreAutoStartResult.getSuccess())
            Main_Configurations.CORE_AUTO_START = coreAutoStartResult.getData();
        if (appNameResult.getSuccess())
            Main_Configurations.APP_NAME = appNameResult.getData();
        if (appVersionResult.getSuccess())
            Main_Configurations.APP_VERSION = appVersionResult.getData();
        if (isActiveResult.getSuccess())
            Main_Configurations.IS_APP_ACTIVE = isActiveResult.getData();
    }

    private static void validate() {
        boolean result = true;

        if (Main_Configurations.CORE_AUTO_START == null)
            result = false;
        if (Main_Configurations.APP_NAME == null)
            result = false;
        if (Main_Configurations.APP_VERSION == null)
            result = false;
        
        Main_Configurations.WERE_LOADED = result;
    }

    public static void processing() {
        try {
            tryToLoad();
            validate();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while loading main configurations", e);
        }
    }
}
