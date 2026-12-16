package io.github.dp3510.core.interfaces.performance;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// headless perf-metrics contract (sections/09 §2) — implemented by
// PerfMetricsRegistryModule; the execution engine reports lifecycle events
// through it and stats commands read the collected series. Recording methods
// are high-frequency-safe: implementations MUST use quiet-path
// ProcessingResult factories internally and never log per call — summaries
// are emitted on scope close / interval flush only. The facade signature is
// frozen for LOG-06 consumption via the PERF-10 wrapper.
public interface LxPerfMetricsInt {

    // registers a workload performance profile — attaches metric labels and
    // profile-driven baselines to the workload's series
    public ProcessingResult<Boolean> registerWorkloadProfile(
        LxWorkloadPerformanceProfileInt profile
    );

    // removes the profile/series registration for a workload id
    public ProcessingResult<Boolean> unregisterWorkloadProfile(
        String workloadId
    );

    // task lifecycle event — phase is a free-form stage label (e.g.
    // "started"), outcome is a free-form terminal classification (e.g.
    // "completed"/"failed"/"cancelled"); counters are keyed by both
    public ProcessingResult<Boolean> recordTaskLifecycle(
        String scopeKey,
        String phase,
        String outcome
    );

    // elements/items processed counter delta for a scope — delta may be
    // negative for corrections
    public ProcessingResult<Boolean> recordElements(
        String scopeKey,
        long count
    );

    // worker-allocation gauge sample for a scope
    public ProcessingResult<Boolean> recordWorkerAllocation(
        String scopeKey,
        int allocatedWorkers,
        int activeWorkers
    );

    // closes a metric scope — triggers aggregation and summary emission for
    // the scope's series; unknown scopeKeys are reported as errors
    public ProcessingResult<Boolean> closeScope(
        String scopeKey
    );

    public boolean isActive();
}
