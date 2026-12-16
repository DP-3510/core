package io.github.dp3510.core.interfaces.performance;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.lifecycle.LxStartableInt;
import io.github.dp3510.core.interfaces.lifecycle.LxStoppableInt;

// perf-module umbrella contract (sections/07 §2, §5) — implemented by
// PerfCoordinatorModule; owns the lifecycle of the perf runtime engines
// (metrics, memory, gc, adaptive) plus the live performance-constraints
// module in dependency order. Consumers fetch sub-components through the
// accessors; accessor results may be null until the coordinator has
// assembled its engines.
public interface LxPerfModuleInt extends LxStartableInt, LxStoppableInt {

    public boolean isActive();

    // memory monitor/pressure/cleanup engine — null when not assembled
    public LxMemoryManagementInt getMemoryManagement();

    // GC monitoring + explicit-GC policy engine — null when not assembled
    public LxGcMonitoringInt getGcMonitoring();

    // adaptive adjustment-directive engine — null when not assembled
    public LxAdaptivePolicyInt getAdaptivePolicy();

    // headless metrics collector/registry — null when not assembled
    public LxPerfMetricsInt getPerfMetrics();

    // live perf ceilings consumed by the execution resolver (EXE-05) and
    // worker pool (EXE-07) — null when not assembled
    public LxPerformanceConstraintsInt getPerformanceConstraints();
}
