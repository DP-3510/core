package io.github.dp3510.core.interfaces.performance;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.terminal.LxMetricsRowProviderInt;
import io.github.dp3510.core.interfaces.lifecycle.LxStartableInt;
import io.github.dp3510.core.interfaces.lifecycle.LxStoppableInt;

public interface LxPerformanceMonitorInt extends LxStartableInt, LxStoppableInt, LxMetricsRowProviderInt {

    public boolean isActive();
}
