package io.github.dp3510.core.interfaces.progress;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public interface LxProgressTaskInt {

    public ProcessingResult<Boolean> processing(
        LxProgressSessionInt progress
    );
}
