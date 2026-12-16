package io.github.dp3510.core.interfaces.logging;
// java
import java.nio.file.Path;
// mvn
// core
// sdk
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public interface LxLogFileReaderInt {

    public ProcessingResult<Integer> processing(
        Path file,
        LxLogAuditVisitorInt visitor
    );
}
