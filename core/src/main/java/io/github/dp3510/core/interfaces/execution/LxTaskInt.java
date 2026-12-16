package io.github.dp3510.core.interfaces.execution;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.interfaces.configuration.LxTaskConfigurationInt;

// schedulable unit inside a workload; executed through the LxTaskProcessorInt
// role — a task object may itself implement it
public interface LxTaskInt {

    // unique within the workload
    public String getTaskId();

    // may return null -> resolver falls through to workload/defaults
    public LxTaskConfigurationInt getConfiguration();

    public ProcessingResult<Boolean> validate();
}
