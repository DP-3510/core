package io.github.dp3510.core.registry;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ExceptionDiagnostics;
import io.github.dp3510.core.tools.debugging.LogEvent;
import io.github.dp3510.core.tools.debugging.LogEventCategory;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// ur-13 registry-operation event emitter (spec Part IX): converts a
// completed registry mutation outcome into ONE structured LogEvent whose
// data payload is a RegistryOperationEvent, routed through the ur-11
// pipeline (interception -> processing -> routing) via
// LogOutputModule.emitEvent, and returns the equivalent quiet
// ProcessingResult to the caller.
//
// T-0002: every call site is AFTER the MUTATION_LOCK/REGISTRIES_LOCK
// release (the DeferredResult pattern) or on a pre-lock rejection path
// that holds no registry monitor — the event write acquires OUTPUT_LOCK
// under exactly the same caller locks a plain ProcessingResult
// construction would, so no new lock-order edge is introduced
// (concurrency-model.md section 9)
//
// the returned ProcessingResult is a *WithoutOutput fabric: the log line
// is emitted by the pipeline event above, not by result construction —
// one mutation outcome produces exactly one pipeline event. message,
// logStatus, success, data payload and stack trace mirror the pre-ur-13
// result byte-for-byte, and dataOutput stays false so the routed line is
// unchanged; the structured fields live in event.getData() for
// interceptors/audit consumers
//
// emission failure must never corrupt the operation outcome: a throwing
// pipeline is reported through a quiet EXCEPTION result and the honest
// operation result is still returned
final class RegistryOperationEventEmitter {

    // VARIABLES

    // CONSTRUCTORS
    private RegistryOperationEventEmitter(

    ) {

    }

    // EMISSION
    // full outcome path: mirrors toResult() of the pre-ur-13 modules —
    // success/reject/exception-cause collapse into the same quiet result
    // shapes, while the pipeline event carries the structured payload
    static <T> ProcessingResult<T> emit(
        boolean success,
        LogStatus logStatus,
        String message,
        T data,
        Throwable cause,
        RegistryOperationEvent operationEvent
    ) {
        try {
            String stackTrace = cause != null ? ExceptionDiagnostics.build(cause) : null;

            // CORE-3 (section 03 D5/D7): every registry operation is a
            // core management/security audit event — the LogEvent always
            // carries category CORE so it is created regardless of
            // display config; on the console it is gated by the dedicated
            // CORE-event channel toggle AND the per-status *_OUT_PUT
            // toggle for its LogStatus, on the file side only by the
            // dedicated CORE-event file channel; severity (logStatus)
            // and the routed line stay unchanged
            LogEvent<RegistryOperationEvent> event = new LogEvent<>(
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
            ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION, "Exception while emitting the registry operation event.", e);
        }

        if (success)
            return ProcessingResult.successWithoutOutput(logStatus, message, data);

        if (cause != null)
            return ProcessingResult.errorWithoutOutput(logStatus, message, cause);

        return ProcessingResult.errorWithoutOutput(logStatus, message);
    }

}
