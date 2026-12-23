package io.github.dp3510.core.execution.spi;
// java
// mvn
// own
import io.github.dp3510.core.execution.models.ExecutionTask;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Engine SPI — bounded worker pool for execution dispatch (sections/05
 * §5.3); implemented only by {@code ExecutionWorkerPoolModule}, consumed
 * by the strategy/scheduler modules and the execution scheduler. NOT a
 * consumer contract.
 *
 * <p>The pool owns permit gating, daemon worker threads and drain
 * shutdown; submitters only queue {@link ExecutionTask} units of work.
 *
 * @since 2.0.0-beta
 */
public interface WorkerPoolInt {

    /**
     * Blocks with cancellation checks until a permit is granted or the
     * wait is cancelled; the granted count is
     * {@code min(demand, pool ceiling, live perf ceiling)} — see
     * sections/05 §5.3.
     *
     * @param ownerId the owner/scope id acquiring the permit
     * @param maxConcurrency the concurrency demand
     * @return the granted {@link ExecutionPermitInt}; an error
     *         {@link ProcessingResult} when the wait is cancelled or the
     *         pool is shut down
     */
    public ProcessingResult<ExecutionPermitInt> acquirePermit(
        String ownerId,
        int maxConcurrency
    );

    /**
     * Releases a previously acquired permit.
     *
     * @param permit the permit to release
     * @return {@code true} when released; an error
     *         {@link ProcessingResult} on invalid permit or double
     *         release
     */
    public ProcessingResult<Boolean> releasePermit(
        ExecutionPermitInt permit
    );

    /**
     * Queues one unit of work; the pool wrapper acquires the permit, runs
     * the task and releases the permit in {@code finally} — outcomes flow
     * back via {@code LxExecutionListenerInt} callbacks, never through
     * the return value.
     *
     * <p><b>Atomic accept-or-reject contract (AUD-001):</b> an
     * implementation MUST decide acceptance atomically — return an error
     * {@link ProcessingResult} before acceptance and never enqueue and
     * then throw. The dispatcher's acceptance mark
     * ({@code TaskRun.tryMarkDispatchAccepted()}) is taken as the next
     * non-throwing statement after a successful return, so a
     * post-acceptance throw would leave the slot unaccounted.
     *
     * @param task the {@link ExecutionTask} to run
     * @return {@code true} when queued; an error {@link ProcessingResult}
     *         when the pool is shut down or the queue rejects the task
     */
    public ProcessingResult<Boolean> submit(
        ExecutionTask task
    );

    /**
     * @return the number of currently active worker threads
     */
    public ProcessingResult<Integer> getActiveWorkerCount();

    /**
     * @return the number of queued (not yet started) tasks
     */
    public ProcessingResult<Integer> getQueuedCount();

    /**
     * Drain + stop; idempotent.
     *
     * <p>lifecycle-hardening b-03 note: only pools registered as
     * {@code WorkerPoolInt} typed modules participate in the shutdown
     * teardown walk. A consumer-built pool that was never registered is
     * unmanaged — the walk cannot discover it (EXTERNAL-by-omission) —
     * so its owner MUST call {@link #shutdown} itself or accept that its
     * daemon workers outlive a non-exiting shutdown.
     *
     * @param timeoutMillis the drain budget in milliseconds
     * @return {@code true} when the pool stopped; an error
     *         {@link ProcessingResult} on failure
     */
    public ProcessingResult<Boolean> shutdown(
        long timeoutMillis
    );

    /**
     * @return {@code true} after {@link #shutdown} was initiated
     */
    public ProcessingResult<Boolean> isShutdown();
}
