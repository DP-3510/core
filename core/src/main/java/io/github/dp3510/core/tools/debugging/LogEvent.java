package io.github.dp3510.core.tools.debugging;
// java
import java.time.ZonedDateTime;
// mvn
// core
// sdk
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

/**
 * Structured log event of the universal logging pipeline: the single
 * payload type exchanged between the generation, interception,
 * processing and routing contracts
 * ({@code LxLogEventGeneratorInt}/{@code LxLogInterceptorInt}/
 * {@code LxLogProcessorInt}/{@code LxLogRouterInt} in
 * {@code interfaces.logging}).
 *
 * <p>Unlike the flattened {@code String} line produced by
 * {@link ProcessingResult#getLog()} today, a {@code LogEvent}
 * carries the structured fields separately: {@link LogStatus},
 * {@code success} flag, creation timestamp, raw message, optional
 * caller context, optional data payload reference and optional stack
 * trace reference. The event is NEVER formatted — timestamp rendering,
 * colors, {@code Output.format} data expansion and stream selection are
 * routing-stage concerns.
 *
 * <p>{@link #getData()} is a payload REFERENCE, not a rendered string:
 * consumers that need a textual form must format it themselves (the
 * routing stage owns formatting). {@link #isDataOutput()} records
 * whether the producing call asked for the data payload to participate
 * in output at all.
 *
 * <p>Instances are immutable after construction; pipeline stages that
 * need to change content return a new {@code LogEvent}.
 *
 * @param <T> the payload type carried in {@link #getData()}
 * @since 2.0.0-beta
 */
public class LogEvent<T> {

    // VARIABLES
    private final ZonedDateTime createdAt;
    private final LogStatus logStatus;
    private final Boolean success;
    private final String message;
    private final String callerContext;
    private final T data;
    private final String stackTrace;
    private final boolean dataOutput;
    private final LogEventCategory category;

    // CONSTRUCTORS
    /**
     * Creates an event stamped with the current time.
     *
     * @param logStatus the severity/status; when {@code null} it is
     *        derived from {@code success} (INFO on success, ERROR
     *        otherwise) mirroring {@link ProcessingResult}
     * @param success the success flag of the producing operation
     * @param message the raw message; {@code null} is stored as
     *        {@code "-"}
     * @param callerContext optional caller description (for example
     *        {@code CallerUtil}-style {@code class.method(file:line)});
     *        may be {@code null}
     * @param data optional payload reference; kept unformatted
     * @param stackTrace optional stack trace text; may be {@code null}
     * @param dataOutput {@code true} when the data payload should
     *        participate in routed output
     */
    public LogEvent(
        LogStatus logStatus,
        Boolean success,
        String message,
        String callerContext,
        T data,
        String stackTrace,
        boolean dataOutput
    ) {
        this(ZonedDateTime.now(), logStatus, success, message, callerContext, data, stackTrace, dataOutput, LogEventCategory.ROUTINE);
    }

    /**
     * Creates an event with an explicit timestamp (used by tests and by
     * generators replaying recorded events).
     *
     * @param createdAt the event timestamp; {@code null} falls back to
     *        the current time
     * @param logStatus the severity/status; when {@code null} it is
     *        derived from {@code success}
     * @param success the success flag of the producing operation
     * @param message the raw message; {@code null} is stored as
     *        {@code "-"}
     * @param callerContext optional caller description; may be
     *        {@code null}
     * @param data optional payload reference; kept unformatted
     * @param stackTrace optional stack trace text; may be {@code null}
     * @param dataOutput {@code true} when the data payload should
     *        participate in routed output
     */
    public LogEvent(
        ZonedDateTime createdAt,
        LogStatus logStatus,
        Boolean success,
        String message,
        String callerContext,
        T data,
        String stackTrace,
        boolean dataOutput
    ) {
        this(createdAt, logStatus, success, message, callerContext, data, stackTrace, dataOutput, LogEventCategory.ROUTINE);
    }

    /**
     * Creates an event with an explicit timestamp and output category
     * (used by generators replaying recorded events and by management
     * emitters producing {@link LogEventCategory#CORE} audit events).
     *
     * @param createdAt the event timestamp; {@code null} falls back to
     *        the current time
     * @param logStatus the severity/status; when {@code null} it is
     *        derived from {@code success}
     * @param success the success flag of the producing operation
     * @param message the raw message; {@code null} is stored as
     *        {@code "-"}
     * @param callerContext optional caller description; may be
     *        {@code null}
     * @param data optional payload reference; kept unformatted
     * @param stackTrace optional stack trace text; may be {@code null}
     * @param dataOutput {@code true} when the data payload should
     *        participate in routed output
     * @param category the output category; {@code null} falls back to
     *        {@link LogEventCategory#ROUTINE}
     */
    public LogEvent(
        ZonedDateTime createdAt,
        LogStatus logStatus,
        Boolean success,
        String message,
        String callerContext,
        T data,
        String stackTrace,
        boolean dataOutput,
        LogEventCategory category
    ) {
        this.createdAt = createdAt != null ? createdAt : ZonedDateTime.now();
        this.logStatus = logStatus != null ? logStatus : (Boolean.TRUE.equals(success) ? LogStatus.INFO : LogStatus.ERROR);
        this.success = success;
        this.message = message != null ? message : "-";
        this.callerContext = callerContext;
        this.data = data;
        this.stackTrace = stackTrace;
        this.dataOutput = dataOutput;
        this.category = category != null ? category : LogEventCategory.ROUTINE;
    }

    // COPY-ON-WRITE (lifecycle-hardening c-06): pipeline stages that
    // rewrite content (the built-in secret-redaction interceptor) return
    // a new event preserving every other field — createdAt, category,
    // status, success flag, caller context, data payload and flags are
    // carried over unchanged; only the named field is replaced
    public LogEvent<T> withMessage(
        String newMessage
    ) {
        return new LogEvent<>(this.createdAt, this.logStatus, this.success, newMessage, this.callerContext, this.data, this.stackTrace, this.dataOutput, this.category);
    }

    public LogEvent<T> withStackTrace(
        String newStackTrace
    ) {
        return new LogEvent<>(this.createdAt, this.logStatus, this.success, this.message, this.callerContext, this.data, newStackTrace, this.dataOutput, this.category);
    }

    // GETTERS & SETTERS
    public ZonedDateTime getCreatedAt() { return this.createdAt; }
    public LogStatus getLogStatus() { return this.logStatus; }
    public Boolean getSuccess() { return this.success; }
    public String getMessage() { return this.message; }
    public String getCallerContext() { return this.callerContext; }
    public T getData() { return this.data; }
    public String getStackTrace() { return this.stackTrace; }
    public boolean isDataOutput() { return this.dataOutput; }
    public LogEventCategory getCategory() { return this.category; }
}
