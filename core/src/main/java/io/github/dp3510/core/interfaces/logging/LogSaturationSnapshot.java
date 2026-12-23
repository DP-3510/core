package io.github.dp3510.core.interfaces.logging;

/**
 * Immutable point-in-time copy of the {@link LxLogSaturationMetricsInt}
 * counters (lifecycle-hardening c-04): plain {@code long} fields so
 * status snapshots stay allocation-cheap.
 *
 * @since 2.0.0
 */
public final class LogSaturationSnapshot {

    public final long ENQUEUED_TOTAL;
    public final long WRITTEN_TOTAL;
    public final long DROPPED_CORE_TIMEOUT;
    public final long DROPPED_ROUTINE_EVICTED;
    public final long DROPPED_ROUTINE_TIMEOUT;
    public final long ROUTE_SINK_FAILURES;
    public final long ROUTE_SINK_TIMEBOXED_DROPS;
    public final long CONSOLE_DROPS;
    public final long CONSOLE_SINK_FAILURES;

    public LogSaturationSnapshot(
        long enqueuedTotal,
        long writtenTotal,
        long droppedCoreTimeout,
        long droppedRoutineEvicted,
        long droppedRoutineTimeout,
        long routeSinkFailures,
        long routeSinkTimeboxedDrops,
        long consoleDrops,
        long consoleSinkFailures
    ) {
        this.ENQUEUED_TOTAL = enqueuedTotal;
        this.WRITTEN_TOTAL = writtenTotal;
        this.DROPPED_CORE_TIMEOUT = droppedCoreTimeout;
        this.DROPPED_ROUTINE_EVICTED = droppedRoutineEvicted;
        this.DROPPED_ROUTINE_TIMEOUT = droppedRoutineTimeout;
        this.ROUTE_SINK_FAILURES = routeSinkFailures;
        this.ROUTE_SINK_TIMEBOXED_DROPS = routeSinkTimeboxedDrops;
        this.CONSOLE_DROPS = consoleDrops;
        this.CONSOLE_SINK_FAILURES = consoleSinkFailures;
    }

    /**
     * Element-wise delta between two snapshots (current minus earlier);
     * counters are monotonic so results are non-negative except under
     * counter reset, which never happens in practice.
     */
    public LogSaturationSnapshot deltaSince(
        LogSaturationSnapshot earlier
    ) {
        if (earlier == null)
            return this;

        return new LogSaturationSnapshot(
            this.ENQUEUED_TOTAL - earlier.ENQUEUED_TOTAL,
            this.WRITTEN_TOTAL - earlier.WRITTEN_TOTAL,
            this.DROPPED_CORE_TIMEOUT - earlier.DROPPED_CORE_TIMEOUT,
            this.DROPPED_ROUTINE_EVICTED - earlier.DROPPED_ROUTINE_EVICTED,
            this.DROPPED_ROUTINE_TIMEOUT - earlier.DROPPED_ROUTINE_TIMEOUT,
            this.ROUTE_SINK_FAILURES - earlier.ROUTE_SINK_FAILURES,
            this.ROUTE_SINK_TIMEBOXED_DROPS - earlier.ROUTE_SINK_TIMEBOXED_DROPS,
            this.CONSOLE_DROPS - earlier.CONSOLE_DROPS,
            this.CONSOLE_SINK_FAILURES - earlier.CONSOLE_SINK_FAILURES
        );
    }
}
