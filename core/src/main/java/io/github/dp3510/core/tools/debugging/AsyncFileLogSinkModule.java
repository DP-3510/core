package io.github.dp3510.core.tools.debugging;
// java
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;
// mvn
// own
import io.github.dp3510.core.interfaces.logging.LxLogSinkInt;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// ordered asynchronous wrapper around FileLogSinkModule: print() only enqueues
// onto a bounded queue, so the blocking file I/O no longer runs inside
// LogOutputModule's OUTPUT_LOCK; a dedicated daemon writer thread drains the
// queue FIFO, which keeps the per-sink line order identical to the enqueue
// order.
//
// declared per-category overflow policy (audit M3): the queue is bounded on
// purpose so a stalled disk can never grow memory without limit, and the
// enqueue path never blocks while the caller holds OUTPUT_LOCK —
//   CORE-category events (management/security audit) keep block-forever
//   backpressure via queue.put: an audit line is never silently dropped;
//   ROUTINE and uncategorized lines use offer + evict-oldest-routine: when
//   the queue is full the oldest non-CORE entry is dropped (reported via
//   printStreamFailure) so routine chatter can never stall every
//   console/log producer behind a dead disk; only when the entire backlog
//   is CORE audit traffic does a routine producer fall back to blocking,
//   because no routine eviction can free space without losing audit data
public class AsyncFileLogSinkModule implements LxLogSinkInt, AutoCloseable {

    // VARIABLES
    static final int QUEUE_CAPACITY = 8192;

    private static final PendingLogEntry CLOSE_MARKER = new PendingLogEntry(null, false, null, null);

    private final FileLogSinkModule delegate;
    private final LinkedBlockingQueue<PendingLogEntry> queue;
    private final Object CLOSE_LOCK;
    private volatile boolean closed;
    private volatile boolean delegateClosed;
    private final AtomicBoolean delegateCloseDropReported;
    private Thread writerThread;

    // CONSTRUCTORS
    public AsyncFileLogSinkModule(
        FileLogSinkModule delegate
    ) {
        this(delegate, QUEUE_CAPACITY);
    }

    // capacity overload kept for tests and embedded consumers that need a
    // smaller queue to exercise the overflow policy deterministically
    public AsyncFileLogSinkModule(
        FileLogSinkModule delegate,
        int queueCapacity
    ) {
        this.delegate = delegate;
        this.queue = new LinkedBlockingQueue<>(Math.max(1, queueCapacity));
        this.CLOSE_LOCK = new Object();
        this.closed = false;
        this.delegateClosed = false;
        this.delegateCloseDropReported = new AtomicBoolean(false);

        startWriter();
    }

    // OTHER
    public void setModule(
        FileLoggingModule module
    ) {
        delegate.setModule(module);
    }

    @Override
    public void print(
        String output,
        boolean errorStream
    ) {
        enqueue(output, errorStream, null, null);
    }

    @Override
    public void print(
        String output,
        boolean errorStream,
        LogStatus logStatus
    ) {
        enqueue(output, errorStream, logStatus, null);
    }

    @Override
    public void print(
        String output,
        boolean errorStream,
        LogStatus logStatus,
        LogEventCategory category
    ) {
        enqueue(output, errorStream, logStatus, category);
    }

    private void enqueue(
        String output,
        boolean errorStream,
        LogStatus logStatus,
        LogEventCategory category
    ) {
        try {
            if (closed)
                return;

            PendingLogEntry entry = new PendingLogEntry(output, errorStream, logStatus, category);

            // per-category overflow policy (audit M3): CORE audit events
            // block until space frees — they are never dropped; every
            // other category offers first and evicts the oldest queued
            // entry on overflow, reporting the drop, so routine output can
            // never stall the producer (or OUTPUT_LOCK) behind a stalled
            // disk. the block for CORE still happens under OUTPUT_LOCK by
            // design — audit backpressure is the declared policy
            if (category == LogEventCategory.CORE) {
                queue.put(entry);
            }
            else if (!queue.offer(entry)) {
                // routine overflow: evict the OLDEST non-CORE entry so an
                // audit line is never dropped to make room for chatter;
                // the scan is bounded by the queue capacity and runs only
                // on the already-full path. CLOSE_MARKER must never be a
                // candidate: it carries category=null which would qualify
                // as non-CORE, and evicting it strands the writer in
                // queue.take() forever, hanging close() on thread.join()
                PendingLogEntry dropCandidate = null;
                for (PendingLogEntry queuedEntry : queue) {
                    if (queuedEntry != CLOSE_MARKER && queuedEntry.getCategory() != LogEventCategory.CORE) {
                        dropCandidate = queuedEntry;
                        break;
                    }
                }

                if (dropCandidate != null && queue.remove(dropCandidate)) {
                    LogOutputModule.getInstance().printStreamFailure("Async file log sink dropped the oldest queued routine log line to make room for new routine output.");

                    if (!queue.offer(entry))
                        LogOutputModule.getInstance().printStreamFailure("Async file log sink failed to enqueue the routine log line after dropping the oldest entry.");
                }
                else {
                    // the whole backlog is CORE audit traffic: no routine
                    // entry can be evicted without losing audit data, so
                    // the routine producer falls back to the same
                    // block-for-space policy audit events use
                    queue.put(entry);
                }
            }

            // a producer that passed the closed check can land its entry after
            // the close marker while blocked on a full queue; withdraw it when
            // close already flipped the flag. the remove is a no-op when the
            // writer already took the entry, in which case it is written
            if (closed && queue.remove(entry))
                LogOutputModule.getInstance().printStreamFailure("Async file log sink dropped a log line that raced with close.");
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            LogOutputModule.getInstance().printStreamFailure("Async file log sink was interrupted while queueing the log line.");
        }
        catch (Exception e) {
            LogOutputModule.getInstance().printStreamFailure("Async file log sink failed to queue the log line: " + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    private void startWriter() {
        writerThread = new Thread(new Runnable() {
            @Override
            public void run() {
                drainQueue();
            }
        }, "file-log-writer");
        writerThread.setDaemon(true);
        writerThread.start();
    }

    private void drainQueue() {
        while (true) {
            try {
                PendingLogEntry entry = queue.take();

                if (entry == CLOSE_MARKER) {
                    drainRemainingEntries();
                    return;
                }

                writeEntry(entry);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                LogOutputModule.getInstance().printStreamFailure("File log writer was interrupted while waiting for queued entries.");
                drainAfterInterrupt();
                // the drain may have consumed the interrupt status again
                Thread.currentThread().interrupt();
                return;
            }
            catch (Throwable t) {
                // the writer must never die silently: report the failure and
                // keep draining so queued lines are not stranded
                LogOutputModule.getInstance().printStreamFailure("File log writer failure: " + t.getClass().getSimpleName() + ": " + t.getMessage());
            }
        }
    }

    private void writeEntry(
        PendingLogEntry entry
    ) {
        // an interrupted close() closes the delegate while the writer may still
        // be draining (drainAfterInterrupt); once the delegate is closed no
        // queued entry can be written anymore, so the writer drops the tail
        // here instead of racing delegate.print against delegate.close()
        if (delegateClosed) {
            if (delegateCloseDropReported.compareAndSet(false, true))
                LogOutputModule.getInstance().printStreamFailure("Async file log sink dropped queued log lines because the delegate was closed while the writer was still draining.");

            return;
        }

        try {
            delegate.print(entry.getOutput(), entry.isErrorStream(), entry.getLogStatus(), entry.getCategory());
        }
        catch (Throwable t) {
            // the delegate reports its own I/O failures internally; this catch
            // covers delegates that throw, so one bad entry never kills the writer
            LogOutputModule.getInstance().printStreamFailure("File log sink failed while writing the log line: " + t.getClass().getSimpleName() + ": " + t.getMessage());
        }
    }

    private void drainRemainingEntries() {
        // entries that raced past the close marker while it was being enqueued
        // are still written before the writer exits
        PendingLogEntry entry = queue.poll();
        while (entry != null) {
            writeEntry(entry);
            entry = queue.poll();
        }
    }

    private void drainAfterInterrupt() {
        // an interrupted writer keeps draining instead of abandoning the queue;
        // it exits once the close marker is seen or close finished with an
        // empty queue, so entries still racing with close stay covered by the
        // post-put closed re-check in enqueue()
        while (true) {
            PendingLogEntry entry = queue.poll();

            if (entry == null) {
                if (closed)
                    return;

                try {
                    Thread.sleep(10);
                }
                catch (InterruptedException e) {
                    // keep draining; the interrupt status is restored by the caller
                }

                continue;
            }

            if (entry == CLOSE_MARKER) {
                drainRemainingEntries();
                return;
            }

            writeEntry(entry);
        }
    }

    @Override
    public void close() {
        try {
            // the whole close runs under CLOSE_LOCK: a racing second close()
            // waits here until the marker is queued and the writer joined, so
            // every caller returns only after the sink is drained
            synchronized (CLOSE_LOCK) {
                if (closed)
                    return;

                closed = true;

                // the marker lands behind every entry accepted before close; the
                // writer drains it and everything still queued, then exits
                queue.put(CLOSE_MARKER);

                Thread thread = writerThread;
                if (thread != null)
                    thread.join();
            }
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            // summary report before the delegate close in finally: the writer may
            // still be draining, so the queued tail is not guaranteed to be written
            LogOutputModule.getInstance().printStreamFailure("Async file log sink close was interrupted while draining queued entries; the queue may not be fully drained and the remaining tail can be lost.");
        }
        catch (Exception e) {
            LogOutputModule.getInstance().printStreamFailure("Async file log sink close failed: " + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
        finally {
            closeDelegate();
        }
    }

    private void closeDelegate() {
        synchronized (CLOSE_LOCK) {
            if (delegateClosed)
                return;

            delegateClosed = true;

            try {
                delegate.close();
            }
            catch (Exception e) {
                LogOutputModule.getInstance().printStreamFailure("Async file log sink failed to close the delegate: " + e.getClass().getSimpleName() + ": " + e.getMessage());
            }
        }
    }

    // INNER CLASSES
    private static class PendingLogEntry {

        // VARIABLES
        private final String output;
        private final boolean errorStream;
        private final LogStatus logStatus;
        private final LogEventCategory category;

        // CONSTRUCTORS
        public PendingLogEntry(
            String output,
            boolean errorStream,
            LogStatus logStatus,
            LogEventCategory category
        ) {
            this.output = output;
            this.errorStream = errorStream;
            this.logStatus = logStatus;
            this.category = category;
        }

        // GETTERS & SETTERS
        public String getOutput() { return this.output; }
        public boolean isErrorStream() { return this.errorStream; }
        public LogStatus getLogStatus() { return this.logStatus; }
        public LogEventCategory getCategory() { return this.category; }
    }
}
