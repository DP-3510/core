package io.github.dp3510.core.interfaces.configuration;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// local cancellation policy aspect
public interface LxCancellationConfigurationInt {

    // minimum 0; 0 = engine-mandated checkpoint locations only
    public long getCheckpointIntervalMillis();

    public boolean isCancellationEnabled();

    // per-workload drain budget
    public long getShutdownTimeoutMillis();

    public ProcessingResult<Boolean> validate();
}
