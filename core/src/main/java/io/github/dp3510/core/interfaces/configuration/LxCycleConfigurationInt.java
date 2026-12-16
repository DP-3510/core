package io.github.dp3510.core.interfaces.configuration;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.interfaces.execution.LxCycleTerminationConditionInt;

// cycle control aspect; maxCycles -1 = unbounded (capped by the global
// EXECUTION_MODULE_MAX_CYCLES when set), maxDurationMillis 0 = unlimited
public interface LxCycleConfigurationInt {

    public long getMaxCycles();

    public long getCycleIntervalMillis();

    public long getMaxDurationMillis();

    // consumer/global termination condition role; may return null
    public LxCycleTerminationConditionInt getTerminationCondition();

    public ProcessingResult<Boolean> validate();
}
