package io.github.dp3510.core.interfaces.performance;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.lifecycle.LxStartableInt;
import io.github.dp3510.core.interfaces.lifecycle.LxStoppableInt;

/**
 * Perf-module umbrella contract (sections/07 §2, §5) — implemented by
 * {@code PerfCoordinatorModule}; owns the lifecycle of the perf runtime
 * engines (metrics, memory, gc, adaptive) plus the live
 * performance-constraints module in dependency order. Consumers fetch
 * sub-components through the accessors; accessor results may be
 * {@code null} until the coordinator has assembled its engines.
 *
 * @since 2.0.0-beta
 */
public interface LxPerfModuleInt extends LxStartableInt, LxStoppableInt {

    /**
     * @return {@code true} while the perf coordinator is running
     */
    public boolean isActive();

    /**
     * @return the memory monitor/pressure/cleanup engine, or
     *         {@code null} when not assembled
     */
    public LxMemoryManagementInt getMemoryManagement();

    /**
     * @return the GC monitoring + explicit-GC policy engine, or
     *         {@code null} when not assembled
     */
    public LxGcMonitoringInt getGcMonitoring();

    /**
     * @return the adaptive adjustment-directive engine, or {@code null}
     *         when not assembled
     */
    public LxAdaptivePolicyInt getAdaptivePolicy();

    /**
     * @return the headless metrics collector/registry, or {@code null}
     *         when not assembled
     */
    public LxPerfMetricsInt getPerfMetrics();

    /**
     * @return the live perf ceilings consumed by the execution resolver
     *         (EXE-05) and worker pool (EXE-07), or {@code null} when not
     *         assembled
     */
    public LxPerformanceConstraintsInt getPerformanceConstraints();
}
