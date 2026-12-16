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
 * @since 2.0.0-beta
 */
public enum AdaptiveDirectiveTarget {
    /** Hint to adjust the batch size. */
    BATCH_SIZE,
    /** Hint to adjust task/worker concurrency. */
    CONCURRENCY,
    /** Hint to adjust worker thread priority. */
    WORKER_PRIORITY,
    /** Hint to adjust a memory threshold. */
    MEMORY_THRESHOLD,
    /** Hint to adjust a scheduling delay. */
    SCHEDULING_DELAY
}
