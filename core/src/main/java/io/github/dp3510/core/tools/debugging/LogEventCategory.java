package io.github.dp3510.core.tools.debugging;
// java
// mvn
// core
// sdk
// own

/**
 * Output category of a {@link LogEvent}: the structural dimension that
 * decides WHICH channel policy applies, orthogonal to
 * {@link ProcessingResult.LogStatus} which stays a pure severity.
 *
 * <p>{@link #ROUTINE} events are gated by the per-status {@code *_OUT_PUT}
 * toggles (console) and {@code FILE_LOGGING_*} toggles (file).
 * {@link #CORE} events are core infrastructure management/security audit
 * events: they are never suppressed by the per-status output policy and
 * are gated only by the dedicated CORE-event channel toggles
 * ({@code DebuggingModule.CORE_EVENT_OUT_PUT},
 * {@code FileLoggingModule.FILE_LOGGING_CORE_EVENT_OUT_PUT}) — never by
 * {@code WARNING_OUT_PUT} or any other severity toggle.
 *
 * <p>Category is structural, not textual: the routed line keeps the
 * severity prefix; the dedicated channel configuration is what makes the
 * output distinct.
 *
 * @since 2.0.0-beta
 */
public enum LogEventCategory {

    /** Routine operational output — gated by per-status {@code *_OUT_PUT} toggles. */
    ROUTINE,

    /** Core infrastructure management/security audit event — gated by the dedicated CORE-event channel config, never by WARNING_OUT_PUT. */
    CORE
}
