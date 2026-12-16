package io.github.dp3510.core.interfaces.commands;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.interfaces.lifecycle.LxExecutableInt;

public interface LxCommandInt extends LxExecutableInt {

    public void processing();

    // the terminal dispatch contract stays void-based; execute() adapts the
    // command to the generic one-shot work-unit role for non-terminal callers
    @Override
    public default ProcessingResult<Boolean> execute() {
        try {
            processing();

            return ProcessingResult.success(LogStatus.INFO, "The terminal command was processed.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while executing the terminal command.", e);
        }
    }
}
