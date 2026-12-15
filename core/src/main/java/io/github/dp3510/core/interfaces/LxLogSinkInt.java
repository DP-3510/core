package io.github.dp3510.core.interfaces;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public interface LxLogSinkInt {

    public void print(
        String output,
        boolean errorStream
    );

    public default void print(
        String output,
        boolean errorStream,
        ProcessingResult.LogStatus logStatus
    ) {
        print(output, errorStream);
    }
}
