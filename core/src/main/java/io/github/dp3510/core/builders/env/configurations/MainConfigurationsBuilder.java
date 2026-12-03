package io.github.dp3510.core.builders.env.configurations;
// java
// spring
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.Parse;
import io.github.dp3510.core.tools.Environment;
import io.github.dp3510.core.configs.MainConfigurations;

public class MainConfigurationsBuilder {

    private final Environment environment;

    public MainConfigurationsBuilder() {
        this.environment = Environment.system();
    }

    public MainConfigurationsBuilder(
        Environment environment
    ) {
        this.environment = environment == null ? Environment.system() : environment;
    }
    
    private MainConfigurations tryToBuild() {

        ProcessingResult<Boolean> coreAutoStartResult = Parse.toBoolean("CORE_AUTO_START", environment.get("CORE_AUTO_START"), false);
        ProcessingResult<String> appNameResult = Parse.toString("APP_NAME", environment.get("APP_NAME"), "not-set");
        ProcessingResult<Boolean> isActiveResult = Parse.toBoolean("IS_APP_ACTIVE", environment.get("IS_APP_ACTIVE"), false);

        if (coreAutoStartResult.getSuccess() && 
            isActiveResult.getSuccess() && 
            appNameResult.getSuccess()
        ) {
            
            return new MainConfigurations(
                coreAutoStartResult.getData(), 
                isActiveResult.getData(), 
                appNameResult.getData()
            );
        }        
        return null;
    }

    public ProcessingResult<MainConfigurations> processing() {
        try {            
            MainConfigurations MAIN_CONFIGURATIONS = tryToBuild();
            
            if (MAIN_CONFIGURATIONS == null)
                return ProcessingResult.error(LogStatus.ERROR, "Failed built MAIN_CONFIGURATIONS.");

            return ProcessingResult.success(LogStatus.INFO, "MAIN_CONFIGURATIONS module was built successfully.", MAIN_CONFIGURATIONS);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building MAIN_CONFIGURATIONS module", e);
        }
    }
}
