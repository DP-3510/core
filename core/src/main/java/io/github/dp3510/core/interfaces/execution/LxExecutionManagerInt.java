package io.github.dp3510.core.interfaces.execution;
// java
import java.util.List;
import java.util.Map;
// mvn
// own
import io.github.dp3510.core.execution.models.AbandonedRunRecord;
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
     * <p>This only REQUESTS cancellation — it never interrupts workers
     * and never guarantees physical termination. A run whose workers
     * ignore the request past the configured abandon timeout (or the
     * shutdown drain budget) is force-finalized into the
     * {@code ABANDONED} lifecycle/outcome vocabulary: declared terminal
     * for bookkeeping while the underlying worker may still be
     * executing — NOT a claim that the worker physically terminated.
     *
     * <p><b>Requested vs acknowledged (b-06):</b> this method stamps the
     * REQUEST side only. "Acknowledged" means at least one engine
     * checkpoint/poll on the run's token hierarchy actually SAW the
     * cancel flag — the first observation stamps
     * {@code cancelAcknowledgedAtNanos} on the run and hops the
     * lifecycle {@code STOP_REQUESTED -> STOPPING} with reason
     * {@code "cancel-acknowledged"}. Read both stamps plus the last
     * checkpoint location from {@link #fetchWorkloadStates()} snapshots
     * ({@code cancelRequestedAtNanos} / {@code cancelAcknowledgedAtNanos}
     * / {@code lastCheckpointLocation}): {@code acknowledged == 0} while
     * the state is {@code STOP_REQUESTED} means "requested, never
     * observed" — the worker may still be cancelling cooperatively, may
     * be parked before its first checkpoint, or may run on a foreign
     * {@link LxCancellationTokenInt} implementation the engine cannot
     * observe at all. Acknowledgement is observability, never a gate:
     * the abandon watchdog stays keyed on the REQUEST age.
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
     *         PLUS the still-observable force-finalized ones: runs
     *         declared {@code ABANDONED} (abandon timeout, shutdown drain
     *         exceeded, dispatch escape) are appended after the active
     *         entries with state {@code ABANDONED}, bounded by
     *         {@code EXECUTION_MODULE_ABANDONED_RUNS_MAX}. An
     *         {@code ABANDONED} snapshot is terminal for bookkeeping but
     *         does NOT assert the worker physically terminated — the run
     *         was force-finalized while worker liveness was unverified.
     */
    public ProcessingResult<List<WorkloadStateSnapshot>> fetchWorkloadStates();

    /**
     * Live audit records of force-finalized ({@code ABANDONED}) runs —
     * the observability surface for zombies: abandon reason and
     * timestamps, the count of still-open worker-bound slots declared at
     * finalize time, and the uncapped count of late task outcomes the
     * zombie workers actually produced afterwards (plus a bounded
     * forensic sample of {@code MAX_LATE_OUTCOMES_PER_RUN} entries per
     * run). Records are LIVE — late outcomes may still append after the
     * fetch returns.
     *
     * <p>{@link AbandonedRunRecord} is an engine-internal audit type
     * (execution.models) — inspect it, never mutate it; it carries no
     * control semantics.
     *
     * <p>Default implementation returns an empty success list so
     * existing third-party implementations stay source-compatible; the
     * engine's own {@code ExecutionManagerModule} overrides it with the
     * real bounded registry.
     *
     * @return the tracked abandoned-run audit records, bounded by
     *         {@code EXECUTION_MODULE_ABANDONED_RUNS_MAX}
     */
    public default ProcessingResult<List<AbandonedRunRecord>> fetchAbandonedRuns() {
        return ProcessingResult.success(ProcessingResult.LogStatus.INFO, "No abandoned runs tracked (default implementation).", List.of());
    }

    /**
     * Map view of {@link #fetchWorkloadStates()} — the same snapshots keyed
     * by workload run id. The returned map is an unmodifiable snapshot
     * copy taken at call time; later run-state changes are not reflected.
     *
     * <p>Retention semantics match {@link #fetchWorkloadStates()}: runs
     * still tracked by the manager (active or finishing) appear, and
     * force-finalized {@code ABANDONED} runs remain observable through
     * the bounded abandoned-run registry; other finalized runs are
     * removed from tracking and drop out of the map.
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
