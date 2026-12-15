package io.github.dp3510.core.modules.perf.models;
// java
// mvn
// own

// heap-pressure state machine states (sections/08 §1.4) — transitions are
// evaluated against the PERF_HEAP_*_PERCENT thresholds with hysteresis
public enum MemoryPressureState {
    NORMAL,
    WARNING,
    CRITICAL
}
