package core.interfaces;
// java
// mvn
// own
import core.tools.debugging.ProcessingResult;

public interface LxInterruptibleCommandInt extends LxCommandInt {

    public ProcessingResult<Boolean> interrupt();
}
