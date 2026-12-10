package io.github.dp3510.core.tools.debugging;
// java
// mvn
// own

public class ConsoleLogSink implements LogOutput.Sink {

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
}
