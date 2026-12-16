package io.github.dp3510.core.interfaces.configuration;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// memory/CPU/resource budgets aspect — advisory to the perf module; core
// enforces only the hard safety ceilings from the global execution module
public interface LxResourceConfigurationInt {

    public int getMaxHeapPercent();

    // 0 = no explicit direct-memory budget
    public long getMaxDirectMemoryMb();

    // 0 = no preference; 0..1 advisory hint
    public double getCpuShare();

    public boolean isGcPressureAdaptive();

    public ProcessingResult<Boolean> validate();
}
