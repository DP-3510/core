package io.github.dp3510.core.tools.debugging;
// java
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// minimal OOM degraded mode (ki-10 / D4, option b): the FIRST caught
// OutOfMemoryError flips the ModuleManager.OUT_OF_MEMORY_DETECTED flag
// and produces exactly one bounded emergency report; every later OOM
// returns the preallocated fallback result without re-reporting, so a
// heap-exhausted JVM cannot be flooded by unbounded report attempts.
//
// Reporting discipline: the flag check-and-set runs inside a monitor
// that contains NO ProcessingResult construction (T-0002); the report
// itself is a quiet errorWithoutOutput result — under true heap
// exhaustion even that allocation can throw, so a secondary failure
// falls back to a preallocated constant System.err line that performs
// no formatting and allocates nothing beyond the constant itself.
// Shed guards on the observability hot paths (ExecutionTaskLogSupport,
// PerfMetricsFacade, progress-session creation) read the flag as a
// single volatile read and skip their work while degraded.
//
// This is deliberately NOT a full degraded mode: engine counters and
// exactly-once semantics are preserved by the existing finally/claim
// discipline at the catch sites; memory reserve, admission freeze and
// per-module shed policies remain the deferred B-OOM initiative.
public final class RuntimeDegradedModeModule {

    // CONSTANTS
    private static final String EMERGENCY_OUT_OF_MEMORY_LINE =
        "core: OutOfMemoryError detected; the runtime is in degraded mode. See the preceding emergency report.";

    private static final ProcessingResult<Boolean> FALLBACK_RESULT =
        ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION, "OutOfMemoryError detected; the runtime is in degraded mode.");

    // VARIABLES — TEST SEAM: package-private so tests can swap in a
    // counting or throwing reporter; production always uses the default
    static EmergencyReporterInt emergencyReporter = new DefaultEmergencyReporter();

    // CONSTRUCTORS
    private RuntimeDegradedModeModule(

    ) {
    }

    // OTHER
    // reports the first caught OutOfMemoryError exactly once and returns
    // a bounded ProcessingResult for callers whose signature requires
    // one; repeat calls while degraded return the preallocated fallback
    // without touching the reporter seam again
    public static ProcessingResult<Boolean> reportOutOfMemory(
        String context,
        OutOfMemoryError error
    ) {
        boolean firstDetection = false;

        synchronized (RuntimeDegradedModeModule.class) {
            if (!ModuleManager.isOutOfMemoryDetected()) {
                ModuleManager.setOutOfMemoryDetected(true);
                firstDetection = true;
            }
        }

        if (!firstDetection)
            return FALLBACK_RESULT;

        // degraded mode is a CORE milestone: best-effort emission through the
        // normal pipeline — under true heap exhaustion even this allocation
        // can throw, so a secondary failure is swallowed here and the
        // emergency report below remains the authoritative record
        try {
            ProcessingResult.success(
                LogStatus.CORE,
                "Core runtime entered degraded mode after an OutOfMemoryError while " + (context == null || context.isEmpty() ? "runtime operation" : context) + "."
            );
        }
        catch (Throwable ignored) {
        }

        try {
            return emergencyReporter.report(context, error);
        }
        catch (Throwable secondary) {
            // the report itself OOM'd — emit the preallocated constant
            // line; println on a constant allocates nothing
            try {
                System.err.println(EMERGENCY_OUT_OF_MEMORY_LINE);
            }
            catch (Throwable ignored) {
            }

            return FALLBACK_RESULT;
        }
    }

    // emergency-report contract — one bounded report attempt per OOM
    public interface EmergencyReporterInt {

        ProcessingResult<Boolean> report(
            String context,
            OutOfMemoryError error
        );
    }

    // default reporter: a single quiet EXCEPTION result carrying the
    // stack trace; suppressed output keeps the OOM path free of console
    // formatting and file-sink writes that could themselves allocate
    private static final class DefaultEmergencyReporter implements EmergencyReporterInt {

        @Override
        public ProcessingResult<Boolean> report(
            String context,
            OutOfMemoryError error
        ) {
            return ProcessingResult.errorWithoutOutput(
                LogStatus.EXCEPTION,
                "OutOfMemoryError while " + (context == null || context.isEmpty() ? "runtime operation" : context) + ".",
                error
            );
        }
    }
}
