package io.github.dp3510.core.tools.debugging;
// java
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.RuntimeDegradedState;
import io.github.dp3510.core.interfaces.runtime.LxDegradedModeInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// minimal OOM degraded mode (ki-10 / D4, option b; lifecycle-hardening
// c-01 state model): the FIRST caught OutOfMemoryError latches the
// degraded-state controller's EMERGENCY state (or the legacy
// OUT_OF_MEMORY_DETECTED boolean before the controller is registered)
// and produces exactly one bounded emergency report PER EMERGENCY
// ENTRY; every later OOM while EMERGENCY returns the preallocated
// fallback result without re-reporting, so a heap-exhausted JVM cannot
// be flooded by unbounded report attempts. If the runtime recovers to
// NORMAL and a NEW OutOfMemoryError arrives, that is a new incident
// and reports once again — the old one-way flag could never express
// recovery, the state model can.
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
// discipline at the catch sites; admission freeze and per-module shed
// policies remain deferred initiative scope. The preallocated emergency
// memory reserve (c-02, MemoryReserveModule) IS landed: it is released
// on the first-detection path below, before any reporting allocation.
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

        // lifecycle-hardening c-01: the check-and-set now latches the
        // degraded-state controller's EMERGENCY state instead of the raw
        // boolean. The controller seam is fetched BEFORE the monitor so
        // the synchronized block itself stays allocation-free (T-0002);
        // the default controller's tryLatchEmergency is an atomic CAS —
        // no monitor needed on its path at all. A re-latch at EMERGENCY
        // still bumps the recovery epoch inside the controller, voiding
        // any in-flight recovery streak with fresh OOM evidence.
        LxDegradedModeInt degradedMode = ModuleManager.getDegradedMode();

        if (degradedMode instanceof RuntimeDegradedModeControllerModule controller) {
            firstDetection = controller.tryLatchEmergency();
        }
        else {
            synchronized (RuntimeDegradedModeModule.class) {
                if (degradedMode != null) {
                    // foreign LxDegradedModeInt implementation: the
                    // interface exposes no allocation-free escalate, so
                    // the transitionTo result is built inside the
                    // monitor — acceptable on this rare non-default path
                    if (degradedMode.getState() != RuntimeDegradedState.EMERGENCY) {
                        degradedMode.transitionTo(RuntimeDegradedState.EMERGENCY, "OutOfMemoryError reported by RuntimeDegradedModeModule");
                        firstDetection = true;
                    }
                }
                else if (!ModuleManager.isOutOfMemoryDetected()) {
                    // pre-wiring fallback: the legacy volatile boolean
                    // keeps the one-shot bound until the controller
                    // module is registered (setOutOfMemoryDetected routes
                    // into the controller when one is present)
                    ModuleManager.setOutOfMemoryDetected(true);
                    firstDetection = true;
                }
            }
        }

        if (!firstDetection)
            return FALLBACK_RESULT;

        // lifecycle-hardening c-02: release the preallocated emergency
        // memory reserve BEFORE any reporting allocation — the call is
        // allocation-free and idempotent (AtomicReference getAndSet),
        // safe inside the OOM catch where allocation may still fail;
        // the freed bytes give the report path reclaimed heap to work
        // with. Ordering is exact: AFTER the latch (exactly once, no
        // race) and BEFORE the CORE emission / emergency reporter below
        MemoryReserveModule.releaseForEmergency();

        // gap 6.5: the normalized context is computed ONCE here so both
        // the CORE emission and the emergency reporter receive a
        // precomputed string — the ternary only ever returns an
        // existing reference, so this line itself allocates nothing
        String normalizedContext = context == null || context.isEmpty() ? "runtime operation" : context;

        // degraded mode is a CORE milestone: best-effort emission through the
        // normal pipeline — under true heap exhaustion even this allocation
        // can throw, so a secondary failure is swallowed here and the
        // emergency report below remains the authoritative record
        try {
            ProcessingResult.success(
                LogStatus.CORE,
                "Core runtime entered degraded mode after an OutOfMemoryError while " + normalizedContext + "."
            );
        }
        catch (Throwable ignored) {
        }

        try {
            return emergencyReporter.report(normalizedContext, error);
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
