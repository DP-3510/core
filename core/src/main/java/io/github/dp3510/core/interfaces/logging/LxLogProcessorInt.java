package io.github.dp3510.core.interfaces.logging;
// java
// mvn
// core
// sdk
// own
import io.github.dp3510.core.tools.debugging.LogEvent;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Log event processing contract: the PROCESSING stage of the universal
 * logging pipeline, between interception ({@link LxLogInterceptorInt})
 * and routing ({@link LxLogRouterInt}).
 *
 * <p>The processor applies processing POLICY to the structured event —
 * per-status and per-channel gating (the {@code *_OUT_PUT} /
 * {@code FILE_LOGGING_*} toggles), caller-context enrichment, payload
 * preparation — and decides whether the event proceeds to routing.
 *
 * <p>Pipeline semantics:
 *
 * <ul>
 *   <li>Success result — the event continues to routing; the returned
 *       {@link LogEvent} may be the same instance or an enriched
 *       replacement.</li>
 *   <li>Error result — the event is SUPPRESSED by policy (for example
 *       its status toggle is off): it never reaches the router.</li>
 * </ul>
 *
 * <p>Processing MUST NOT format the event into an output line —
 * formatting (timestamps, colors, {@code Output.format} data expansion,
 * error-stream selection) is exclusively the routing stage's job, so
 * that routers stay interchangeable over the same structured event.
 * Processors must never throw into the producing thread; failures are
 * reported through the returned {@link ProcessingResult}.
 *
 * @since 2.0.0-beta
 */
public interface LxLogProcessorInt {

    /**
     * Processes one intercepted log event.
     *
     * @param event the event produced by the interception stage;
     *        never {@code null}
     * @return on success, the event to route (same or enriched
     *         instance); on error, the event is suppressed and the
     *         result carries the reason
     */
    public ProcessingResult<LogEvent<?>> process(
        LogEvent<?> event
    );
}
