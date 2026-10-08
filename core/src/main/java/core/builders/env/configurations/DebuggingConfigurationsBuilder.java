package core.builders.env.configurations;
// java
// spring
// own
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;
import core.tools.Parse;
import core.configs.DebuggingConfigurations;

public class DebuggingConfigurationsBuilder {
    
    private static DebuggingConfigurations tryToBuild() {
        ProcessingResult<Long> toggleTimeInHoursResult = Parse.toLong("TOGGLE_TIME_HOURS", System.getenv("TOGGLE_TIME_HOURS"));
        
        ProcessingResult<Boolean> infoOutPutResult = Parse.toBoolean("INFO_OUT_PUT", System.getenv("INFO_OUT_PUT"));
        ProcessingResult<Boolean> messageOutPutResult = Parse.toBoolean("MESSAGE_OUT_PUT", System.getenv("MESSAGE_OUT_PUT"));
        
        ProcessingResult<Boolean> securityOutPutResult = Parse.toBoolean("SECURITY_OUT_PUT", System.getenv("SECURITY_OUT_PUT"));
        ProcessingResult<Boolean> warningOutPutResult = Parse.toBoolean("WARNING_OUT_PUT", System.getenv("WARNING_OUT_PUT"));
        
        ProcessingResult<Boolean> errorOutPutResult = Parse.toBoolean("ERROR_OUT_PUT", System.getenv("ERROR_OUT_PUT"));
        ProcessingResult<Boolean> exceptionOutPutResult = Parse.toBoolean("EXCEPTION_OUT_PUT", System.getenv("EXCEPTION_OUT_PUT"));
        
        if (toggleTimeInHoursResult.getSuccess() && 
            infoOutPutResult.getSuccess() && 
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
