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

    /**
     * Adaptive scheduling-delay ceiling in ms; {@code 0} =
     * unconstrained (consumers apply their own built-in cap — the
     * adaptive-directive applier falls back to 30 000 ms).
     * Backed by {@code PERF_ADAPTIVE_MAX_SCHEDULING_DELAY_MILLIS} on
     * {@code PerformanceTuningModule}; implementations should re-read
     * the registered tuning module per call so a
     * {@code performance-tuning-module} rebuild is picked up without a
     * constraints-module rebuild.
     *
     * @return the adaptive SCHEDULING_DELAY ceiling in milliseconds;
     *         {@code <= 0} = unconstrained
     * @since 2.0.0
     */
    public default long getAdaptiveMaxSchedulingDelayMillis() {
        return 0L;
    }
}
