package io.github.dp3510.core.builders.variables.modules;
// java
import java.util.Map;
// spring
// own
import io.github.dp3510.core.tools.VariablesModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.interfaces.modules.LxBuildableInt;
import io.github.dp3510.core.interfaces.variables.LxVariablesInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.DebuggingModule;

public class DebuggingModuleBuilder implements LxBuildableInt<DebuggingModule> {

    private final LxVariablesInt variables;

    public DebuggingModuleBuilder() {
        this.variables = ModuleManager.getVariables();
    }

    public DebuggingModuleBuilder(
        LxVariablesInt variables
    ) {
        this.variables = variables == null ? ModuleManager.getVariables() : variables;
    }
    
    private DebuggingModule tryToBuild() {
        ProcessingResult<Boolean> isCustomResult = variables.parseBoolean("DEBUGGING_MODULE_IS_CUSTOM", true);

        if (!isCustomResult.getSuccess())
            return null;

        if (!isCustomResult.getData())
            return new DebuggingModuleBuilder(VariablesModule.of(Map.of())).tryToBuild();

        ProcessingResult<Long> toggleTimeInHoursResult = variables.parseLong("DEBUGGING_MODULE_TOGGLE_TIME_HOURS", 0);

        ProcessingResult<Boolean> coreOutPutResult = variables.parseBoolean("DEBUGGING_MODULE_CORE_OUT_PUT", true);
        ProcessingResult<Boolean> coreEventOutPutResult = variables.parseBoolean("DEBUGGING_MODULE_CORE_EVENT_OUT_PUT", true);
        ProcessingResult<Boolean> infoOutPutResult = variables.parseBoolean("DEBUGGING_MODULE_INFO_OUT_PUT", false);
        ProcessingResult<Boolean> messageOutPutResult = variables.parseBoolean("DEBUGGING_MODULE_MESSAGE_OUT_PUT", true);

        ProcessingResult<Boolean> securityOutPutResult = variables.parseBoolean("DEBUGGING_MODULE_SECURITY_OUT_PUT", true);
        ProcessingResult<Boolean> warningOutPutResult = variables.parseBoolean("DEBUGGING_MODULE_WARNING_OUT_PUT", true);

        ProcessingResult<Boolean> errorOutPutResult = variables.parseBoolean("DEBUGGING_MODULE_ERROR_OUT_PUT", true);
        ProcessingResult<Boolean> exceptionOutPutResult = variables.parseBoolean("DEBUGGING_MODULE_EXCEPTION_OUT_PUT", true);
        
        if (toggleTimeInHoursResult.getSuccess() &&
            coreOutPutResult.getSuccess() &&
            coreEventOutPutResult.getSuccess() &&
            infoOutPutResult.getSuccess() &&
            messageOutPutResult.getSuccess() &&
            securityOutPutResult.getSuccess() &&
            warningOutPutResult.getSuccess() &&
            errorOutPutResult.getSuccess() &&
            exceptionOutPutResult.getSuccess()
        ) {
            return new DebuggingModule(
                toggleTimeInHoursResult.getData(), 
                coreOutPutResult.getData(),
                coreEventOutPutResult.getData(),
                infoOutPutResult.getData(),
                messageOutPutResult.getData(),
                securityOutPutResult.getData(),
                warningOutPutResult.getData(), 
                errorOutPutResult.getData(), 
                exceptionOutPutResult.getData()
            );
        }        
        return null;
    }

    @Override
    public ProcessingResult<DebuggingModule> build() {
        try {
            DebuggingModule DEBUGGING_MODULE = tryToBuild();
            if (DEBUGGING_MODULE == null)
                return ProcessingResult.error(LogStatus.ERROR, "Failed to build the DEBUGGING_MODULE module.");
            
            return ProcessingResult.success(LogStatus.INFO, "The DEBUGGING_MODULE module was built successfully.", DEBUGGING_MODULE);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the DEBUGGING_MODULE module.", e);
        }
    }

    @Override
    public ProcessingResult<DebuggingModule> buildDefaultPreset() {
        try {
            return new DebuggingModuleBuilder(VariablesModule.of(Map.of())).build();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the default preset for the DEBUGGING_MODULE module.", e);
        }
    }
}
