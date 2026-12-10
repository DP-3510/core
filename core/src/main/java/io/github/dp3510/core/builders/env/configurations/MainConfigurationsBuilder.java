package io.github.dp3510.core.builders.env.configurations;
// java
// spring
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.Environment;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.configs.MainConfigurations;

public class MainConfigurationsBuilder {

    private final Environment environment;

    public MainConfigurationsBuilder() {
        this.environment = ModuleManager.getEnvironment();
    }

    public MainConfigurationsBuilder(
        Environment environment
    ) {
        this.environment = environment == null ? ModuleManager.getEnvironment() : environment;
    }
    
    private MainConfigurations tryToBuild() {

        ProcessingResult<Boolean> coreAutoStartResult = environment.parseBoolean("CORE_AUTO_START", false);
        ProcessingResult<String> appNameResult = environment.parseString("APP_NAME", "not-set");
        ProcessingResult<Boolean> isActiveResult = environment.parseBoolean("IS_APP_ACTIVE", false);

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
                return ProcessingResult.error(LogStatus.ERROR, "Failed to build the MAIN_CONFIGURATIONS module.");

            return ProcessingResult.success(LogStatus.INFO, "The MAIN_CONFIGURATIONS module was built successfully.", MAIN_CONFIGURATIONS);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the MAIN_CONFIGURATIONS module.", e);
        }
    }
}
