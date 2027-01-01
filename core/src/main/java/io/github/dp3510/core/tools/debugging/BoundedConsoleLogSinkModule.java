package io.github.dp3510.core.tools.debugging;
// java
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.lifecycle.LxTeardownInt;
import io.github.dp3510.core.interfaces.lifecycle.TeardownOwnership;
import io.github.dp3510.core.interfaces.logging.LxLogSinkInt;
import io.github.dp3510.core.modules.RuntimeResilienceConfigurationsModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// bounded asynchronous wrapper around ConsoleLogSinkModule
// (lifecycle-hardening c-04, plan/lifecycle-hardening
// sections/c-04-log-lock-discipline.md §5): the default console sink
// of LogOutputModule. print() only enqueues onto a bounded queue —
// the blocking System.out/err.println no longer runs inside
// OUTPUT_LOCK, so a backpressured terminal pipe can never stall every
// logging producer. A dedicated daemon writer drains the queue FIFO,
// preserving per-sink line order.
//
// overflow policy: console output is NOT audit storage, so the queue
// is bounded on purpose and a full queue evicts the OLDEST entry
// (drop-oldest) — every eviction is counted (consoleDrops) and
// throttled-reported through the stream-failure channel. There is no
// block-forever path: enqueue is a single non-blocking offer pair.
//
// the RUNTIME_RESILIENCE_CONSOLE_ASYNC_ENABLED toggle is resolved by
// LogOutputModule per dispatch (live-reloadable); when disabled the
// module bypasses this sink entirely and writes synchronously, which
// reproduces the pre-c-04 behavior for embedders relying on write
// ordering.
//
// teardown: implements LxTeardownInt (CORE_INFRA — logging infrastructure
// owned by core, stopped late) so the b-02 shutdown walk discovers and
// stops the writer; stop() is idempotent, enqueues a close marker with a
// bounded wait, joins the writer with a bounded timeout and counts any
// undrained tail as console drops
public class BoundedConsoleLogSinkModule implements LxLogSinkInt, LxTeardownInt, AutoCloseable {

    // VARIABLES
    static final int QUEUE_CAPACITY = 8192;
    private static final long STOP_JOIN_TIMEOUT_MILLIS = 5000L;

    private static final ConsoleEntry CLOSE_MARKER = new ConsoleEntry(null, false);

    private final ConsoleLogSinkModule delegate;
    private final LogSaturationMetrics metrics;
    private final LinkedBlockingQueue<ConsoleEntry> queue;
    private final Object CLOSE_LOCK;
    private final Object WRITER_START_LOCK;
    private volatile boolean closed;
    private volatile boolean writerStarted;
    private Thread writerThread;
    private final AtomicInteger WRITES_IN_FLIGHT;

    // CONSTRUCTORS
    public BoundedConsoleLogSinkModule(
        ConsoleLogSinkModule delegate
    ) {
        this(delegate, new LogSaturationMetrics());
    }

    public BoundedConsoleLogSinkModule(
        ConsoleLogSinkModule delegate,
        LogSaturationMetrics metrics
    ) {
        this(delegate, metrics, QUEUE_CAPACITY);
    }

    // capacity overload kept for tests that need a small queue to
    // exercise the overflow policy deterministically
    public BoundedConsoleLogSinkModule(
        ConsoleLogSinkModule delegate,
        LogSaturationMetrics metrics,
        int queueCapacity
    ) {
        this.delegate = delegate;
        this.metrics = metrics;
        this.queue = new LinkedBlockingQueue<>(Math.max(1, queueCapacity));
        this.CLOSE_LOCK = new Object();
        this.WRITER_START_LOCK = new Object();
        this.WRITES_IN_FLIGHT = new AtomicInteger(0);
        this.closed = false;
        this.writerStarted = false;
        // the daemon writer starts LAZILY on the first enqueue: with
        // RUNTIME_RESILIENCE_CONSOLE_ASYNC_ENABLED=false the sink is
        // bypassed entirely and no idle thread is parked on take()
    }

    // LxLogSinkInt — the console sink ignores status/category; the
    // 4-arg overload's default delegation lands here
    @Override
    public void print(
        String output,
        boolean errorStream
    ) {
        enqueue(output, errorStream);
    }

    // OTHER
    private void enqueue(
        String output,
        boolean errorStream
    ) {
        try {
            if (output == null)
                return;

            if (closed) {
                // post-close rejection is COUNTED, never silent — the
                // sink's own closed-path contract is a counted drop plus
                // a throttled report, not a quiet return
                this.metrics.incrementConsoleDrop();
                LogOutputModule.getInstance().reportThrottledStreamFailure(
                    "console-sink-closed",
                    "Bounded console log sink dropped a console line because the sink was already stopped.");
                return;
            }

            ensureWriterStarted();

            ConsoleEntry entry = new ConsoleEntry(output, errorStream);

            // drop-oldest overflow: console lines are diagnostic stream
            // content, never audit data — a stalled pipe evicts the
            // oldest queued line (counted) instead of blocking the
            // producer; enqueue itself never waits
            if (!queue.offer(entry)) {
                ConsoleEntry evicted = queue.poll();
                if (evicted != null && evicted != CLOSE_MARKER) {
                    this.metrics.incrementConsoleDrop();
                    LogOutputModule.getInstance().reportThrottledStreamFailure(
                        "console-sink-overflow",
                        "Bounded console log sink dropped the oldest queued console line to make room for new output.");
                }

                if (!queue.offer(entry)) {
                    // the queue refilled between poll and offer (or only
                    // the close marker remains): drop the incoming line,
                    // counted — never block
                    this.metrics.incrementConsoleDrop();
                    LogOutputModule.getInstance().reportThrottledStreamFailure(
                        "console-sink-overflow",
                        "Bounded console log sink dropped a console line because the queue stayed full.");
                }
            }
            else {
                this.metrics.incrementEnqueued();
            }

            // a producer that passed the closed check can land its entry
            // after the close marker; withdraw it when close already
            // flipped the flag
            if (closed && queue.remove(entry)) {
                this.metrics.incrementConsoleDrop();
                LogOutputModule.getInstance().reportThrottledStreamFailure(
                    "console-sink-close-race",
                    "Bounded console log sink dropped a console line that raced with close.");
            }
        }
        catch (Exception e) {
            LogOutputModule.getInstance().printStreamFailure("Bounded console log sink failed to queue the line: " + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    // lazy daemon start (c-04 review): the writer thread exists only
    // once the first line actually takes the async channel — a sink
    // that is constructed but never dispatched to (console-async
    // toggle off, or a custom-sink embedding) parks no thread
    private void ensureWriterStarted() {
        if (this.writerStarted)
            return;

        synchronized (this.WRITER_START_LOCK) {
            if (this.writerStarted || this.closed)
                return;

            this.writerStarted = true;
            startWriter();
        }
    }

    private void startWriter() {
        this.writerThread = new Thread(new Runnable() {
            @Override
            public void run() {
                drainQueue();
            }
        }, "console-log-writer");
        this.writerThread.setDaemon(true);
        this.writerThread.start();
    }

    private void drainQueue() {
        while (true) {
            try {
                ConsoleEntry entry = queue.take();

                if (entry == CLOSE_MARKER) {
                    drainRemainingEntries();
                    return;
                }

                writeEntry(entry);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                LogOutputModule.getInstance().printStreamFailure("Console log writer was interrupted while waiting for queued entries.");
                return;
            }
            catch (Throwable t) {
                // the writer must never die silently: report the failure
                // and keep draining so queued lines are not stranded
                LogOutputModule.getInstance().printStreamFailure("Console log writer failure: " + t.getClass().getSimpleName() + ": " + t.getMessage());
            }
        }
    }

    private void writeEntry(
        ConsoleEntry entry
    ) {
        this.WRITES_IN_FLIGHT.incrementAndGet();
        try {
            this.delegate.print(entry.getOutput(), entry.isErrorStream());
            this.metrics.incrementWritten();
        }
        catch (Throwable t) {
            // one bad write never kills the writer; console failures are
            // counted and reported through the dedicated reporter
            this.metrics.incrementConsoleSinkFailure();
            LogOutputModule.getInstance().printStreamFailure("Console sink failed while writing the log line: " + t.getClass().getSimpleName() + ": " + t.getMessage());
        }
        finally {
            this.WRITES_IN_FLIGHT.decrementAndGet();
        }
    }

    // test seam: bounded wait until every queued line has been written —
    // lets System.out/System.err-capturing tests quiesce the async
    // console channel before swapping streams. Without it a line
    // enqueued by an earlier test can flush into the capture window
    // (the delegate resolves System.out/err at write time)
    public boolean awaitDrained(
        long timeoutMillis
    ) {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis);

        while (System.nanoTime() < deadline) {
            if (this.queue.isEmpty() && this.WRITES_IN_FLIGHT.get() == 0)
                return true;

            try {
                Thread.sleep(5L);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }

        return this.queue.isEmpty() && this.WRITES_IN_FLIGHT.get() == 0;
    }

    private void drainRemainingEntries() {
        ConsoleEntry entry = queue.poll();
        while (entry != null) {
            if (entry != CLOSE_MARKER)
                writeEntry(entry);
            entry = queue.poll();
        }
    }

    // bounded close-marker placement: single non-blocking offers with
    // drop-oldest eviction of queued console lines (counted); each
    // iteration frees one slot so the loop always terminates — console
    // lines are diagnostic stream content, never audit data, so the
    // oldest entry is always a valid eviction candidate
    private void placeCloseMarker() {
        if (this.queue.offer(CLOSE_MARKER))
            return;

        // bounded WAIT first: an actively draining writer frees space
        // within the enqueue timeout, so queued lines are written
        // instead of evicted — eviction is the fallback for a genuinely
        // saturated queue, not the default
        try {
            if (this.queue.offer(CLOSE_MARKER, resolveEnqueueTimeoutMillis(), TimeUnit.MILLISECONDS))
                return;
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        int maxAttempts = Math.max(16, this.queue.size() + 64);
        for (int attempt = 0; attempt < maxAttempts; attempt++) {
            if (this.queue.offer(CLOSE_MARKER))
                return;

            ConsoleEntry evicted = this.queue.poll();
            if (evicted == null || evicted == CLOSE_MARKER) {
                if (evicted == CLOSE_MARKER)
                    this.queue.offer(CLOSE_MARKER);
                if (this.queue.offer(CLOSE_MARKER))
                    return;
                break;
            }

            this.metrics.incrementConsoleDrop();
            LogOutputModule.getInstance().reportThrottledStreamFailure(
                "console-sink-close-evict",
                "Bounded console log sink evicted a queued console line to place the close marker during shutdown.");
        }

        LogOutputModule.getInstance().printStreamFailure("Bounded console log sink could not place the close marker on a saturated queue; the writer may outlive the bounded join.");
    }

    // live knob resolution (same c-01 rule as the file sink): the marker
    // placement wait reuses RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS so
    // close() gives an actively draining writer the same bounded grace
    // period producers get; absent-module default reproduces 250 ms
    private long resolveEnqueueTimeoutMillis() {
        try {
            long timeout = ModuleManager.getRuntimeResilienceConfigurations().RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS;
            return timeout < 0L ? 0L : timeout;
        }
        catch (Exception e) {
            return 250L;
        }
    }

    // post-join residual sweep: stranded entries are counted in one
    // batch; the marker is re-offered only while the writer may still
    // be alive (expired join) so it can still reach it and exit
    private void sweepResidualEntries(
        boolean writerPossiblyAlive
    ) {
        int stranded = 0;
        boolean markerSeen = false;

        ConsoleEntry entry;
        while ((entry = this.queue.poll()) != null) {
            if (entry == CLOSE_MARKER) {
                markerSeen = true;
                continue;
            }
            stranded++;
        }

        if (markerSeen && writerPossiblyAlive)
            this.queue.offer(CLOSE_MARKER);

        if (stranded > 0) {
            this.metrics.addConsoleDrops(stranded);
            LogOutputModule.getInstance().reportThrottledStreamFailure(
                "console-sink-close-drop",
                "Bounded console log sink dropped " + stranded + " queued console lines that could not be written before stop completed.");
        }
    }

    // LxTeardownInt — CORE_INFRA: console logging is core infrastructure
    // and must outlive APP teardown; stopped late in the walk
    @Override
    public TeardownOwnership teardownOwnership() {
        return TeardownOwnership.CORE_INFRA;
    }

    @Override
    public ProcessingResult<Boolean> stop() {
        try {
            synchronized (CLOSE_LOCK) {
                if (closed)
                    return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Bounded console log sink is already stopped.", true);

                closed = true;

                // bounded marker placement (c-04 review): offer, then
                // evict oldest queued lines (counted) until the marker
                // fits — never block, never lose the marker silently
                placeCloseMarker();

                Thread thread = this.writerThread;
                if (thread != null)
                    thread.join(STOP_JOIN_TIMEOUT_MILLIS);

                boolean joinTimedOut = thread != null && thread.isAlive();

                // residual sweep: entries stranded behind the marker or
                // left by the expired join are COUNTED (batched console
                // drops); a still-queued marker is re-offered only while
                // the writer may still be alive so it can reach it and
                // exit — poll() is atomic with the writer's own take(),
                // so an entry is written OR counted, never both
                sweepResidualEntries(joinTimedOut);

                if (joinTimedOut)
                    LogOutputModule.getInstance().printStreamFailure("Bounded console log sink stop timed out while draining queued entries; the remaining tail was counted and dropped.");
            }

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Bounded console log sink was stopped.", true);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION, "Bounded console log sink stop was interrupted.", e);
        }
        catch (Exception e) {
            return ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION, "Exception while stopping the bounded console log sink.", e);
        }
    }

    @Override
    public void close() {
        stop();
    }

    // INNER CLASSES
    private static final class ConsoleEntry {

        private final String output;
        private final boolean errorStream;

        public ConsoleEntry(
            String output,
            boolean errorStream
        ) {
            this.output = output;
            this.errorStream = errorStream;
        }

        public String getOutput() { return this.output; }
        public boolean isErrorStream() { return this.errorStream; }
    }
}
