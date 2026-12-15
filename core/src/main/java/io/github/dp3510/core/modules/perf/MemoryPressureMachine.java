package io.github.dp3510.core.modules.perf;
// java
// mvn
// own
import io.github.dp3510.core.modules.PerformanceTuningModule;
import io.github.dp3510.core.modules.perf.models.MemoryPressureState;
import io.github.dp3510.core.modules.perf.models.MemorySample;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// memory pressure state machine (sections/08 §1.4) — evaluates each
// MemorySample against the §3.2 thresholds and moves NORMAL → WARNING →
// CRITICAL. Escalation is immediate; de-escalation requires every
// currently-breaching input to fall below its threshold minus a hysteresis
// margin. WARNING steps down one level per evaluation so a single noisy
// sample cannot flap it, but CRITICAL may drop straight to NORMAL in one
// evaluation when every input — including the CRITICAL heap% hold — is
// released (the state is recomputed from the inputs each tick, not
// stepped). WARNING is driven by any of: heap-used % ≥
// PERF_HEAP_WARNING_PERCENT, non-heap committed ≥
// PERF_NON_HEAP_WARNING_BYTES (>0 enables), direct-buffer used ≥
// PERF_DIRECT_MEMORY_WARNING_BYTES (>0 enables), allocation rate ≥
// PERF_ALLOCATION_RATE_WARNING_BYTES_PER_SEC (>0 enables). CRITICAL is
// driven by heap-used % ≥ PERF_HEAP_CRITICAL_PERCENT only — it is the
// trigger input to AdaptivePolicyEngine and to PRESSURE cleanup
// evaluation (§1.4, §1.6). Unavailable readings (-1) never breach.
// Hysteresis margins are module constants (the plan fixes no values):
// 5 percentage points for percent inputs, 5% of the threshold for
// byte/rate inputs.
public final class MemoryPressureMachine {

    // VARIABLES
    private static final double PRESSURE_HYSTERESIS_PERCENT = 5.0;
    private static final double BYTE_INPUT_HYSTERESIS_RATIO = 0.05;

    private final Object STATE_LOCK;

    private MemoryPressureState state;
    private boolean evaluated;

    // CONSTRUCTORS
    public MemoryPressureMachine() {
        this.STATE_LOCK = new Object();

        this.state = MemoryPressureState.NORMAL;
        this.evaluated = false;
    }

    // GETTERS & SETTERS
    public MemoryPressureState fetchState() {
        synchronized (this.STATE_LOCK) {
            return this.state;
        }
    }

    public boolean hasEvaluated() {
        synchronized (this.STATE_LOCK) {
            return this.evaluated;
        }
    }

    // EVALUATE — folds one completed sample into the machine; returns the
    // resulting state (the caller compares with the previous state to log
    // the transition). A null sample/config is a no-op.
    public MemoryPressureState evaluate(
        MemorySample memorySample,
        PerformanceTuningModule performanceTuningModule
    ) {
        try {
            if (memorySample == null || performanceTuningModule == null)
                return fetchState();

            MemoryPressureState currentState = fetchState();
            double heapUsedPercent = memorySample.getHeapUsedPercent();

            boolean criticalHeld = isCriticalHeld(currentState, heapUsedPercent, performanceTuningModule);
            boolean warningHeld = isWarningHeld(currentState, memorySample, performanceTuningModule);

            MemoryPressureState nextState;

            if (criticalHeld)
                nextState = MemoryPressureState.CRITICAL;
            else if (warningHeld)
                nextState = MemoryPressureState.WARNING;
            else
                nextState = MemoryPressureState.NORMAL;

            synchronized (this.STATE_LOCK) {
                this.state = nextState;
                this.evaluated = true;
            }

            return nextState;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while evaluating the memory pressure state.", e);
            return fetchState();
        }
    }

    // TOOLS
    // CRITICAL escalates on the raw heap threshold; while CRITICAL it is
    // held until heap% falls below the threshold minus the hysteresis band
    private boolean isCriticalHeld(
        MemoryPressureState currentState,
        double heapUsedPercent,
        PerformanceTuningModule performanceTuningModule
    ) {
        try {
            int criticalPercent = performanceTuningModule.PERF_HEAP_CRITICAL_PERCENT;

            if (currentState == MemoryPressureState.CRITICAL)
                return heapUsedPercent >= (double) criticalPercent - PRESSURE_HYSTERESIS_PERCENT;

            return heapUsedPercent >= (double) criticalPercent;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while evaluating the critical pressure condition.", e);
            return false;
        }
    }

    // WARNING escalates on any raw breach; while WARNING/CRITICAL it is
    // held until EVERY contributing input falls below its release
    // threshold (threshold minus hysteresis margin)
    private boolean isWarningHeld(
        MemoryPressureState currentState,
        MemorySample memorySample,
        PerformanceTuningModule performanceTuningModule
    ) {
        try {
            if (currentState == MemoryPressureState.NORMAL)
                return isWarningBreached(memorySample, performanceTuningModule, false);

            return isWarningBreached(memorySample, performanceTuningModule, true);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while evaluating the warning pressure condition.", e);
            return false;
        }
    }

    private boolean isWarningBreached(
        MemorySample memorySample,
        PerformanceTuningModule performanceTuningModule,
        boolean applyHysteresis
    ) {
        try {
            // heap-used % — percent input, hysteresis in percentage points
            int warningPercent = performanceTuningModule.PERF_HEAP_WARNING_PERCENT;
            double heapReleasePercent = applyHysteresis ?
                (double) warningPercent - PRESSURE_HYSTERESIS_PERCENT : (double) warningPercent;

            if (memorySample.getHeapUsedPercent() >= heapReleasePercent)
                return true;

            // non-heap committed bytes — 0 disables the input
            long nonHeapWarningBytes = performanceTuningModule.PERF_NON_HEAP_WARNING_BYTES;

            if (nonHeapWarningBytes > 0L && isByteInputHeld(
                memorySample.getNonHeapCommittedBytes(), nonHeapWarningBytes, applyHysteresis))
                return true;

            // direct-buffer used bytes — 0 disables the input; -1 (no
            // BufferPoolMXBean) never breaches
            long directMemoryWarningBytes = performanceTuningModule.PERF_DIRECT_MEMORY_WARNING_BYTES;

            if (directMemoryWarningBytes > 0L && isByteInputHeld(
                memorySample.getDirectBufferUsedBytes(), directMemoryWarningBytes, applyHysteresis))
                return true;

            // allocation rate bytes/sec — 0 disables the input; -1
            // (unsupported counters) never breaches
            long allocationRateWarningBytes = performanceTuningModule.PERF_ALLOCATION_RATE_WARNING_BYTES_PER_SEC;

            if (allocationRateWarningBytes > 0L && isRateInputHeld(
                memorySample.getAllocationRateBytesPerSec(), allocationRateWarningBytes, applyHysteresis))
                return true;

            return false;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while evaluating the warning pressure inputs.", e);
            return false;
        }
    }

    private boolean isByteInputHeld(
        long actualBytes,
        long warningBytes,
        boolean applyHysteresis
    ) {
        if (actualBytes < 0L)
            return false;

        if (!applyHysteresis)
            return actualBytes >= warningBytes;

        long releaseBytes = warningBytes - (long) (warningBytes * BYTE_INPUT_HYSTERESIS_RATIO);
        return actualBytes >= releaseBytes;
    }

    private boolean isRateInputHeld(
        double actualBytesPerSec,
        long warningBytesPerSec,
        boolean applyHysteresis
    ) {
        if (actualBytesPerSec < 0.0)
            return false;

        if (!applyHysteresis)
            return actualBytesPerSec >= (double) warningBytesPerSec;

        double releaseBytesPerSec = (double) warningBytesPerSec * (1.0 - BYTE_INPUT_HYSTERESIS_RATIO);
        return actualBytesPerSec >= releaseBytesPerSec;
    }
}
