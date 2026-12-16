package io.github.dp3510.core.tools.debugging;
// java
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
// mvn
// own
import io.github.dp3510.core.modules.DebuggingModule;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.tools.Output;

public class ProcessingResult<T> {
    
    private static final String RESET  = "\u001B[0m";
    
    private static final String GREEN  = "\u001B[32m";          // INFO
    private static final String CYAN = "\u001B[36m";            // MESSAGE
    private static final String YELLOW = "\u001B[33m";          // WARNING
    private static final String ORANGE = "\u001B[38;5;208m";    // SECURITY
    private static final String RED    = "\u001B[31m";          // ERROR
    private static final String BOLD_RED = "\u001B[1;31m";      // EXCEPTION

    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");
    
    public enum LogStatus {
        INFO, 
        MESSAGE,
        SECURITY,
        WARNING, 
        ERROR, 
        EXCEPTION
    }
    
    private final Boolean success;
    private final ZonedDateTime createdAt; 
    private final LogStatus logStatus;
    private final String message;
    private String log;
    private final String stackTrace;
    private final T data;
    private final boolean dataOutput;
    private final boolean outputSuppressed;

    private ProcessingResult(
        Boolean success,
        LogStatus logStatus,
        String message,
        String stackTrace,
        T data
    ) {
        this(success, logStatus, message, stackTrace, data, false);
    }

    private ProcessingResult(
        Boolean success,
        LogStatus logStatus,
        String message,
        String stackTrace,
        T data,
        boolean dataOutput
    ) {
        this(success, logStatus, message, stackTrace, data, dataOutput, false);
    }

    private ProcessingResult(
        Boolean success,
        LogStatus logStatus,
        String message,
        String stackTrace,
        T data,
        boolean dataOutput,
        boolean outputSuppressed
    ) {
        this.success = success;
        this.logStatus = logStatus != null ? logStatus : (success ? LogStatus.INFO : LogStatus.ERROR);
        this.createdAt = ZonedDateTime.now();
        this.message = message != null ? message : "-";
        this.stackTrace = stackTrace;
        this.data = data;
        this.dataOutput = dataOutput;
        this.outputSuppressed = outputSuppressed;

        if (outputSuppressed)
            return;

        tryOutPut();
        tryOutPutWithStackTrace();
    }
    
    // GETTERS
    public Boolean getSuccess() { return this.success; }
    public LogStatus getLogStatus() { return this.logStatus; }
    public ZonedDateTime getCreatedAt() { return this.createdAt; } 
    public String getMessage() { return this.message; }
    public String getLog() {
        if (this.log == null)
            this.log = logBuilder();

        return this.log;
    }
    public String getStackTrace() { return this.stackTrace; }
    public T getData() { return this.data; }

    // SUCCESS FABRICS
    public static <T> ProcessingResult<T> success(String message) {
        return new ProcessingResult<>(true, LogStatus.INFO, message, null, null);
    }

    public static <T> ProcessingResult<T> success(LogStatus logStatus, String message) {
        return new ProcessingResult<>(true, logStatus, message, null, null);
    }

    public static <T> ProcessingResult<T> success(String message, T data) {
        return new ProcessingResult<>(true, LogStatus.INFO, message, null, data);
    }
    
    public static <T> ProcessingResult<T> success(LogStatus logStatus, String message, T data) {
        return new ProcessingResult<>(true, logStatus, message, null, data);
    }

    public static <T> ProcessingResult<T> success(T data) {
        return new ProcessingResult<>(true, LogStatus.INFO, "Success.", null, data);
    }

    public static <T> ProcessingResult<T> successWithDataOutput(
        String message,
        T data
    ) {
        return new ProcessingResult<>(true, LogStatus.INFO, message, null, data, true);
    }

    public static <T> ProcessingResult<T> successWithDataOutput(
        LogStatus logStatus,
        String message,
        T data
    ) {
        return new ProcessingResult<>(true, logStatus, message, null, data, true);
    }

    // QUIET FABRICS (bulk processors such as the log audit emit one result per
    // scanned line; per-line console/file output would flood the sinks, so these
    // variants carry the same payload but suppress the automatic log emission)
    public static <T> ProcessingResult<T> successWithoutOutput(
        LogStatus logStatus,
        String message,
        T data
    ) {
        return new ProcessingResult<>(true, logStatus, message, null, data, false, true);
    }

    // ERROR FABRICS
    public static <T> ProcessingResult<T> error(String message) {
        return new ProcessingResult<>(false, LogStatus.ERROR, message, null, null);
    }   

    public static <T> ProcessingResult<T> error(LogStatus logStatus, String message) {
        return new ProcessingResult<>(false, logStatus, message, null, null);
    }

    public static <T> ProcessingResult<T> error(String message, T data) {
        return new ProcessingResult<>(false, LogStatus.ERROR, message, null, data);
    }

    public static <T> ProcessingResult<T> error(LogStatus logStatus, String message, T data) {
        return new ProcessingResult<>(false, logStatus, message, null, data);
    }

    public static <T> ProcessingResult<T> error(LogStatus logStatus, String message, Throwable throwable) {
        return new ProcessingResult<>(false, logStatus, message, parseStackTrace(throwable), null);
    }
    
    public static <T> ProcessingResult<T> error(LogStatus logStatus, String message, Throwable throwable, T data) {
        return new ProcessingResult<T>(false, logStatus, message, parseStackTrace(throwable), data);
    }

    public static <T> ProcessingResult<T> errorWithDataOutput(
        String message,
        T data
    ) {
        return new ProcessingResult<>(false, LogStatus.ERROR, message, null, data, true);
    }

    public static <T> ProcessingResult<T> errorWithDataOutput(
        LogStatus logStatus,
        String message,
        T data
    ) {
        return new ProcessingResult<>(false, logStatus, message, null, data, true);
    }

    public static <T> ProcessingResult<T> errorWithDataOutput(
        LogStatus logStatus,
        String message,
        Throwable throwable,
        T data
    ) {
        return new ProcessingResult<>(false, logStatus, message, parseStackTrace(throwable), data, true);
    }

    public static <T> ProcessingResult<T> errorWithoutOutput(
        LogStatus logStatus,
        String message
    ) {
        return new ProcessingResult<>(false, logStatus, message, null, null, false, true);
    }

    public static <T> ProcessingResult<T> errorWithoutOutput(
        LogStatus logStatus,
        String message,
        T data
    ) {
        return new ProcessingResult<>(false, logStatus, message, null, data, false, true);
    }

    // quiet throwable variant — captures the stack trace into the result
    // payload without emitting console/file output; used by the OOM
    // emergency reporter where the normal emitting path may itself fail
    public static <T> ProcessingResult<T> errorWithoutOutput(
        LogStatus logStatus,
        String message,
        Throwable throwable
    ) {
        return new ProcessingResult<>(false, logStatus, message, parseStackTrace(throwable), null, false, true);
    }

    // TOOLS
    private static String parseStackTrace(Throwable throwable) {
        return ExceptionDiagnostics.build(throwable);
    }

    private String getColoredPrefix(LogStatus status) {
        switch (status) {    
            case MESSAGE:   return CYAN     + "[MESSAGE]  " + RESET;
            case SECURITY:  return ORANGE   + "[SECURITY] " + RESET;
            case WARNING:   return YELLOW   + "[WARNING]  " + RESET;
            case ERROR:     return RED      + "[ERROR]    " + RESET;
            case EXCEPTION: return BOLD_RED + "[EXCEPTION]" + RESET;
            default:        return GREEN    + "[INFO]     " + RESET;
        }
    }

    private String logBuilder() {
        DebuggingModule debuggingModule = fetchDebuggingModule();
        String date = createdAt.minusHours(debuggingModule.TOGGLE_TIME_HOURS).format(DATE_FORMATTER);
        String time = createdAt.minusHours(debuggingModule.TOGGLE_TIME_HOURS).format(TIME_FORMATTER);

        return String.format("[%s] [%s]\t%s\t%s", date, time, getColoredPrefix(logStatus), message);
    }

    private boolean isOutPutEnabled() {
        DebuggingModule debuggingModule = fetchDebuggingModule();
        switch (logStatus) {
            case INFO:      return debuggingModule.INFO_OUT_PUT;
            case MESSAGE:   return debuggingModule.MESSAGE_OUT_PUT;
            case SECURITY:  return debuggingModule.SECURITY_OUT_PUT;
            case WARNING:   return debuggingModule.WARNING_OUT_PUT;
            case ERROR:     return debuggingModule.ERROR_OUT_PUT;
            case EXCEPTION: return debuggingModule.EXCEPTION_OUT_PUT;
            default:        return false;
        }
    }

    private DebuggingModule fetchDebuggingModule() {
        DebuggingModule debuggingModule = ModuleManager.getDebuggingModule();
        if (debuggingModule == null)
            return new DebuggingModule();

        return debuggingModule;
    }

    private void tryOutPut() {
        if (stackTrace != null)
            return;
        if (!isOutPutEnabled() && !isFileOutPutEnabled())
            return;

        printOutput(null);
    }

    private void tryOutPutWithStackTrace() {
        if (stackTrace == null)
            return;
        if (!isOutPutEnabled() && !isFileOutPutEnabled())
            return;

        printOutput(stackTrace);
    }

    private boolean isFileOutPutEnabled() {
        FileLoggingModule fileLoggingModule = ModuleManager.getFileLoggingModule();
        if (fileLoggingModule == null || !fileLoggingModule.FILE_LOGGING_ENABLED)
            return false;

        switch (logStatus) {
            case INFO:      return fileLoggingModule.FILE_LOGGING_INFO_OUT_PUT;
            case MESSAGE:   return fileLoggingModule.FILE_LOGGING_MESSAGE_OUT_PUT;
            case SECURITY:  return fileLoggingModule.FILE_LOGGING_SECURITY_OUT_PUT;
            case WARNING:   return fileLoggingModule.FILE_LOGGING_WARNING_OUT_PUT;
            case ERROR:     return fileLoggingModule.FILE_LOGGING_ERROR_OUT_PUT;
            case EXCEPTION: return fileLoggingModule.FILE_LOGGING_EXCEPTION_OUT_PUT;
            default:        return false;
        }
    }

    private void printOutput(
        String stackTrace
    ) {
        StringBuilder outputBuilder = new StringBuilder();
        outputBuilder.append(getLog());

        if (stackTrace != null)
            outputBuilder.append(stackTrace);

        if (this.dataOutput) {
            String formattedData = Output.format("data", this.data);
            outputBuilder.append("\n\t").append(formattedData.replace("\n", "\n\t"));
        }

        LogOutputModule.getInstance().print(outputBuilder.toString(), logStatus == LogStatus.ERROR || logStatus == LogStatus.EXCEPTION || logStatus == LogStatus.SECURITY, logStatus, isOutPutEnabled());
    }
}
