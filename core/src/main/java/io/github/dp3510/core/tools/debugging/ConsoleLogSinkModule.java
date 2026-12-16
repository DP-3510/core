package io.github.dp3510.core.tools.debugging;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.logging.LxLogSinkInt;

public class ConsoleLogSinkModule implements LxLogSinkInt {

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
