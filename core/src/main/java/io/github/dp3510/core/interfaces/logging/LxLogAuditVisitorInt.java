package io.github.dp3510.core.interfaces.logging;
// java
// mvn
// core
// sdk
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.debugging.audit.LogEntry;

public interface LxLogAuditVisitorInt {

    public ProcessingResult<Boolean> visit(
        LogEntry entry
    );

    public default ProcessingResult<Boolean> visitUnparsable(
        String line
    ) {
        return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Unparsable line visited.", Boolean.TRUE);
    }
}
