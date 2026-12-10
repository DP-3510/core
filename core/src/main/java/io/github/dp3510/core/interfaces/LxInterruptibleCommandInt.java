package io.github.dp3510.core.interfaces;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public interface LxInterruptibleCommandInt extends LxCommandInt {

    public ProcessingResult<Boolean> interrupt();
}
