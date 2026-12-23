package io.github.dp3510.core.modules.perf;
// java
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.performance.LxPerformanceConstraintsInt;
import io.github.dp3510.core.modules.PerformanceTuningModule;

// live perf-ceiling contract (sections/07 §2, §4, §5) — PERF-03 impl of
// LxPerformanceConstraintsInt, registered as a typed module for the EXE-05
// resolver composed clamp and the EXE-07 worker-pool acquirePermit live
// re-read (tighten-only mid-run). Delegates to the immutable
// PerformanceTuningModule values; null-tolerant — every getter returns 0
// (unconstrained; PERF_DEFAULT_WORKER_PRIORITY 0 = inherit JVM default)
// when the tuning config is absent.
public class PerformanceConstraintsModule implements LxPerformanceConstraintsInt {

    private final PerformanceTuningModule PERFORMANCE_TUNING_MODULE;

    public PerformanceConstraintsModule() {
        this(null);
    }

    public PerformanceConstraintsModule(
        PerformanceTuningModule performanceTuningModule
    ) {
        this.PERFORMANCE_TUNING_MODULE = performanceTuningModule;
    }

    // int getters: 0 = unconstrained per the contract
    public int getMaxWorkerThreads() {
        PerformanceTuningModule tuningModule = fetchTuningModule();

        if (tuningModule == null)
            return 0;

        return tuningModule.PERF_MAX_WORKER_THREADS;
    }

    public int getMaxRealCores() {
        PerformanceTuningModule tuningModule = fetchTuningModule();

        if (tuningModule == null)
            return 0;

        return tuningModule.PERF_MAX_REAL_CORES;
    }

    public int getReservedCores() {
        PerformanceTuningModule tuningModule = fetchTuningModule();

        if (tuningModule == null)
            return 0;

        return tuningModule.PERF_RESERVED_CORES;
    }

    public int getDefaultWorkerPriority() {
        PerformanceTuningModule tuningModule = fetchTuningModule();

        if (tuningModule == null)
            return 0;

        return tuningModule.PERF_DEFAULT_WORKER_PRIORITY;
    }

    // adaptive-policy-targets s6 (K2) — live read of the REGISTERED
    // tuning module per call (not the ctor-latched instance) so a
    // performance-tuning-module rebuild via $ rb-modules is picked up
    // without rebuilding this module; the ctor-injected module is the
    // fallback for contexts where no tuning module is registered
    // (tests, pre-assembly). 0 = unconstrained -> the consumer's
    // built-in cap applies
    @Override
    public long getAdaptiveMaxSchedulingDelayMillis() {
        PerformanceTuningModule tuningModule = ModuleManager.getPerformanceTuningModule();

        if (tuningModule == null)
            tuningModule = this.PERFORMANCE_TUNING_MODULE;

        if (tuningModule == null)
            return 0L;

        return tuningModule.PERF_ADAPTIVE_MAX_SCHEDULING_DELAY_MILLIS;
    }

    // TOOLS
    private PerformanceTuningModule fetchTuningModule() {
        if (this.PERFORMANCE_TUNING_MODULE != null)
            return this.PERFORMANCE_TUNING_MODULE;

        // live fallback: pick up the config when it was registered after this
        // module was constructed (null-tolerant → unlimited defaults)
        return ModuleManager.getPerformanceTuningModule();
    }
}
