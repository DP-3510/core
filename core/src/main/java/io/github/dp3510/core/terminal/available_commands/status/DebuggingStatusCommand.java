package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.util.LinkedHashMap;
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.DebuggingModule;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.FileLoggingControllerModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// "$ dbg-stats" — prints the "Debugging modules" section. Pure arg-map
// stats dump: no declared args, never reads stdin, so it explicitly
// overrides fetchInteractiveInput() to false (the LxCommandInt default is
// false since 2.0.0).
public class DebuggingStatusCommand implements LxCommandInt {
    @Override
    public ProcessingResult<Boolean> processing(
        TerminalCommandInvocation invocation
    ) {
        try {
            DebuggingModule debuggingModule = ModuleManager.getDebuggingModule();
            FileLoggingModule fileLoggingModule = ModuleManager.getFileLoggingModule();
            FileLoggingControllerModule fileLoggingController = ModuleManager.getFileLoggingControllerModule();

            if (debuggingModule == null) {
                LinkedHashMap<String, Object> missingRows = new LinkedHashMap<>();
                missingRows.put("DEBUGGING_MODULE", Output.OutputStatus.MISSING);
                Output.printSection(LayerOutput.resolveCommand(this), "Debugging modules", missingRows);
                return fetchPrintedResult();
            }

            LinkedHashMap<String, Object> timeRows = new LinkedHashMap<>();
            timeRows.put("DEBUGGING_MODULE_TOGGLE_TIME_HOURS", debuggingModule.TOGGLE_TIME_HOURS);

            LinkedHashMap<String, Object> outputStatusRows = new LinkedHashMap<>();
            outputStatusRows.put("DEBUGGING_MODULE_CORE_OUT_PUT", debuggingModule.CORE_OUT_PUT);
            outputStatusRows.put("DEBUGGING_MODULE_INFO_OUT_PUT", debuggingModule.INFO_OUT_PUT);
            outputStatusRows.put("DEBUGGING_MODULE_MESSAGE_OUT_PUT", debuggingModule.MESSAGE_OUT_PUT);
            outputStatusRows.put("DEBUGGING_MODULE_SECURITY_OUT_PUT", debuggingModule.SECURITY_OUT_PUT);
            outputStatusRows.put("DEBUGGING_MODULE_WARNING_OUT_PUT", debuggingModule.WARNING_OUT_PUT);
            outputStatusRows.put("DEBUGGING_MODULE_ERROR_OUT_PUT", debuggingModule.ERROR_OUT_PUT);
            outputStatusRows.put("DEBUGGING_MODULE_EXCEPTION_OUT_PUT", debuggingModule.EXCEPTION_OUT_PUT);

            LinkedHashMap<String, Object> fileLoggingRows = new LinkedHashMap<>();
            fileLoggingRows.put("FILE_LOGGING", fetchFileLoggingStatus(fileLoggingModule, fileLoggingController));
            if (fileLoggingModule == null)
                fileLoggingRows.put("FILE_LOGGING_MODULE", Output.OutputStatus.MISSING);
            else {
                fileLoggingRows.put("FILE_LOGGING_ENABLED", fileLoggingModule.FILE_LOGGING_ENABLED);
                fileLoggingRows.put("FILE_LOGGING_BASE_DIRECTORY", fileLoggingModule.FILE_LOGGING_BASE_DIRECTORY);
                fileLoggingRows.put("FILE_LOGGING_MODE", fileLoggingModule.FILE_LOGGING_MODE);
                fileLoggingRows.put("FILE_LOGGING_ALL_IN_ONE_FILE_NAME", fileLoggingModule.FILE_LOGGING_ALL_IN_ONE_FILE_NAME);
                fileLoggingRows.put("FILE_LOGGING_CORE_OUT_PUT", fileLoggingModule.FILE_LOGGING_CORE_OUT_PUT);
                fileLoggingRows.put("FILE_LOGGING_INFO_OUT_PUT", fileLoggingModule.FILE_LOGGING_INFO_OUT_PUT);
                fileLoggingRows.put("FILE_LOGGING_MESSAGE_OUT_PUT", fileLoggingModule.FILE_LOGGING_MESSAGE_OUT_PUT);
                fileLoggingRows.put("FILE_LOGGING_SECURITY_OUT_PUT", fileLoggingModule.FILE_LOGGING_SECURITY_OUT_PUT);
                fileLoggingRows.put("FILE_LOGGING_WARNING_OUT_PUT", fileLoggingModule.FILE_LOGGING_WARNING_OUT_PUT);
                fileLoggingRows.put("FILE_LOGGING_ERROR_OUT_PUT", fileLoggingModule.FILE_LOGGING_ERROR_OUT_PUT);
                fileLoggingRows.put("FILE_LOGGING_EXCEPTION_OUT_PUT", fileLoggingModule.FILE_LOGGING_EXCEPTION_OUT_PUT);
            }
            fileLoggingRows.put("RUN_DIRECTORY", fileLoggingController == null ? "not-set" : String.valueOf(fileLoggingController.getRunDirectory()));

            LinkedHashMap<String, Object> outputRows = new LinkedHashMap<>();
            outputRows.put("Time", timeRows);
            outputRows.put("Console output", outputStatusRows);
            outputRows.put("File logging", fileLoggingRows);

            Output.printSection(LayerOutput.resolveCommand(this), "Debugging modules", outputRows);

            return fetchPrintedResult();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [DebuggingStatusCommand].", e);
        }
    }

    // the single interactive-input slot is for commands that read stdin;
    // a stats dump must not occupy it
    @Override
    public boolean fetchInteractiveInput() {
        return false;
    }

    @Override
    public TerminalCommandDocs fetchCommandDocs() {
        return TerminalCommandDocs.of(
            "Status",
            "outputs debugging modules.",
            "Prints the \"Debugging modules\" section: toggle time, per-status console output flags and the file-logging configuration. Every section and table title is styled by the owning layer.",
            null,
            null,
            null
        );
    }

    private ProcessingResult<Boolean> fetchPrintedResult() {
        return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The debugging modules stats were printed.", true);
    }

    private Output.OutputStatus fetchFileLoggingStatus(
        FileLoggingModule fileLoggingModule,
        FileLoggingControllerModule fileLoggingController
    ) {
        if (fileLoggingController != null && fileLoggingController.isRunning())
            return Output.OutputStatus.ACTIVE;
        if (fileLoggingModule != null && fileLoggingModule.FILE_LOGGING_ENABLED)
            return Output.OutputStatus.MISSING;

        return Output.OutputStatus.DISABLED;
    }
}
