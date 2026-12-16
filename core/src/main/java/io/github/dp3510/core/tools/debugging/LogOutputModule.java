package io.github.dp3510.core.tools.debugging;
// java
import java.util.concurrent.ConcurrentLinkedQueue;
// mvn
// own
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
    // reporter's own System.err write fails through a wrapped stream
    private final ThreadLocal<Boolean> STREAM_FAILURE_REPORT_GUARD;
    private final ConcurrentLinkedQueue<String> STREAM_FAILURE_QUEUE;
    private final Object FAILURE_REPORTER_LOCK;
    private volatile boolean failureReporterRunning;

    private volatile LxLogSinkInt SINK;
    private volatile LxLogSinkInt FILE_SINK;

    private LogOutputModule() {
        this.OUTPUT_LOCK = new Object();
        this.STREAM_FAILURE_REPORT_GUARD = new ThreadLocal<>();
        this.STREAM_FAILURE_QUEUE = new ConcurrentLinkedQueue<>();
        this.FAILURE_REPORTER_LOCK = new Object();
        this.failureReporterRunning = false;
        this.SINK = new ConsoleLogSinkModule();
        this.FILE_SINK = null;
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

            STREAM_FAILURE_QUEUE.add(message);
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

    @Override
    public void print(
        String output,
        boolean errorStream,
        ProcessingResult.LogStatus logStatus,
        boolean consoleOutput
    ) {
        synchronized (OUTPUT_LOCK) {
            if (consoleOutput)
                SINK.print(output, errorStream);

            LxLogSinkInt fileSink = FILE_SINK;
            if (fileSink != null) {
                try {
                    // AsyncFileLogSinkModule turns this into a queue enqueue
                    // that applies backpressure when the queue is full; the
                    // blocking file I/O runs on its own writer thread
                    fileSink.print(output, errorStream, logStatus);
                }
                catch (Exception e) {
                    // no ProcessingResult logging here; it would recurse into the same failing sink
                    printStreamFailure("File sink failed while writing the log line: " + e.getClass().getSimpleName() + ": " + e.getMessage());
                }
            }
        }
    }
}
