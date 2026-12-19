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
 * events. On the console a CORE event reaches the output only when BOTH
 * the dedicated channel toggle
 * ({@code DebuggingModule.CORE_EVENT_OUT_PUT}) AND the per-status
 * {@code *_OUT_PUT} toggle for the event's {@link ProcessingResult.LogStatus}
 * are enabled — a CORE-category {@code INFO} line still honors
 * {@code INFO_OUT_PUT}. On the file side CORE events bypass the per-status
 * policy entirely: they are gated only by
 * {@code FileLoggingModule.FILE_LOGGING_CORE_EVENT_OUT_PUT} and written to
 * the dedicated {@code FILE_LOGGING_CORE_EVENT_FILE_NAME} file.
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

    /** Core infrastructure management/security audit event — console requires the dedicated CORE-event toggle AND the per-status toggle for its LogStatus; file uses the dedicated CORE-event file channel. */
    CORE
}
