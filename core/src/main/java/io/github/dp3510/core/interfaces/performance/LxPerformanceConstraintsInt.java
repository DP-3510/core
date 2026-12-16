package io.github.dp3510.core.interfaces.performance;
// java
// mvn
// own

/**
 * Cross-module perf ceiling contract — implemented by the perf module's
 * {@code PerformanceConstraintsModule} (delegating to
 * {@code PerformanceTuningModule}) and consumed by the execution
 * resolver (explicit parameter, never via {@code ModuleManager}) and the
 * worker pool (live re-read at permit acquisition, tighten-only).
 *
 * <p>{@code int} getters return {@code 0} = unconstrained/unlimited.
 *
 * @since 2.0.0-beta
 */
public interface LxPerformanceConstraintsInt {

    /**
     * @return the maximum worker threads ceiling; {@code 0} =
     *         unconstrained
     */
    public int getMaxWorkerThreads();

    /**
     * @return the maximum real cores ceiling; {@code 0} =
     *         unconstrained
     */
    public int getMaxRealCores();

    /**
     * @return the number of cores reserved for non-engine work
     */
    public int getReservedCores();

    /**
     * @return the scheduling priority hint for worker threads
     */
    public int getDefaultWorkerPriority();
}
