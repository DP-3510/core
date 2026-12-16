package io.github.dp3510.core.interfaces.performance;
// java
import java.util.Map;
// mvn
// own

// per-workload runtime performance intent contract (sections/07 §4) — an
// immutable value object carrying hints the execution engine may honor
// within Core constraints; consumers may substitute custom implementations.
// Hint getters return 0 when unspecified so resolution falls through to the
// next level (task profile > workload profile > perf defaults > app-level
// ceilings, composed via WorkloadPerformanceProfile.applyComposedClamp).
public interface LxWorkloadPerformanceProfileInt {

    // unique workload id this profile scopes to (kebab/dot id convention)
    public String getWorkloadId();

    // optional task scoping — null means the profile applies workload-wide
    public String getTaskId();

    // human-readable name — may be null, consumers fall back to the id
    public String getDisplayName();

    // preferred batch size hint — 0 = unspecified
    public int getRequestedBatchSize();

    // preferred concurrency hint — 0 = unspecified
    public int getRequestedConcurrency();

    // preferred worker thread priority hint (JVM 1..10) — 0 = unspecified
    public int getRequestedWorkerPriority();

    // optional soft memory budget in bytes — 0 = no budget declared
    public long getMemoryBudgetBytes();

    // expected elements per cycle for rate baselines — 0 = unspecified
    public long getExpectedElementsPerCycle();

    // tags attached to this workload's series in the metrics registry —
    // never null, may be empty; implementations return an unmodifiable view
    public Map<String, String> getMetricLabels();
}
