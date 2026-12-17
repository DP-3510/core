package io.github.dp3510.core.tools.debugging;
// java
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.logging.LxLogProcessorInt;
import io.github.dp3510.core.modules.DebuggingModule;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// default LxLogProcessorInt of the log event pipeline: applies the
// per-status output policy — an event proceeds only when at least one
// channel (console *_OUT_PUT toggle or FILE_LOGGING_* file toggle) is
// enabled for its LogStatus; otherwise the error result suppresses it
// before routing. per-channel gating inside the enabled set is the
// router's route-level policy (the console route re-checks the console
// toggle; the file route delegates to the sink's own gating), mirroring
// the pre-pipeline split where ProcessingResult decided console
// visibility and FileLogSinkModule decided file visibility
//
// stage results are quiet (*WithoutOutput fabrics): a suppressed or
// accepted event is pipeline plumbing, never operator output, and an
// emitting result would re-enter the pipeline recursively
public class LogEventProcessorModule implements LxLogProcessorInt {

    @Override
    public ProcessingResult<LogEvent<?>> process(
        LogEvent<?> event
    ) {
        try {
            if (event == null)
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Variable [event] is null.");

            // CORE-category events are created regardless of display
            // config: they bypass the all-channels-off suppression and
            // always reach the router/interceptor chain; the router's
            // dedicated CORE-event toggles decide actual output
            if (event.getCategory() == LogEventCategory.CORE)
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Core-category log event passed the output policy.", event);

            LogStatus logStatus = event.getLogStatus();
            if (!isConsoleOutputEnabled(logStatus) && !isFileOutputEnabled(logStatus))
                return ProcessingResult.errorWithoutOutput(LogStatus.WARNING, "Log event was suppressed by the output policy.", event);

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Log event passed the output policy.", event);
        }
        catch (Exception e) {
            return ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION, "Exception while processing the log event.", e);
        }
    }

    // TOOLS
    // per-status console toggle policy (DebuggingModule *_OUT_PUT); shared
    // with the router's console route so the emit/no-emit decision and the
    // console-route decision can never disagree
    public static boolean isConsoleOutputEnabled(
        LogStatus logStatus
    ) {
        DebuggingModule debuggingModule = ModuleManager.getDebuggingModule();
        if (debuggingModule == null)
            debuggingModule = new DebuggingModule();

        if (logStatus == null)
            return false;

        switch (logStatus) {
            case CORE:      return debuggingModule.CORE_OUT_PUT;
            case INFO:      return debuggingModule.INFO_OUT_PUT;
            case MESSAGE:   return debuggingModule.MESSAGE_OUT_PUT;
            case SECURITY:  return debuggingModule.SECURITY_OUT_PUT;
            case WARNING:   return debuggingModule.WARNING_OUT_PUT;
            case ERROR:     return debuggingModule.ERROR_OUT_PUT;
            case EXCEPTION: return debuggingModule.EXCEPTION_OUT_PUT;
            default:        return false;
        }
    }

    // per-status file toggle policy (FileLoggingModule FILE_LOGGING_*);
    // the file route additionally relies on the sink's own gating, exactly
    // like the pre-pipeline dispatch did
    public static boolean isFileOutputEnabled(
        LogStatus logStatus
    ) {
        FileLoggingModule fileLoggingModule = ModuleManager.getFileLoggingModule();
        if (fileLoggingModule == null || !fileLoggingModule.FILE_LOGGING_ENABLED)
            return false;

        if (logStatus == null)
            return false;

        switch (logStatus) {
            case CORE:      return fileLoggingModule.FILE_LOGGING_CORE_OUT_PUT;
            case INFO:      return fileLoggingModule.FILE_LOGGING_INFO_OUT_PUT;
            case MESSAGE:   return fileLoggingModule.FILE_LOGGING_MESSAGE_OUT_PUT;
            case SECURITY:  return fileLoggingModule.FILE_LOGGING_SECURITY_OUT_PUT;
            case WARNING:   return fileLoggingModule.FILE_LOGGING_WARNING_OUT_PUT;
            case ERROR:     return fileLoggingModule.FILE_LOGGING_ERROR_OUT_PUT;
            case EXCEPTION: return fileLoggingModule.FILE_LOGGING_EXCEPTION_OUT_PUT;
            default:        return false;
        }
    }
}
