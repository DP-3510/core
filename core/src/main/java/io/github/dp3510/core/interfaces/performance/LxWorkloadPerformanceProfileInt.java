package io.github.dp3510.core.interfaces.performance;
// java
import java.util.Map;
// mvn
// own

/**
 * Per-workload runtime performance intent contract (sections/07 §4) — an
 * immutable value object carrying hints the execution engine may honor
 * within Core constraints; consumers may substitute custom implementations.
 *
 * <p>Hint getters return {@code 0} when unspecified so resolution falls
 * through to the next level (task profile &gt; workload profile &gt; perf
 * defaults &gt; app-level ceilings, composed via
 * {@code WorkloadPerformanceProfile.applyComposedClamp}).
 *
 * @since 2.0.0-beta
 */
public interface LxWorkloadPerformanceProfileInt {

    /**
     * @return the unique workload id this profile scopes to
     *         (kebab/dot id convention)
     */
    public String getWorkloadId();

    /**
     * @return the optional task scoping — {@code null} means the profile
     *         applies workload-wide
     */
    public String getTaskId();

    /**
     * @return the human-readable name — may be {@code null}; consumers
     *         fall back to the id
     */
    public String getDisplayName();

    /**
     * @return the preferred batch size hint; {@code 0} = unspecified
     */
    public int getRequestedBatchSize();

    /**
     * @return the preferred concurrency hint; {@code 0} = unspecified
     */
    public int getRequestedConcurrency();

    /**
     * @return the preferred worker thread priority hint (JVM 1-10);
     *         {@code 0} = unspecified
     */
    public int getRequestedWorkerPriority();

    /**
     * @return the optional soft memory budget in bytes; {@code 0} = no
     *         budget declared
     */
    public long getMemoryBudgetBytes();

    /**
     * @return the expected elements per cycle for rate baselines;
     *         {@code 0} = unspecified
     */
    public long getExpectedElementsPerCycle();

    /**
     * @return tags attached to this workload's series in the metrics
     *         registry — never {@code null}, may be empty;
     *         implementations return an unmodifiable view
     */
    public Map<String, String> getMetricLabels();
}
