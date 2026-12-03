package io.github.dp3510.core.builders.env.configurations;
// java
// spring
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.Parse;
import io.github.dp3510.core.tools.Environment;
import io.github.dp3510.core.configs.DebuggingConfigurations;

public class DebuggingConfigurationsBuilder {

    private final Environment environment;

    public DebuggingConfigurationsBuilder() {
        this.environment = Environment.system();
    }

    public DebuggingConfigurationsBuilder(
        Environment environment
    ) {
        this.environment = environment == null ? Environment.system() : environment;
    }
    
    private DebuggingConfigurations tryToBuild() {
        ProcessingResult<Long> toggleTimeInHoursResult = Parse.toLong("TOGGLE_TIME_HOURS", environment.get("TOGGLE_TIME_HOURS"), 0);

        ProcessingResult<Boolean> infoOutPutResult = Parse.toBoolean("INFO_OUT_PUT", environment.get("INFO_OUT_PUT"), false);
        ProcessingResult<Boolean> messageOutPutResult = Parse.toBoolean("MESSAGE_OUT_PUT", environment.get("MESSAGE_OUT_PUT"), true);

        ProcessingResult<Boolean> securityOutPutResult = Parse.toBoolean("SECURITY_OUT_PUT", environment.get("SECURITY_OUT_PUT"), true);
        ProcessingResult<Boolean> warningOutPutResult = Parse.toBoolean("WARNING_OUT_PUT", environment.get("WARNING_OUT_PUT"), true);

        ProcessingResult<Boolean> errorOutPutResult = Parse.toBoolean("ERROR_OUT_PUT", environment.get("ERROR_OUT_PUT"), true);
        ProcessingResult<Boolean> exceptionOutPutResult = Parse.toBoolean("EXCEPTION_OUT_PUT", environment.get("EXCEPTION_OUT_PUT"), true);
        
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

    public ProcessingResult<DebuggingConfigurations> processing() {
        try {
            DebuggingConfigurations DEBUGGING_CONFIGURATIONS = tryToBuild();
            if (DEBUGGING_CONFIGURATIONS == null)
                return ProcessingResult.error(LogStatus.ERROR, "Failed built DEBUGGING_CONFIGURATIONS.");
            
            return ProcessingResult.success(LogStatus.INFO, "DEBUGGING_CONFIGURATIONS module was built successfully.", DEBUGGING_CONFIGURATIONS);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building DEBUGGING_CONFIGURATIONS module", e);
        }
    }
}
