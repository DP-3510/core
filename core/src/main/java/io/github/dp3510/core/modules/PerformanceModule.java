package io.github.dp3510.core.modules;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.configuration.LxConfigurableInt;

public class PerformanceModule implements LxConfigurableInt {

    public final boolean PERF_STATS_LOG_ENABLED;
    public final long PERF_STATS_LOG_INTERVAL_MS;

    public final boolean ARE_SET;

    public PerformanceModule() {
        this.PERF_STATS_LOG_ENABLED = true;
        this.PERF_STATS_LOG_INTERVAL_MS = 60000;

        this.ARE_SET = false;
    }

    public PerformanceModule(
        boolean PERF_STATS_LOG_ENABLED,
        long PERF_STATS_LOG_INTERVAL_MS
    ) {
        this.PERF_STATS_LOG_ENABLED = PERF_STATS_LOG_ENABLED;
        this.PERF_STATS_LOG_INTERVAL_MS = PERF_STATS_LOG_INTERVAL_MS;

        this.ARE_SET = true;
    }
}
