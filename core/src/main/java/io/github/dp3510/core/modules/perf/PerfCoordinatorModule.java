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
// Lifecycle (F36): stop() publishes STOPPING for the whole engine-stop
// drain so a concurrent start() is rejected with WARNING; engine SPI
// calls of start() and stop() are additionally serialized through
// ENGINE_CALL_LOCK so an in-flight start can never overlap an
// engine.stop() on the same instance, and ACTIVE is republished only
// while no stop drain is outstanding. The guarantee is "start() may not
// proceed while a stop drain is outstanding" — an engine already started
// by an in-flight start() before the drain began is still stopped by
// that drain because its reservation was in the stop snapshot.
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
    // serializes the unlocked engine.start()/stop() SPI loops of start()
    // and stop() against each other; held ONLY around those loops (never
    // around LIFECYCLE_LOCK sections), so engine calls from the two
    // lifecycle paths can never interleave on the same engine instance
    private final Object ENGINE_CALL_LOCK;
    private final LxPerformanceConstraintsInt PERFORMANCE_CONSTRAINTS;
    private final List<Object> STARTED_ENGINES;

    private volatile boolean ACTIVE;
    // F36 tri-state: true from the moment stop() snapshots the engine
    // set until the engine-stop drain completes; start() rejects while
    // set so it cannot build a second engine-start pass mid-drain
    private volatile boolean STOPPING;

    public PerfCoordinatorModule() {
        this(null);
    }

    public PerfCoordinatorModule(
        LxPerformanceConstraintsInt performanceConstraints
    ) {
        this.LIFECYCLE_LOCK = new Object();
        this.ENGINE_CALL_LOCK = new Object();
        this.PERFORMANCE_CONSTRAINTS = performanceConstraints;
        this.STARTED_ENGINES = new ArrayList<>();

        this.ACTIVE = false;
        this.STOPPING = false;
    }

    // GETTERS & SETTERS
    public boolean isActive() { return this.ACTIVE; }

    // TEST SEAM — exposes the stop-drain window so lifecycle tests can
    // prove start() rejection deterministically instead of racing the
    // drain timing; not part of any contract
    boolean isStopping() { return this.STOPPING; }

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
    // engine SPI calls run OUTSIDE LIFECYCLE_LOCK (T-lock-audit rule):
    // under the lock only registry reads, enable checks, STOPPING checks
    // and STARTED_ENGINES bookkeeping happen; engine.start()/stop() may
    // block or re-enter the coordinator, so they are invoked on the
    // unlocked engine list. The two SPI loops are additionally serialized
    // against each other by ENGINE_CALL_LOCK (F36) so an in-flight
    // start() can never overlap an engine.stop() on the same instance
    public ProcessingResult<Boolean> start() {
        try {
            List<EngineStartRequest> enginesToStart = new ArrayList<>();
            List<Integer> disabledEngineIndexes = new ArrayList<>();
            List<Integer> nonStartableEngineIndexes = new ArrayList<>();
            List<Object> startedEngines = new ArrayList<>();

            synchronized (this.LIFECYCLE_LOCK) {
                // F36: a stop drain is outstanding — starting now would
                // race the engine.stop() calls and could republish
                // ACTIVE after the coordinator reported stopped; the
                // caller may retry after the drain completes
                if (this.STOPPING)
                    return ProcessingResult.error(LogStatus.WARNING, "Cannot start the perf coordinator module because it is stopping.");

                for (int i = 0; i < ENGINE_COUNT; i++) {
                    Object engine = fetchEngine(i);

                    if (engine == null)
                        continue;

                    if (this.STARTED_ENGINES.contains(engine))
                        continue;

                    if (!isEngineEnabled(i)) {
                        disabledEngineIndexes.add(Integer.valueOf(i));
                        continue;
                    }

                    if (!(engine instanceof LxStartableInt)) {
                        nonStartableEngineIndexes.add(Integer.valueOf(i));
                        continue;
                    }

                    // reserve the slot before the unlocked start() call so
                    // a concurrent start() cannot pick the same engine up
                    // twice; a failed start removes the reservation below
                    this.STARTED_ENGINES.add(engine);
                    enginesToStart.add(new EngineStartRequest(i, engine));
                }
            }

            for (int i = 0; i < disabledEngineIndexes.size(); i++)
                ProcessingResult.success(LogStatus.INFO, "The perf engine [" + ENGINE_NAMES[disabledEngineIndexes.get(i).intValue()] + "] is disabled by configuration; it was not started.", true);

            for (int i = 0; i < nonStartableEngineIndexes.size(); i++)
                ProcessingResult.error(LogStatus.WARNING, "The perf engine [" + ENGINE_NAMES[nonStartableEngineIndexes.get(i).intValue()] + "] does not implement LxStartableInt; coordinator-managed start was skipped.");

            boolean allEnginesWereStarted = true;

            if (enginesToStart.isEmpty()) {
                // nothing to start — no engine SPI means no need to
                // serialize against stop()'s drain; republish ACTIVE
                // only while no stop is outstanding (F36)
                synchronized (this.LIFECYCLE_LOCK) {
                    if (!this.STOPPING)
                        this.ACTIVE = true;
                }
            }
            else {
                // ENGINE_CALL_LOCK serializes this loop against stop()'s
                // engine-stop loop: whichever lifecycle call holds it runs
                // its engine SPI calls to completion first, so engine
                // start()/stop() never overlap on the same instance
                synchronized (this.ENGINE_CALL_LOCK) {
                    for (int i = 0; i < enginesToStart.size(); i++) {
                        EngineStartRequest startRequest = enginesToStart.get(i);
                        Object engine = startRequest.ENGINE;
                        ProcessingResult<Boolean> engineStartResult = null;

                        try {
                            engineStartResult = ((LxStartableInt) engine).start();
                        }
                        catch (Exception engineException) {
                            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while starting the perf engine [" + ENGINE_NAMES[startRequest.ENGINE_INDEX] + "].", engineException);
                        }

                        if (engineStartResult == null || !engineStartResult.getSuccess()) {
                            allEnginesWereStarted = false;

                            synchronized (this.LIFECYCLE_LOCK) {
                                this.STARTED_ENGINES.remove(engine);
                            }

                            continue;
                        }

                        startedEngines.add(engine);
                    }

                    synchronized (this.LIFECYCLE_LOCK) {
                        // F36: publish ACTIVE only while no stop drain is
                        // outstanding — a stop() that set STOPPING while
                        // this start was inside ENGINE_CALL_LOCK owns the
                        // cleanup (its snapshot already contains every
                        // reserved engine, so the drain stops whatever this
                        // loop just started) and must not see ACTIVE
                        // republished behind its back
                        if (!this.STOPPING) {
                            this.ACTIVE = true;

                            // a stop() that overlapped this start cleared
                            // STARTED_ENGINES mid-flight; re-track the engines
                            // whose start() succeeded so the next stop()
                            // still reaches them. Entries already present
                            // (the normal non-overlapped path) are kept —
                            // the contains-check makes re-adding a no-op
                            for (int i = 0; i < startedEngines.size(); i++) {
                                Object startedEngine = startedEngines.get(i);

                                if (!this.STARTED_ENGINES.contains(startedEngine))
                                    this.STARTED_ENGINES.add(startedEngine);
                            }
                        }
                    }
                }
            }

            if (!allEnginesWereStarted)
                return ProcessingResult.error(LogStatus.ERROR, "The perf coordinator started with one or more engine failures.");

            return ProcessingResult.success(LogStatus.INFO, "The perf coordinator module was started.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while starting the perf coordinator module.", e);
        }
    }

    public ProcessingResult<Boolean> stop() {
        try {
            List<Object> enginesToStop;

            synchronized (this.LIFECYCLE_LOCK) {
                // F36: a stop drain is already outstanding — a second
                // stop() must not snapshot an empty engine set and
                // report success while the first drain still runs
                if (this.STOPPING)
                    return ProcessingResult.error(LogStatus.WARNING, "Cannot stop the perf coordinator module because it is stopping.");

                // reverse dependency order: adaptive → gc → memory → metrics
                enginesToStop = new ArrayList<>(this.STARTED_ENGINES);
                this.STARTED_ENGINES.clear();
                this.ACTIVE = false;
                this.STOPPING = true;
            }

            boolean allEnginesWereStopped = true;

            // ENGINE_CALL_LOCK serializes this loop against start()'s
            // engine-start loop (F36); STOPPING is cleared in finally so
            // start() stays rejected even on the error path
            try {
                synchronized (this.ENGINE_CALL_LOCK) {
                    for (int i = enginesToStop.size() - 1; i >= 0; i--) {
                        Object engine = enginesToStop.get(i);

                        if (!(engine instanceof LxStoppableInt))
                            continue;

                        ProcessingResult<Boolean> engineStopResult = null;

                        try {
                            engineStopResult = ((LxStoppableInt) engine).stop();
                        }
                        catch (Exception engineException) {
                            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while stopping the perf engine [" + fetchEngineName(engine) + "].", engineException);
                        }

                        if (engineStopResult == null || !engineStopResult.getSuccess()) {
                            allEnginesWereStopped = false;
                            ProcessingResult.error(LogStatus.WARNING, "The perf engine [" + fetchEngineName(engine) + "] reported a stop failure; the remaining engines were still stopped.");
                        }
                    }
                }
            }
            finally {
                synchronized (this.LIFECYCLE_LOCK) {
                    this.STOPPING = false;
                }
            }

            if (!allEnginesWereStopped)
                return ProcessingResult.error(LogStatus.ERROR, "The perf coordinator stopped with one or more engine failures.");

            return ProcessingResult.success(LogStatus.INFO, "The perf coordinator module was stopped.", true);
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

    // best-effort slot name for stop-failure logging; the engine may have
    // been swapped out of its typed-module slot since it was started, so
    // identity misses degrade to "UNKNOWN" instead of throwing
    private String fetchEngineName(
        Object engine
    ) {
        try {
            for (int i = 0; i < ENGINE_COUNT; i++) {
                if (fetchEngine(i) == engine)
                    return ENGINE_NAMES[i];
            }

            return "UNKNOWN";
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the perf engine name.", e);
            return "UNKNOWN";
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

    // local pairing of the engine slot index with the resolved engine so
    // the unlocked start() loop can still name the slot on failure
    private static final class EngineStartRequest {

        private final int ENGINE_INDEX;
        private final Object ENGINE;

        private EngineStartRequest(
            int engineIndex,
            Object engine
        ) {
            this.ENGINE_INDEX = engineIndex;
            this.ENGINE = engine;
        }
    }
}
