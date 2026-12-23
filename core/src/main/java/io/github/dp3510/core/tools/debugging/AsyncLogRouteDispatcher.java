package io.github.dp3510.core.tools.debugging;
// java
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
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
import io.github.dp3510.core.modules.RuntimeResilienceConfigurationsModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// shared-writer asynchronous dispatcher for user-registered log
// routes (lifecycle-hardening c-04, plan/lifecycle-hardening
// sections/c-04-log-lock-discipline.md §4 — the PINNED design):
//   - ONE daemon writer thread serves ALL routes; each route owns a
//     bounded sub-queue drained round-robin, preserving per-sink FIFO.
//     Resident bound: O(MAX_LOG_ROUTES × per-route capacity) entries +
//     O(1) writer + O(MAX_LOG_ROUTES) queue objects — declared, never
//     O(unbounded routes).
//   - registerRoute rejects registrations beyond
//     RUNTIME_RESILIENCE_LOG_MAX_ROUTES (default 32, live-read) with a
//     counted rejection (routeSinkFailures + throttled report).
//   - dispatchAll runs OUTSIDE OUTPUT_LOCK: when
//     RUNTIME_RESILIENCE_LOG_ROUTE_ASYNC_ENABLED (default true) each
//     route entry is enqueued through the per-category
//     LxLogOverflowPolicyInt (bounded-time offer; ROUTINE semantics =
//     evict-oldest + counted drop); when disabled it falls back to the
//     legacy synchronous sink.print for BC/debug — still off-lock.
//   - unregisterRoute/re-register retire the RouteRecord FIRST (the
//     shared writer skips retired records), then drain the sub-queue
//     with a bounded wait so residency actually shrinks; leftovers are
//     counted (routeSinkTimeboxedDrops). A per-record writeLock
//     serializes poll+writeEntry between the writer and the bounded
//     drain so two consumers of a stale snapshot can never reorder
//     the per-sink FIFO (jcstress c-04 outcome-3); entries enqueued
//     onto a retired route are counted-dropped, never stranded.
//   - sink.print exceptions divert to printStreamFailure (the only
//     failure channel allowed from lock-adjacent paths) and are
//     counted (routeSinkFailures); one bad route never loses the line
//     in the remaining routes.
//
// ordering contract (BC note): built-in console/file dispatch stays
// serialized under OUTPUT_LOCK; additional route sinks are explicitly
// UNORDERED relative to console — documented on LxLogSinkInt.
//
// lock discipline: ROUTES_LOCK guards only the route table snapshot;
// WRITER_MONITOR only sleeps/wakes the writer; sink.print is invoked
// by the writer with NO application lock held — no lock-order cycle
// is possible (OUTPUT_LOCK -> ROUTES_LOCK remains the only documented
// order and the dispatcher never takes OUTPUT_LOCK)
//
// teardown: implements LxTeardownInt (CORE_INFRA — logging
// infrastructure owned by core, stopped late so logging survives as
// long as possible); stop() is idempotent, wakes the writer with a
// bounded join and counts-or-drains every remaining queued entry
public class AsyncLogRouteDispatcher implements LxTeardownInt, AutoCloseable {

    // VARIABLES
    private static final long STOP_JOIN_TIMEOUT_MILLIS = 5000L;
    private static final long UNREGISTER_DRAIN_TIMEOUT_MILLIS = 2000L;
    private static final long WRITER_IDLE_WAIT_MILLIS = 500L;

    private final LogOutputModule logOutput;
    private final Object ROUTES_LOCK;
    private final Object WRITER_MONITOR;
    private final Object WRITER_START_LOCK;
    private final Object STOP_LOCK;
    private final LinkedHashMap<String, RouteRecord> routes;
    private final LogOverflowPolicyResolverInt policyResolver;
    private LogSaturationMetrics injectedMetrics;
    private volatile boolean closed;
    private volatile boolean writerStarted;
    private Thread writerThread;

    // CONSTRUCTORS
    public AsyncLogRouteDispatcher(
        LogOutputModule logOutput
    ) {
        this(logOutput, null, LogOverflowPolicies.DEFAULT_RESOLVER);
    }

    // metrics/resolver overloads kept for tests and embedders that need
    // an isolated counter set or a custom overflow policy mapping
    public AsyncLogRouteDispatcher(
        LogOutputModule logOutput,
        LogSaturationMetrics metrics,
        LogOverflowPolicyResolverInt policyResolver
    ) {
        this.logOutput = logOutput;
        this.injectedMetrics = metrics;
        this.policyResolver = policyResolver == null ? LogOverflowPolicies.DEFAULT_RESOLVER : policyResolver;
        this.ROUTES_LOCK = new Object();
        this.WRITER_MONITOR = new Object();
        this.WRITER_START_LOCK = new Object();
        this.STOP_LOCK = new Object();
        this.routes = new LinkedHashMap<>();
        this.closed = false;
        this.writerStarted = false;
        this.writerThread = null;
    }

    // ROUTE TABLE (called by LogEventRouterModule)
    public ProcessingResult<Boolean> registerRoute(
        String routeKey,
        LxLogSinkInt sink
    ) {
        try {
            if (routeKey == null || routeKey.isEmpty())
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Variable [routeKey] is null or empty.");

            if (sink == null)
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Variable [sink] is null.");

            RouteRecord replaced = null;
            boolean rejected = false;

            synchronized (ROUTES_LOCK) {
                if (closed)
                    return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "The log route dispatcher is stopped.");

                RouteRecord existing = routes.get(routeKey);
                if (existing == null && routes.size() >= resolveMaxRoutes()) {
                    // hard residency bound (C-10): per-route queues are
                    // O(MAX_LOG_ROUTES × capacity); excess registrations
                    // are rejected COUNTED, never silently queued
                    rejected = true;
                }
                else {
                    replaced = existing;
                    if (replaced != null) {
                        // retire under ROUTES_LOCK: the shared writer
                        // skips retired records and dispatchAsync counts
                        // late enqueues as drops, so the bounded drain
                        // below becomes the queue's single consumer
                        replaced.retired = true;
                    }
                    routes.put(routeKey, new RouteRecord(routeKey, sink));
                }
            }

            if (rejected) {
                metrics().incrementRouteSinkFailure();
                logOutput.reportThrottledStreamFailure(
                    "log-route-max-routes",
                    "Log route registration was rejected: the max routes cap [" + resolveMaxRoutes() + "] is reached.");

                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR,
                    "Cannot register the log route [" + routeKey + "]: the max routes cap is reached.");
            }

            startWriter();

            // a replaced route's retired queue is drained (bounded) so
            // residency shrinks and in-flight lines still reach the OLD
            // sink — never silently dropped while space remains
            if (replaced != null)
                drainRecordBounded(replaced, UNREGISTER_DRAIN_TIMEOUT_MILLIS);

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Log route [" + routeKey + "] was registered.", true);
        }
        catch (Exception e) {
            return ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION, "Exception while registering the log route [" + routeKey + "].", e);
        }
    }

    public ProcessingResult<Boolean> unregisterRoute(
        String routeKey
    ) {
        try {
            if (routeKey == null || routeKey.isEmpty())
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Variable [routeKey] is null or empty.");

            RouteRecord retired;
            synchronized (ROUTES_LOCK) {
                retired = routes.remove(routeKey);
                if (retired != null)
                    // retire under ROUTES_LOCK before the table mutation
                    // is visible to later snapshots: the shared writer
                    // skips retired records and dispatchAsync counts
                    // late enqueues as drops
                    retired.retired = true;
            }

            // drain-and-stop: the retired sub-queue is flushed to its
            // sink within a bounded wait; leftovers are counted drops so
            // residency actually shrinks (spec §4)
            if (retired != null)
                drainRecordBounded(retired, UNREGISTER_DRAIN_TIMEOUT_MILLIS);

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Log route [" + routeKey + "] was unregistered.", true);
        }
        catch (Exception e) {
            return ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION, "Exception while unregistering the log route [" + routeKey + "].", e);
        }
    }

    // called by LogEventRouterModule.route AFTER OUTPUT_LOCK is
    // released: built-in console/file dispatch already happened under
    // the lock; additional routes are explicitly unordered relative to
    // it. async enabled -> bounded-time enqueue per route; disabled ->
    // legacy synchronous sink.print (still off-lock)
    public void dispatchAll(
        String outputLine,
        boolean errorStream,
        LogStatus logStatus,
        LogEventCategory category
    ) {
        try {
            if (closed || outputLine == null)
                return;

            ArrayList<RouteRecord> snapshot = fetchRouteSnapshot();
            if (snapshot.isEmpty())
                return;

            if (resolveRouteAsyncEnabled()) {
                dispatchAsync(snapshot, outputLine, errorStream, logStatus, category);
            }
            else {
                dispatchSync(snapshot, outputLine, errorStream, logStatus, category);
            }
        }
        catch (Exception e) {
            // dispatch failures never escape into the producing
            // operation; the reporter channel bypasses all locks
            logOutput.printStreamFailure("Log route dispatch failed: " + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    private void dispatchAsync(
        ArrayList<RouteRecord> snapshot,
        String outputLine,
        boolean errorStream,
        LogStatus logStatus,
        LogEventCategory category
    ) {
        long enqueueTimeout = resolveEnqueueTimeoutMillis();
        boolean enqueuedAny = false;

        for (int i = 0; i < snapshot.size(); i++) {
            RouteRecord record = snapshot.get(i);
            RouteLogEntry entry = new RouteLogEntry(outputLine, errorStream, logStatus, category);

            // a route retired after the snapshot must never accept new
            // work: its bounded drain already ran (or is running), so
            // enqueuing would strand the entry uncounted — count it as
            // a timeboxed drop instead
            if (record.retired) {
                metrics().incrementRouteSinkTimeboxedDrop();
                logOutput.reportThrottledStreamFailure(
                    "log-route-retired-drop",
                    "Log route [" + record.routeKey + "] dropped a log line: the route was retired before dispatch.");
                continue;
            }

            LxLogOverflowPolicyInt policy = this.policyResolver.resolvePolicy(category);
            LogEnqueueOutcome outcome;
            try {
                outcome = policy.tryEnqueue(record.queue, entry, enqueueTimeout);
            }
            catch (Exception e) {
                outcome = LogEnqueueOutcome.FAILED;
            }

            switch (outcome) {
                case ENQUEUED:
                case DROPPED_EVICTED:
                    metrics().incrementEnqueued();
                    enqueuedAny = true;
                    if (outcome == LogEnqueueOutcome.DROPPED_EVICTED) {
                        metrics().incrementDroppedRoutineEvicted();
                        // counted AND throttled-reported like every other
                        // drop kind — the kind is per-route so a single
                        // saturated route cannot mask another's losses
                        // (kind cardinality is bounded by LOG_MAX_ROUTES)
                        logOutput.reportThrottledStreamFailure(
                            "log-route-evict-" + record.routeKey,
                            "Log route [" + record.routeKey + "] evicted the oldest queued line to make room for new output.");
                    }

                    // the route may have retired WHILE the bounded offer
                    // was in flight: pull the entry back so it cannot
                    // strand on a queue nobody drains; if the bounded
                    // drain (or the writer's final pass) already
                    // dequeued it the remove fails and the line is
                    // genuinely written to the sink
                    if (record.retired && record.queue.remove(entry)) {
                        metrics().incrementRouteSinkTimeboxedDrop();
                        logOutput.reportThrottledStreamFailure(
                            "log-route-retired-drop",
                            "Log route [" + record.routeKey + "] dropped a log line: the route was retired before the queued line could be drained.");
                    }
                    break;
                case DROPPED_POLICY:
                    metrics().incrementRouteSinkTimeboxedDrop();
                    logOutput.reportThrottledStreamFailure(
                        "log-route-queue-drop",
                        "Log route [" + record.routeKey + "] dropped a log line: its bounded queue stayed full.");
                    break;
                default:
                    metrics().incrementRouteSinkFailure();
                    break;
            }
        }

        if (enqueuedAny)
            wakeWriter();
    }

    private void dispatchSync(
        ArrayList<RouteRecord> snapshot,
        String outputLine,
        boolean errorStream,
        LogStatus logStatus,
        LogEventCategory category
    ) {
        // legacy path (RUNTIME_RESILIENCE_LOG_ROUTE_ASYNC_ENABLED=false):
        // synchronous sink.print off OUTPUT_LOCK — the weaker guarantee
        // documented for the escape hatch; sink failures still divert to
        // printStreamFailure and never fail route()
        for (int i = 0; i < snapshot.size(); i++) {
            RouteRecord record = snapshot.get(i);
            try {
                record.sink.print(outputLine, errorStream, logStatus, category);
            }
            catch (Exception e) {
                metrics().incrementRouteSinkFailure();
                logOutput.printStreamFailure("Log route sink failed while writing the log line: " + e.getClass().getSimpleName() + ": " + e.getMessage());
            }
        }
    }

    // WRITER — one shared daemon drains every route sub-queue
    // round-robin; sink.print runs with NO application lock held
    private void startWriter() {
        synchronized (WRITER_START_LOCK) {
            if (writerStarted)
                return;

            writerStarted = true;
        }

        this.writerThread = new Thread(new Runnable() {
            @Override
            public void run() {
                drainRoutes();
            }
        }, "log-route-writer");
        this.writerThread.setDaemon(true);
        this.writerThread.start();
    }

    private void drainRoutes() {
        while (true) {
            try {
                ArrayList<RouteRecord> snapshot = fetchRouteSnapshot();
                boolean worked = false;

                for (int i = 0; i < snapshot.size(); i++) {
                    RouteRecord record = snapshot.get(i);
                    // retired records are owned by the bounded drain on
                    // the unregistering/replacing thread — the writer
                    // must not compete for their queues
                    if (record.retired)
                        continue;

                    RouteLogEntry entry;
                    while (!record.retired && (entry = pollAndWrite(record)) != null)
                        worked = true;
                }

                if (closed) {
                    // final pass after stop: drain whatever raced in,
                    // then exit — leftovers are counted by stop().
                    // retired records are drained too: the writeLock
                    // keeps this serialized with any in-flight bounded
                    // drain so per-sink FIFO still holds during teardown
                    for (int i = 0; i < snapshot.size(); i++) {
                        RouteRecord record = snapshot.get(i);
                        while (pollAndWrite(record) != null) {
                        }
                    }
                    return;
                }

                if (!worked) {
                    synchronized (WRITER_MONITOR) {
                        if (!closed)
                            WRITER_MONITOR.wait(WRITER_IDLE_WAIT_MILLIS);
                    }
                }
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                LogOutputModule.getInstance().printStreamFailure("Log route writer was interrupted while draining route queues.");
                return;
            }
            catch (Throwable t) {
                // the writer must never die silently: report and keep
                // draining so queued lines are not stranded
                LogOutputModule.getInstance().printStreamFailure("Log route writer failure: " + t.getClass().getSimpleName() + ": " + t.getMessage());
            }
        }
    }

    // dequeue+write as ONE atomic step under the record's leaf
    // writeLock: the shared writer and a bounded unregister drain may
    // both hold a stale snapshot of the same record, and without the
    // lock a poll->writeEntry gap lets the second consumer overtake
    // the first and reorder the per-sink FIFO (jcstress c-04
    // outcome-3). sink.print still runs with NO application lock
    // held — writeLock is a leaf taken only around the queue poll
    // and the single print call
    private RouteLogEntry pollAndWrite(
        RouteRecord record
    ) {
        record.writeLock.lock();
        try {
            RouteLogEntry entry = record.queue.poll();
            if (entry != null)
                writeEntry(record, entry);
            return entry;
        }
        finally {
            record.writeLock.unlock();
        }
    }

    private void writeEntry(
        RouteRecord record,
        RouteLogEntry entry
    ) {
        try {
            record.sink.print(entry.getOutput(), entry.isErrorStream(), entry.getLogStatus(), entry.getCategory());
            metrics().incrementWritten();
        }
        catch (Throwable t) {
            metrics().incrementRouteSinkFailure();
            logOutput.printStreamFailure("Log route [" + record.routeKey + "] sink failed while writing the log line: " + t.getClass().getSimpleName() + ": " + t.getMessage());
        }
    }

    // bounded drain used by unregisterRoute/registerRoute-replace/stop:
    // writes until the queue is empty or the deadline passes; the
    // undrained tail is COUNTED (routeSinkTimeboxedDrops) and cleared so
    // residency actually shrinks. sink.print can block arbitrarily — the
    // deadline is checked between entries (documented residual: one
    // stuck sink delays the drain by at most one print call)
    private void drainRecordBounded(
        RouteRecord record,
        long timeoutMillis
    ) {
        // retire BEFORE polling: the shared writer skips retired
        // records, so this caller becomes the queue's single consumer
        // and per-sink FIFO is preserved
        record.retired = true;

        long deadline = System.nanoTime() + timeoutMillis * 1_000_000L;

        // bounded wait per entry: tryLock with the remaining budget so
        // a sink.print stuck on the writer thread cannot stall
        // unregisterRoute/registerRoute past the documented drain
        // bound (the lock wait adds at most the in-flight print — the
        // same residual class as the deadline check between entries)
        while (true) {
            long remainingNanos = deadline - System.nanoTime();
            if (remainingNanos <= 0L)
                break;

            boolean acquired;
            try {
                acquired = record.writeLock.tryLock(remainingNanos, TimeUnit.NANOSECONDS);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
            if (!acquired)
                break;

            RouteLogEntry entry;
            try {
                entry = record.queue.poll();
                if (entry != null)
                    writeEntry(record, entry);
            }
            finally {
                record.writeLock.unlock();
            }

            if (entry == null)
                break;
        }

        // count the stranded tail EXACTLY: poll each leftover instead of
        // size()+clear() so a racing producer/consumer can never
        // double-count or silently lose an entry
        int remaining = 0;
        while (record.queue.poll() != null)
            remaining++;

        if (remaining > 0) {
            metrics().addRouteSinkTimeboxedDrops(remaining);
            logOutput.reportThrottledStreamFailure(
                "log-route-drain-drop",
                "Log route [" + record.routeKey + "] dropped " + remaining + " queued lines during a bounded drain.");
        }
    }

    private void wakeWriter() {
        synchronized (WRITER_MONITOR) {
            WRITER_MONITOR.notifyAll();
        }
    }

    private ArrayList<RouteRecord> fetchRouteSnapshot() {
        ArrayList<RouteRecord> snapshot = new ArrayList<>();
        synchronized (ROUTES_LOCK) {
            for (Map.Entry<String, RouteRecord> routeEntry : routes.entrySet())
                snapshot.add(routeEntry.getValue());
        }

        return snapshot;
    }

    // LxTeardownInt — CORE_INFRA: route dispatch is core logging
    // infrastructure; stopped late so logging survives as long as
    // possible inside the teardown walk
    @Override
    public TeardownOwnership teardownOwnership() {
        return TeardownOwnership.CORE_INFRA;
    }

    @Override
    public ProcessingResult<Boolean> stop() {
        try {
            synchronized (STOP_LOCK) {
                if (closed)
                    return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The log route dispatcher is already stopped.", true);

                closed = true;
                wakeWriter();

                Thread thread = this.writerThread;
                if (thread != null)
                    thread.join(STOP_JOIN_TIMEOUT_MILLIS);

                // retire every live route and clear the table under
                // ROUTES_LOCK: in-flight dispatchAsync calls see
                // record.retired and count late enqueues as drops
                // instead of stranding them on queues nobody drains
                ArrayList<RouteRecord> snapshot;
                synchronized (ROUTES_LOCK) {
                    snapshot = new ArrayList<>(routes.values());
                    for (int i = 0; i < snapshot.size(); i++)
                        snapshot.get(i).retired = true;
                    routes.clear();
                }

                // drained-or-counted: whatever the writer did not flush
                // inside the bounded join is counted and cleared so
                // residency actually shrinks. each leftover is polled
                // individually so a writer that outlived the join can
                // never make an entry counted AND written
                for (int i = 0; i < snapshot.size(); i++) {
                    RouteRecord record = snapshot.get(i);
                    int remaining = 0;
                    while (record.queue.poll() != null)
                        remaining++;

                    if (remaining > 0)
                        metrics().addRouteSinkTimeboxedDrops(remaining);
                }

                if (thread != null && thread.isAlive())
                    LogOutputModule.getInstance().printStreamFailure("Log route writer did not stop within the bounded join; queued route lines were dropped.");
            }

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The log route dispatcher was stopped.", true);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION, "Stop of the log route dispatcher was interrupted.", e);
        }
        catch (Exception e) {
            return ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION, "Exception while stopping the log route dispatcher.", e);
        }
    }

    @Override
    public void close() {
        stop();
    }

    // CONFIG — every knob is resolved live at use time through
    // ModuleManager.getRuntimeResilienceConfigurations() (absent-module
    // defaults reproduce the hardcoded values), so a
    // RebuildToolsCommand-style module replacement reloads them without
    // restarting the dispatcher
    private LogSaturationMetrics metrics() {
        LogSaturationMetrics metrics = this.injectedMetrics;
        if (metrics != null)
            return metrics;

        return this.logOutput.getLogSaturationMetrics();
    }

    private RuntimeResilienceConfigurationsModule resolveConfigurations() {
        return ModuleManager.getRuntimeResilienceConfigurations();
    }

    private long resolveEnqueueTimeoutMillis() {
        long timeout = resolveConfigurations().RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS;
        return timeout < 0L ? 0L : timeout;
    }

    private int resolveMaxRoutes() {
        int maxRoutes = resolveConfigurations().RUNTIME_RESILIENCE_LOG_MAX_ROUTES;
        return maxRoutes < 1 ? 1 : maxRoutes;
    }

    private int resolveRouteQueueCapacity() {
        int capacity = resolveConfigurations().RUNTIME_RESILIENCE_LOG_ROUTE_QUEUE_CAPACITY;
        return capacity < 1 ? 1 : capacity;
    }

    private boolean resolveRouteAsyncEnabled() {
        return resolveConfigurations().RUNTIME_RESILIENCE_LOG_ROUTE_ASYNC_ENABLED;
    }

    // INNER CLASSES
    private final class RouteRecord {

        private final String routeKey;
        private final LxLogSinkInt sink;
        private final LinkedBlockingQueue<RouteLogEntry> queue;
        // leaf lock serializing poll+writeEntry between the shared
        // writer and a bounded unregister drain so two consumers of a
        // stale snapshot can never interleave dequeue/write and
        // reorder the per-sink FIFO; sink.print still runs with no
        // application lock held
        private final ReentrantLock writeLock;
        // set under ROUTES_LOCK when the record leaves the route table
        // (unregister/replace/stop) and re-asserted by
        // drainRecordBounded before it polls: the shared writer skips
        // retired records so the bounded drain is the single consumer
        private volatile boolean retired;

        private RouteRecord(
            String routeKey,
            LxLogSinkInt sink
        ) {
            this.routeKey = routeKey;
            this.sink = sink;
            this.queue = new LinkedBlockingQueue<>(resolveRouteQueueCapacity());
            this.writeLock = new ReentrantLock();
            this.retired = false;
        }
    }

    private static final class RouteLogEntry implements LogQueueEntryInt {

        private final String output;
        private final boolean errorStream;
        private final LogStatus logStatus;
        private final LogEventCategory category;

        private RouteLogEntry(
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

        public String getOutput() { return this.output; }
        public boolean isErrorStream() { return this.errorStream; }
        public LogStatus getLogStatus() { return this.logStatus; }

        @Override
        public LogEventCategory getCategory() { return this.category; }
    }
}
