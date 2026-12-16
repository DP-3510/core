package io.github.dp3510.core.interfaces.performance;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.terminal.LxMetricsRowProviderInt;
import io.github.dp3510.core.interfaces.lifecycle.LxStartableInt;
import io.github.dp3510.core.interfaces.lifecycle.LxStoppableInt;

/**
 * Performance monitor contract: the live performance display module —
 * startable/stoppable and a provider of metrics rows for the terminal
 * stats display.
 *
 * @since 2.0.0-beta
 */
public interface LxPerformanceMonitorInt extends LxStartableInt, LxStoppableInt, LxMetricsRowProviderInt {

    /**
     * @return {@code true} while the performance monitor is running
     */
    public boolean isActive();
}
