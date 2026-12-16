package io.github.dp3510.core.modules.perf;
// java
import java.util.ArrayList;
import java.util.List;
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.performance.LxAdaptivePolicyInt;
import io.github.dp3510.core.interfaces.performance.LxGcMonitoringInt;
import io.github.dp3510.core.interfaces.performance.LxMemoryManagementInt;
import io.github.dp3510.core.interfaces.performance.LxPerfMetricsInt;
import io.github.dp3510.core.interfaces.performance.LxPerfModuleInt;
import io.github.dp3510.core.interfaces.performance.LxPerformanceConstraintsInt;
import io.github.dp3510.core.interfaces.lifecycle.LxStartableInt;
import io.github.dp3510.core.interfaces.lifecycle.LxStoppableInt;
import io.github.dp3510.core.modules.PerformanceTuningModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// perf-module umbrella (sections/07 §2, §5) — PERF-03 impl of LxPerfModuleInt;
// thin lifecycle owner for the four perf runtime engines. Engines resolve
// live from ModuleManager typed-module slots (registered independently per
// §5) in dependency order — metrics → memory → gc → adaptive — and stop in
// reverse. Engines MUST implement LxStartableInt/LxStoppableInt to
// participate in coordinator-managed lifecycle; an engine without them is
// skipped with a warning (its own assembly may still start it).
// start() is re-entrant: engines registered after the first start are
// picked up by the next start() call, so PERF-04+ assembly steps may call
// ModuleManager.getPerfModule().start() again once their engine is
// registered. Disabled-config engines are never started — no threads.
public class PerfCoordinatorModule implements LxPerfModuleInt {

    // engine slots in dependency start order: metrics → memory → gc →
    // adaptive; stop() walks the started list in reverse
    private static final int ENGINE_PERF_METRICS = 0;
    private static final int ENGINE_MEMORY_MANAGEMENT = 1;
    private static final int ENGINE_GC_MONITORING = 2;
    private static final int ENGINE_ADAPTIVE_POLICY = 3;
    private static final int ENGINE_COUNT = 4;

    private static final String[] ENGINE_NAMES = {
        "PERF_METRICS",
        "MEMORY_MANAGEMENT",
        "GC_MONITORING",
        "ADAPTIVE_POLICY"
    };

    private static final PerformanceTuningModule DEFAULT_TUNING_MODULE = new PerformanceTuningModule();

    private final Object LIFECYCLE_LOCK;
    private final LxPerformanceConstraintsInt PERFORMANCE_CONSTRAINTS;
    private final List<Object> STARTED_ENGINES;

    private volatile boolean ACTIVE;

    public PerfCoordinatorModule() {
        this(null);
    }

    public PerfCoordinatorModule(
        LxPerformanceConstraintsInt performanceConstraints
    ) {
        this.LIFECYCLE_LOCK = new Object();
        this.PERFORMANCE_CONSTRAINTS = performanceConstraints;
        this.STARTED_ENGINES = new ArrayList<>();

        this.ACTIVE = false;
    }

    // GETTERS & SETTERS
    public boolean isActive() { return this.ACTIVE; }

    // engines resolve live so late PERF-04+ registrations and
    // replaceModule swaps stay visible; null until assembled
    public LxPerfMetricsInt getPerfMetrics() {
        return ModuleManager.getModule(LxPerfMetricsInt.class);
    }

    public LxMemoryManagementInt getMemoryManagement() {
        return ModuleManager.getModule(LxMemoryManagementInt.class);
    }

    public LxGcMonitoringInt getGcMonitoring() {
        return ModuleManager.getModule(LxGcMonitoringInt.class);
    }

    public LxAdaptivePolicyInt getAdaptivePolicy() {
        return ModuleManager.getModule(LxAdaptivePolicyInt.class);
    }

    public LxPerformanceConstraintsInt getPerformanceConstraints() {
        LxPerformanceConstraintsInt performanceConstraints = this.PERFORMANCE_CONSTRAINTS;

        if (performanceConstraints != null)
            return performanceConstraints;

        return ModuleManager.getModule(LxPerformanceConstraintsInt.class);
    }

    // LIFECYCLE
    public ProcessingResult<Boolean> start() {
        try {
            synchronized (this.LIFECYCLE_LOCK) {
                boolean allEnginesWereStarted = true;

                for (int i = 0; i < ENGINE_COUNT; i++) {
                    Object engine = fetchEngine(i);

                    if (engine == null)
                        continue;

                    if (this.STARTED_ENGINES.contains(engine))
                        continue;

                    if (!isEngineEnabled(i)) {
                        ProcessingResult.success(LogStatus.INFO, "The perf engine [" + ENGINE_NAMES[i] + "] is disabled by configuration; it was not started.", true);
                        continue;
                    }

                    if (!(engine instanceof LxStartableInt)) {
                        ProcessingResult.error(LogStatus.WARNING, "The perf engine [" + ENGINE_NAMES[i] + "] does not implement LxStartableInt; coordinator-managed start was skipped.");
                        continue;
                    }

                    ProcessingResult<Boolean> engineStartResult = ((LxStartableInt) engine).start();

                    if (engineStartResult == null || !engineStartResult.getSuccess()) {
                        allEnginesWereStarted = false;
                        continue;
                    }

                    this.STARTED_ENGINES.add(engine);
                }

                this.ACTIVE = true;

                if (!allEnginesWereStarted)
                    return ProcessingResult.error(LogStatus.ERROR, "The perf coordinator started with one or more engine failures.");

                return ProcessingResult.success(LogStatus.INFO, "The perf coordinator module was started.", true);
            }
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while starting the perf coordinator module.", e);
        }
    }

    public ProcessingResult<Boolean> stop() {
        try {
            synchronized (this.LIFECYCLE_LOCK) {
                // reverse dependency order: adaptive → gc → memory → metrics
                for (int i = this.STARTED_ENGINES.size() - 1; i >= 0; i--) {
                    Object engine = this.STARTED_ENGINES.get(i);

                    if (!(engine instanceof LxStoppableInt))
                        continue;

                    ((LxStoppableInt) engine).stop();
                }

                this.STARTED_ENGINES.clear();
                this.ACTIVE = false;

                return ProcessingResult.success(LogStatus.INFO, "The perf coordinator module was stopped.", true);
            }
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while stopping the perf coordinator module.", e);
        }
    }

    // TOOLS
    private Object fetchEngine(
        int engineIndex
    ) {
        switch (engineIndex) {
            case ENGINE_PERF_METRICS:        return getPerfMetrics();
            case ENGINE_MEMORY_MANAGEMENT:   return getMemoryManagement();
            case ENGINE_GC_MONITORING:       return getGcMonitoring();
            case ENGINE_ADAPTIVE_POLICY:     return getAdaptivePolicy();
            default:                         return null;
        }
    }

    // config gates owned by the coordinator so a disabled engine never
    // starts threads; memory sampling has no enable flag (always-on
    // sampler) and absent tuning config degrades to module defaults
    private boolean isEngineEnabled(
        int engineIndex
    ) {
        PerformanceTuningModule tuningModule = ModuleManager.getPerformanceTuningModule();

        if (tuningModule == null)
            tuningModule = DEFAULT_TUNING_MODULE;

        switch (engineIndex) {
            case ENGINE_PERF_METRICS:        return tuningModule.PERF_WORKLOAD_METRICS_ENABLED;
            case ENGINE_MEMORY_MANAGEMENT:   return true;
            case ENGINE_GC_MONITORING:       return tuningModule.PERF_GC_MONITOR_ENABLED;
            case ENGINE_ADAPTIVE_POLICY:     return tuningModule.PERF_ADAPTIVE_ENABLED;
            default:                         return false;
        }
    }
}
