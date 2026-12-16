package io.github.dp3510.core.interfaces.performance;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Headless perf-metrics contract (sections/09 §2) — implemented by
 * {@code PerfMetricsRegistryModule}; the execution engine reports
 * lifecycle events through it and stats commands read the collected
 * series.
 *
 * <p>Recording methods are high-frequency-safe: implementations MUST use
 * quiet-path {@link ProcessingResult} factories internally and never log
 * per call — summaries are emitted on scope close / interval flush only.
 * The facade signature is frozen for LOG-06 consumption via the PERF-10
 * wrapper.
 *
 * @since 2.0.0-beta
 */
public interface LxPerfMetricsInt {

    /**
     * Registers a workload performance profile — attaches metric labels
     * and profile-driven baselines to the workload's series.
     *
     * @param profile the {@link LxWorkloadPerformanceProfileInt} to
     *        register
     * @return {@code true} when registered; an error
     *         {@link ProcessingResult} on invalid arguments
     */
    public ProcessingResult<Boolean> registerWorkloadProfile(
        LxWorkloadPerformanceProfileInt profile
    );

    /**
     * Removes the profile/series registration for a workload id.
     *
     * @param workloadId the workload id
     * @return {@code true} when removed; an error
     *         {@link ProcessingResult} when nothing was registered
     */
    public ProcessingResult<Boolean> unregisterWorkloadProfile(
        String workloadId
    );

    /**
     * Task lifecycle event — {@code phase} is a free-form stage label
     * (e.g. {@code "started"}), {@code outcome} a free-form terminal
     * classification (e.g. {@code "completed"}/{@code "failed"}/
     * {@code "cancelled"}); counters are keyed by both.
     *
     * @param scopeKey the scope key identifying the task run
     * @param phase the lifecycle phase label
     * @param outcome the terminal outcome classification
     * @return {@code true} when recorded
     */
    public ProcessingResult<Boolean> recordTaskLifecycle(
        String scopeKey,
        String phase,
        String outcome
    );

    /**
     * Elements/items processed counter delta for a scope — {@code count}
     * may be negative for corrections.
     *
     * @param scopeKey the scope key
     * @param count the counter delta
     * @return {@code true} when recorded
     */
    public ProcessingResult<Boolean> recordElements(
        String scopeKey,
        long count
    );

    /**
     * Worker-allocation gauge sample for a scope.
     *
     * @param scopeKey the scope key
     * @param allocatedWorkers the allocated worker count
     * @param activeWorkers the currently active worker count
     * @return {@code true} when recorded
     */
    public ProcessingResult<Boolean> recordWorkerAllocation(
        String scopeKey,
        int allocatedWorkers,
        int activeWorkers
    );

    /**
     * Closes a metric scope — triggers aggregation and summary emission
     * for the scope's series.
     *
     * @param scopeKey the scope key
     * @return {@code true} when closed; unknown scopeKeys are reported as
     *         errors
     */
    public ProcessingResult<Boolean> closeScope(
        String scopeKey
    );

    /**
     * @return {@code true} while the metrics registry is running
     */
    public boolean isActive();
}
