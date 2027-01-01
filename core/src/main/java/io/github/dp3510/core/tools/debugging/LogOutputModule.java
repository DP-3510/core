package io.github.dp3510.core.tools.debugging;
// java
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.logging.LxLogInterceptorInt;
import io.github.dp3510.core.interfaces.logging.LxLogRouterInt;
import io.github.dp3510.core.interfaces.logging.LxLogSinkInt;
import io.github.dp3510.core.interfaces.logging.LxLoggerInt;
import io.github.dp3510.core.modules.RuntimeResilienceConfigurationsModule;
import io.github.dp3510.core.tools.security.SecretRedactionInterceptor;
import io.github.dp3510.core.tools.security.SecretScrubber;

public final class LogOutputModule implements LxLoggerInt, LxLogSinkInt {

    private static volatile LogOutputModule INSTANCE;

    private final Object OUTPUT_LOCK;

    // stream write paths (the session capture, footer and console wrappers)
    // run under arbitrary caller locks and the stream's own monitor, so their
    // failure reports must bypass ProcessingResult/LogOutputModule: result
    // construction re-enters OUTPUT_LOCK and deadlocks against a concurrent
    // logging producer holding OUTPUT_LOCK and waiting on the caller's lock.
    // reports are queued and drained by a dedicated reporter thread that holds
    // no application lock while writing, so a report can never be part of a
    // lock-ordering cycle; the guard stops recursive reports when the
    // reporter's own System.err write fails through a wrapped stream.
    // ur-09: per-level concurrency contract (locks, happens-before,
    // forbidden patterns) — plan/universal-registry/research/concurrency-model.md
    private final ThreadLocal<Boolean> STREAM_FAILURE_REPORT_GUARD;
    // bounded failure-report queue (audit L4): the reporter drains it, but
    // a persistently failing wrapped stream could otherwise enqueue
    // reports faster than the drain; on overflow the OLDEST report is
    // dropped — failure reports are diagnostic, never audit data, and the
    // recursion guard already bounds reporter self-reports
    private static final int STREAM_FAILURE_QUEUE_CAPACITY = 1024;
    private final BlockingQueue<String> STREAM_FAILURE_QUEUE;
    private final Object FAILURE_REPORTER_LOCK;
    private volatile boolean failureReporterRunning;

    private volatile LxLogSinkInt SINK;
    private volatile LxLogSinkInt FILE_SINK;

    // lifecycle-hardening c-04 — bounded asynchronous console channel:
    // the DEFAULT console sink writes through BoundedConsoleLogSinkModule
    // (bounded queue + daemon writer + counted drop-oldest) whenever
    // RUNTIME_RESILIENCE_CONSOLE_ASYNC_ENABLED is on, so a backpressured
    // terminal pipe can never stall OUTPUT_LOCK; custom sinks installed
    // via setSink stay synchronous under the lock (documented contract).
    // DEFAULT_CONSOLE_SINK is the identity marker: only the built-in
    // console takes the async path
    private final ConsoleLogSinkModule DEFAULT_CONSOLE_SINK;
    private final BoundedConsoleLogSinkModule ASYNC_CONSOLE_SINK;

    // ONE shared saturation-metrics instance for the whole async logging
    // pipeline: the file sink (AsyncFileLogSinkModule default ctor), the
    // console sink and the route dispatcher all aggregate into it, so
    // CoreRuntimeStatus/$ res-stats see every counted drop
    private final LogSaturationMetrics LOG_SATURATION;

    // throttled drop-report state: at most one string report per kind
    // per RUNTIME_RESILIENCE_LOG_SATURATION_REPORT_INTERVAL_MS — the
    // counters carry the truth, reports stay bounded under floods
    private final ConcurrentHashMap<String, Long> SATURATION_REPORT_LAST_NANOS;

    // ur-11: ProcessingResult emission is routed through the log event
    // pipeline — generation -> interception -> processing -> routing —
    // instead of calling print() with a pre-flattened string; the
    // flattened print(...) overloads below stay for pre-formatted
    // callers (progress lines, command output) that are not log events
    private final LogEventPipelineModule LOG_EVENT_PIPELINE;

    // lifecycle-hardening b-03 — idempotence latch for
    // shutdownAsyncChannels(): the singleton is stopped once by the
    // LogOutputTeardownModule walk candidate; the lock serializes a
    // racing second caller into the already-stopped success path
    private final Object ASYNC_CHANNELS_STOP_LOCK = new Object();
    private volatile boolean asyncChannelsStopped;

    private LogOutputModule() {
        this.OUTPUT_LOCK = new Object();
        this.STREAM_FAILURE_REPORT_GUARD = new ThreadLocal<>();
        this.STREAM_FAILURE_QUEUE = new ArrayBlockingQueue<>(STREAM_FAILURE_QUEUE_CAPACITY);
        this.FAILURE_REPORTER_LOCK = new Object();
        this.failureReporterRunning = false;
        this.DEFAULT_CONSOLE_SINK = new ConsoleLogSinkModule();
        this.SINK = this.DEFAULT_CONSOLE_SINK;
        this.FILE_SINK = null;
        // field order matters: LOG_SATURATION must exist before the
        // async console sink and the pipeline's route dispatcher read it
        this.LOG_SATURATION = new LogSaturationMetrics();
        this.ASYNC_CONSOLE_SINK = new BoundedConsoleLogSinkModule(this.DEFAULT_CONSOLE_SINK, this.LOG_SATURATION);
        this.SATURATION_REPORT_LAST_NANOS = new ConcurrentHashMap<>();
        this.LOG_EVENT_PIPELINE = new LogEventPipelineModule(
            new LogEventGeneratorModule(),
            new LogEventProcessorModule(),
            new LogEventRouterModule(this)
        );
        // lifecycle-hardening c-06: the secret-redaction interceptor is
        // the FIRST pipeline stage — registration order IS chain order,
        // and this registration runs inside the constructor before any
        // embedder can call registerLogInterceptor, so audit/capture
        // interceptors registered later observe the already-scrubbed
        // event (they store what was actually emitted). The returned
        // result is quiet pipeline plumbing and is safe to ignore
        this.LOG_EVENT_PIPELINE.registerInterceptor(new SecretRedactionInterceptor());
    }

    public static LogOutputModule getInstance() {
        LogOutputModule instance = INSTANCE;
        if (instance == null) {
            synchronized (LogOutputModule.class) {
                instance = INSTANCE;
                if (instance == null) {
                    instance = new LogOutputModule();
                    INSTANCE = instance;
                }
            }
        }

        return instance;
    }

    @Override
    public void setSink(
        LxLogSinkInt sink
    ) {
        if (sink == null)
            return;

        SINK = sink;
    }

    @Override
    public void resetSink() {
        // reset restores the built-in console; the async wrapper is
        // selected per dispatch by isConsoleAsyncEnabled(), so the same
        // DEFAULT_CONSOLE_SINK instance is reused (it is stateless)
        SINK = DEFAULT_CONSOLE_SINK;
    }

    @Override
    public void setFileSink(
        LxLogSinkInt sink
    ) {
        FILE_SINK = sink;
    }

    @Override
    public void clearFileSink(
        LxLogSinkInt sink
    ) {
        if (FILE_SINK == sink)
            FILE_SINK = null;
    }

    @Override
    public void printStreamFailure(
        String message
    ) {
        try {
            Boolean reportAlreadyActive = STREAM_FAILURE_REPORT_GUARD.get();
            if (reportAlreadyActive != null && reportAlreadyActive)
                return;

            if (message == null || message.isEmpty())
                return;

            // drop-oldest overflow policy: the queue is bounded so a
            // flooding producer can never grow it without limit; the
            // dropped head is the oldest undrained report. c-06: failure
            // reports bypass the event pipeline, so they get the same
            // SecretScrubber pass the flattened print path applies —
            // a sink exception message can embed credential material.
            // The scrubbed text is computed ONCE and offered in both
            // the primary and the drop-oldest retry — offering the raw
            // message on retry would leak it past the queue (review D1)
            String scrubbedMessage = scrubIfRedactionEnabled(message);
            if (!STREAM_FAILURE_QUEUE.offer(scrubbedMessage)) {
                STREAM_FAILURE_QUEUE.poll();
                STREAM_FAILURE_QUEUE.offer(scrubbedMessage);
            }

            startFailureReporter();
        }
        catch (Exception ignored) {

        }
    }

    private void startFailureReporter() {
        synchronized (FAILURE_REPORTER_LOCK) {
            if (failureReporterRunning)
                return;

            failureReporterRunning = true;
        }

        Thread reporterThread = new Thread(new Runnable() {
            @Override
            public void run() {
                drainStreamFailureQueue();
            }
        }, "log-output-stream-failure-reporter");
        reporterThread.setDaemon(true);
        reporterThread.start();
    }

    private void drainStreamFailureQueue() {
        // the reporter marks its own thread so a failing wrapped System.err
        // cannot enqueue recursive reports forever; it performs the console
        // write without holding any application lock
        STREAM_FAILURE_REPORT_GUARD.set(Boolean.TRUE);

        try {
            while (true) {
                String message = STREAM_FAILURE_QUEUE.poll();

                if (message == null) {
                    synchronized (FAILURE_REPORTER_LOCK) {
                        if (STREAM_FAILURE_QUEUE.isEmpty()) {
                            failureReporterRunning = false;
                            return;
                        }
                    }

                    continue;
                }

                try {
                    System.err.println(message);
                }
                catch (Exception ignored) {

                }
            }
        }
        finally {
            STREAM_FAILURE_REPORT_GUARD.remove();
        }
    }

    // console-only by design (ur-12): command output is interactive stream
    // content, never a log event — it does not reach the file sink or
    // LxLogSinkInt sinks and bypasses the event pipeline.
    // c-04 residual (documented, accepted): this System.out.print stays
    // SYNCHRONOUS under OUTPUT_LOCK — it must remain serialized against
    // log writes to avoid interleaved bytes, and a dead/blocked pipe can
    // still stall producers. Accepted because command output is an
    // interactive stream contract, not a log event; the async console
    // channel covers log lines only
    @Override
    public void printCommandOutput(
        String output
    ) {
        synchronized (OUTPUT_LOCK) {
            System.out.print(output);
        }
    }

    @Override
    public void print(
        String output,
        boolean errorStream
    ) {
        print(output, errorStream, null);
    }

    @Override
    public void print(
        String output,
        boolean errorStream,
        ProcessingResult.LogStatus logStatus
    ) {
        print(output, errorStream, logStatus, true);
    }

    // LOG EVENT PIPELINE (ur-11)
    // entry point for structured log events; ProcessingResult builds the
    // LogEvent (keeping its own construction timestamp) and the pipeline
    // runs interception -> processing -> routing. all stage results are
    // quiet — the returned ProcessingResult is plumbing, safe to ignore
    public ProcessingResult<Boolean> emitEvent(
        LogEvent<?> event
    ) {
        return LOG_EVENT_PIPELINE.emit(event);
    }

    // interceptor registration pass-throughs; chain order is the
    // registration order (see LogEventPipelineModule)
    public ProcessingResult<Boolean> registerLogInterceptor(
        LxLogInterceptorInt interceptor
    ) {
        return LOG_EVENT_PIPELINE.registerInterceptor(interceptor);
    }

    public ProcessingResult<Boolean> unregisterLogInterceptor(
        LxLogInterceptorInt interceptor
    ) {
        return LOG_EVENT_PIPELINE.unregisterInterceptor(interceptor);
    }

    // package-private accessors for LogEventRouterModule: the router
    // formats the event first (no lock), then synchronizes on the same
    // OUTPUT_LOCK every print(...) path uses, so event-routed lines and
    // flattened lines can never interleave
    Object getOutputLock() {
        return this.OUTPUT_LOCK;
    }

    // caller MUST hold OUTPUT_LOCK; shared by the flattened print() path
    // and the router's built-in console/file fan-out; the category is
    // forwarded to the file sink's 4-arg overload so CORE-category events
    // can take the dedicated core-events channel (the console sink keeps
    // the 2-arg call — its visibility was already decided by consoleOutput)
    void dispatchLocked(
        String output,
        boolean errorStream,
        ProcessingResult.LogStatus logStatus,
        boolean consoleOutput,
        LogEventCategory category
    ) {
        if (consoleOutput) {
            LxLogSinkInt consoleSink = SINK;
            // c-04: the built-in console takes the bounded async channel
            // when RUNTIME_RESILIENCE_CONSOLE_ASYNC_ENABLED is on (live
            // read per dispatch); custom sinks and the disabled toggle
            // keep the synchronous write under OUTPUT_LOCK.
            // b-03: after shutdownAsyncChannels() the async sink is
            // closed and would silently drop every line — fall back to
            // the synchronous console write so the remaining explicit
            // shutdown steps (perf stop, file-logging stop, shutdown
            // handler) still reach the operator
            if (consoleSink == DEFAULT_CONSOLE_SINK && !this.asyncChannelsStopped && isConsoleAsyncEnabled()) {
                try {
                    ASYNC_CONSOLE_SINK.print(output, errorStream);
                }
                catch (Exception e) {
                    // no ProcessingResult logging here; it would recurse into the same failing sink
                    printStreamFailure("Console sink failed while writing the log line: " + e.getClass().getSimpleName() + ": " + e.getMessage());
                }
            }
            else {
                try {
                    consoleSink.print(output, errorStream);
                }
                catch (Exception e) {
                    // no ProcessingResult logging here; it would recurse into the same failing sink
                    printStreamFailure("Console sink failed while writing the log line: " + e.getClass().getSimpleName() + ": " + e.getMessage());
                }
            }
        }

        LxLogSinkInt fileSink = FILE_SINK;
        if (fileSink != null) {
            try {
                // AsyncFileLogSinkModule turns this into a queue enqueue
                // that applies backpressure when the queue is full; the
                // blocking file I/O runs on its own writer thread
                fileSink.print(output, errorStream, logStatus, category);
            }
            catch (Exception e) {
                // no ProcessingResult logging here; it would recurse into the same failing sink
                printStreamFailure("File sink failed while writing the log line: " + e.getClass().getSimpleName() + ": " + e.getMessage());
            }
        }
    }

    @Override
    public void print(
        String output,
        boolean errorStream,
        ProcessingResult.LogStatus logStatus,
        boolean consoleOutput
    ) {
        // lifecycle-hardening c-06: flattened pre-formatted lines bypass
        // the event pipeline (and therefore its interceptors), so they
        // get the same SecretScrubber pass here — scrubbed BEFORE
        // OUTPUT_LOCK is taken so the regex cost never serializes
        // producers. Pipeline events do NOT pass through this method
        // (the router calls dispatchLocked directly after the
        // interceptor already scrubbed them), so there is no
        // double-scrub. printCommandOutput stays byte-faithful by
        // contract — command output masking is a producer duty (see
        // docs/operations/known-issues.md residual entry)
        String scrubbedOutput = scrubIfRedactionEnabled(output);

        synchronized (OUTPUT_LOCK) {
            // flattened pre-formatted lines are not pipeline events —
            // they are always ROUTINE category
            dispatchLocked(scrubbedOutput, errorStream, logStatus, consoleOutput, LogEventCategory.ROUTINE);
        }
    }

    // c-06 shared scrub gate for EVERY non-pipeline emission channel
    // (flattened print lines, stream-failure reports, and the direct
    // console writes in TerminalModule/TerminalProgressModule that
    // bypass print()): applies SecretScrubber only while
    // RUNTIME_RESILIENCE_SECRET_REDACTION_ENABLED resolves true — the
    // same live per-call resolution the console-async toggle uses; the
    // scrubber's mightContainSecret fast-path returns clean text
    // unchanged with zero allocation. PUBLIC because direct console
    // writers outside this class must gate through the SAME knob —
    // scrubbing unconditionally there would diverge the live console
    // copy from the verbatim flattened/file copy when the knob is off
    // (review D2)
    public String scrubIfRedactionEnabled(
        String text
    ) {
        try {
            if (text == null || text.isEmpty() || !SecretScrubber.mightContainSecret(text))
                return text;

            if (!isSecretRedactionEnabled())
                return text;

            return SecretScrubber.scrub(text);
        }
        catch (Exception e) {
            // fail-open like the interceptor: a broken scrub must not
            // eat the line; SecretScrubber's own catch-all already
            // returns "<message sanitization failed>" for scrub-time
            // failures, this catch covers gate-resolution bugs only
            return text;
        }
    }

    // live knob resolution (c-01 rule): read per call so a replaced
    // RuntimeResilienceConfigurationsModule toggles redaction without a
    // restart; absent-module default reproduces enabled=true exactly
    private boolean isSecretRedactionEnabled() {
        try {
            RuntimeResilienceConfigurationsModule configurations = ModuleManager.getRuntimeResilienceConfigurations();
            return configurations == null || configurations.RUNTIME_RESILIENCE_SECRET_REDACTION_ENABLED;
        }
        catch (Exception e) {
            return true;
        }
    }

    // lifecycle-hardening c-04 — saturation observability surface:
    // the ONE shared counter set of the async logging pipeline
    // (file sink + console sink + route dispatcher aggregate into it);
    // allocation-cheap reads for CoreRuntimeStatus and $ res-stats
    public LogSaturationMetrics getLogSaturationMetrics() {
        return this.LOG_SATURATION;
    }

    // lifecycle-hardening b-03 — async-channel shutdown: the singleton
    // is never registry-registered, so the TeardownWalkModule cannot
    // see it; LogOutputTeardownModule delegates here. Stops the bounded
    // async console sink and the route dispatcher (each drains its own
    // queue under a bounded join inside its own stop()), in that order —
    // console first so the last teardown diagnostics can still route.
    // Both stop()s are idempotent and failure-isolated; a second call
    // returns success without re-stopping. The synchronous console sink
    // and the transient stream-failure reporter own no persistent
    // resource (the reporter is daemon and self-terminates once the
    // queue drains), so nothing else needs releasing. Post-stop prints
    // degrade to the sinks' own closed-path warnings — never a hang.
    // test seam — bounded wait until the async console channel has
    // written every queued line (see BoundedConsoleLogSinkModule
    // .awaitDrained). System.out/System.err-capturing tests call this
    // before swapping streams so a line enqueued by an earlier test
    // cannot flush into the capture window
    public boolean awaitConsoleAsyncDrained() {
        return this.ASYNC_CONSOLE_SINK.awaitDrained(2_000L);
    }

    public ProcessingResult<Boolean> shutdownAsyncChannels() {
        synchronized (ASYNC_CHANNELS_STOP_LOCK) {
            if (this.asyncChannelsStopped)
                return ProcessingResult.successWithoutOutput(ProcessingResult.LogStatus.INFO, "The log async channels were already stopped.", true);

            boolean consoleOk = true;
            boolean routerOk = true;

            try {
                ProcessingResult<Boolean> consoleResult = this.ASYNC_CONSOLE_SINK.stop();
                consoleOk = consoleResult != null && consoleResult.getSuccess();
            }
            catch (Exception e) {
                consoleOk = false;
            }

            try {
                LxLogRouterInt router = this.LOG_EVENT_PIPELINE.getRouter();
                if (router instanceof LogEventRouterModule) {
                    AsyncLogRouteDispatcher dispatcher = ((LogEventRouterModule) router).getRouteDispatcher();
                    if (dispatcher != null) {
                        ProcessingResult<Boolean> dispatchResult = dispatcher.stop();
                        routerOk = dispatchResult != null && dispatchResult.getSuccess();
                    }
                }
            }
            catch (Exception e) {
                routerOk = false;
            }

            this.asyncChannelsStopped = true;

            if (!consoleOk || !routerOk)
                return ProcessingResult.errorWithoutOutput(ProcessingResult.LogStatus.WARNING, "The log async channel shutdown completed with failures; console [" + consoleOk + "], route dispatcher [" + routerOk + "].", false);

            return ProcessingResult.success(ProcessingResult.LogStatus.INFO, "The log async channels were stopped.", true);
        }
    }

    // throttled drop/defer report channel (c-04): at most ONE string
    // report per kind per
    // RUNTIME_RESILIENCE_LOG_SATURATION_REPORT_INTERVAL_MS (live-read,
    // default 60 s) — under a sustained flood the counters carry the
    // truth while stderr stays bounded. reports still go through
    // printStreamFailure: the dedicated reporter thread holds no
    // application lock, so this is safe from inside OUTPUT_LOCK-held
    // paths and is the ONLY failure channel allowed there
    public void reportThrottledStreamFailure(
        String kind,
        String message
    ) {
        try {
            if (kind == null || kind.isEmpty() || message == null || message.isEmpty())
                return;

            long intervalNanos = resolveSaturationReportIntervalNanos();
            long now = System.nanoTime();
            Long last = SATURATION_REPORT_LAST_NANOS.get(kind);

            if (last != null && now - last < intervalNanos)
                return;

            // compute-then-put: a lost race only produces a duplicate
            // report, never a missed counter (counters live elsewhere);
            // merge keeps the newest timestamp under contention
            SATURATION_REPORT_LAST_NANOS.merge(kind, now, (older, newer) -> newer);
            printStreamFailure(message);
        }
        catch (Exception ignored) {

        }
    }

    private long resolveSaturationReportIntervalNanos() {
        try {
            long intervalMs = ModuleManager.getRuntimeResilienceConfigurations().RUNTIME_RESILIENCE_LOG_SATURATION_REPORT_INTERVAL_MS;
            if (intervalMs < 1L)
                intervalMs = 1L;

            return intervalMs * 1_000_000L;
        }
        catch (Exception e) {
            return 60_000L * 1_000_000L;
        }
    }

    // live knob resolution (c-01 rule): read per dispatch so a
    // configurations-module replacement toggles the async console
    // channel without a sink swap; absent-module defaults reproduce
    // enabled=true exactly
    private boolean isConsoleAsyncEnabled() {
        try {
            RuntimeResilienceConfigurationsModule configurations = ModuleManager.getRuntimeResilienceConfigurations();
            return configurations == null || configurations.RUNTIME_RESILIENCE_CONSOLE_ASYNC_ENABLED;
        }
        catch (Exception e) {
            return true;
        }
    }
}
