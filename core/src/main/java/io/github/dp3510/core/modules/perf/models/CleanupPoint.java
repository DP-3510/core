package io.github.dp3510.core.modules.perf.models;
// java
// mvn
// own

/**
 * Named cleanup evaluation points (sections/08 §1.6); each point maps to
 * a {@code PERF_CLEANUP_AFTER_*} gate, {@link #PRESSURE} bypasses the
 * heap threshold because pressure already breached it.
 *
 * @since 2.0.0-beta
 */
public enum CleanupPoint {
    /** Cleanup evaluated after each batch. */
    AFTER_BATCH,
    /** Cleanup evaluated after each task. */
    AFTER_TASK,
    /** Cleanup evaluated after each cycle. */
    AFTER_CYCLE,
    /** Cleanup requested manually (ad-hoc). */
    MANUAL,
    /** Cleanup triggered by heap-pressure breach. */
    PRESSURE
}
