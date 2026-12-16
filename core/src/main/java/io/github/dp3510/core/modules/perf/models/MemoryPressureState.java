package io.github.dp3510.core.modules.perf.models;
// java
// mvn
// own

/**
 * Heap-pressure state machine states (sections/08 §1.4) — transitions are
 * evaluated against the {@code PERF_HEAP_*_PERCENT} thresholds with
 * hysteresis.
 *
 * @since 2.0.0-beta
 */
public enum MemoryPressureState {
    /** Heap usage within normal bounds. */
    NORMAL,
    /** Heap usage above the warning threshold. */
    WARNING,
    /** Heap usage above the critical threshold. */
    CRITICAL
}
