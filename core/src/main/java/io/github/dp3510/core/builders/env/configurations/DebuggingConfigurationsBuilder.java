package io.github.dp3510.core.builders.env.configurations;
// java
// spring
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.Environment;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.configs.DebuggingConfigurations;

public class DebuggingConfigurationsBuilder {

    private final Environment environment;

    public DebuggingConfigurationsBuilder() {
        this.environment = ModuleManager.getEnvironment();
    }

    public DebuggingConfigurationsBuilder(
        Environment environment
    ) {
        this.environment = environment == null ? ModuleManager.getEnvironment() : environment;
    }
    
    private DebuggingConfigurations tryToBuild() {
        ProcessingResult<Long> toggleTimeInHoursResult = environment.parseLong("TOGGLE_TIME_HOURS", 0);

        ProcessingResult<Boolean> infoOutPutResult = environment.parseBoolean("INFO_OUT_PUT", false);
        ProcessingResult<Boolean> messageOutPutResult = environment.parseBoolean("MESSAGE_OUT_PUT", true);

        ProcessingResult<Boolean> securityOutPutResult = environment.parseBoolean("SECURITY_OUT_PUT", true);
        ProcessingResult<Boolean> warningOutPutResult = environment.parseBoolean("WARNING_OUT_PUT", true);

        ProcessingResult<Boolean> errorOutPutResult = environment.parseBoolean("ERROR_OUT_PUT", true);
        ProcessingResult<Boolean> exceptionOutPutResult = environment.parseBoolean("EXCEPTION_OUT_PUT", true);
        
        if (toggleTimeInHoursResult.getSuccess() &&
            infoOutPutResult.getSuccess() &&
            messageOutPutResult.getSuccess() &&
            securityOutPutResult.getSuccess() &&
            warningOutPutResult.getSuccess() &&
            errorOutPutResult.getSuccess() &&
            exceptionOutPutResult.getSuccess()
        ) {
            return new DebuggingConfigurations(
                toggleTimeInHoursResult.getData(), 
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

    public static ProcessingResult<DebuggingConfigurations> processing() {
        return new DebuggingConfigurationsBuilder().processingWithResult();
    }

    public static ProcessingResult<DebuggingConfigurations> processing(
        Environment environment
    ) {
        return new DebuggingConfigurationsBuilder(environment).processingWithResult();
    }

    public ProcessingResult<DebuggingConfigurations> processingWithResult() {
        try {
            DebuggingConfigurations DEBUGGING_CONFIGURATIONS = tryToBuild();
            if (DEBUGGING_CONFIGURATIONS == null)
                return ProcessingResult.error(LogStatus.ERROR, "Failed to build the DEBUGGING_CONFIGURATIONS module.");
            
            return ProcessingResult.success(LogStatus.INFO, "The DEBUGGING_CONFIGURATIONS module was built successfully.", DEBUGGING_CONFIGURATIONS);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the DEBUGGING_CONFIGURATIONS module.", e);
        }
    }
}
