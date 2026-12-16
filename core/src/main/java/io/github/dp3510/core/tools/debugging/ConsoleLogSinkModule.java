package io.github.dp3510.core.tools.debugging;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.logging.LxLogSinkInt;

public class ConsoleLogSinkModule implements LxLogSinkInt {

    // sink internals (ur-12): the console sink IS the stream write target of
    // the logging pipeline; these System.* calls are the sink, not bypasses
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
