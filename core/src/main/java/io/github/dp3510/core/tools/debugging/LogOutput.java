package io.github.dp3510.core.tools.debugging;
// java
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
                    System.err.println("File sink failed while writing the log line: " + e.getClass().getSimpleName() + ": " + e.getMessage());
                }
            }
        }
    }
}
