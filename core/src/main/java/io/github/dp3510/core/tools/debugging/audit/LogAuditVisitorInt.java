package io.github.dp3510.core.tools.debugging.audit;
// java
// mvn
// core
// sdk
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public interface LogAuditVisitorInt {

    ProcessingResult<Boolean> visit(
        LogEntry entry
    );

    default ProcessingResult<Boolean> visitUnparsable(
        String line
    ) {
        return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Unparsable line visited.", Boolean.TRUE);
    }
}
