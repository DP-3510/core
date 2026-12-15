package io.github.dp3510.core.interfaces;
// java
// mvn
// own

public interface LxPerformanceMonitorInt extends LxStartableInt, LxStoppableInt, LxMetricsRowProviderInt {

    public boolean isActive();
}
