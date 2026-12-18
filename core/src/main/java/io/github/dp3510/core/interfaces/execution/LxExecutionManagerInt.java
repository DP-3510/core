package io.github.dp3510.core.interfaces.execution;
// java
import java.util.List;
import java.util.Map;
// mvn
// own
import io.github.dp3510.core.execution.models.WorkloadStateSnapshot;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Consumer-facing execution manager contract — the single entry point for
 * submitting workloads and observing runs (sections/05 §5.7). A workload
 * is a definition: {@link #registerWorkload} stores it,
 * {@link #runWorkload}/{@link #runWorkloadSync} are the separate explicit
 * acts that execute it.
 *
 * <p>{@link #runWorkload} dispatches asynchronously and returns the
 * workload run id once work is ACCEPTED; {@link #runWorkloadSync} blocks
 * the caller until the run reaches a terminal outcome. Per-task
 * completion is reported through {@link LxExecutionListenerInt}
 * callbacks registered via {@link #addRunListener}.
 *
 * @since 2.0.0-beta
 */
public interface LxExecutionManagerInt {

    /**
     * Stores the workload definition.
     *
     * @param workload the workload to register
     * @return the registration id (the workload id) on success; duplicate
     *         registration or invalid workloads are errors
     */
    public ProcessingResult<String> registerWorkload(
        LxWorkloadInt workload
    );

    /**
     * Removes the registration.
     *
     * @param workloadId the id returned by {@link #registerWorkload}
     * @return {@code true} when unregistered; an error
     *         {@link ProcessingResult} while a run of the workload is
     *         {@code RUNNING}/{@code STOP_REQUESTED}/{@code STOPPING}
     */
    public ProcessingResult<Boolean> unregisterWorkload(
        String workloadId
    );

    /**
     * Async run: resolves profiles, prepares contexts and dispatches task
     * runs to the worker pool.
     *
     * @param workloadId the id of a registered workload
     * @return the workload run id once work is ACCEPTED; an error
     *         {@link ProcessingResult} when the workload is unknown or
     *         cannot start
     */
    public ProcessingResult<String> runWorkload(
        String workloadId
    );

    /**
     * Synchronous variant — runs the workload and waits for the run to
     * reach a terminal outcome, bounded by the configured shutdown drain
     * budget ({@code EXECUTION_MODULE_SHUTDOWN_DRAIN_MS}).
     *
     * <p>Note: the wait is bounded — on timeout the run is still tracked
     * and the method still returns success with the run id (the timeout
     * is logged as a WARNING). Callers needing a hard guarantee should
     * combine with {@link #awaitTermination(long)}.
     *
     * @param workloadId the id of a registered workload
     * @return the workload run id once work is accepted and the bounded
     *         wait finished; an error {@link ProcessingResult} when the
     *         workload is unknown or cannot start
     */
    public ProcessingResult<String> runWorkloadSync(
        String workloadId
    );

    /**
     * Cooperative cancellation of one run — accepts a workload run id or
     * a workload id (alias resolved to its active run); transitions the
     * run lifecycle to {@code STOP_REQUESTED} and propagates a cooperative
     * (non-interrupting) cancel to the workload token and all task
     * tokens. Rejected when the execution module has cancellation
     * disabled.
     *
     * @param workloadRunId workload run id or workload id
     * @param reason human-readable cancellation reason; must not be
     *        {@code null} or empty
     * @return {@code true} when the cancellation was requested; an error
     *         {@link ProcessingResult} when the target is unknown
     */
    public ProcessingResult<Boolean> requestWorkloadCancellation(
        String workloadRunId,
        String reason
    );

    /**
     * Idempotent global drain: {@code STOP_REQUESTED} on every active
     * run, cooperative token cancel, bounded wait, interrupt escalation
     * for stragglers, then worker-pool shutdown — never hangs past the
     * drain + escalation budget.
     *
     * @param drainTimeoutMillis the cooperative drain budget in
     *        milliseconds
     * @return {@code true} when all runs reached a terminal state;
     *         an error {@link ProcessingResult} on failure
     */
    public ProcessingResult<Boolean> requestGlobalShutdown(
        long drainTimeoutMillis
    );

    /**
     * @return immutable lifecycle snapshots of the currently tracked runs
     */
    public ProcessingResult<List<WorkloadStateSnapshot>> fetchWorkloadStates();

    /**
     * Map view of {@link #fetchWorkloadStates()} — the same snapshots keyed
     * by workload run id. The returned map is an unmodifiable snapshot
     * copy taken at call time; later run-state changes are not reflected.
     *
     * <p>Retention semantics match {@link #fetchWorkloadStates()}: only
     * runs still tracked by the manager (active or finishing) appear —
     * finalized runs are removed from tracking and drop out of the map.
     *
     * <p>Default implementation returns an error result so existing
     * third-party implementations stay source-compatible; the engine's
     * own {@code ExecutionManagerModule} overrides it.
     *
     * @return an unmodifiable {@code Map<runId, WorkloadStateSnapshot>}
     *         snapshot of the currently tracked runs
     */
    public default ProcessingResult<Map<String, WorkloadStateSnapshot>> fetchWorkloadStateMap() {
        return ProcessingResult.error(ProcessingResult.LogStatus.ERROR, "fetchWorkloadStateMap is not supported by this execution manager implementation.");
    }

    /**
     * Blocks until every active run is terminal or the timeout elapses.
     *
     * <p>Result semantics (verified against
     * {@code ExecutionManagerModule}): success + {@code data=true} means
     * all runs are terminal; success + {@code data=false} means the
     * timeout elapsed with runs still active; an error result means the
     * waiting thread was interrupted (interrupt flag restored).
     *
     * @param timeoutMillis maximum wait in milliseconds
     * @return the wait outcome per the semantics above
     */
    public ProcessingResult<Boolean> awaitTermination(
        long timeoutMillis
    );

    /**
     * Consumer observability hook — {@code targetId} is either an active
     * workload run id or a registered workload id (the listener then
     * applies to every run of that workload).
     *
     * @param workloadRunId workload run id or registered workload id
     * @param listener the listener to attach
     * @return the target id on success; an error {@link ProcessingResult}
     *         when the target is unknown
     */
    public ProcessingResult<String> addRunListener(
        String workloadRunId,
        LxExecutionListenerInt listener
    );
}
