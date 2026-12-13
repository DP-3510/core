package io.github.dp3510.core.interfaces;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public interface LxPerformanceMonitorInt {

    public ProcessingResult<LxPerformanceMonitorInt> processing();

    public ProcessingResult<Boolean> stop();

    public boolean isActive();
}
