package io.github.dp3510.core.interfaces.configuration;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// parallelism wishes aspect — requests are clamped by the composed ceiling
// formula; preferredWorkerCount is a hint only, never authoritative
public interface LxConcurrencyConfigurationInt {

    // 0 = unspecified — falls through to the workload level, then core defaults
    public int getMaxParallelTasks();

    // 0 = unspecified
    public int getMaxParallelSubtasks();

    // 0 = no preference; hint only, never authoritative
    public int getPreferredWorkerCount();

    public ProcessingResult<Boolean> validate();
}
