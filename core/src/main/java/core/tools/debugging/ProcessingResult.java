package core.tools.debugging;
// java
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
// mvn
// own
import core.main.ModuleManager;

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

    private ProcessingResult(
        Boolean success, 
        LogStatus logStatus, 
        String message, 
        String stackTrace, 
        T data
    ) {
        this.success = success;
        this.logStatus = logStatus != null ? logStatus : (success ? LogStatus.INFO : LogStatus.ERROR);
        this.createdAt = ZonedDateTime.now();
        this.message = message != null ? message : "-";
        this.stackTrace = stackTrace;
        this.data = data;
        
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
        return new ProcessingResult<>(true, LogStatus.INFO, "Success", null, data);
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

    // TOOLS
    private static String parseStackTrace(Throwable t) {
        if (t == null) return null;
    
        StackTraceElement[] trace = t.getStackTrace();
        String originStr = (trace != null && trace.length > 0) 
            ? trace[0].getClassName() + "." + trace[0].getMethodName() + "(" + trace[0].getFileName() + ":" + trace[0].getLineNumber() + ")"
            : "Unknown Source";
    
        String main = "[" + t.getClass().getSimpleName() + "] " + t.getMessage() + " | " + originStr;
    
        Throwable cause = t.getCause();
        if (cause == null) return main;
    
        StackTraceElement[] causeTrace = cause.getStackTrace();
        String causeOriginStr = (causeTrace != null && causeTrace.length > 0)
            ? causeTrace[0].getClassName() + "." + causeTrace[0].getMethodName() + "(" + causeTrace[0].getFileName() + ":" + causeTrace[0].getLineNumber() + ")"
            : "Unknown Source";
            
        String causeLine = " | Caused by: [" + cause.getClass().getSimpleName() + "] " + cause.getMessage() + " " + causeOriginStr;
    
        return "\n" + main + causeLine;  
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
        String date = createdAt.minusHours(ModuleManager.getDebuggingConfigurations().TOGGLE_TIME_HOURS).format(DATE_FORMATTER);
        String time = createdAt.minusHours(ModuleManager.getDebuggingConfigurations().TOGGLE_TIME_HOURS).format(TIME_FORMATTER);

        return String.format("[%s] [%s]\t%s\t%s", date, time, getColoredPrefix(logStatus), message);
    }

    private boolean isOutPutEnabled() {
        switch (logStatus) {
            case INFO:      return ModuleManager.getDebuggingConfigurations().INFO_OUT_PUT;
            case MESSAGE:   return ModuleManager.getDebuggingConfigurations().MESSAGE_OUT_PUT;
            case SECURITY:  return ModuleManager.getDebuggingConfigurations().SECURITY_OUT_PUT;
            case WARNING:   return ModuleManager.getDebuggingConfigurations().WARNING_OUT_PUT;
            case ERROR:     return ModuleManager.getDebuggingConfigurations().ERROR_OUT_PUT;
            case EXCEPTION: return ModuleManager.getDebuggingConfigurations().EXCEPTION_OUT_PUT;
            default:        return false;
        }
    }

    private void tryOutPut() {
        if (stackTrace != null)
            return;
        if (!isOutPutEnabled())
            return;

        String log = getLog();

        switch (logStatus) {
            case INFO:
                if (ModuleManager.getDebuggingConfigurations().INFO_OUT_PUT)
                    System.out.println(log);
                break;
            case MESSAGE:
                if (ModuleManager.getDebuggingConfigurations().MESSAGE_OUT_PUT)
                    System.out.println(log);
                break;
            
            case SECURITY:
                if (ModuleManager.getDebuggingConfigurations().SECURITY_OUT_PUT)
                    System.out.println(log);
                break;
            case WARNING:
                if (ModuleManager.getDebuggingConfigurations().WARNING_OUT_PUT)
                    System.out.println(log);
                break;
            case ERROR:
                if (ModuleManager.getDebuggingConfigurations().ERROR_OUT_PUT)
                    System.out.println(log);
                break;
            case EXCEPTION:
                if (ModuleManager.getDebuggingConfigurations().EXCEPTION_OUT_PUT)
                    System.out.println(log);
                break;
            default:
                break;
        }
    }

    private void tryOutPutWithStackTrace() {
        if (stackTrace == null)
            return;
        if (!isOutPutEnabled())
            return;

        String log = getLog();

        switch (logStatus) {
            case INFO:
                if (ModuleManager.getDebuggingConfigurations().INFO_OUT_PUT)
                    System.out.println(log + ", " + stackTrace);
                break;            
            case MESSAGE:
                if (ModuleManager.getDebuggingConfigurations().MESSAGE_OUT_PUT)
                    System.out.println(log + ", " + stackTrace);
                break;
            case SECURITY:
                if (ModuleManager.getDebuggingConfigurations().SECURITY_OUT_PUT)
                    System.out.println(log + ", " + stackTrace);
                break;
            case WARNING:
                if (ModuleManager.getDebuggingConfigurations().WARNING_OUT_PUT)
                    System.out.println(log + ", " + stackTrace);
                break;
            case ERROR:
                if (ModuleManager.getDebuggingConfigurations().ERROR_OUT_PUT)
                    System.out.println(log + ", " + stackTrace);
                break;
            case EXCEPTION:
                if (ModuleManager.getDebuggingConfigurations().EXCEPTION_OUT_PUT)
                    System.out.println(log + ", " + stackTrace);
                break;
            default:
                break;
        }
    }
}