package io.github.dp3510.core.tools.debugging;
// java
import java.util.concurrent.ConcurrentLinkedQueue;
// mvn
// own

public final class LogOutput {

    public interface Sink {
        void print(
            String output,
            boolean errorStream
        );

        default void print(
            String output,
            boolean errorStream,
            ProcessingResult.LogStatus logStatus
        ) {
            print(output, errorStream);
        }
    }

    private static final Object OUTPUT_LOCK = new Object();

    // stream write paths (the session capture, footer and console wrappers)
    // run under arbitrary caller locks and the stream's own monitor, so their
    // failure reports must bypass ProcessingResult/LogOutput: result
    // construction re-enters OUTPUT_LOCK and deadlocks against a concurrent
    // logging producer holding OUTPUT_LOCK and waiting on the caller's lock.
    // reports are queued and drained by a dedicated reporter thread that holds
    // no application lock while writing, so a report can never be part of a
    // lock-ordering cycle; the guard stops recursive reports when the
    // reporter's own System.err write fails through a wrapped stream
    private static final ThreadLocal<Boolean> STREAM_FAILURE_REPORT_GUARD = new ThreadLocal<>();
    private static final ConcurrentLinkedQueue<String> STREAM_FAILURE_QUEUE = new ConcurrentLinkedQueue<>();
    private static final Object FAILURE_REPORTER_LOCK = new Object();
    private static volatile boolean failureReporterRunning = false;

    private volatile static Sink SINK = new ConsoleLogSink();
    private volatile static Sink FILE_SINK;

    private LogOutput() {

    }

    public static void setSink(
        Sink sink
    ) {
        if (sink == null)
            return;

        SINK = sink;
    }

    public static void resetSink() {
        SINK = new ConsoleLogSink();
    }

    public static void setFileSink(
        Sink sink
    ) {
        FILE_SINK = sink;
    }

    public static void clearFileSink(
        Sink sink
    ) {
        if (FILE_SINK == sink)
            FILE_SINK = null;
    }

    public static void printStreamFailure(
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

    private static void startFailureReporter() {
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

    private static void drainStreamFailureQueue() {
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

    public static void printCommandOutput(
        String output
    ) {
        synchronized (OUTPUT_LOCK) {
            System.out.print(output);
        }
    }

    public static void print(
        String output,
        boolean errorStream
    ) {
        print(output, errorStream, null);
    }

    public static void print(
        String output,
        boolean errorStream,
        ProcessingResult.LogStatus logStatus
    ) {
        print(output, errorStream, logStatus, true);
    }

    public static void print(
        String output,
        boolean errorStream,
        ProcessingResult.LogStatus logStatus,
        boolean consoleOutput
    ) {
        synchronized (OUTPUT_LOCK) {
            if (consoleOutput)
                SINK.print(output, errorStream);

            Sink fileSink = FILE_SINK;
            if (fileSink != null) {
                try {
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
