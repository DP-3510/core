package io.github.dp3510.core.interfaces.execution;
// java
import java.util.List;
// mvn
// own
import io.github.dp3510.core.execution.models.WorkloadStateSnapshot;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// consumer-facing execution manager contract — the single entry point for
// submitting workloads and observing runs (sections/05 §5.7). A workload is a
// definition: registerWorkload stores it, runWorkload/runWorkloadSync are the
// separate explicit acts that execute it. runWorkload dispatches asynchronously
// and returns the workload run id once work is ACCEPTED; runWorkloadSync blocks
// the caller until the run reaches a terminal outcome. Per-task completion is
// reported through LxExecutionListenerInt callbacks registered on the run.
public interface LxExecutionManagerInt {

    // stores the workload definition; returns the registration id (the
    // workload id) — duplicate registration is an error
    public ProcessingResult<String> registerWorkload(
        LxWorkloadInt workload
    );

    // removes the registration; only allowed while no run of the workload is
    // active — returns error while a run is RUNNING/STOP_REQUESTED/STOPPING
    public ProcessingResult<Boolean> unregisterWorkload(
        String workloadId
    );

    // async: resolves profiles, prepares contexts and dispatches task runs to
    // the worker pool, then returns the workload run id on acceptance
    public ProcessingResult<String> runWorkload(
        String workloadId
    );

    // synchronous variant — runs the workload and blocks the caller until the
    // run reaches a terminal outcome (bounded by the drain budget)
    public ProcessingResult<String> runWorkloadSync(
        String workloadId
    );

    // cooperative cancellation of one run — accepts a workload run id or a
    // workload id; propagates to the workload token and all task tokens
    public ProcessingResult<Boolean> requestWorkloadCancellation(
        String workloadRunId,
        String reason
    );

    // idempotent global drain: STOP_REQUESTED on every active run, cooperative
    // token cancel, bounded wait, interrupt escalation for stragglers, then
    // worker-pool shutdown — never hangs past the drain + escalation budget
    public ProcessingResult<Boolean> requestGlobalShutdown(
        long drainTimeoutMillis
    );

    // immutable lifecycle snapshots of the currently tracked runs
    public ProcessingResult<List<WorkloadStateSnapshot>> fetchWorkloadStates();

    // blocks until every active run is terminal or the timeout elapses
    public ProcessingResult<Boolean> awaitTermination(
        long timeoutMillis
    );

    // consumer observability hook — targetId is either an active workload run
    // id or a registered workload id (the listener then applies to every run
    // of that workload); returns the target id on success
    public ProcessingResult<String> addRunListener(
        String workloadRunId,
        LxExecutionListenerInt listener
    );
}
