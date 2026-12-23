package io.github.dp3510.core.execution.spi;
// java
// mvn
// own
import io.github.dp3510.core.execution.models.ExecutionLifecycleState;
import io.github.dp3510.core.execution.models.WorkloadStateSnapshot;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Per-run lifecycle state machine SPI — one instance per workload run
 * and per task run; implemented only by
 * {@code LifecycleControllerModule} and consumed by the execution
 * manager/sibling engine modules. NOT a consumer contract.
 *
 * <p>Transitions are check-and-set against an allowed-transition table;
 * illegal transitions return an error {@link ProcessingResult} naming
 * {@code [from] -> [to]}. Listeners are notified AFTER the transition
 * lock is released.
 *
 * @since 2.0.0-beta
 */
public interface LifecycleControllerInt {

    /**
     * @return the run id this controller tracks
     */
    public String getRunId();

    /**
     * @return the current {@link ExecutionLifecycleState}
     */
    public ExecutionLifecycleState getState();

    /**
     * @return the reason recorded for the current state, or {@code null}
     */
    public String getStateReason();

    /**
     * @return the run creation timestamp in nanoseconds
     *         ({@link System#nanoTime()} basis)
     */
    public long getCreatedAtNanos();

    /**
     * @return the timestamp of the last state change in nanoseconds
     */
    public long getStateChangedAtNanos();

    /**
     * @return the finish timestamp in nanoseconds, or {@code 0}/unset
     *         while the run is not terminal
     */
    public long getFinishedAtNanos();

    /**
     * @return {@code true} when the run reached a terminal state
     */
    public boolean isTerminal();

    /**
     * Check-and-set transition against the allowed-transition table.
     *
     * @param targetState the desired {@link ExecutionLifecycleState}
     * @param reason human-readable reason recorded for the transition
     * @return the resulting state on success; an error
     *         {@link ProcessingResult} naming {@code [from] -> [to]} on
     *         illegal transitions
     */
    public ProcessingResult<ExecutionLifecycleState> transition(
        ExecutionLifecycleState targetState,
        String reason
    );

    /**
     * Subscribes a listener to state changes.
     *
     * @param listener the {@link LifecycleListenerInt} to subscribe
     * @return the subscription id on success; an error
     *         {@link ProcessingResult} on invalid arguments
     */
    public ProcessingResult<String> subscribe(
        LifecycleListenerInt listener
    );

    /**
     * Removes a subscription.
     *
     * @param subscriptionId the id returned by {@link #subscribe}
     * @return {@code true} when removed; an error {@link ProcessingResult}
     *         when the id is unknown
     */
    public ProcessingResult<Boolean> unsubscribe(
        String subscriptionId
    );

    /**
     * @return an immutable {@link WorkloadStateSnapshot} copy for stats
     *         surfaces ({@code fetchWorkloadStates} aggregation)
     */
    public ProcessingResult<WorkloadStateSnapshot> fetchSnapshot();

    /**
     * b-06 — records the run-level cancellation observation stamps the
     * execution manager learns from the workload token's once-only
     * observation callback (and from the cancel-request path for the
     * requested side). The stamps surface through {@link #fetchSnapshot}
     * so consumers can distinguish requested / acknowledged / never-
     * observed cancellations without reaching into engine internals.
     *
     * <p>Default implementation is a no-op success so existing
     * third-party implementations of this engine-internal SPI stay
     * source-compatible; {@code LifecycleControllerModule} overrides it.
     *
     * @param requestedAtNanos first cooperative cancel-request stamp in
     *        {@link System#nanoTime()} basis; {@code <= 0} leaves the
     *        recorded stamp untouched
     * @param acknowledgedAtNanos first engine-observed stamp; {@code <= 0}
     *        leaves the recorded acknowledgement untouched (a
     *        requested-only record must never clear a real ack)
     * @param lastCheckpointLocation the checkpoint location recorded at
     *        observation time; {@code null} leaves the recorded location
     *        untouched
     * @return {@code true} when the observation was recorded
     */
    public default ProcessingResult<Boolean> recordCancellationObservation(
        long requestedAtNanos,
        long acknowledgedAtNanos,
        String lastCheckpointLocation
    ) {
        return ProcessingResult.successWithoutOutput(
            ProcessingResult.LogStatus.INFO,
            "Cancellation observation recording is not supported by this lifecycle controller.",
            true
        );
    }
}
