package io.github.dp3510.core.builders.env.modules;
// java
import java.util.Map;
// spring
// own
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.interfaces.modules.LxBuildableInt;
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.MainModule;

public class MainModuleBuilder implements LxBuildableInt<MainModule> {

    private final LxEnvironmentInt environment;

    public MainModuleBuilder() {
        this.environment = ModuleManager.getEnvironment();
    }

    public MainModuleBuilder(
        LxEnvironmentInt environment
    ) {
        this.environment = environment == null ? ModuleManager.getEnvironment() : environment;
    }
    
    private MainModule tryToBuild() {

        ProcessingResult<Boolean> isCustomResult = environment.parseBoolean("MAIN_MODULE_IS_CUSTOM", true);

        if (!isCustomResult.getSuccess())
            return null;

        if (!isCustomResult.getData())
            return new MainModuleBuilder(EnvironmentModule.of(Map.of())).tryToBuild();

        ProcessingResult<Boolean> coreAutoStartResult = environment.parseBoolean("MAIN_MODULE_CORE_AUTO_START", false);
        ProcessingResult<String> appNameResult = environment.parseString("MAIN_MODULE_APP_NAME", "not-set");
        ProcessingResult<Boolean> isActiveResult = environment.parseBoolean("MAIN_MODULE_IS_APP_ACTIVE", false);
        ProcessingResult<Boolean> failsafeModeResult = environment.parseBoolean("MAIN_MODULE_FAILSAFE_MODE", false);
        ProcessingResult<Boolean> neverTerminateModeResult = environment.parseBoolean("MAIN_MODULE_NEVER_TERMINATE_MODE", false);

        if (coreAutoStartResult.getSuccess() && 
            isActiveResult.getSuccess() && 
            appNameResult.getSuccess() &&
            failsafeModeResult.getSuccess() &&
            neverTerminateModeResult.getSuccess()
        ) {
            
            return new MainModule(
                coreAutoStartResult.getData(), 
                isActiveResult.getData(), 
                appNameResult.getData(),
                failsafeModeResult.getData(),
                neverTerminateModeResult.getData()
            );
        }        
        return null;
    }

    @Override
    public ProcessingResult<MainModule> build() {
        try {            
            MainModule MAIN_MODULE = tryToBuild();
            
            if (MAIN_MODULE == null)
                return ProcessingResult.error(LogStatus.ERROR, "Failed to build the MAIN_MODULE module.");

            return ProcessingResult.success(LogStatus.INFO, "The MAIN_MODULE module was built successfully.", MAIN_MODULE);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the MAIN_MODULE module.", e);
        }
    }

    @Override
    public ProcessingResult<MainModule> buildDefaultPreset() {
        try {
            return new MainModuleBuilder(EnvironmentModule.of(Map.of())).build();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the default preset for the MAIN_MODULE module.", e);
        }
    }
}
