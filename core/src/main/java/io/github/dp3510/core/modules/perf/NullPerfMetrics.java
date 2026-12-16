package io.github.dp3510.core.modules.perf;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.performance.LxPerfMetricsInt;
import io.github.dp3510.core.interfaces.performance.LxWorkloadPerformanceProfileInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// no-op LxPerfMetricsInt (sections/09 §2.4, PERF-10) — the fallback the
// PerfMetricsFacade delegates to when no perf-module metrics engine is
// registered, so apps running without the perf plane still get
// quiet-path success results instead of null checks or errors at every
// engine call site. Every method is a successWithoutOutput no-op;
// isActive() reports false so consumers can distinguish "metrics
// disabled" from "metrics recorded". Stateless — a single shared
// instance serves all consumers.
public class NullPerfMetrics implements LxPerfMetricsInt {

    // VARIABLES
    public static final NullPerfMetrics INSTANCE = new NullPerfMetrics();

    // CONSTRUCTORS
    public NullPerfMetrics(

    ) {
    }

    // LxPerfMetricsInt — registration
    public ProcessingResult<Boolean> registerWorkloadProfile(
        LxWorkloadPerformanceProfileInt profile
    ) {
        try {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The perf metrics plane is absent; the workload profile registration was skipped.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while skipping the workload profile registration.", e);
        }
    }

    public ProcessingResult<Boolean> unregisterWorkloadProfile(
        String workloadId
    ) {
        try {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The perf metrics plane is absent; the workload profile unregistration was skipped.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while skipping the workload profile unregistration.", e);
        }
    }

    // LxPerfMetricsInt — recording (quiet-path contract preserved)
    public ProcessingResult<Boolean> recordTaskLifecycle(
        String scopeKey,
        String phase,
        String outcome
    ) {
        try {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The perf metrics plane is absent; the task lifecycle record was skipped.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while skipping the task lifecycle record.", e);
        }
    }

    public ProcessingResult<Boolean> recordElements(
        String scopeKey,
        long count
    ) {
        try {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The perf metrics plane is absent; the elements record was skipped.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while skipping the elements record.", e);
        }
    }

    public ProcessingResult<Boolean> recordWorkerAllocation(
        String scopeKey,
        int allocatedWorkers,
        int activeWorkers
    ) {
        try {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The perf metrics plane is absent; the worker allocation record was skipped.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while skipping the worker allocation record.", e);
        }
    }

    public ProcessingResult<Boolean> closeScope(
        String scopeKey
    ) {
        try {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The perf metrics plane is absent; the scope close was skipped.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while skipping the scope close.", e);
        }
    }

    public boolean isActive() { return false; }
}
