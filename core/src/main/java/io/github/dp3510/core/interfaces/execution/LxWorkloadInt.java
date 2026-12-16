package io.github.dp3510.core.interfaces.execution;
// java
import java.util.List;
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.interfaces.configuration.LxWorkloadConfigurationInt;

// consumer-submitted top-level execution unit; a workload is a definition,
// not a thread — submitting registers it, running is a separate explicit act
public interface LxWorkloadInt {

    // unique kebab/dot id, used in logs, progress names, module keys
    public String getWorkloadId();

    // human-readable name
    public String getWorkloadName();

    // tasks in declared order; called ONCE PER runWorkload invocation —
    // a fresh list each run (the task set may differ between runs; never cached by the engine)
    public ProcessingResult<List<LxTaskInt>> fetchTasks();

    // may return null -> resolver falls through to defaults
    public LxWorkloadConfigurationInt getConfiguration();

    // consumer-side validation; the engine calls it before run
    public ProcessingResult<Boolean> validate();
}
