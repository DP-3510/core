package io.github.dp3510.core.modules.perf;
// java
import java.util.HashMap;
import java.util.Map;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.builders.variables.modules.PerformanceTuningModuleBuilder;
import io.github.dp3510.core.modules.PerformanceTuningModule;
import io.github.dp3510.core.modules.perf.models.MemoryPressureState;
import io.github.dp3510.core.modules.perf.models.MemorySample;
import io.github.dp3510.core.tools.VariablesModule;

// PERF-04b policy tests (sections/08 §1.4) — the pressure state machine
// is driven by injected MemorySample readings against the §3.2
// thresholds; escalation is immediate, de-escalation requires every
// contributing input below its hysteresis release threshold
public class MemoryPressureMachineTest {

    // SUPPORT
    private PerformanceTuningModule buildTuningModule(
        Map<String, String> values
    ) {
        return new PerformanceTuningModuleBuilder(VariablesModule.of(values)).build().getData();
    }

    private PerformanceTuningModule buildDefaultTuningModule() {
        return buildTuningModule(new HashMap<>());
    }

    private MemorySample buildSample(
        double heapUsedPercent,
        long nonHeapCommittedBytes,
        long directBufferUsedBytes,
        double allocationRateBytesPerSec
    ) {
        return new MemorySample(
            1L, 1L, 1L, 1L, heapUsedPercent,
            1L, nonHeapCommittedBytes,
            1L, 1L, directBufferUsedBytes,
            1L, allocationRateBytesPerSec,
            null, null
        );
    }

    private MemorySample buildHeapSample(
        double heapUsedPercent
    ) {
        // unavailable side inputs (-1) never breach — isolates the heap%
        return buildSample(heapUsedPercent, -1L, -1L, -1.0);
    }

    // TESTS
    @Test
    public void testEscalatesNormalWarningCriticalOnHeapPercent() {
        MemoryPressureMachine machine = new MemoryPressureMachine();
        PerformanceTuningModule tuningModule = buildDefaultTuningModule();

        assertFalse(machine.hasEvaluated());
        assertEquals(MemoryPressureState.NORMAL, machine.fetchState());

        // defaults: PERF_HEAP_WARNING_PERCENT=75, PERF_HEAP_CRITICAL_PERCENT=90
        assertEquals(MemoryPressureState.NORMAL, machine.evaluate(buildHeapSample(50.0), tuningModule));
        assertTrue(machine.hasEvaluated());
        assertEquals(MemoryPressureState.WARNING, machine.evaluate(buildHeapSample(76.0), tuningModule));
        assertEquals(MemoryPressureState.CRITICAL, machine.evaluate(buildHeapSample(91.0), tuningModule));
        assertEquals(MemoryPressureState.CRITICAL, machine.evaluate(buildHeapSample(95.0), tuningModule));
        assertEquals(MemoryPressureState.CRITICAL, machine.fetchState());
    }

    @Test
    public void testWarningHysteresisHoldsAboveReleaseThreshold() {
        MemoryPressureMachine machine = new MemoryPressureMachine();
        PerformanceTuningModule tuningModule = buildDefaultTuningModule();

        machine.evaluate(buildHeapSample(76.0), tuningModule);
        assertEquals(MemoryPressureState.WARNING, machine.fetchState());

        // 72 is below the 75 threshold but above the 70 release
        // threshold (75 - 5pp hysteresis) — WARNING is held
        assertEquals(MemoryPressureState.WARNING, machine.evaluate(buildHeapSample(72.0), tuningModule));
        assertEquals(MemoryPressureState.WARNING, machine.fetchState());

        // 69 is below the release threshold — back to NORMAL
        assertEquals(MemoryPressureState.NORMAL, machine.evaluate(buildHeapSample(69.0), tuningModule));
        assertEquals(MemoryPressureState.NORMAL, machine.fetchState());
    }

    @Test
    public void testCriticalHysteresisStepsDownOneLevelAtATime() {
        MemoryPressureMachine machine = new MemoryPressureMachine();
        PerformanceTuningModule tuningModule = buildDefaultTuningModule();

        machine.evaluate(buildHeapSample(91.0), tuningModule);
        assertEquals(MemoryPressureState.CRITICAL, machine.fetchState());

        // 87 is below the 90 threshold but above the 85 release threshold
        assertEquals(MemoryPressureState.CRITICAL, machine.evaluate(buildHeapSample(87.0), tuningModule));

        // 80 releases CRITICAL; WARNING is still held (release 70)
        assertEquals(MemoryPressureState.WARNING, machine.evaluate(buildHeapSample(80.0), tuningModule));
        assertEquals(MemoryPressureState.WARNING, machine.fetchState());

        assertEquals(MemoryPressureState.NORMAL, machine.evaluate(buildHeapSample(60.0), tuningModule));
    }

    @Test
    public void testNonHeapDirectAndAllocationRateInputsDriveWarning() {
        Map<String, String> values = new HashMap<>();
        values.put("PERF_NON_HEAP_WARNING_BYTES", "1000");
        values.put("PERF_DIRECT_MEMORY_WARNING_BYTES", "2000");
        values.put("PERF_ALLOCATION_RATE_WARNING_BYTES_PER_SEC", "500");
        PerformanceTuningModule tuningModule = buildTuningModule(values);

        MemoryPressureMachine machine = new MemoryPressureMachine();

        // heap is calm; every side input unavailable → NORMAL
        assertEquals(MemoryPressureState.NORMAL, machine.evaluate(buildSample(10.0, -1L, -1L, -1.0), tuningModule));

        // non-heap committed 1500 ≥ 1000 → WARNING
        assertEquals(MemoryPressureState.WARNING, machine.evaluate(buildSample(10.0, 1500L, -1L, -1.0), tuningModule));

        // non-heap 900 < release 950, nothing else breaches → NORMAL
        assertEquals(MemoryPressureState.NORMAL, machine.evaluate(buildSample(10.0, 900L, -1L, -1.0), tuningModule));

        // direct-buffer used 3000 ≥ 2000 → WARNING
        assertEquals(MemoryPressureState.WARNING, machine.evaluate(buildSample(10.0, 900L, 3000L, -1.0), tuningModule));

        // direct 1800 < release 1900 and rate 600 ≥ 500 → still WARNING
        assertEquals(MemoryPressureState.WARNING, machine.evaluate(buildSample(10.0, 900L, 1800L, 600.0), tuningModule));

        // rate 400 < release 475 and every other input below release → NORMAL
        assertEquals(MemoryPressureState.NORMAL, machine.evaluate(buildSample(10.0, 900L, 1800L, 400.0), tuningModule));
    }

    @Test
    public void testZeroThresholdsDisableInputsAndNegativeReadingsNeverBreach() {
        // defaults: PERF_NON_HEAP/DIRECT/ALLOCATION_RATE warnings are 0
        // (disabled); even a huge non-heap/direct/rate reading cannot
        // raise WARNING on its own
        MemoryPressureMachine machine = new MemoryPressureMachine();
        PerformanceTuningModule tuningModule = buildDefaultTuningModule();

        assertEquals(MemoryPressureState.NORMAL, machine.evaluate(buildSample(10.0, 999_999_999L, 999_999_999L, 999_999_999.0), tuningModule));
        assertEquals(MemoryPressureState.NORMAL, machine.fetchState());

        // -1 readings (MXBean data unavailable) never breach the heap%
        // either
        assertEquals(MemoryPressureState.NORMAL, machine.evaluate(buildHeapSample(-1.0), tuningModule));
        assertEquals(MemoryPressureState.NORMAL, machine.fetchState());
    }

    @Test
    public void testNullInputsAreNoOps() {
        MemoryPressureMachine machine = new MemoryPressureMachine();
        PerformanceTuningModule tuningModule = buildDefaultTuningModule();

        machine.evaluate(buildHeapSample(91.0), tuningModule);
        assertEquals(MemoryPressureState.CRITICAL, machine.fetchState());

        // null sample/config leave the state untouched
        assertEquals(MemoryPressureState.CRITICAL, machine.evaluate(null, tuningModule));
        assertEquals(MemoryPressureState.CRITICAL, machine.evaluate(buildHeapSample(10.0), null));
        assertEquals(MemoryPressureState.CRITICAL, machine.fetchState());
    }
}
