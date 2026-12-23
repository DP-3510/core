package io.github.dp3510.core.interfaces.logging;
// java
// mvn
// core
// sdk
// own
import io.github.dp3510.core.tools.debugging.LogEvent;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Log event interception contract: the INTERCEPTION stage of the
 * universal logging pipeline. Interceptors observe every generated
 * {@link LogEvent} before it reaches processing/routing — for audit,
 * capture, enrichment, sampling or suppression.
 *
 * <p>Pipeline semantics: interceptors run as an ordered chain; each
 * interceptor receives the event produced by the previous stage.
 *
 * <ul>
 *   <li>Success result — the event continues downstream; the returned
 *       {@link LogEvent} may be the same instance or a replacement
 *       (enriched/annotated).</li>
 *   <li>Error result — the event is DROPPED: it never reaches the
 *       processing/routing stages. Interception is the suppression
 *       point of the pipeline.</li>
 * </ul>
 *
 * <p>{@link #getInterceptorId()} is an identity/diagnostics key, NOT an
 * ordering key: chain order is defined by the pipeline wiring (for
 * example registration order or an external comparator owned by the
 * pipeline implementation). The built-in
 * {@code io.github.dp3510.core.tools.security.SecretRedactionInterceptor}
 * is always the FIRST stage — {@code LogOutputModule} registers it in
 * its constructor before any embedder interceptor can be added, so
 * every later interceptor observes the already secret-scrubbed event
 * (lifecycle-hardening c-06).
 *
 * <p>Interceptors MUST NOT generate new log events themselves (directly
 * or through {@code ProcessingResult}): recursive emission would
 * re-enter the pipeline and can deadlock against the output lock —
 * the same rule that keeps the stream-failure reporter on a dedicated
 * thread. Interceptor failures are reported through the returned
 * {@link ProcessingResult}; they must never throw into the producing
 * thread.
 *
 * @since 2.0.0-beta
 */
public interface LxLogInterceptorInt {

    /**
     * Stable identifier of this interceptor, used for diagnostics and
     * as the natural key when interceptors are stored in a registry.
     *
     * @return the interceptor id (kebab-case by convention)
     */
    public String getInterceptorId();

    /**
     * Intercepts one log event.
     *
     * @param event the event produced by the previous pipeline stage;
     *        never {@code null}
     * @return on success, the event to continue downstream (same or
     *         replaced instance); on error, the event is dropped and
     *         the result carries the reason
     */
    public ProcessingResult<LogEvent<?>> intercept(
        LogEvent<?> event
    );
}
