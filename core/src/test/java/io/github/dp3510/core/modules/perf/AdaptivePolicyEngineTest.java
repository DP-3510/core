package io.github.dp3510.core.modules.perf;
// java
import java.util.HashMap;
import java.util.List;
import java.util.Map;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.builders.variables.modules.PerformanceTuningModuleBuilder;
import io.github.dp3510.core.interfaces.performance.LxPerformanceConstraintsInt;
import io.github.dp3510.core.modules.PerformanceTuningModule;
import io.github.dp3510.core.modules.perf.models.AdaptiveDirective;
import io.github.dp3510.core.modules.perf.models.AdaptiveDirectiveTarget;
import io.github.dp3510.core.modules.perf.models.AdaptiveEvaluationResult;
import io.github.dp3510.core.modules.perf.models.MemoryPressureState;
import io.github.dp3510.core.tools.VariablesModule;

// PERF-06 policy tests (sections/08 §3.4) — the decision core is driven
// by injected heap%/pressure readings against the adaptive hysteresis
// band; stabilization, per-target cooldown, multiplicative steps,
// composed-clamp pre-clamp, directive expiry and the oscillation freeze
// are all verified on synthetic metric sequences
public class AdaptivePolicyEngineTest {

    // SUPPORT
    private static final long NOW_NANOS = 1_000_000_000_000L;
    private static final long COOLDOWN_NANOS = 30_000L * 1_000_000L;
    private static final long OSCILLATION_WINDOW_NANOS = 300_000_000_000L;

    private static final class FakePerformanceConstraints implements LxPerformanceConstraintsInt {

        private final int maxWorkerThreads;
        private final int maxRealCores;
        private final int reservedCores;
        private final int defaultWorkerPriority;

        private FakePerformanceConstraints(
            int maxWorkerThreads,
            int maxRealCores,
            int reservedCores,
            int defaultWorkerPriority
        ) {
            this.maxWorkerThreads = maxWorkerThreads;
            this.maxRealCores = maxRealCores;
            this.reservedCores = reservedCores;
            this.defaultWorkerPriority = defaultWorkerPriority;
        }

        public int getMaxWorkerThreads() { return this.maxWorkerThreads; }
        public int getMaxRealCores() { return this.maxRealCores; }
        public int getReservedCores() { return this.reservedCores; }
        public int getDefaultWorkerPriority() { return this.defaultWorkerPriority; }
    }

    private PerformanceTuningModule buildTuningModule(
        Map<String, String> values
    ) {
        return new PerformanceTuningModuleBuilder(VariablesModule.of(values)).build().getData();
    }

    private PerformanceTuningModule buildDefaultTuningModule() {
        Map<String, String> values = new HashMap<>();
        values.put("PERF_ADAPTIVE_STABILIZATION_SAMPLES", "1");
        return buildTuningModule(values);
    }

    private AdaptiveEvaluationResult evaluate(
        AdaptivePolicyEngine engine,
        PerformanceTuningModule tuningModule,
        double heapUsedPercent,
        MemoryPressureState pressureState,
        long nowNanos
    ) {
        return engine.evaluate(tuningModule, heapUsedPercent, pressureState, 12.5, null, nowNanos);
    }

    private AdaptiveDirective findDirective(
        List<AdaptiveDirective> directives,
        AdaptiveDirectiveTarget target
    ) {
        for (int i = 0; i < directives.size(); i++) {
            AdaptiveDirective directive = directives.get(i);

            if (directive.getTarget() == target)
                return directive;
        }

        return null;
    }

    // TESTS
    @Test
    public void testInBandReadingEmitsNoDirectives() {
        AdaptivePolicyEngine engine = new AdaptivePolicyEngine();
        PerformanceTuningModule tuningModule = buildDefaultTuningModule();

        // defaults: band [60, 85] — 70 is inside
        AdaptiveEvaluationResult result = evaluate(engine, tuningModule, 70.0, MemoryPressureState.NORMAL, NOW_NANOS);

        assertNotNull(result);
        assertTrue(result.getDirectives().isEmpty());
        assertFalse(result.isOscillationFreezeTriggered());
        assertFalse(result.isOscillationFreezeActive());
    }

    @Test
    public void testAboveBandEmitsReducedDirectivesAfterStabilization() {
        AdaptivePolicyEngine engine = new AdaptivePolicyEngine();
        PerformanceTuningModule tuningModule = buildTuningModule(new HashMap<>());

        // default PERF_ADAPTIVE_STABILIZATION_SAMPLES=3 — two readings
        // are not enough
        assertTrue(evaluate(engine, tuningModule, 90.0, MemoryPressureState.NORMAL, NOW_NANOS).getDirectives().isEmpty());
        assertTrue(evaluate(engine, tuningModule, 90.0, MemoryPressureState.NORMAL, NOW_NANOS + 1).getDirectives().isEmpty());

        AdaptiveEvaluationResult result = evaluate(engine, tuningModule, 90.0, MemoryPressureState.NORMAL, NOW_NANOS + 2);
        List<AdaptiveDirective> directives = result.getDirectives();

        // all five targets emit once stabilized — CONCURRENCY only when
        // its processor-seeded ceiling can actually step down
        assumeTrue(Runtime.getRuntime().availableProcessors() >= 2, "directive-count assertions need at least 2 visible processors");
        assertEquals(5, directives.size());

        // BATCH_SIZE: seed 1024, step 25% → floor(1024 * 0.75) = 768
        AdaptiveDirective batchDirective = findDirective(directives, AdaptiveDirectiveTarget.BATCH_SIZE);
        assertNotNull(batchDirective);
        assertEquals(768L, batchDirective.getSuggestedValue());
        assertNull(batchDirective.getScopeId());
        assertTrue(batchDirective.getExpiresAtNanos() > NOW_NANOS + 2);
        assertTrue(batchDirective.getReason().contains("90.0"));

        // CONCURRENCY: seed = min(constraints, availableProcessors);
        // unconstrained → processor count, one 25% step down
        int processors = Runtime.getRuntime().availableProcessors();

        AdaptiveDirective concurrencyDirective = findDirective(directives, AdaptiveDirectiveTarget.CONCURRENCY);
        assertNotNull(concurrencyDirective);
        assertEquals((long) Math.floor(processors * 0.75), concurrencyDirective.getSuggestedValue());
    }

    @Test
    public void testCooldownSuppressesEmissionUntilItElapses() {
        AdaptivePolicyEngine engine = new AdaptivePolicyEngine();
        PerformanceTuningModule tuningModule = buildDefaultTuningModule();

        assumeTrue(Runtime.getRuntime().availableProcessors() >= 2, "directive-count assertions need at least 2 visible processors");
        assertEquals(5, evaluate(engine, tuningModule, 90.0, MemoryPressureState.NORMAL, NOW_NANOS).getDirectives().size());

        // inside PERF_ADAPTIVE_COOLDOWN_MS (30 s) → silent for ALL targets
        assertTrue(evaluate(engine, tuningModule, 90.0, MemoryPressureState.NORMAL, NOW_NANOS + 1_000_000_000L).getDirectives().isEmpty());

        // after the cooldown the step continues multiplicatively:
        // batch 768 → floor(768 * 0.75) = 576
        AdaptiveEvaluationResult result = evaluate(engine, tuningModule, 90.0, MemoryPressureState.NORMAL, NOW_NANOS + COOLDOWN_NANOS + 1L);
        AdaptiveDirective batchDirective = findDirective(result.getDirectives(), AdaptiveDirectiveTarget.BATCH_SIZE);

        assertNotNull(batchDirective);
        assertEquals(576L, batchDirective.getSuggestedValue());
    }

    @Test
    public void testBelowBandRelaxesDirectivesTowardCeiling() {
        AdaptivePolicyEngine engine = new AdaptivePolicyEngine();
        PerformanceTuningModule tuningModule = buildDefaultTuningModule();

        evaluate(engine, tuningModule, 90.0, MemoryPressureState.NORMAL, NOW_NANOS);
        AdaptiveEvaluationResult relaxResult = evaluate(engine, tuningModule, 50.0, MemoryPressureState.NORMAL, NOW_NANOS + COOLDOWN_NANOS + 1L);

        AdaptiveDirective batchDirective = findDirective(relaxResult.getDirectives(), AdaptiveDirectiveTarget.BATCH_SIZE);
        assertNotNull(batchDirective);

        // batch 768 relaxed by 25% → ceil(768 * 1.25) = 960, still
        // below the 1024 baseline ceiling
        assertEquals(960L, batchDirective.getSuggestedValue());
        assertTrue(batchDirective.getSuggestedValue() <= 1024L);
    }

    @Test
    public void testInBandReadingResetsStabilizationStreak() {
        AdaptivePolicyEngine engine = new AdaptivePolicyEngine();
        PerformanceTuningModule tuningModule = buildTuningModule(new HashMap<>());

        evaluate(engine, tuningModule, 90.0, MemoryPressureState.NORMAL, NOW_NANOS);
        evaluate(engine, tuningModule, 90.0, MemoryPressureState.NORMAL, NOW_NANOS + 1);

        // one in-band reading resets the consecutive-sample counter
        assertTrue(evaluate(engine, tuningModule, 70.0, MemoryPressureState.NORMAL, NOW_NANOS + 2).getDirectives().isEmpty());
        assertTrue(evaluate(engine, tuningModule, 90.0, MemoryPressureState.NORMAL, NOW_NANOS + 3).getDirectives().isEmpty());
        assertTrue(evaluate(engine, tuningModule, 90.0, MemoryPressureState.NORMAL, NOW_NANOS + 4).getDirectives().isEmpty());
        assumeTrue(Runtime.getRuntime().availableProcessors() >= 2, "directive-count assertions need at least 2 visible processors");
        assertEquals(5, evaluate(engine, tuningModule, 90.0, MemoryPressureState.NORMAL, NOW_NANOS + 5).getDirectives().size());
    }

    @Test
    public void testCriticalPressureCountsAsAboveBand() {
        AdaptivePolicyEngine engine = new AdaptivePolicyEngine();
        PerformanceTuningModule tuningModule = buildDefaultTuningModule();

        // heap 70 sits inside the [60, 85] band but CRITICAL pressure is
        // the §1.4 trigger input — REDUCE is emitted and priority raised
        AdaptiveEvaluationResult result = evaluate(engine, tuningModule, 70.0, MemoryPressureState.CRITICAL, NOW_NANOS);
        AdaptiveDirective batchDirective = findDirective(result.getDirectives(), AdaptiveDirectiveTarget.BATCH_SIZE);

        assertNotNull(batchDirective);
        assertEquals(768L, batchDirective.getSuggestedValue());
        assertEquals(20, batchDirective.getPriority());
    }

    @Test
    public void testSuggestedValuesRespectComposedClampAndFloors() {
        AdaptivePolicyEngine engine = new AdaptivePolicyEngine();
        Map<String, String> values = new HashMap<>();
        values.put("PERF_ADAPTIVE_STABILIZATION_SAMPLES", "1");
        values.put("PERF_ADAPTIVE_MAX_STEP_PERCENT", "90");
        PerformanceTuningModule tuningModule = buildTuningModule(values);

        // perf ceiling: PERF_MAX_WORKER_THREADS=3 bounds concurrency no
        // matter how large the request step is; assume >=2 visible
        // processors so the seeded ceiling can actually step down
        assumeTrue(Runtime.getRuntime().availableProcessors() >= 2);
        FakePerformanceConstraints constraints = new FakePerformanceConstraints(3, 0, 0, 0);

        AdaptiveEvaluationResult result = engine.evaluate(tuningModule, 95.0, MemoryPressureState.CRITICAL, 1.0, constraints, NOW_NANOS);
        AdaptiveDirective concurrencyDirective = findDirective(result.getDirectives(), AdaptiveDirectiveTarget.CONCURRENCY);

        assertNotNull(concurrencyDirective);
        assertTrue(concurrencyDirective.getSuggestedValue() >= 1L);
        assertTrue(concurrencyDirective.getSuggestedValue() <= 3L);

        // floor check: repeated 90% reductions drive batch toward 1 and
        // never below it
        AdaptivePolicyEngine flooredEngine = new AdaptivePolicyEngine();
        AdaptiveDirective lastBatch = null;

        for (int i = 0; i < 8; i++) {
            AdaptiveEvaluationResult stepResult = flooredEngine.evaluate(
                tuningModule, 95.0, MemoryPressureState.CRITICAL, 1.0, null, NOW_NANOS + i * (COOLDOWN_NANOS + 1L)
            );

            AdaptiveDirective stepBatch = findDirective(stepResult.getDirectives(), AdaptiveDirectiveTarget.BATCH_SIZE);

            if (stepBatch != null) {
                assertTrue(stepBatch.getSuggestedValue() >= 1L);
                lastBatch = stepBatch;
            }
        }

        assertNotNull(lastBatch);
        assertEquals(1L, lastBatch.getSuggestedValue());
    }

    @Test
    public void testOscillationFreezeAfterRepeatedReversals() {
        Map<String, String> values = new HashMap<>();
        values.put("PERF_ADAPTIVE_STABILIZATION_SAMPLES", "1");
        values.put("PERF_ADAPTIVE_COOLDOWN_MS", "0");
        PerformanceTuningModule tuningModule = buildTuningModule(values);
        AdaptivePolicyEngine engine = new AdaptivePolicyEngine();

        long now = NOW_NANOS;

        // REDUCE → RELAX → REDUCE → RELAX = 3 recorded reversals
        assertFalse(evaluate(engine, tuningModule, 90.0, MemoryPressureState.NORMAL, now).getDirectives().isEmpty()); now += 1;
        assertFalse(evaluate(engine, tuningModule, 50.0, MemoryPressureState.NORMAL, now).getDirectives().isEmpty()); now += 1;
        assertFalse(evaluate(engine, tuningModule, 90.0, MemoryPressureState.NORMAL, now).getDirectives().isEmpty()); now += 1;
        assertFalse(evaluate(engine, tuningModule, 50.0, MemoryPressureState.NORMAL, now).getDirectives().isEmpty()); now += 1;

        // the 4th reversal inside the 5-minute window freezes adjustments
        AdaptiveEvaluationResult freezeResult = evaluate(engine, tuningModule, 90.0, MemoryPressureState.NORMAL, now);
        assertTrue(freezeResult.getDirectives().isEmpty());
        assertTrue(freezeResult.isOscillationFreezeTriggered());
        assertTrue(freezeResult.isOscillationFreezeActive());

        // freeze holds for the whole window — even stabilized readings emit nothing
        AdaptiveEvaluationResult frozenResult = evaluate(engine, tuningModule, 90.0, MemoryPressureState.NORMAL, now + 1_000_000_000L);
        assertTrue(frozenResult.getDirectives().isEmpty());
        assertTrue(frozenResult.isOscillationFreezeActive());
        assertFalse(frozenResult.isOscillationFreezeTriggered());

        // after the window the engine re-arms: streaks were reset, so one
        // stabilized reading emits again and no reversal is counted
        // against the fresh direction (lastActionDirection was cleared)
        AdaptiveEvaluationResult resumedResult = evaluate(engine, tuningModule, 90.0, MemoryPressureState.NORMAL, now + OSCILLATION_WINDOW_NANOS + 1L);
        assertFalse(resumedResult.getDirectives().isEmpty());
        assertFalse(resumedResult.isOscillationFreezeActive());
    }

    @Test
    public void testCooldownSuppressedTicksDoNotInflateReversalCount() {
        // PERF-06 review finding 1: reversals must be counted per
        // stabilized direction FLIP, not per evaluation — under a long
        // cooldown the same flipped direction re-evaluates every tick
        // while emission stays suppressed, and per-evaluation counting
        // froze the policy after ~2 real reversals
        Map<String, String> values = new HashMap<>();
        values.put("PERF_ADAPTIVE_STABILIZATION_SAMPLES", "1");
        values.put("PERF_ADAPTIVE_COOLDOWN_MS", "60000");
        PerformanceTuningModule tuningModule = buildTuningModule(values);
        AdaptivePolicyEngine engine = new AdaptivePolicyEngine();

        // the first REDUCE emits all five targets only when the
        // processor-seeded concurrency ceiling can actually step down
        assumeTrue(Runtime.getRuntime().availableProcessors() >= 2);

        long cooldownNanos = 60_000L * 1_000_000L;
        long now = NOW_NANOS;

        // REDUCE emits and starts the per-target cooldown
        assertEquals(5, evaluate(engine, tuningModule, 90.0, MemoryPressureState.NORMAL, now).getDirectives().size());
        now += 1_000_000_000L;

        // RELAX stabilizes inside the cooldown window: the flip counts
        // ONE reversal, emission stays suppressed, and repeated same-side
        // ticks must NOT record further reversals
        for (int i = 0; i < 5; i++) {
            AdaptiveEvaluationResult suppressed = evaluate(engine, tuningModule, 50.0, MemoryPressureState.NORMAL, now);

            assertTrue(suppressed.getDirectives().isEmpty());
            assertFalse(suppressed.isOscillationFreezeTriggered());
            assertFalse(suppressed.isOscillationFreezeActive());

            now += 1_000_000_000L;
        }

        // after the cooldown the SAME stabilized direction emits — no
        // new reversal was counted for the suppressed stretch, so the
        // oscillation guard stays disarmed
        AdaptiveEvaluationResult relaxed = evaluate(engine, tuningModule, 50.0, MemoryPressureState.NORMAL, now + cooldownNanos);
        AdaptiveDirective batchDirective = findDirective(relaxed.getDirectives(), AdaptiveDirectiveTarget.BATCH_SIZE);

        assertNotNull(batchDirective);
        assertTrue(batchDirective.getSuggestedValue() > 768L);
        assertFalse(relaxed.isOscillationFreezeActive());

        // a real flip back to REDUCE still counts exactly one reversal
        AdaptiveEvaluationResult flipped = evaluate(engine, tuningModule, 90.0, MemoryPressureState.NORMAL, now + cooldownNanos + 1_000_000_000L);
        assertFalse(flipped.isOscillationFreezeActive());
    }

    @Test
    public void testNullAndUnavailableInputsAreNoOps() {
        AdaptivePolicyEngine engine = new AdaptivePolicyEngine();
        PerformanceTuningModule tuningModule = buildDefaultTuningModule();

        assertTrue(engine.evaluate(null, 90.0, MemoryPressureState.NORMAL, 1.0, null, NOW_NANOS).getDirectives().isEmpty());

        // negative heap% = unavailable reading → no streak, no directive
        assertTrue(evaluate(engine, tuningModule, -1.0, MemoryPressureState.NORMAL, NOW_NANOS).getDirectives().isEmpty());

        // the unavailable reading did not count toward stabilization —
        // the first valid above-band reading already stabilizes (stab=1)
        assumeTrue(Runtime.getRuntime().availableProcessors() >= 2, "directive-count assertions need at least 2 visible processors");
        assertEquals(5, evaluate(engine, tuningModule, 90.0, MemoryPressureState.NORMAL, NOW_NANOS + 1).getDirectives().size());
    }

    @Test
    public void testAboveBandEmitsAllFiveTargetsWithInvertedSchedulingDelay() {
        // s2: a stabilized REDUCE emits all five targets; SCHEDULING_DELAY
        // is direction-inverted — above-band pressure GROWS the delay —
        // while every other target shrinks
        AdaptivePolicyEngine engine = new AdaptivePolicyEngine();
        PerformanceTuningModule tuningModule = buildDefaultTuningModule();
        assumeTrue(Runtime.getRuntime().availableProcessors() >= 2, "concurrency emission needs at least 2 visible processors");

        AdaptiveEvaluationResult result = evaluate(engine, tuningModule, 90.0, MemoryPressureState.NORMAL, NOW_NANOS);
        List<AdaptiveDirective> directives = result.getDirectives();

        assertEquals(5, directives.size());

        // BATCH_SIZE 1024 → floor(1024 * 0.75) = 768
        assertEquals(768L, findDirective(directives, AdaptiveDirectiveTarget.BATCH_SIZE).getSuggestedValue());

        // WORKER_PRIORITY seed 5 → floor(5 * 0.75) = 3
        assertEquals(3L, findDirective(directives, AdaptiveDirectiveTarget.WORKER_PRIORITY).getSuggestedValue());

        // MEMORY_THRESHOLD seed PERF_HEAP_WARNING_PERCENT=75 → floor(75 * 0.75) = 56
        assertEquals(56L, findDirective(directives, AdaptiveDirectiveTarget.MEMORY_THRESHOLD).getSuggestedValue());

        // SCHEDULING_DELAY seed 100, INVERTED → ceil(100 * 1.25) = 125
        AdaptiveDirective delayDirective = findDirective(directives, AdaptiveDirectiveTarget.SCHEDULING_DELAY);
        assertNotNull(delayDirective);
        assertEquals(125L, delayDirective.getSuggestedValue());
        // reason reports the RAW policy direction (pressure side), not
        // the per-target inverted step direction
        assertTrue(delayDirective.getReason().contains("above"));
    }

    @Test
    public void testBelowBandRelaxesNewTargetsTowardTheirCeilings() {
        // s2: sustained RELAX grows WORKER_PRIORITY toward 10 and
        // MEMORY_THRESHOLD toward PERF_HEAP_CRITICAL_PERCENT, and
        // SHRINKS the inverted SCHEDULING_DELAY toward its floor
        AdaptivePolicyEngine engine = new AdaptivePolicyEngine();
        PerformanceTuningModule tuningModule = buildDefaultTuningModule();
        assumeTrue(Runtime.getRuntime().availableProcessors() >= 2, "concurrency emission needs at least 2 visible processors");

        // one REDUCE seeds every target one step down first
        evaluate(engine, tuningModule, 90.0, MemoryPressureState.NORMAL, NOW_NANOS);

        long now = NOW_NANOS + COOLDOWN_NANOS + 1L;
        AdaptiveDirective lastPriority = null;
        AdaptiveDirective lastMemory = null;
        AdaptiveDirective lastDelay = null;
        long previousDelay = Long.MAX_VALUE;

        // ~16 relaxed emissions: priority 3→…→10, memory 56→…→90,
        // delay 125→…→1 (inverted REDUCE steps)
        for (int i = 0; i < 16; i++) {
            AdaptiveEvaluationResult step = evaluate(engine, tuningModule, 50.0, MemoryPressureState.NORMAL, now);

            AdaptiveDirective priority = findDirective(step.getDirectives(), AdaptiveDirectiveTarget.WORKER_PRIORITY);
            AdaptiveDirective memory = findDirective(step.getDirectives(), AdaptiveDirectiveTarget.MEMORY_THRESHOLD);
            AdaptiveDirective delay = findDirective(step.getDirectives(), AdaptiveDirectiveTarget.SCHEDULING_DELAY);

            if (priority != null)
                lastPriority = priority;
            if (memory != null)
                lastMemory = memory;
            if (delay != null) {
                assertTrue(delay.getSuggestedValue() < previousDelay, "scheduling delay must keep shrinking under RELAX");
                previousDelay = delay.getSuggestedValue();
                lastDelay = delay;
            }

            now += COOLDOWN_NANOS + 1L;
        }

        assertNotNull(lastPriority);
        assertEquals(10L, lastPriority.getSuggestedValue());

        assertNotNull(lastMemory);
        assertEquals(90L, lastMemory.getSuggestedValue());

        assertNotNull(lastDelay);
        // the inverted delay shrinks toward — and reaches — the floor
        // of 1 ms; it never disarms to 0 via RELAX
        assertEquals(1L, lastDelay.getSuggestedValue());
        assertTrue(lastDelay.getSuggestedValue() >= 1L);
    }

    @Test
    public void testNewTargetBoundsUnderSustainedReduce() {
        // s2: repeated REDUCE keeps SCHEDULING_DELAY ≤ 30000 and
        // WORKER_PRIORITY inside 1..10; both saturate at their bounds
        AdaptivePolicyEngine engine = new AdaptivePolicyEngine();
        PerformanceTuningModule tuningModule = buildDefaultTuningModule();
        assumeTrue(Runtime.getRuntime().availableProcessors() >= 2, "concurrency emission needs at least 2 visible processors");

        long now = NOW_NANOS;
        AdaptiveDirective lastDelay = null;
        AdaptiveDirective lastPriority = null;
        AdaptiveDirective lastMemory = null;

        for (int i = 0; i < 30; i++) {
            AdaptiveEvaluationResult step = evaluate(engine, tuningModule, 95.0, MemoryPressureState.CRITICAL, now);

            AdaptiveDirective delay = findDirective(step.getDirectives(), AdaptiveDirectiveTarget.SCHEDULING_DELAY);
            AdaptiveDirective priority = findDirective(step.getDirectives(), AdaptiveDirectiveTarget.WORKER_PRIORITY);
            AdaptiveDirective memory = findDirective(step.getDirectives(), AdaptiveDirectiveTarget.MEMORY_THRESHOLD);

            if (delay != null) {
                assertTrue(delay.getSuggestedValue() <= 30_000L);
                lastDelay = delay;
            }
            if (priority != null) {
                assertTrue(priority.getSuggestedValue() >= 1L);
                assertTrue(priority.getSuggestedValue() <= 10L);
                lastPriority = priority;
            }
            if (memory != null) {
                assertTrue(memory.getSuggestedValue() >= 1L);
                lastMemory = memory;
            }

            now += COOLDOWN_NANOS + 1L;
        }

        // delay saturates at the 30000 ms ceiling; priority bottoms at 1;
        // memory threshold bottoms at the floor 1
        assertNotNull(lastDelay);
        assertEquals(30_000L, lastDelay.getSuggestedValue());
        assertNotNull(lastPriority);
        assertEquals(1L, lastPriority.getSuggestedValue());
        assertNotNull(lastMemory);
        assertEquals(1L, lastMemory.getSuggestedValue());
    }

    @Test
    public void testMemoryThresholdSeedAndCeilingComeFromTuningModule() {
        // s2: MEMORY_THRESHOLD seed = PERF_HEAP_WARNING_PERCENT and
        // ceiling = PERF_HEAP_CRITICAL_PERCENT, read live from the
        // tuning module — custom values move both bounds
        Map<String, String> values = new HashMap<>();
        values.put("PERF_ADAPTIVE_STABILIZATION_SAMPLES", "1");
        values.put("PERF_HEAP_WARNING_PERCENT", "80");
        values.put("PERF_HEAP_CRITICAL_PERCENT", "95");
        PerformanceTuningModule tuningModule = buildTuningModule(values);
        AdaptivePolicyEngine engine = new AdaptivePolicyEngine();
        assumeTrue(Runtime.getRuntime().availableProcessors() >= 2, "concurrency emission needs at least 2 visible processors");

        // above the default adaptive high bound (85) → REDUCE;
        // seed 80 → floor(80 * 0.75) = 60
        AdaptiveEvaluationResult reduce = evaluate(engine, tuningModule, 90.0, MemoryPressureState.NORMAL, NOW_NANOS);
        AdaptiveDirective memoryReduce = findDirective(reduce.getDirectives(), AdaptiveDirectiveTarget.MEMORY_THRESHOLD);

        assertNotNull(memoryReduce);
        assertEquals(60L, memoryReduce.getSuggestedValue());

        // sustained RELAX walks the threshold up to the custom
        // ceiling 95 (60→75→94→95 cap)
        long now = NOW_NANOS + COOLDOWN_NANOS + 1L;
        AdaptiveDirective lastMemory = null;

        for (int i = 0; i < 6; i++) {
            AdaptiveEvaluationResult step = evaluate(engine, tuningModule, 50.0, MemoryPressureState.NORMAL, now);
            AdaptiveDirective memory = findDirective(step.getDirectives(), AdaptiveDirectiveTarget.MEMORY_THRESHOLD);

            if (memory != null)
                lastMemory = memory;

            now += COOLDOWN_NANOS + 1L;
        }

        assertNotNull(lastMemory);
        assertEquals(95L, lastMemory.getSuggestedValue());
    }
}
