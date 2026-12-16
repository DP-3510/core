package io.github.dp3510.core.interfaces.performance;
// java
// mvn
// own

// cross-module perf ceiling contract — implemented by the perf module's
// PerformanceConstraintsModule (delegating to PerformanceTuningModule) and
// consumed by the execution resolver (explicit parameter, never via
// ModuleManager) and the worker pool (live re-read at permit acquisition,
// tighten-only). int getters return 0 = unconstrained/unlimited.
public interface LxPerformanceConstraintsInt {

    // 0 = unconstrained
    public int getMaxWorkerThreads();

    // 0 = unconstrained
    public int getMaxRealCores();

    // cores reserved for non-engine work
    public int getReservedCores();

    // scheduling priority hint for worker threads
    public int getDefaultWorkerPriority();
}
