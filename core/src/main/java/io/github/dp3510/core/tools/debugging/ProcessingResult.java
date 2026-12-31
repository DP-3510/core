package io.github.dp3510.core.tools.debugging;
// java
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
// mvn
// own
import io.github.dp3510.core.modules.DebuggingModule;
import io.github.dp3510.core.core.ModuleManager;

/**
 * Universal operation-result contract of the codebase: carries a
 * {@code success} flag, a {@link LogStatus}, a message, an optional
 * stack trace and an optional typed {@code data} payload.
 *
 * <p><b>Side effect on construction:</b> unless created through a
 * {@code *WithoutOutput} factory or with {@code outputSuppressed}, the
 * constructor immediately emits the log line through the log event
 * pipeline (generation -> interception -> processing -> routing, ur-11)
 * to the console and/or file sinks (subject to the per-status toggles
 * in {@code DebuggingModule}/{@code FileLoggingModule}). Constructing a
 * result without using it is therefore the normal way to log — see the
 * coding style guide. {@code *WithDataOutput} variants additionally
 * append a formatted rendering of {@link #getData()} to the emitted
 * line.
 *
 * <p>Factory families: {@code success*} ({@code success=true}),
 * {@code error*} ({@code success=false}), {@code *WithDataOutput}
 * (emit the data payload), {@code *WithoutOutput} (quiet — no console
 * or file emission; used by bulk processors and emergency paths).
 * Throwable-taking overloads capture the stack trace via
 * {@link ExceptionDiagnostics} into {@link #getStackTrace()}.
 *
 * <p>Thread safety: instances are effectively immutable after
 * construction (except the lazily built {@link #getLog()} cache);
 * construction performs I/O through the logging sinks.
 *
 * @param <T> the payload type carried in {@link #getData()}
 * @since 1.5.0
 */
public class ProcessingResult<T> {

    private static final String RESET  = "\u001B[0m";
    
    private static final String GREEN  = "\u001B[32m";          // INFO
    private static final String CYAN = "\u001B[36m";            // MESSAGE
    private static final String YELLOW = "\u001B[33m";          // WARNING
    private static final String ORANGE = "\u001B[38;5;208m";    // SECURITY
    private static final String RED    = "\u001B[31m";          // ERROR
    private static final String BOLD_RED = "\u001B[1;31m";      // EXCEPTION
    private static final String BOLD_CYAN = "\u001B[1;36m";     // CORE

    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");
    
    /**
     * Severity/status of a {@link ProcessingResult}; also selects the
     * console color and the per-status output toggles.
     *
     * @since 1.5.0
     */
    public enum LogStatus {
        /** Routine operation result. */
        INFO,
        /** Milestone/progress message for the operator. */
        MESSAGE,
        /** Authentication/permission denial. */
        SECURITY,
        /** Expected-but-unusual condition (not found, unsupported). */
        WARNING,
        /** Failed precondition or step. */
        ERROR,
        /** Caught exception (always paired with a throwable). */
        EXCEPTION,
        /** Core milestone — rare, high-importance lifecycle event (bootstrap, shutdown, degraded mode). */
        CORE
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
        // quiet (*WithoutOutput) results never reach emitLogEvent(), so the
        // ZonedDateTime.now() snapshot is dead allocation on the hot path;
        // createdAt stays null and getCreatedAt()/getLog() resolve it lazily
        this.createdAt = outputSuppressed ? null : ZonedDateTime.now();
        this.message = message != null ? message : "-";
        this.stackTrace = stackTrace;
        this.data = data;
        this.dataOutput = dataOutput;
        this.outputSuppressed = outputSuppressed;

        if (outputSuppressed)
            return;

        emitLogEvent();
    }
    
    // GETTERS
    public Boolean getSuccess() { return this.success; }
    public LogStatus getLogStatus() { return this.logStatus; }
    public ZonedDateTime getCreatedAt() {
        // suppressed results carry no construction timestamp; resolve it
        // on demand so the getter contract (non-null) still holds
        ZonedDateTime createdAtStamp = this.createdAt;
        return createdAtStamp != null ? createdAtStamp : ZonedDateTime.now();
    }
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
            case CORE:      return BOLD_CYAN + "[CORE]     " + RESET;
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
        // quiet results have no stored timestamp; getCreatedAt() resolves
        // one lazily — a single snapshot keeps date and time consistent
        ZonedDateTime createdAtStamp = getCreatedAt().minusHours(debuggingModule.TOGGLE_TIME_HOURS);
        String date = createdAtStamp.format(DATE_FORMATTER);
        String time = createdAtStamp.format(TIME_FORMATTER);

        // expandTabs keeps getLog() byte-identical to the routed
        // console line (LogEventRouterModule.formatEvent applies the
        // same expansion to the same header+message prefix)
        return LogLineLayout.expandTabs(
            LogLineLayout.header(date, time, getColoredPrefix(logStatus)) + message
        );
    }

    private DebuggingModule fetchDebuggingModule() {
        DebuggingModule debuggingModule = ModuleManager.getDebuggingModule();
        if (debuggingModule == null)
            return new DebuggingModule();

        return debuggingModule;
    }

    // ur-11: emission is routed through the log event pipeline — the
    // structured LogEvent (built with this result's own createdAt so the
    // routed line stays byte-identical) enters interception ->
    // processing -> routing inside LogOutputModule; per-status console/
    // file gating is the processor+router policy, not decided here
    private void emitLogEvent() {
        LogEvent<T> event = new LogEvent<>(this.createdAt, this.logStatus, this.success, this.message, null, this.data, this.stackTrace, this.dataOutput);

        LogOutputModule.getInstance().emitEvent(event);
    }
}
