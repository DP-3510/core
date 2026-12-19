package io.github.dp3510.core.tools.debugging;
// java
// mvn
// core
// sdk
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// section 03 D7 core-management event emitter: converts a completed
// core-infrastructure management outcome into ONE structured LogEvent
// whose data payload is a CoreOperationEvent, routed through the ur-11
// pipeline (interception -> processing -> routing) via
// LogOutputModule.emitEvent, and returns the equivalent quiet
// ProcessingResult to the caller. Mirrors the
// RegistryOperationEventEmitter precedent; public because the
// management surface spans the core/, lifecycle/ and tools/debugging
// packages.
//
// T-0002: every call site is AFTER the caller's monitor release (the
// DeferredResult pattern) or on a pre-lock rejection path that holds
// no management monitor — the event write acquires OUTPUT_LOCK under
// exactly the same caller locks a plain ProcessingResult construction
// would, so no new lock-order edge is introduced
// (concurrency-model.md section 9)
//
// the emitted LogEvent always carries LogEventCategory.CORE: the event
// is created regardless of display config; on the console it is gated by
// the dedicated CORE-event channel toggle AND the per-status *_OUT_PUT
// toggle for its LogStatus, on the file side only by the dedicated
// CORE-event file channel. the returned ProcessingResult is a *WithoutOutput
// fabric: the log line is emitted by the pipeline event above, not by
// result construction — one management outcome produces exactly one
// pipeline event. message, logStatus, success, data payload and stack
// trace mirror the pre-migration result byte-for-byte, and dataOutput
// stays false so the routed line is unchanged; the structured fields
// live in event.getData() for interceptors/audit consumers
//
// emission failure must never corrupt the operation outcome: a
// throwing pipeline is reported through a quiet EXCEPTION result and
// the honest operation result is still returned
public final class CoreOperationEventEmitter {

    // VARIABLES

    // CONSTRUCTORS
    private CoreOperationEventEmitter(

    ) {

    }

    // EMISSION
    // full outcome path: mirrors toResult() of the pre-migration call
    // sites — success/reject/exception-cause collapse into the same
    // quiet result shapes, while the pipeline event carries the
    // structured payload
    public static <T> ProcessingResult<T> emit(
        boolean success,
        LogStatus logStatus,
        String message,
        T data,
        Throwable cause,
        CoreOperationEvent operationEvent
    ) {
        try {
            String stackTrace = cause != null ? ExceptionDiagnostics.build(cause) : null;

            LogEvent<CoreOperationEvent> event = new LogEvent<>(
                null,
                logStatus,
                success,
                message,
                null,
                operationEvent,
                stackTrace,
                false,
                LogEventCategory.CORE
            );

            LogOutputModule.getInstance().emitEvent(event);
        }
        catch (Exception e) {
            ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION, "Exception while emitting the core operation event.", e);
        }

        if (success)
            return ProcessingResult.successWithoutOutput(logStatus, message, data);

        if (cause != null)
            return ProcessingResult.errorWithoutOutput(logStatus, message, cause);

        return ProcessingResult.errorWithoutOutput(logStatus, message);
    }

}
