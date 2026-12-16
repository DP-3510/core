package io.github.dp3510.core.interfaces.logging;
// java
// mvn
// core
// sdk
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.audit.LogEntry;

public interface LxLogLineParserInt {

    public ProcessingResult<LogEntry> processing(
        String line
    );
}
