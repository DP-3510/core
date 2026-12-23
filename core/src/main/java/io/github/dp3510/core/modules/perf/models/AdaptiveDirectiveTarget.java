package io.github.dp3510.core.modules.perf.models;
// java
// mvn
// own

/**
 * Bounded adjustment targets an {@link AdaptiveDirective} may address
 * (sections/08 §3.2) — every target is a hint the execution engine
 * translates; real ceilings still come from
 * {@code LxPerformanceConstraintsInt}.
 *
 * <p><b>Ordinal is load-bearing:</b> {@code AdaptiveDirectiveApplierModule}
 * (s1 of plan/adaptive-policy-targets) stores applied state in an
 * {@code AtomicReferenceArray} indexed by {@code target.ordinal()} —
 * this enum is <b>append-only</b>: never reorder or insert constants.
 *
 * <p>Units and direction semantics per target (engine emission contract,
 * s2): {@code suggestedValue} is always a {@code long}; "reduce load"
 * under above-band (REDUCE) pressure means:
 * <ul>
 *   <li>{@link #CONCURRENCY} — permit/worker units; smaller = less
 *       concurrency. Range: floor 1 .. composed perf ceiling.</li>
 *   <li>{@link #BATCH_SIZE} — items per batch; smaller = less work per
 *       unit. Range: floor 1 .. {@code BATCH_SIZE_BASELINE} (1024).</li>
 *   <li>{@link #WORKER_PRIORITY} — scheduling precedence level 1..10
 *       (higher = sooner pickup, NOT the JVM thread priority);
 *       smaller = lower precedence. Range: 1..10.</li>
 *   <li>{@link #MEMORY_THRESHOLD} — heap-used % trigger for additional
 *       pressure reporting; smaller = tighter admission shedding.
 *       Range: floor 1 .. {@code PERF_HEAP_CRITICAL_PERCENT}.</li>
 *   <li>{@link #SCHEDULING_DELAY} — milliseconds added per scheduled
 *       task; LARGER = more throttling — the ONLY direction-inverted
 *       target: REDUCE pressure grows the delay. Range: floor 1 ..
 *       30000 ms (never reaches 0 via RELAX; only asymptotically
 *       approaches 1 ms).</li>
 * </ul>
 *
 * @since 2.0.0-beta
 */
public enum AdaptiveDirectiveTarget {
    /** Hint to adjust the batch size (items; smaller = less work per unit). */
    BATCH_SIZE,
    /** Hint to adjust task/worker concurrency (units; smaller = less concurrency). */
    CONCURRENCY,
    /** Hint to adjust worker scheduling precedence level 1..10 (higher = sooner pickup). */
    WORKER_PRIORITY,
    /** Hint to adjust the heap-used % memory threshold (smaller = tighter shedding). */
    MEMORY_THRESHOLD,
    /** Hint to adjust the per-task scheduling delay in ms (larger = more throttling; direction-inverted). */
    SCHEDULING_DELAY
}
