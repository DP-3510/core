package io.github.dp3510.core.interfaces;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public interface LxTerminalProgressTaskInt {

    public ProcessingResult<Boolean> processing(
        LxTerminalProgressInt progress
    );
}
