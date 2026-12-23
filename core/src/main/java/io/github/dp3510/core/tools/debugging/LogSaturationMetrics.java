package io.github.dp3510.core.tools.debugging;
// java
import java.util.concurrent.atomic.LongAdder;
// mvn
// own
import io.github.dp3510.core.interfaces.logging.LxLogSaturationMetricsInt;
import io.github.dp3510.core.interfaces.logging.LogSaturationSnapshot;

// LongAdder-backed LxLogSaturationMetricsInt for the async logging
// pipeline (lifecycle-hardening c-04): every drop/defer/rejection on
// the log path increments exactly one counter here; snapshot() reads
// are allocation-cheap enough for CoreRuntimeStatus and the stats
// command. ONE shared instance is owned by LogOutputModule and
// injected into every async sink/dispatcher so all counters aggregate
// into a single saturation view
public class LogSaturationMetrics implements LxLogSaturationMetricsInt {

    private final LongAdder ENQUEUED_TOTAL;
    private final LongAdder WRITTEN_TOTAL;
    private final LongAdder DROPPED_CORE_TIMEOUT;
    private final LongAdder DROPPED_ROUTINE_EVICTED;
    private final LongAdder DROPPED_ROUTINE_TIMEOUT;
    private final LongAdder ROUTE_SINK_FAILURES;
    private final LongAdder ROUTE_SINK_TIMEBOXED_DROPS;
    private final LongAdder CONSOLE_DROPS;
    private final LongAdder CONSOLE_SINK_FAILURES;

    // CONSTRUCTORS
    public LogSaturationMetrics() {
        this.ENQUEUED_TOTAL = new LongAdder();
        this.WRITTEN_TOTAL = new LongAdder();
        this.DROPPED_CORE_TIMEOUT = new LongAdder();
        this.DROPPED_ROUTINE_EVICTED = new LongAdder();
        this.DROPPED_ROUTINE_TIMEOUT = new LongAdder();
        this.ROUTE_SINK_FAILURES = new LongAdder();
        this.ROUTE_SINK_TIMEBOXED_DROPS = new LongAdder();
        this.CONSOLE_DROPS = new LongAdder();
        this.CONSOLE_SINK_FAILURES = new LongAdder();
    }

    // LxLogSaturationMetricsInt — reads
    @Override
    public long getEnqueuedTotal() {
        return this.ENQUEUED_TOTAL.sum();
    }

    @Override
    public long getWrittenTotal() {
        return this.WRITTEN_TOTAL.sum();
    }

    @Override
    public long getDroppedCoreTimeout() {
        return this.DROPPED_CORE_TIMEOUT.sum();
    }

    @Override
    public long getDroppedRoutineEvicted() {
        return this.DROPPED_ROUTINE_EVICTED.sum();
    }

    @Override
    public long getDroppedRoutineTimeout() {
        return this.DROPPED_ROUTINE_TIMEOUT.sum();
    }

    @Override
    public long getRouteSinkFailures() {
        return this.ROUTE_SINK_FAILURES.sum();
    }

    @Override
    public long getRouteSinkTimeboxedDrops() {
        return this.ROUTE_SINK_TIMEBOXED_DROPS.sum();
    }

    @Override
    public long getConsoleDrops() {
        return this.CONSOLE_DROPS.sum();
    }

    @Override
    public long getConsoleSinkFailures() {
        return this.CONSOLE_SINK_FAILURES.sum();
    }

    @Override
    public LogSaturationSnapshot snapshot() {
        return new LogSaturationSnapshot(
            getEnqueuedTotal(),
            getWrittenTotal(),
            getDroppedCoreTimeout(),
            getDroppedRoutineEvicted(),
            getDroppedRoutineTimeout(),
            getRouteSinkFailures(),
            getRouteSinkTimeboxedDrops(),
            getConsoleDrops(),
            getConsoleSinkFailures()
        );
    }

    // INCREMENTS — called by the async sinks/dispatchers on every
    // counted event; LongAdder increments are allocation-free
    public void incrementEnqueued() {
        this.ENQUEUED_TOTAL.increment();
    }

    public void incrementWritten() {
        this.WRITTEN_TOTAL.increment();
    }

    public void incrementDroppedCoreTimeout() {
        this.DROPPED_CORE_TIMEOUT.increment();
    }

    public void incrementDroppedRoutineEvicted() {
        this.DROPPED_ROUTINE_EVICTED.increment();
    }

    public void incrementDroppedRoutineTimeout() {
        this.DROPPED_ROUTINE_TIMEOUT.increment();
    }

    public void incrementRouteSinkFailure() {
        this.ROUTE_SINK_FAILURES.increment();
    }

    public void incrementRouteSinkTimeboxedDrop() {
        this.ROUTE_SINK_TIMEBOXED_DROPS.increment();
    }

    public void addRouteSinkTimeboxedDrops(
        long count
    ) {
        if (count > 0L)
            this.ROUTE_SINK_TIMEBOXED_DROPS.add(count);
    }

    public void incrementConsoleDrop() {
        this.CONSOLE_DROPS.increment();
    }

    public void addConsoleDrops(
        long count
    ) {
        if (count > 0L)
            this.CONSOLE_DROPS.add(count);
    }

    public void incrementConsoleSinkFailure() {
        this.CONSOLE_SINK_FAILURES.increment();
    }
}
