package io.github.dp3510.core.modules.perf.models;
// java
// mvn
// own

// named cleanup evaluation points (sections/08 §1.6); each point maps to a
// PERF_CLEANUP_AFTER_* gate, PRESSURE bypasses the heap threshold because
// pressure already breached it
public enum CleanupPoint {
    AFTER_BATCH,
    AFTER_TASK,
    AFTER_CYCLE,
    MANUAL,
    PRESSURE
}
