package io.github.dp3510.core.interfaces.logging;

/**
 * Bounded diagnostic counter contract for the async logging pipeline
 * (lifecycle-hardening c-04): every drop/defer/rejection on the log
 * path is COUNTED here so saturation is observable through
 * {@code CoreRuntimeStatus} and the {@code $ res-stats} command —
 * counters carry the truth while human-readable drop reports stay
 * throttled.
 *
 * <p>All implementations are {@code LongAdder}-backed: increments are
 * allocation-free and reads ({@link #snapshot()}) are cheap enough for
 * status paths. Counters are monotonic per process; "since last
 * report" deltas are derived by {@link LogSaturationSnapshot}.
 *
 * @since 2.0.0
 */
public interface LxLogSaturationMetricsInt {

    /** Entries accepted into an async queue (enqueued or enqueued-after-eviction). */
    public long getEnqueuedTotal();

    /** Entries actually written to their sink by a writer thread. */
    public long getWrittenTotal();

    /** CORE-category entries dropped after the bounded enqueue wait expired. */
    public long getDroppedCoreTimeout();

    /** Routine entries evicted from a full queue to make room (counted per evicted entry). */
    public long getDroppedRoutineEvicted();

    /** Routine entries dropped because no eviction could free space within the bounded wait. */
    public long getDroppedRoutineTimeout();

    /** Route sink write failures plus route registrations rejected by the max-routes cap. */
    public long getRouteSinkFailures();

    /** Route/console entries dropped by bounded waits, queue clears or unregister drains. */
    public long getRouteSinkTimeboxedDrops();

    /** Console lines dropped by the bounded console sink's overflow policy. */
    public long getConsoleDrops();

    /** Console delegate write failures observed by the console writer thread. */
    public long getConsoleSinkFailures();

    /**
     * Allocation-cheap cumulative snapshot of every counter.
     *
     * @return the {@link LogSaturationSnapshot}; never {@code null}
     */
    public LogSaturationSnapshot snapshot();
}
