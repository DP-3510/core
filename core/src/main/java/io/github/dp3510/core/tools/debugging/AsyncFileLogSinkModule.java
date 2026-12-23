package io.github.dp3510.core.tools.debugging;
// java
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.lifecycle.LxTeardownInt;
import io.github.dp3510.core.interfaces.lifecycle.TeardownOwnership;
import io.github.dp3510.core.interfaces.logging.LogEnqueueOutcome;
import io.github.dp3510.core.interfaces.logging.LogOverflowPolicyResolverInt;
import io.github.dp3510.core.interfaces.logging.LogQueueEntryInt;
import io.github.dp3510.core.interfaces.logging.LxLogOverflowPolicyInt;
import io.github.dp3510.core.interfaces.logging.LxLogSinkInt;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.modules.RuntimeResilienceConfigurationsModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// ordered asynchronous wrapper around FileLogSinkModule: print() only enqueues
// onto a bounded queue, so the blocking file I/O no longer runs inside
// LogOutputModule's OUTPUT_LOCK; a dedicated daemon writer thread drains the
// queue FIFO, which keeps the per-sink line order identical to the enqueue
// order.
//
// declared per-category overflow policy (lifecycle-hardening c-04 —
// replaces the audit-M3 binary policy): the queue is bounded on purpose so
// a stalled disk can never grow memory without limit, and the enqueue path
// NEVER blocks unboundedly while the caller holds OUTPUT_LOCK — every
// enqueue is a bounded-time offer resolved through the polymorphic
// LxLogOverflowPolicyInt contract (LogOverflowPolicies defaults):
//   CORE-category events (management/security audit) get a bounded wait of
//   RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS (default 250 ms, live-read),
//   then a COUNTED drop — the former block-forever queue.put under
//   OUTPUT_LOCK was the removed deadlock/stall defect; audit loss is now
//   bounded and counted, and printStreamFailure's dedicated reporter
//   remains the guaranteed channel for true emergencies (approved
//   BC/behavior change: CORE lines CAN be dropped under sustained sink
//   stall, every drop counted and throttled-reported);
//   ROUTINE and uncategorized lines use evict-oldest-then-bounded-offer:
//   when the queue is full the oldest non-CORE, non-control entry is
//   dropped (counted), then a bounded offer decides the incoming line;
//   the all-CORE-backlog queue.put fallback is REMOVED — a routine
//   producer can never stall behind audit traffic anymore.
// every drop/defer increments the shared LogSaturationMetrics counters
// (visible via CoreRuntimeStatus and $ res-stats); drop reports go through
// the throttled stream-failure channel, never per-drop
//
// teardown: implements LxTeardownInt (CORE_INFRA — logging infrastructure
// owned by core, stopped late in the shutdown walk); stop() performs the
// same drain-and-close as close() but with a bounded writer join
public class AsyncFileLogSinkModule implements LxLogSinkInt, LxTeardownInt, AutoCloseable {

    // VARIABLES
    static final int QUEUE_CAPACITY = 8192;
    private static final long STOP_JOIN_TIMEOUT_MILLIS = 10000L;

    private static final PendingLogEntry CLOSE_MARKER = new PendingLogEntry(null, false, null, null, true);

    private final FileLogSinkModule delegate;
    private final LinkedBlockingQueue<PendingLogEntry> queue;
    private final LogSaturationMetrics metrics;
    private final LogOverflowPolicyResolverInt policyResolver;
    private final Object CLOSE_LOCK;
    private volatile boolean closed;
    private volatile boolean delegateClosed;
    private final AtomicBoolean delegateCloseDropReported;
    private Thread writerThread;

    // CONSTRUCTORS
    public AsyncFileLogSinkModule(
        FileLogSinkModule delegate
    ) {
        // default capacity resolves the live
        // RUNTIME_RESILIENCE_LOG_QUEUE_CAPACITY knob at construction —
        // the sink is built by FileLoggingControllerModule.start(), which
        // runs after the configurations module is available; the
        // absent-module default reproduces QUEUE_CAPACITY exactly
        this(delegate, resolveConfiguredQueueCapacity());
    }

    // capacity overload kept for tests and embedded consumers that need a
    // smaller queue to exercise the overflow policy deterministically
    public AsyncFileLogSinkModule(
        FileLogSinkModule delegate,
        int queueCapacity
    ) {
        this(delegate, queueCapacity, LogOutputModule.getInstance().getLogSaturationMetrics(), LogOverflowPolicies.DEFAULT_RESOLVER);
    }

    // full overload: explicit metrics (isolated counters for tests) and
    // policy resolver (L1/L2 substitute their own overflow mapping)
    public AsyncFileLogSinkModule(
        FileLogSinkModule delegate,
        int queueCapacity,
        LogSaturationMetrics metrics,
        LogOverflowPolicyResolverInt policyResolver
    ) {
        this.delegate = delegate;
        this.queue = new LinkedBlockingQueue<>(Math.max(1, queueCapacity));
        this.metrics = metrics == null ? new LogSaturationMetrics() : metrics;
        this.policyResolver = policyResolver == null ? LogOverflowPolicies.DEFAULT_RESOLVER : policyResolver;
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
            if (closed) {
                // post-close rejection is COUNTED, never silent: shutdown
                // keeps logging through the remaining steps, and every
                // line that can no longer reach the file must show up in
                // the saturation counters (throttled report per kind)
                recordPostCloseDrop(category);
                return;
            }

            PendingLogEntry entry = new PendingLogEntry(output, errorStream, logStatus, category, false);

            // per-category overflow policy (c-04): every enqueue is a
            // BOUNDED-TIME offer resolved through the polymorphic
            // LxLogOverflowPolicyInt contract — CORE gets the configured
            // bounded wait then a counted drop, ROUTINE/uncategorized get
            // evict-oldest-then-bounded-offer; the removed queue.put
            // paths were the OUTPUT_LOCK stall defect. timeout and
            // policies are live-read per enqueue
            LxLogOverflowPolicyInt policy = this.policyResolver.resolvePolicy(category);
            LogEnqueueOutcome outcome = policy.tryEnqueue(this.queue, entry, resolveEnqueueTimeoutMillis());

            switch (outcome) {
                case ENQUEUED:
                    this.metrics.incrementEnqueued();
                    break;
                case DROPPED_EVICTED:
                    this.metrics.incrementEnqueued();
                    this.metrics.incrementDroppedRoutineEvicted();
                    LogOutputModule.getInstance().reportThrottledStreamFailure(
                        "async-file-sink-evict",
                        "Async file log sink evicted the oldest queued routine log line to make room for new output.");
                    break;
                case DROPPED_POLICY:
                case FAILED:
                default:
                    recordPolicyDrop(category, outcome);
                    break;
            }

            // a producer that passed the closed check can land its entry after
            // the close marker while waiting on a full queue; withdraw it when
            // close already flipped the flag. the remove is a no-op when the
            // writer already took the entry, in which case it is written
            if (closed && queue.remove(entry)) {
                // attribute by category — a CORE line withdrawn after
                // close is audit loss, not routine saturation
                recordCategoryDrop(category, "async-file-sink-close-race",
                    "Async file log sink dropped a log line that raced with close.");
            }
        }
        catch (Exception e) {
            LogOutputModule.getInstance().printStreamFailure("Async file log sink failed to queue the log line: " + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    // counted drop attribution: CORE drops count as audit-loss
    // (droppedCoreTimeout), everything else as routine saturation; the
    // human-readable report is THROTTLED per kind — counters carry the
    // truth, printStreamFailure stays the only failure channel
    private void recordPolicyDrop(
        LogEventCategory category,
        LogEnqueueOutcome outcome
    ) {
        if (category == LogEventCategory.CORE) {
            this.metrics.incrementDroppedCoreTimeout();
            LogOutputModule.getInstance().reportThrottledStreamFailure(
                "async-file-sink-core-drop",
                "Async file log sink dropped a CORE audit log line: the bounded queue stayed full for the configured enqueue timeout.");
        }
        else {
            this.metrics.incrementDroppedRoutineTimeout();
            LogOutputModule.getInstance().reportThrottledStreamFailure(
                "async-file-sink-routine-drop",
                "Async file log sink dropped a routine log line: the bounded queue stayed full for the configured enqueue timeout.");
        }
    }

    // shared per-category drop accounting for the close-path losses
    // (post-close rejection, close-race withdrawal, residual sweep,
    // marker-placement eviction): CORE counts as audit loss, everything
    // else as routine saturation — same counters as the enqueue policy
    private void recordCategoryDrop(
        LogEventCategory category,
        String reportKind,
        String reportMessage
    ) {
        if (category == LogEventCategory.CORE)
            this.metrics.incrementDroppedCoreTimeout();
        else
            this.metrics.incrementDroppedRoutineTimeout();

        LogOutputModule.getInstance().reportThrottledStreamFailure(reportKind, reportMessage);
    }

    private void recordPostCloseDrop(
        LogEventCategory category
    ) {
        recordCategoryDrop(category, "async-file-sink-closed",
            "Async file log sink dropped a log line because the sink was already closed.");
    }

    // evictions performed to place the close marker are counted as
    // routine evictions for non-CORE entries and audit loss for CORE —
    // the marker itself is never counted (it is control state, not data)
    private void recordClosePathEviction(
        PendingLogEntry evicted
    ) {
        if (evicted == null || evicted.isControlEntry())
            return;

        if (evicted.getCategory() == LogEventCategory.CORE)
            this.metrics.incrementDroppedCoreTimeout();
        else
            this.metrics.incrementDroppedRoutineEvicted();

        LogOutputModule.getInstance().reportThrottledStreamFailure(
            "async-file-sink-close-evict",
            "Async file log sink evicted a queued log line to place the close marker during shutdown.");
    }

    // live knob resolution (c-01 rule): read per enqueue so a
    // configurations-module replacement reloads the timeout without a
    // sink restart; absent-module defaults reproduce 250 ms exactly
    private long resolveEnqueueTimeoutMillis() {
        try {
            long timeout = ModuleManager.getRuntimeResilienceConfigurations().RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS;
            return timeout < 0L ? 0L : timeout;
        }
        catch (Exception e) {
            return 250L;
        }
    }

    // construction-time capacity resolution: the sink is built by
    // FileLoggingControllerModule.start() after the configurations
    // module is available; absent-module defaults reproduce
    // QUEUE_CAPACITY exactly. capacity itself cannot change live (the
    // queue is allocated once) — documented non-live knob
    private static int resolveConfiguredQueueCapacity() {
        try {
            int capacity = ModuleManager.getRuntimeResilienceConfigurations().RUNTIME_RESILIENCE_LOG_QUEUE_CAPACITY;
            return capacity < 1 ? QUEUE_CAPACITY : capacity;
        }
        catch (Exception e) {
            return QUEUE_CAPACITY;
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
            this.metrics.incrementWritten();
        }
        catch (Throwable t) {
            // the delegate reports its own I/O failures internally; this catch
            // covers delegates that throw, so one bad entry never kills the writer
            LogOutputModule.getInstance().printStreamFailure("File log sink failed while writing the log line: " + t.getClass().getSimpleName() + ": " + t.getMessage());
        }
    }

    private void drainRemainingEntries() {
        // entries that raced past the close marker while it was being enqueued
        // are still written before the writer exits; control entries (a
        // re-placed marker after a bounded-join timeout) are never data
        PendingLogEntry entry = queue.poll();
        while (entry != null) {
            if (!entry.isControlEntry())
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
        closeInternal(0L);
    }

    // bounded variant for the teardown walk: identical drain-and-close
    // semantics but the writer join is capped so stop() can never block
    // indefinitely (LxStoppableInt contract)
    private void closeInternal(
        long joinTimeoutMillis
    ) {
        boolean joinTimedOut = false;
        try {
            // the whole close runs under CLOSE_LOCK: a racing second close()
            // waits here until the marker is queued and the writer joined, so
            // every caller returns only after the sink is drained
            synchronized (CLOSE_LOCK) {
                if (closed)
                    return;

                closed = true;

                // the marker lands behind every entry accepted before close; the
                // writer drains it and everything still queued, then exits.
                // placement is BOUNDED (c-04 review): the former queue.put could
                // park close() forever behind a wedged writer on a full queue —
                // the marker is now placed by offer + counted eviction of queued
                // entries (non-CORE/non-control first, audit lines last), which
                // always terminates because every iteration removes one entry
                placeCloseMarker();

                Thread thread = writerThread;
                if (thread != null) {
                    if (joinTimeoutMillis > 0L) {
                        thread.join(joinTimeoutMillis);
                        joinTimedOut = thread.isAlive();
                    }
                    else {
                        thread.join();
                    }
                }
            }

            // residual sweep: entries that raced past the close marker (or
            // were left behind when the bounded join expired) can never be
            // written now — every one is COUNTED by category, never silent.
            // the close marker itself is preserved for a still-live writer
            sweepResidualEntries();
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

        if (joinTimedOut)
            LogOutputModule.getInstance().printStreamFailure("Async file log sink bounded stop timed out while draining queued entries; the remaining tail may be lost.");
    }

    // bounded close-marker placement (c-04 review): replaces the former
    // unbounded queue.put that could park close()/stop() forever behind a
    // wedged writer on a saturated queue. offer first; on a full queue
    // evict queued entries — non-control non-CORE first (audit lines are
    // preserved until nothing else remains), then CORE as the last
    // resort — every eviction counted. each iteration removes exactly one
    // entry, so the loop always terminates once the queue has room; the
    // attempt bound only guards a producer flood racing the close
    private void placeCloseMarker() {
        if (this.queue.offer(CLOSE_MARKER))
            return;

        // bounded WAIT first: an actively draining writer frees space
        // within the enqueue timeout, so queued lines are written
        // instead of evicted — eviction is the fallback for a genuinely
        // saturated/wedged queue, not the default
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

            PendingLogEntry evicted = pollEvictableForCloseMarker(true);
            if (evicted == null)
                evicted = pollEvictableForCloseMarker(false);

            if (evicted == null) {
                // scans found nothing removable (concurrent drain raced
                // us): take the head outright when it is real data
                PendingLogEntry head = this.queue.poll();
                if (head == CLOSE_MARKER) {
                    // a marker is somehow already queued — restore it and
                    // we are done
                    this.queue.offer(CLOSE_MARKER);
                    return;
                }
                if (head == null) {
                    // queue drained empty under us — the next offer fits
                    if (this.queue.offer(CLOSE_MARKER))
                        return;
                    break;
                }
                evicted = head;
            }

            recordClosePathEviction(evicted);
        }

        // unreachable under normal operation (every iteration frees a
        // slot); under a sustained producer flood the marker may not fit —
        // report it: the residual sweep still counts the tail and the
        // writer exits through the drained/interrupt path
        LogOutputModule.getInstance().printStreamFailure("Async file log sink could not place the close marker on a saturated queue; the writer may outlive the bounded join.");
    }

    // scans the queue for the oldest evictable entry; nonCoreOnly=true
    // skips CORE audit lines so they are only evicted when nothing else
    // remains. control entries (the close marker) are never candidates
    private PendingLogEntry pollEvictableForCloseMarker(
        boolean nonCoreOnly
    ) {
        for (PendingLogEntry queued : this.queue) {
            if (queued == CLOSE_MARKER || queued.isControlEntry())
                continue;
            if (nonCoreOnly && queued.getCategory() == LogEventCategory.CORE)
                continue;
            if (this.queue.remove(queued))
                return queued;
        }

        return null;
    }

    // post-join residual sweep: entries that landed behind the close
    // marker or were left when the bounded join expired can never be
    // written — poll() is atomic with the writer's own take/poll, so an
    // entry is either written by the writer OR counted here, never both.
    // a still-queued close marker is re-offered so a live writer (bounded
    // join expired) can still reach it and exit
    private void sweepResidualEntries() {
        boolean markerSeen = false;
        while (true) {
            PendingLogEntry entry = this.queue.poll();
            if (entry == null)
                break;

            if (entry == CLOSE_MARKER) {
                markerSeen = true;
                continue;
            }
            if (entry.isControlEntry())
                continue;

            recordClosePathEviction(entry);
        }

        if (markerSeen)
            this.queue.offer(CLOSE_MARKER);
    }

    // LxTeardownInt — CORE_INFRA: file logging is core infrastructure
    // owned by core; stopped late in the shutdown walk so logging
    // survives as long as possible
    @Override
    public TeardownOwnership teardownOwnership() {
        return TeardownOwnership.CORE_INFRA;
    }

    @Override
    public ProcessingResult<Boolean> stop() {
        try {
            closeInternal(STOP_JOIN_TIMEOUT_MILLIS);
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Async file log sink was stopped.", true);
        }
        catch (Exception e) {
            return ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION, "Exception while stopping the async file log sink.", e);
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
    private static class PendingLogEntry implements LogQueueEntryInt {

        // VARIABLES
        private final String output;
        private final boolean errorStream;
        private final LogStatus logStatus;
        private final LogEventCategory category;
        private final boolean controlEntry;

        // CONSTRUCTORS
        public PendingLogEntry(
            String output,
            boolean errorStream,
            LogStatus logStatus,
            LogEventCategory category,
            boolean controlEntry
        ) {
            this.output = output;
            this.errorStream = errorStream;
            this.logStatus = logStatus;
            this.category = category;
            this.controlEntry = controlEntry;
        }

        // GETTERS & SETTERS
        public String getOutput() { return this.output; }
        public boolean isErrorStream() { return this.errorStream; }
        public LogStatus getLogStatus() { return this.logStatus; }
        public LogEventCategory getCategory() { return this.category; }

        // LogQueueEntryInt — the close marker is never an eviction
        // candidate: evicting it would strand the writer in take()
        @Override
        public boolean isControlEntry() { return this.controlEntry; }
    }
}
