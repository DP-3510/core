package core.terminal.available_commands.status;
// java
// mvn
// own
import core.interfaces.LxCommandInt;
import core.main.ModuleManager;
import core.configs.DebuggingConfigurations;
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;

public class DebuggingStatusCommand implements LxCommandInt {
    @Override
    public void processing() {
        try {
            String rowTemplate = "%-40s [%s]\n";
            StringBuilder sb = new StringBuilder();

            DebuggingConfigurations debuggingConfigurations = ModuleManager.getDebuggingConfigurations();

            sb.append("\n=== Debugging configurations ===\n\n");

            sb.append(String.format(rowTemplate, "TOGGLE_TIME_HOURS:", debuggingConfigurations.TOGGLE_TIME_HOURS));
            sb.append("\n");

            sb.append(String.format(rowTemplate, "INFO_OUT_PUT:", debuggingConfigurations.INFO_OUT_PUT));
            sb.append(String.format(rowTemplate, "MESSAGE_OUT_PUT:", debuggingConfigurations.MESSAGE_OUT_PUT));
            sb.append("\n");

            sb.append(String.format(rowTemplate, "SECURITY_OUT_PUT:", debuggingConfigurations.SECURITY_OUT_PUT));
            sb.append(String.format(rowTemplate, "WARNING_OUT_PUT:", debuggingConfigurations.WARNING_OUT_PUT));
            sb.append("\n");

            sb.append(String.format(rowTemplate, "ERROR_OUT_PUT:", debuggingConfigurations.ERROR_OUT_PUT));
            sb.append(String.format(rowTemplate, "EXCEPTION_OUT_PUT:", debuggingConfigurations.EXCEPTION_OUT_PUT));
            sb.append("\n");

            System.out.print(sb.toString());
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while trying to processing [DebuggingStatusCommand]", e);
        }
    }
}
