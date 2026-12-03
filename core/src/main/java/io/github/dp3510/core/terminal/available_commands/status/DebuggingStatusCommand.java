package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.util.LinkedHashMap;
// mvn
// own
import io.github.dp3510.core.interfaces.LxCommandInt;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.configs.DebuggingConfigurations;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class DebuggingStatusCommand implements LxCommandInt {
    @Override
    public void processing() {
        try {
            DebuggingConfigurations debuggingConfigurations = ModuleManager.getDebuggingConfigurations();

            LinkedHashMap<String, Object> timeRows = new LinkedHashMap<>();
            timeRows.put("TOGGLE_TIME_HOURS", debuggingConfigurations.TOGGLE_TIME_HOURS);

            LinkedHashMap<String, Object> outputStatusRows = new LinkedHashMap<>();
            outputStatusRows.put("INFO_OUT_PUT", debuggingConfigurations.INFO_OUT_PUT);
            outputStatusRows.put("MESSAGE_OUT_PUT", debuggingConfigurations.MESSAGE_OUT_PUT);
            outputStatusRows.put("SECURITY_OUT_PUT", debuggingConfigurations.SECURITY_OUT_PUT);
            outputStatusRows.put("WARNING_OUT_PUT", debuggingConfigurations.WARNING_OUT_PUT);
            outputStatusRows.put("ERROR_OUT_PUT", debuggingConfigurations.ERROR_OUT_PUT);
            outputStatusRows.put("EXCEPTION_OUT_PUT", debuggingConfigurations.EXCEPTION_OUT_PUT);

            LinkedHashMap<String, Object> outputRows = new LinkedHashMap<>();
            outputRows.put("Time", timeRows);
            outputRows.put("Output", outputStatusRows);

            Output.printSection("Debugging configurations", outputRows);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [DebuggingStatusCommand].", e);
        }
    }
}
