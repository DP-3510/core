package io.github.dp3510.core.modules.perf.models;
// java
// mvn
// own

// bounded adjustment targets an AdaptiveDirective may address
// (sections/08 §3.2) — every target is a hint the execution engine
// translates; real ceilings still come from LxPerformanceConstraintsInt
public enum AdaptiveDirectiveTarget {
    BATCH_SIZE,
    CONCURRENCY,
    WORKER_PRIORITY,
    MEMORY_THRESHOLD,
    SCHEDULING_DELAY
}
