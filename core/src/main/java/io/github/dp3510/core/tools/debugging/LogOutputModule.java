package io.github.dp3510.core.tools.debugging;
// java
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
// mvn
// own
import io.github.dp3510.core.interfaces.logging.LxLogInterceptorInt;
import io.github.dp3510.core.interfaces.logging.LxLogSinkInt;
import io.github.dp3510.core.interfaces.logging.LxLoggerInt;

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

    // ur-11: ProcessingResult emission is routed through the log event
    // pipeline — generation -> interception -> processing -> routing —
    // instead of calling print() with a pre-flattened string; the
    // flattened print(...) overloads below stay for pre-formatted
    // callers (progress lines, command output) that are not log events
    private final LogEventPipelineModule LOG_EVENT_PIPELINE;

    private LogOutputModule() {
        this.OUTPUT_LOCK = new Object();
        this.STREAM_FAILURE_REPORT_GUARD = new ThreadLocal<>();
        this.STREAM_FAILURE_QUEUE = new ArrayBlockingQueue<>(STREAM_FAILURE_QUEUE_CAPACITY);
        this.FAILURE_REPORTER_LOCK = new Object();
        this.failureReporterRunning = false;
        this.SINK = new ConsoleLogSinkModule();
        this.FILE_SINK = null;
        this.LOG_EVENT_PIPELINE = new LogEventPipelineModule(
            new LogEventGeneratorModule(),
            new LogEventProcessorModule(),
            new LogEventRouterModule(this)
        );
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
        SINK = new ConsoleLogSinkModule();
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
            // dropped head is the oldest undrained report
            if (!STREAM_FAILURE_QUEUE.offer(message)) {
                STREAM_FAILURE_QUEUE.poll();
                STREAM_FAILURE_QUEUE.offer(message);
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
    // LxLogSinkInt sinks and bypasses the event pipeline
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
            try {
                SINK.print(output, errorStream);
            }
            catch (Exception e) {
                // no ProcessingResult logging here; it would recurse into the same failing sink
                printStreamFailure("Console sink failed while writing the log line: " + e.getClass().getSimpleName() + ": " + e.getMessage());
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
        synchronized (OUTPUT_LOCK) {
            // flattened pre-formatted lines are not pipeline events —
            // they are always ROUTINE category
            dispatchLocked(output, errorStream, logStatus, consoleOutput, LogEventCategory.ROUTINE);
        }
    }
}
