package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.util.LinkedHashMap;
// mvn
// own
import io.github.dp3510.core.interfaces.LxNonInteractiveCommandInt;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.configs.DebuggingConfigurations;
import io.github.dp3510.core.configs.FileLoggingConfigurations;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.FileLoggingController;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class DebuggingStatusCommand implements LxNonInteractiveCommandInt {
    @Override
    public void processing() {
        try {
            DebuggingConfigurations debuggingConfigurations = ModuleManager.getDebuggingConfigurations();
            FileLoggingConfigurations fileLoggingConfigurations = ModuleManager.getFileLoggingConfigurations();
            FileLoggingController fileLoggingController = ModuleManager.getFileLoggingController();

            if (debuggingConfigurations == null) {
                LinkedHashMap<String, Object> missingRows = new LinkedHashMap<>();
                missingRows.put("DEBUGGING_CONFIGURATIONS", Output.OutputStatus.MISSING);
                Output.printSection("Debugging configurations", missingRows);
                return;
            }

            LinkedHashMap<String, Object> timeRows = new LinkedHashMap<>();
            timeRows.put("TOGGLE_TIME_HOURS", debuggingConfigurations.TOGGLE_TIME_HOURS);

            LinkedHashMap<String, Object> outputStatusRows = new LinkedHashMap<>();
            outputStatusRows.put("INFO_OUT_PUT", debuggingConfigurations.INFO_OUT_PUT);
            outputStatusRows.put("MESSAGE_OUT_PUT", debuggingConfigurations.MESSAGE_OUT_PUT);
            outputStatusRows.put("SECURITY_OUT_PUT", debuggingConfigurations.SECURITY_OUT_PUT);
            outputStatusRows.put("WARNING_OUT_PUT", debuggingConfigurations.WARNING_OUT_PUT);
            outputStatusRows.put("ERROR_OUT_PUT", debuggingConfigurations.ERROR_OUT_PUT);
            outputStatusRows.put("EXCEPTION_OUT_PUT", debuggingConfigurations.EXCEPTION_OUT_PUT);

            LinkedHashMap<String, Object> fileLoggingRows = new LinkedHashMap<>();
            fileLoggingRows.put("FILE_LOGGING", fetchFileLoggingStatus(fileLoggingConfigurations, fileLoggingController));
            if (fileLoggingConfigurations == null)
                fileLoggingRows.put("FILE_LOGGING_CONFIGURATIONS", Output.OutputStatus.MISSING);
            else {
                fileLoggingRows.put("FILE_LOGGING_ENABLED", fileLoggingConfigurations.FILE_LOGGING_ENABLED);
                fileLoggingRows.put("FILE_LOGGING_BASE_DIRECTORY", fileLoggingConfigurations.FILE_LOGGING_BASE_DIRECTORY);
                fileLoggingRows.put("FILE_LOGGING_MODE", fileLoggingConfigurations.FILE_LOGGING_MODE);
                fileLoggingRows.put("FILE_LOGGING_ALL_IN_ONE_FILE_NAME", fileLoggingConfigurations.FILE_LOGGING_ALL_IN_ONE_FILE_NAME);
                fileLoggingRows.put("FILE_LOGGING_INFO_OUT_PUT", fileLoggingConfigurations.FILE_LOGGING_INFO_OUT_PUT);
                fileLoggingRows.put("FILE_LOGGING_MESSAGE_OUT_PUT", fileLoggingConfigurations.FILE_LOGGING_MESSAGE_OUT_PUT);
                fileLoggingRows.put("FILE_LOGGING_SECURITY_OUT_PUT", fileLoggingConfigurations.FILE_LOGGING_SECURITY_OUT_PUT);
                fileLoggingRows.put("FILE_LOGGING_WARNING_OUT_PUT", fileLoggingConfigurations.FILE_LOGGING_WARNING_OUT_PUT);
                fileLoggingRows.put("FILE_LOGGING_ERROR_OUT_PUT", fileLoggingConfigurations.FILE_LOGGING_ERROR_OUT_PUT);
                fileLoggingRows.put("FILE_LOGGING_EXCEPTION_OUT_PUT", fileLoggingConfigurations.FILE_LOGGING_EXCEPTION_OUT_PUT);
            }
            fileLoggingRows.put("RUN_DIRECTORY", fileLoggingController == null ? "not-set" : String.valueOf(fileLoggingController.getRunDirectory()));

            LinkedHashMap<String, Object> outputRows = new LinkedHashMap<>();
            outputRows.put("Time", timeRows);
            outputRows.put("Console output", outputStatusRows);
            outputRows.put("File logging", fileLoggingRows);

            Output.printSection("Debugging configurations", outputRows);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [DebuggingStatusCommand].", e);
        }
    }

    private Output.OutputStatus fetchFileLoggingStatus(
        FileLoggingConfigurations fileLoggingConfigurations,
        FileLoggingController fileLoggingController
    ) {
        if (fileLoggingController != null && fileLoggingController.isRunning())
            return Output.OutputStatus.ACTIVE;
        if (fileLoggingConfigurations != null && fileLoggingConfigurations.FILE_LOGGING_ENABLED)
            return Output.OutputStatus.MISSING;

        return Output.OutputStatus.DISABLED;
    }
}
