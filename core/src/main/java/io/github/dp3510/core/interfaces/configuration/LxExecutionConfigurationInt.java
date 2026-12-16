package io.github.dp3510.core.interfaces.configuration;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// composite convenience contract returning all configuration aspects at once;
// LxWorkloadConfigurationInt/LxTaskConfigurationInt extend it. Each aspect
// getter may return null -> that aspect falls through to the next
// configuration level. Implementations are immutable snapshots: typed getters
// only, no setters.
public interface LxExecutionConfigurationInt {

    public LxBatchConfigurationInt getBatch();

    public LxConcurrencyConfigurationInt getConcurrency();

    public LxDataConfigurationInt getData();

    public LxCycleConfigurationInt getCycle();

    public LxResourceConfigurationInt getResource();

    public LxCancellationConfigurationInt getCancellation();

    // validators log their own concrete failure, then return false
    public ProcessingResult<Boolean> validate();
}
