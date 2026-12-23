package io.github.dp3510.core.modules.perf;
// java
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
// mvn
// own
import io.github.dp3510.core.interfaces.performance.LxPerformanceConstraintsInt;
import io.github.dp3510.core.modules.PerformanceTuningModule;
import io.github.dp3510.core.modules.perf.models.AdaptiveDirective;
import io.github.dp3510.core.modules.perf.models.AdaptiveDirectiveTarget;
import io.github.dp3510.core.modules.perf.models.AdaptiveEvaluationResult;
import io.github.dp3510.core.modules.perf.models.MemoryPressureState;
import io.github.dp3510.core.modules.perf.models.WorkloadPerformanceProfile;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// adaptive adjustment policy (sections/08 §3.4) — pure decision core of
// AdaptivePolicyEngineModule; every input arrives as a parameter so the
// engine is fully testable without MXBeans or ModuleManager. Each
// evaluation folds one heap/pressure reading into the hysteresis band
// [PERF_ADAPTIVE_HEAP_LOW_PERCENT, PERF_ADAPTIVE_HEAP_HIGH_PERCENT]
// (CRITICAL memory pressure counts as above-band regardless of the raw
// percent): the reading must stay out-of-band on the SAME side for
// PERF_ADAPTIVE_STABILIZATION_SAMPLES consecutive evaluations before any
// directive is considered, in-band readings reset both streaks.
// Adjustments are multiplicative steps of at most
// PERF_ADAPTIVE_MAX_STEP_PERCENT of the tracked current value, emitted
// per target under a per-target cooldown of PERF_ADAPTIVE_COOLDOWN_MS.
// Five targets are driven: CONCURRENCY (seeded at the composed perf
// ceiling, floor 1), BATCH_SIZE (seeded at the engine-internal
// BATCH_SIZE_BASELINE — perf-module holds no batch ceiling, so
// suggestions never exceed the baseline and relaxation only returns
// toward it; the execution resolver re-clamps everything anyway),
// WORKER_PRIORITY (level 1..10, seed 5 mid-range), MEMORY_THRESHOLD
// (heap-used % admission trigger, seeded at PERF_HEAP_WARNING_PERCENT
// and ceilinged at PERF_HEAP_CRITICAL_PERCENT from the tuning module —
// the applied threshold only ever TIGHTENS the pressure-reporting point
// below the runtime-resilience probe's own bound, so it stays inside
// the operator-configured elevated band), and SCHEDULING_DELAY
// (milliseconds added per task, seed 100, ceiling =
// PERF_ADAPTIVE_MAX_SCHEDULING_DELAY_MILLIS read live off the tuning
// module per emission — s6 K2, default 30000 — the ONLY
// direction-inverted target: REDUCE pressure grows the delay, RELAX
// shrinks it toward the floor of 1 ms; the delay never fully disarms
// via RELAX, only asymptotically approaches 1 ms).
// suggestedValues are pre-clamped through the composed formula
// min(executionCeiling=unconstrained, perfCeiling, request) via
// WorkloadPerformanceProfile.applyComposedClamp — the EXE-05 resolver
// remains the enforcement point. Directive scopeId is always null
// (global scope): per-workload attribution arrives with the PERF-10
// facade / engine scope markers. Oscillation guard: more than
// MAX_DIRECTION_REVERSALS stabilized-direction flips inside
// OSCILLATION_WINDOW_NANOS freezes all adjustments for one window and
// emits a freeze-triggered flag for the module to log as WARNING.
public final class AdaptivePolicyEngine {

    // VARIABLES
    // engine-internal batch baseline — no perf-plane batch ceiling
    // exists, so batch suggestions are bounded to never exceed it
    private static final long BATCH_SIZE_BASELINE = 1024L;

    // new-target seeds/ceilings (s2 of plan/adaptive-policy-targets) —
    // bounds the applier's clamp table in AdaptiveDirectiveApplierModule
    // is a superset of these; the engine emits strictly inside them
    private static final long WORKER_PRIORITY_SEED = 5L;
    private static final long WORKER_PRIORITY_CEILING = 10L;
    private static final long SCHEDULING_DELAY_SEED_MILLIS = 100L;
    // s6 K2 — the emission ceiling is NO LONGER a constant: it is read
    // live per emission from
    // performanceTuningModule.PERF_ADAPTIVE_MAX_SCHEDULING_DELAY_MILLIS
    // (same live-read pattern as the PERF_HEAP_CRITICAL_PERCENT ceiling
    // on MEMORY_THRESHOLD). The builder gate K2 >= 100 keeps seed <=
    // ceiling; resolveSchedulingDelayCeilingMillis floors at the seed
    // defensively for directly-constructed modules

    // oscillation guard constants — the plan leaves N/window open
    // (§3.4 "[open question]: N default 3?"); resolved to 3 reversals
    // per 5-minute window
    private static final int MAX_DIRECTION_REVERSALS = 3;
    private static final long OSCILLATION_WINDOW_NANOS = 300_000_000_000L;

    private static final int DIRECTIVE_PRIORITY_NORMAL = 10;
    private static final int DIRECTIVE_PRIORITY_CRITICAL = 20;
    private static final long MIN_TTL_MILLIS = 1000L;
    private static final long NANOS_PER_MILLI = 1_000_000L;

    private final Object POLICY_LOCK;
    private final EnumMap<AdaptiveDirectiveTarget, TargetState> TARGET_STATES;
    private final ArrayDeque<Long> REVERSAL_TIMES_NANOS;

    private int highPressureStreak;
    private int lowPressureStreak;
    private AdjustmentDirection lastDecisionDirection;
    private long freezeUntilNanos;

    // CONSTRUCTORS
    public AdaptivePolicyEngine() {
        this.POLICY_LOCK = new Object();
        this.TARGET_STATES = new EnumMap<>(AdaptiveDirectiveTarget.class);
        this.REVERSAL_TIMES_NANOS = new ArrayDeque<>();

        this.highPressureStreak = 0;
        this.lowPressureStreak = 0;
        this.lastDecisionDirection = AdjustmentDirection.NONE;
        this.freezeUntilNanos = -1L;
    }

    // EVALUATE — folds one reading into the policy; returns the directives
    // to emit (possibly empty) plus the oscillation-freeze flags. All
    // state mutation happens under POLICY_LOCK; the returned directives
    // are fully formed (pre-clamped suggestedValue, expiry, priority).
    public AdaptiveEvaluationResult evaluate(
        PerformanceTuningModule performanceTuningModule,
        double heapUsedPercent,
        MemoryPressureState memoryPressureState,
        double gcCollectionsPerMinute,
        LxPerformanceConstraintsInt performanceConstraints,
        long nowNanos
    ) {
        try {
            if (performanceTuningModule == null)
                return AdaptiveEvaluationResult.empty();

            synchronized (this.POLICY_LOCK) {
                // oscillation freeze — adjustments stay silent for the
                // whole window; streaks are not updated so re-arming
                // needs PERF_ADAPTIVE_STABILIZATION_SAMPLES fresh
                // same-side readings after the freeze expires
                if (this.freezeUntilNanos > 0L && nowNanos < this.freezeUntilNanos)
                    return new AdaptiveEvaluationResult(null, false, true);

                boolean highOutOfBand = isHighOutOfBand(heapUsedPercent, memoryPressureState, performanceTuningModule);
                boolean lowOutOfBand = isLowOutOfBand(heapUsedPercent, performanceTuningModule);

                if (highOutOfBand) {
                    this.highPressureStreak++;
                    this.lowPressureStreak = 0;
                }
                else if (lowOutOfBand) {
                    this.lowPressureStreak++;
                    this.highPressureStreak = 0;
                }
                else {
                    this.highPressureStreak = 0;
                    this.lowPressureStreak = 0;
                }

                int requiredSamples = performanceTuningModule.PERF_ADAPTIVE_STABILIZATION_SAMPLES;

                if (requiredSamples < 1)
                    requiredSamples = 1;

                AdjustmentDirection direction = AdjustmentDirection.NONE;

                if (this.highPressureStreak >= requiredSamples)
                    direction = AdjustmentDirection.REDUCE;
                else if (this.lowPressureStreak >= requiredSamples)
                    direction = AdjustmentDirection.RELAX;

                if (direction == AdjustmentDirection.NONE)
                    return new AdaptiveEvaluationResult(null, false, false);

                // oscillation guard — a reversal is a change of the
                // stabilized DECISION direction, counted once per flip.
                // The direction is tracked on every stabilized evaluation
                // (not only on emitted batches): cooldown-suppressed ticks
                // that keep the same direction must not inflate the count —
                // the PERF-06 review found per-emission accounting could
                // freeze after ~2 real reversals under low-stabilization /
                // high-cooldown configs
                if (this.lastDecisionDirection != AdjustmentDirection.NONE &&
                    direction != this.lastDecisionDirection) {
                    pruneReversalTimes(nowNanos);

                    if (this.REVERSAL_TIMES_NANOS.size() >= MAX_DIRECTION_REVERSALS) {
                        this.freezeUntilNanos = nowNanos + OSCILLATION_WINDOW_NANOS;
                        this.highPressureStreak = 0;
                        this.lowPressureStreak = 0;
                        this.lastDecisionDirection = AdjustmentDirection.NONE;

                        return new AdaptiveEvaluationResult(null, true, true);
                    }

                    this.REVERSAL_TIMES_NANOS.addLast(Long.valueOf(nowNanos));
                }

                this.lastDecisionDirection = direction;

                List<AdaptiveDirective> directives = emitDirectives(
                    direction,
                    performanceTuningModule,
                    heapUsedPercent,
                    memoryPressureState,
                    gcCollectionsPerMinute,
                    performanceConstraints,
                    nowNanos
                );

                return new AdaptiveEvaluationResult(directives, false, false);
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while evaluating the adaptive policy.", e);
            return AdaptiveEvaluationResult.empty();
        }
    }

    // TOOLS
    private boolean isHighOutOfBand(
        double heapUsedPercent,
        MemoryPressureState memoryPressureState,
        PerformanceTuningModule performanceTuningModule
    ) {
        try {
            if (heapUsedPercent < 0.0)
                return false;

            if (heapUsedPercent > (double) performanceTuningModule.PERF_ADAPTIVE_HEAP_HIGH_PERCENT)
                return true;

            // CRITICAL pressure is the §1.4 trigger input to the adaptive
            // engine — it counts as above-band even when the raw heap%
            // reading sits inside the band (non-heap/direct contributors)
            return memoryPressureState == MemoryPressureState.CRITICAL;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while evaluating the high adaptive bound.", e);
            return false;
        }
    }

    private boolean isLowOutOfBand(
        double heapUsedPercent,
        PerformanceTuningModule performanceTuningModule
    ) {
        try {
            if (heapUsedPercent < 0.0)
                return false;

            return heapUsedPercent < (double) performanceTuningModule.PERF_ADAPTIVE_HEAP_LOW_PERCENT;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while evaluating the low adaptive bound.", e);
            return false;
        }
    }

    // emits one directive per adjustable target whose per-target cooldown
    // elapsed and whose multiplicative step actually changes the tracked
    // value; called with POLICY_LOCK held
    private List<AdaptiveDirective> emitDirectives(
        AdjustmentDirection direction,
        PerformanceTuningModule performanceTuningModule,
        double heapUsedPercent,
        MemoryPressureState memoryPressureState,
        double gcCollectionsPerMinute,
        LxPerformanceConstraintsInt performanceConstraints,
        long nowNanos
    ) {
        try {
            List<AdaptiveDirective> directives = new ArrayList<>();
            long cooldownNanos = Math.max(0L, performanceTuningModule.PERF_ADAPTIVE_COOLDOWN_MS) * NANOS_PER_MILLI;
            long directiveTtlNanos = resolveDirectiveTtlNanos(performanceTuningModule);
            int stepPercent = resolveStepPercent(performanceTuningModule);
            int directivePriority = memoryPressureState == MemoryPressureState.CRITICAL ?
                DIRECTIVE_PRIORITY_CRITICAL : DIRECTIVE_PRIORITY_NORMAL;

            long concurrencyCeiling = resolveConcurrencyCeiling(performanceConstraints, false);
            long concurrencyPerfCeiling = resolveConcurrencyCeiling(performanceConstraints, true);

            // CONCURRENCY — bounded by the composed perf ceiling, floor 1
            appendDirectiveIfChanged(
                directives,
                AdaptiveDirectiveTarget.CONCURRENCY,
                direction,
                stepPercent,
                concurrencyCeiling,
                concurrencyPerfCeiling,
                cooldownNanos,
                directiveTtlNanos,
                directivePriority,
                heapUsedPercent,
                memoryPressureState,
                gcCollectionsPerMinute,
                performanceTuningModule,
                nowNanos
            );

            // BATCH_SIZE — engine-internal baseline bounds both ends; no
            // perf-plane batch ceiling exists so the composed pre-clamp
            // passes the request through
            appendDirectiveIfChanged(
                directives,
                AdaptiveDirectiveTarget.BATCH_SIZE,
                direction,
                stepPercent,
                BATCH_SIZE_BASELINE,
                0L,
                cooldownNanos,
                directiveTtlNanos,
                directivePriority,
                heapUsedPercent,
                memoryPressureState,
                gcCollectionsPerMinute,
                performanceTuningModule,
                nowNanos
            );

            // WORKER_PRIORITY — scheduling precedence level 1..10;
            // seeded mid-range so BOTH directions have headroom
            appendDirectiveIfChanged(
                directives,
                AdaptiveDirectiveTarget.WORKER_PRIORITY,
                direction,
                stepPercent,
                WORKER_PRIORITY_CEILING,
                0L,
                cooldownNanos,
                directiveTtlNanos,
                directivePriority,
                heapUsedPercent,
                memoryPressureState,
                gcCollectionsPerMinute,
                performanceTuningModule,
                nowNanos
            );

            // MEMORY_THRESHOLD — heap-used % admission trigger; seed and
            // ceiling come from the tuning module (read live per
            // emission so a rebuilt tuning config changes the bound on
            // the next direction change); no perf-plane ceiling → 0
            appendDirectiveIfChanged(
                directives,
                AdaptiveDirectiveTarget.MEMORY_THRESHOLD,
                direction,
                stepPercent,
                performanceTuningModule.PERF_HEAP_CRITICAL_PERCENT,
                0L,
                cooldownNanos,
                directiveTtlNanos,
                directivePriority,
                heapUsedPercent,
                memoryPressureState,
                gcCollectionsPerMinute,
                performanceTuningModule,
                nowNanos
            );

            // SCHEDULING_DELAY — milliseconds added per task;
            // direction-inverted inside appendDirectiveIfChanged so
            // REDUCE pressure grows the delay; the ceiling is the live
            // K2 knob (s6), read off the same per-evaluation tuning
            // module instance as every other adaptive bound
            appendDirectiveIfChanged(
                directives,
                AdaptiveDirectiveTarget.SCHEDULING_DELAY,
                direction,
                stepPercent,
                resolveSchedulingDelayCeilingMillis(performanceTuningModule),
                0L,
                cooldownNanos,
                directiveTtlNanos,
                directivePriority,
                heapUsedPercent,
                memoryPressureState,
                gcCollectionsPerMinute,
                performanceTuningModule,
                nowNanos
            );

            return directives;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while emitting the adaptive directives.", e);
            return new ArrayList<>();
        }
    }

    private void appendDirectiveIfChanged(
        List<AdaptiveDirective> directives,
        AdaptiveDirectiveTarget target,
        AdjustmentDirection direction,
        int stepPercent,
        long targetCeiling,
        long perfCeiling,
        long cooldownNanos,
        long directiveTtlNanos,
        int directivePriority,
        double heapUsedPercent,
        MemoryPressureState memoryPressureState,
        double gcCollectionsPerMinute,
        PerformanceTuningModule performanceTuningModule,
        long nowNanos
    ) {
        try {
            TargetState targetState = this.TARGET_STATES.get(target);

            if (targetState == null) {
                targetState = new TargetState(resolveSeedValue(target, targetCeiling, performanceTuningModule), -1L);
                this.TARGET_STATES.put(target, targetState);
            }

            // per-target cooldown — PERF_ADAPTIVE_COOLDOWN_MS between
            // emissions for the same (target, scopeId); scopeId is always
            // the global null scope today
            if (targetState.lastEmissionNanos >= 0L && nowNanos - targetState.lastEmissionNanos < cooldownNanos)
                return;

            long currentValue = targetState.currentValue;
            long newValue;

            // per-target direction inversion — for SCHEDULING_DELAY a
            // REDUCE (above-band) reading must GROW the added delay, so
            // the step direction is flipped for the value computation
            // only. The raw policy direction still drives the reason
            // text and the oscillation guard — inversion is a
            // value-mapping detail, not a policy-direction change
            AdjustmentDirection effectiveDirection = direction;

            if (isDirectionInverted(target) && direction != AdjustmentDirection.NONE)
                effectiveDirection = direction == AdjustmentDirection.REDUCE ? AdjustmentDirection.RELAX : AdjustmentDirection.REDUCE;

            if (effectiveDirection == AdjustmentDirection.REDUCE) {
                newValue = (long) Math.floor(currentValue * (100.0 - (double) stepPercent) / 100.0);

                if (newValue < 1L)
                    newValue = 1L;
            }
            else {
                newValue = (long) Math.ceil(currentValue * (100.0 + (double) stepPercent) / 100.0);

                if (newValue > targetCeiling)
                    newValue = targetCeiling;
            }

            if (newValue == currentValue)
                return;

            // composed-clamp pre-clamp (sections/07 §4):
            // min(executionCeiling=unspecified, perfCeiling, request) —
            // non-positive perfCeiling normalizes to unconstrained; the
            // EXE-05 resolver re-applies the same formula at apply time
            long suggestedValue = WorkloadPerformanceProfile.applyComposedClamp(0L, perfCeiling, newValue);

            if (suggestedValue < 1L)
                suggestedValue = 1L;

            String reason = buildDirectiveReason(
                target,
                direction,
                stepPercent,
                currentValue,
                suggestedValue,
                heapUsedPercent,
                performanceTuningModule,
                memoryPressureState,
                gcCollectionsPerMinute
            );

            AdaptiveDirective directive = new AdaptiveDirective(
                target,
                null,
                suggestedValue,
                reason,
                nowNanos + directiveTtlNanos,
                directivePriority
            );

            targetState.currentValue = suggestedValue;
            targetState.lastEmissionNanos = nowNanos;
            directives.add(directive);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the adaptive directive [" + target + "].", e);
        }
    }

    private String buildDirectiveReason(
        AdaptiveDirectiveTarget target,
        AdjustmentDirection direction,
        int stepPercent,
        long previousValue,
        long suggestedValue,
        double heapUsedPercent,
        PerformanceTuningModule performanceTuningModule,
        MemoryPressureState memoryPressureState,
        double gcCollectionsPerMinute
    ) {
        try {
            StringBuilder sb = new StringBuilder();

            sb.append("Heap [").append(heapUsedPercent).append("]% is ");
            sb.append(direction == AdjustmentDirection.REDUCE ? "above" : "below");
            sb.append(" the adaptive ").append(direction == AdjustmentDirection.REDUCE ? "high" : "low");
            sb.append(" bound [");
            sb.append(direction == AdjustmentDirection.REDUCE ?
                performanceTuningModule.PERF_ADAPTIVE_HEAP_HIGH_PERCENT : performanceTuningModule.PERF_ADAPTIVE_HEAP_LOW_PERCENT);
            sb.append("]% for the required consecutive samples (pressure [").append(memoryPressureState).append("], GC [");

            if (gcCollectionsPerMinute >= 0.0)
                sb.append(gcCollectionsPerMinute);
            else
                sb.append("unavailable");

            sb.append("]/min); ").append(target).append(" adjusted by [").append(stepPercent).append("]% from [");
            sb.append(previousValue).append("] to [").append(suggestedValue).append("].");

            return sb.toString();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the adaptive directive reason.", e);
            return "Adaptive adjustment of [" + target + "] was suggested.";
        }
    }

    // engine-side ceiling for CONCURRENCY: min of the perf ceilings
    // (PERF_MAX_WORKER_THREADS, PERF_MAX_REAL_CORES minus
    // PERF_RESERVED_CORES — both 0 = unconstrained) and the JVM visible
    // processor count as a sanity bound; perfCeilingsOnly drops the
    // processor bound so the composed pre-clamp sees the pure perf plane
    private long resolveConcurrencyCeiling(
        LxPerformanceConstraintsInt performanceConstraints,
        boolean perfCeilingsOnly
    ) {
        try {
            long ceiling = Long.MAX_VALUE;

            if (performanceConstraints != null) {
                int maxWorkerThreads = performanceConstraints.getMaxWorkerThreads();

                if (maxWorkerThreads > 0 && maxWorkerThreads < ceiling)
                    ceiling = maxWorkerThreads;

                int maxRealCores = performanceConstraints.getMaxRealCores();

                if (maxRealCores > 0) {
                    long effectiveCores = (long) maxRealCores - (long) performanceConstraints.getReservedCores();

                    if (effectiveCores > 0L && effectiveCores < ceiling)
                        ceiling = effectiveCores;
                }
            }

            if (perfCeilingsOnly)
                return ceiling == Long.MAX_VALUE ? 0L : ceiling;

            int availableProcessors = Runtime.getRuntime().availableProcessors();

            if (availableProcessors > 0 && availableProcessors < ceiling)
                ceiling = availableProcessors;

            if (ceiling <= 0L || ceiling == Long.MAX_VALUE)
                ceiling = 1L;

            return ceiling;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the concurrency ceiling.", e);
            return 1L;
        }
    }

    // per-target direction inversion — true ONLY for SCHEDULING_DELAY:
    // "reduce load" for a scheduling delay means a LARGER added delay,
    // so the multiplicative step direction is inverted for that target.
    // Static by design (no mutable flag): the inversion is a fixed
    // property of the target's unit semantics, and the oscillation
    // guard deliberately keeps counting the RAW decision direction —
    // one REDUCE episode is one reversal regardless of how individual
    // targets map it
    private static boolean isDirectionInverted(
        AdaptiveDirectiveTarget target
    ) {
        try {
            return target == AdaptiveDirectiveTarget.SCHEDULING_DELAY;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the adaptive direction inversion [" + target + "].", e);
            return false;
        }
    }

    // first tracked value per target: CONCURRENCY starts at its ceiling
    // (full throttle) so the first REDUCE step lands one step below it;
    // BATCH_SIZE at the baseline; WORKER_PRIORITY mid-range (5) so both
    // directions have headroom; MEMORY_THRESHOLD at the tuning warning
    // percent (the threshold can only tighten pressure reporting, so the
    // seed sits at the bottom of the operator-configured elevated band);
    // SCHEDULING_DELAY at the 100 ms baseline
    private long resolveSeedValue(
        AdaptiveDirectiveTarget target,
        long targetCeiling,
        PerformanceTuningModule performanceTuningModule
    ) {
        try {
            switch (target) {
                case CONCURRENCY:
                    return targetCeiling;

                case BATCH_SIZE:
                    return BATCH_SIZE_BASELINE;

                case WORKER_PRIORITY:
                    return WORKER_PRIORITY_SEED;

                case MEMORY_THRESHOLD:
                    // non-null on this path (evaluate early-returns on a
                    // null tuning module); a failure lands in the catch
                    // below → floor seed 1, still bounded by the ceiling
                    return performanceTuningModule.PERF_HEAP_WARNING_PERCENT;

                case SCHEDULING_DELAY:
                    return SCHEDULING_DELAY_SEED_MILLIS;

                default:
                    // unknown future target → floor seed; ceilings still
                    // bound every emission
                    return 1L;
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the adaptive seed value [" + target + "].", e);
            return 1L;
        }
    }

    private long resolveDirectiveTtlNanos(
        PerformanceTuningModule performanceTuningModule
    ) {
        try {
            // TTL must outlive the re-emission cadence (cooldown + one
            // check interval of slack) so a persistent condition never
            // leaves a gap, while still expiring stale directives after
            // the pressure resolves — judgment call, plan fixes no value
            long ttlMillis = Math.max(
                performanceTuningModule.PERF_ADAPTIVE_COOLDOWN_MS,
                performanceTuningModule.PERF_ADAPTIVE_CHECK_INTERVAL_MS * 2L
            );

            if (ttlMillis < MIN_TTL_MILLIS)
                ttlMillis = MIN_TTL_MILLIS;

            return ttlMillis * NANOS_PER_MILLI;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the directive TTL.", e);
            return MIN_TTL_MILLIS * NANOS_PER_MILLI;
        }
    }

    // s6 K2 — live scheduling-delay emission ceiling: the operator knob
    // PERF_ADAPTIVE_MAX_SCHEDULING_DELAY_MILLIS off the per-evaluation
    // tuning module (the module instance the engine module resolved for
    // this tick). Floored at the 100 ms seed so a directly-constructed
    // module that bypassed the builder gate can never emit below the
    // documented seed; the builder itself rejects K2 < 100
    private long resolveSchedulingDelayCeilingMillis(
        PerformanceTuningModule performanceTuningModule
    ) {
        try {
            long ceiling = performanceTuningModule.PERF_ADAPTIVE_MAX_SCHEDULING_DELAY_MILLIS;

            if (ceiling < SCHEDULING_DELAY_SEED_MILLIS)
                ceiling = SCHEDULING_DELAY_SEED_MILLIS;

            return ceiling;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the adaptive scheduling-delay ceiling.", e);
            return SCHEDULING_DELAY_SEED_MILLIS;
        }
    }

    private int resolveStepPercent(
        PerformanceTuningModule performanceTuningModule
    ) {
        try {
            int stepPercent = performanceTuningModule.PERF_ADAPTIVE_MAX_STEP_PERCENT;

            if (stepPercent < 1)
                stepPercent = 1;

            if (stepPercent > 99)
                stepPercent = 99;

            return stepPercent;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the adaptive step percent.", e);
            return 25;
        }
    }

    private void pruneReversalTimes(
        long nowNanos
    ) {
        try {
            long windowStartNanos = nowNanos - OSCILLATION_WINDOW_NANOS;

            while (!this.REVERSAL_TIMES_NANOS.isEmpty() &&
                this.REVERSAL_TIMES_NANOS.peekFirst().longValue() < windowStartNanos)
                this.REVERSAL_TIMES_NANOS.pollFirst();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while pruning the oscillation reversal times.", e);
        }
    }

    // tracked per-target suggestion state — currentValue is the last
    // emitted (post-clamp) suggestedValue so consecutive steps are
    // multiplicative on the suggestion, not on an unknown engine value
    private static final class TargetState {

        private long currentValue;
        private long lastEmissionNanos;

        private TargetState(
            long currentValue,
            long lastEmissionNanos
        ) {
            this.currentValue = currentValue;
            this.lastEmissionNanos = lastEmissionNanos;
        }
    }

    // adjustment directions — REDUCE fires on above-band readings,
    // RELAX on below-band; NONE means no stabilized direction
    private enum AdjustmentDirection {
        NONE,
        REDUCE,
        RELAX
    }
}
