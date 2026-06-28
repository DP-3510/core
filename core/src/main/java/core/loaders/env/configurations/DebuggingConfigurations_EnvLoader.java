package core.loaders.env.configurations;
// java
// spring
// own
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;
import core.tools.Parse_Tool;
import core.configs.Debugging_Configurations;

public class DebuggingConfigurations_EnvLoader {
    private static void tryToLoad() {
        ProcessingResult<Long> toggleTimeInHoursResult = Parse_Tool.toLong("TOGGLE_TIME_HOURS", System.getenv("TOGGLE_TIME_HOURS"));
        
        ProcessingResult<Boolean> infoOutPutResult = Parse_Tool.toBoolean("INFO_OUT_PUT", System.getenv("INFO_OUT_PUT"));
        ProcessingResult<Boolean> warningOutPutResult = Parse_Tool.toBoolean("WARNING_OUT_PUT", System.getenv("WARNING_OUT_PUT"));
        ProcessingResult<Boolean> errorOutPutResult = Parse_Tool.toBoolean("ERROR_OUT_PUT", System.getenv("ERROR_OUT_PUT"));
        ProcessingResult<Boolean> exceptionOutPutResult = Parse_Tool.toBoolean("EXCEPTION_OUT_PUT", System.getenv("EXCEPTION_OUT_PUT"));
        

        if (toggleTimeInHoursResult.getSuccess())
            Debugging_Configurations.TOGGLE_TIME_HOURS = toggleTimeInHoursResult.getData();
        
        if (infoOutPutResult.getSuccess())
            Debugging_Configurations.INFO_OUT_PUT = infoOutPutResult.getData();
        if (warningOutPutResult.getSuccess())
            Debugging_Configurations.WARNING_OUT_PUT = warningOutPutResult.getData();
        if (errorOutPutResult.getSuccess())
            Debugging_Configurations.ERROR_OUT_PUT = errorOutPutResult.getData();
        if (exceptionOutPutResult.getSuccess())
            Debugging_Configurations.EXCEPTION_OUT_PUT = exceptionOutPutResult.getData();
    }

    private static void validate() {
        boolean result = true;

        if (Debugging_Configurations.TOGGLE_TIME_HOURS == null)
            result = false;
        
        Debugging_Configurations.WERE_LOADED = result;
    }

    public static void processing() {
        try {
            tryToLoad();
            validate();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while loading debugging configurations", e);
        }
    }
}
