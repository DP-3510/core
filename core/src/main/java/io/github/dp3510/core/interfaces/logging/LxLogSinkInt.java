package io.github.dp3510.core.interfaces.logging;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.LogEventCategory;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Log sink contract: the lowest-level output target behind
 * {@link LxLoggerInt} — console, file, or any custom destination.
 *
 * <p>Implementations include {@code ConsoleLogSinkModule},
 * {@code FileLogSinkModule}, {@code AsyncFileLogSinkModule} and
 * {@code BoundedConsoleLogSinkModule}.
 *
 * <p><b>Blocking contract (lifecycle-hardening c-04):</b> sinks invoked
 * from lock-held dispatch paths (notably {@code OUTPUT_LOCK} inside
 * {@code LogOutputModule}) SHOULD NOT block indefinitely — prefer a
 * bounded-time enqueue onto an internal queue drained by a dedicated
 * writer (the {@code Async*} wrappers). Route sinks registered through
 * {@code LxLogRouterInt#registerRoute} are dispatched by
 * {@code AsyncLogRouteDispatcher} OFF {@code OUTPUT_LOCK} on a shared
 * daemon writer when {@code RUNTIME_RESILIENCE_LOG_ROUTE_ASYNC_ENABLED}
 * is on, so their {@code print} implementations SHOULD still complete
 * in bounded time but are no longer on the logging lock path; ordering
 * relative to the built-in console/file channels is best-effort, not
 * serialized.
 *
 * @since 2.0.0-beta
 */
public interface LxLogSinkInt {

    /**
     * Writes one line to the sink.
     *
     * @param output the text to write
     * @param errorStream {@code true} targets the error stream,
     *        {@code false} the standard stream
     */
    public void print(
        String output,
        boolean errorStream
    );

    /**
     * Status-aware overload; the default implementation delegates to
     * {@link #print(String, boolean)} ignoring the status.
     *
     * @param output the text to write
     * @param errorStream {@code true} targets the error stream
     * @param logStatus the severity/status of the line
     */
    public default void print(
        String output,
        boolean errorStream,
        ProcessingResult.LogStatus logStatus
    ) {
        print(output, errorStream);
    }

    /**
     * Category-aware overload; the default implementation delegates to
     * {@link #print(String, boolean, ProcessingResult.LogStatus)}
     * ignoring the category, so foreign sinks keep working unchanged.
     *
     * @param output the text to write
     * @param errorStream {@code true} targets the error stream
     * @param logStatus the severity/status of the line
     * @param category the {@link LogEventCategory} of the producing event
     */
    public default void print(
        String output,
        boolean errorStream,
        ProcessingResult.LogStatus logStatus,
        LogEventCategory category
    ) {
        print(output, errorStream, logStatus);
    }
}
