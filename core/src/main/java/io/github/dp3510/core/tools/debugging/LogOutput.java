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
    }

    private static final Object OUTPUT_LOCK = new Object();

    private volatile static Sink SINK = new Sink() {
        @Override
        public void print(
            String output,
            boolean errorStream
        ) {
            if (errorStream)
                System.err.println(output);
            else
                System.out.println(output);
        }
    };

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
        SINK = new Sink() {
            @Override
            public void print(
                String output,
                boolean errorStream
            ) {
                if (errorStream)
                    System.err.println(output);
                else
                    System.out.println(output);
            }
        };
    }

    public static void print(
        String output,
        boolean errorStream
    ) {
        synchronized (OUTPUT_LOCK) {
            SINK.print(output, errorStream);
        }
    }
}
