package io.github.dp3510.core.interfaces.logging;
// java
// mvn
// core
// sdk
// own
import io.github.dp3510.core.tools.debugging.LogEvent;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

/**
 * Log event generation contract: the GENERATION stage of the universal
 * logging pipeline. Turns raw log inputs into a structured
 * {@link LogEvent} — timestamped, unformatted, carrying status, success
 * flag, message, caller context and optional data/stack-trace payload
 * references.
 *
 * <p>This is the contract {@code ProcessingResult}-style producers and
 * direct emitters use to create events; the produced event then enters
 * the interception stage ({@link LxLogInterceptorInt}). Generators MUST
 * NOT format output and MUST NOT write to sinks themselves — emission
 * is the routing stage's ({@link LxLogRouterInt}) job.
 *
 * <p>Generation must never fail the producing operation: invalid input
 * is reported through the returned {@link ProcessingResult} and the
 * caller decides whether to log that failure through another channel.
 *
 * <p>Quiet producers ({@code ProcessingResult} {@code *WithoutOutput}
 * fabrics) bypass generation entirely — output suppression is decided
 * BEFORE an event exists, so {@link LogEvent} carries no suppressed
 * flag; the pipeline only ever sees events meant to be emitted.
 *
 * @since 2.0.0-beta
 */
public interface LxLogEventGeneratorInt {

    /**
     * Generates one structured log event.
     *
     * @param <T> the payload type carried in {@link LogEvent#getData()}
     * @param logStatus the severity/status; {@code null} derives it from
     *        {@code success}
     * @param success the success flag of the producing operation
     * @param message the raw message
     * @param callerContext optional caller description; may be
     *        {@code null}
     * @param data optional payload reference; kept unformatted
     * @param stackTrace optional stack trace text; may be {@code null}
     * @param dataOutput {@code true} when the data payload should
     *        participate in routed output
     * @return the generated {@link LogEvent}; an error
     *         {@link ProcessingResult} when the inputs are rejected
     */
    public <T> ProcessingResult<LogEvent<T>> generate(
        LogStatus logStatus,
        Boolean success,
        String message,
        String callerContext,
        T data,
        String stackTrace,
        boolean dataOutput
    );
}
