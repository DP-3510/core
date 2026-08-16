package core.builders.env.configurations;
// java
// spring
// own
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;
import core.tools.Parse;
import core.configs.MainConfigurations;

public class MainConfigurationsBuilder {
    
    private MainConfigurations tryToBuild() {

        ProcessingResult<Boolean> coreAutoStartResult = Parse.toBoolean("CORE_AUTO_START", System.getenv("CORE_AUTO_START"));
        ProcessingResult<String> appNameResult = Parse.toString("APP_NAME", System.getenv("APP_NAME"));
        ProcessingResult<String> appVersionResult = Parse.toString("APP_VERSION", System.getenv("APP_VERSION"));
        ProcessingResult<Boolean> isActiveResult = Parse.toBoolean("IS_APP_ACTIVE", System.getenv("IS_APP_ACTIVE"));        

        if (coreAutoStartResult.getSuccess() && 
            isActiveResult.getSuccess() && 
            appNameResult.getSuccess() && 
            appVersionResult.getSuccess()
        ) {
            
            return new MainConfigurations(
                coreAutoStartResult.getData(), 
                isActiveResult.getData(), 
                appNameResult.getData(), 
                appVersionResult.getData()
            );
        }        
        return null;
    }

    public ProcessingResult<MainConfigurations> processing() {
        try {            
            MainConfigurations MAIN_CONFIGURATIONS = tryToBuild();
            
            if (MAIN_CONFIGURATIONS == null)
                return ProcessingResult.error(LogStatus.ERROR, "Failed build MAIN_CONFIGURATIONS.");

            return ProcessingResult.success(LogStatus.INFO, "MAIN_CONFIGURATIONS module was build successfully.", MAIN_CONFIGURATIONS);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building MAIN_CONFIGURATIONS module", e);
        }
    }
}
