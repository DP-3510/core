package io.github.dp3510.core.interfaces.execution;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// role interface composed by the task implementation; the engine dispatches
// processTask on the resolved task-scoped execution context. A task that does
// not implement this role is rejected at validation
public interface LxTaskProcessorInt {

    public ProcessingResult<Boolean> processTask(
        LxExecutionContextInt context
    );
}
