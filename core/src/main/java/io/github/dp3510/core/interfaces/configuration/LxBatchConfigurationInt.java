package io.github.dp3510.core.interfaces.configuration;
// java
// mvn
// own
import io.github.dp3510.core.execution.models.BatchDistributionMode;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// batch generation & distribution aspect
public interface LxBatchConfigurationInt {

    // 0 = unbounded/adaptive
    public int getBatchSize();

    // 0 = no per-cycle cap
    public int getMaxBatchesPerCycle();

    public BatchDistributionMode getBatchDistributionMode();

    public boolean isDynamicRebalanceEnabled();

    public ProcessingResult<Boolean> validate();
}
