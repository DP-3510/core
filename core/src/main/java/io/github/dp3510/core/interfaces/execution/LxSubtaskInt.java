package io.github.dp3510.core.interfaces.execution;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// optional finer-grained unit produced by the task's own iteration
// (per-batch or per-item work inside processTask); executed synchronously
// on the task's worker thread by default, nested under the task progress session
public interface LxSubtaskInt {

    public String getSubtaskId();

    // task-scoped context
    public ProcessingResult<Boolean> processSubtask(
        LxExecutionContextInt context
    );
}
