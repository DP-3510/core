package io.github.dp3510.core.interfaces.logging;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public interface LxLoggerInt {

    public void print(
        String output,
        boolean errorStream
    );

    public void print(
        String output,
        boolean errorStream,
        ProcessingResult.LogStatus logStatus
    );

    public void print(
        String output,
        boolean errorStream,
        ProcessingResult.LogStatus logStatus,
        boolean consoleOutput
    );

    public void printCommandOutput(
        String output
    );

    public void printStreamFailure(
        String message
    );

    public void setSink(
        LxLogSinkInt sink
    );

    public void resetSink();

    public void setFileSink(
        LxLogSinkInt sink
    );

    public void clearFileSink(
        LxLogSinkInt sink
    );
}
