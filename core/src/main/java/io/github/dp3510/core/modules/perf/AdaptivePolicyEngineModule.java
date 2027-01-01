package io.github.dp3510.core.modules.perf;
// java
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.performance.LxAdaptiveDirectiveConsumerInt;
import io.github.dp3510.core.interfaces.performance.LxAdaptivePolicyInt;
import io.github.dp3510.core.interfaces.performance.LxGcMonitoringInt;
import io.github.dp3510.core.interfaces.performance.LxMemoryManagementInt;
import io.github.dp3510.core.interfaces.performance.LxPerformanceConstraintsInt;
import io.github.dp3510.core.interfaces.lifecycle.LxStartableInt;
import io.github.dp3510.core.interfaces.lifecycle.LxTeardownInt;
import io.github.dp3510.core.interfaces.lifecycle.TeardownOwnership;
import io.github.dp3510.core.modules.PerformanceTuningModule;
import io.github.dp3510.core.modules.perf.models.AdaptiveDirective;
import io.github.dp3510.core.modules.perf.models.AdaptiveEvaluationResult;
import io.github.dp3510.core.modules.perf.models.GcStatsSnapshot;
import io.github.dp3510.core.modules.perf.models.MemoryPressureState;
import io.github.dp3510.core.modules.perf.models.MemorySample;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// adaptive policy engine (sections/08 §3) — PERF-06 impl of
// LxAdaptivePolicyInt; implements LxStartableInt/LxTeardownInt so
// PerfCoordinatorModule manages its lifecycle (started only when
// PERF_ADAPTIVE_ENABLED — the dangerous-feature default is OFF). Owns
// the AdaptivePolicyEngine decision core and the daemon scheduler
// "perf-adaptive-engine" ticking every
// PERF_ADAPTIVE_CHECK_INTERVAL_MS. Each tick reads the memory engine's
// latest MemorySample + pressure state (LxMemoryManagementInt) and the
// GC engine's rolling snapshot (LxGcMonitoringInt — JVM-wide
// collections/minute annotates directive reasons; GC events are never
// attributed to a workload), resolves the perf ceilings through
// LxPerformanceConstraintsInt, and stores emitted directives in a
// bounded-by-cooldown registry keyed by (target, scopeId). Directives
// carry scopeId=null (global scope) until the PERF-10 facade / engine
// scope markers attribute them to workloads; suggestedValues are
// pre-clamped by the composed formula and the EXE-05 resolver
// re-clamps at apply time — this module never mutates engine internals.
// Pull API fetchActiveDirectives never returns expired directives and
// lazily purges them from the registry (PERF-06 review finding —
// expired entries were previously kept until overwritten); push API
// registerDirectiveConsumer accepts at most one consumer,
// invoked on the engine thread (implementations must return quickly).
// Lifecycle (F33/F36): stop() publishes STOPPING for the whole bounded
// scheduler drain so a concurrent start() is rejected with WARNING
// instead of building a second scheduler; the guarantee is "start()
// may not proceed while a stop drain is outstanding" — an engineTick
// already past its ACTIVE check may still run to completion inside the
// drain window by design (bounded by shutdownNow + the force await).
public class AdaptivePolicyEngineModule implements LxAdaptivePolicyInt, LxStartableInt, LxTeardownInt {

    // VARIABLES
    private static final long DEFAULT_CHECK_INTERVAL_MS = 10000L;
    private static final long MIN_CHECK_INTERVAL_MS = 100L;
    private static final long SCHEDULER_SHUTDOWN_DRAIN_MS = 1000L;
    private static final long SCHEDULER_SHUTDOWN_FORCE_AWAIT_MS = 1000L;
    private static final PerformanceTuningModule DEFAULT_TUNING_MODULE = new PerformanceTuningModule();

    private final Object LIFECYCLE_LOCK;
    private final Object REGISTRY_LOCK;
    private final AdaptivePolicyEngine ENGINE;
    private final PerformanceTuningModule PERFORMANCE_TUNING_MODULE;
    private final Map<String, AdaptiveDirective> DIRECTIVE_REGISTRY;

    private volatile ScheduledExecutorService engineScheduler;
    private volatile LxAdaptiveDirectiveConsumerInt DIRECTIVE_CONSUMER;
    private volatile boolean ACTIVE;
    // F36 tri-state: true from the moment stop() detaches the scheduler
    // until the bounded drain completes; start() rejects while set
    private volatile boolean STOPPING;
    private volatile boolean MEMORY_INPUT_WARNED;
    // TEST SEAM — when set, the stop drain holds STOPPING open until the
    // latch fires (bounded) so lifecycle tests can observe the drain
    // window deterministically instead of racing wall-clock drain
    // timing; null in production
    private volatile CountDownLatch DRAIN_HOLD;

    // CONSTRUCTORS
    public AdaptivePolicyEngineModule() {
        this(null, null);
    }

    public AdaptivePolicyEngineModule(
        PerformanceTuningModule performanceTuningModule
    ) {
        this(performanceTuningModule, null);
    }

    public AdaptivePolicyEngineModule(
        PerformanceTuningModule performanceTuningModule,
        AdaptivePolicyEngine adaptivePolicyEngine
    ) {
        this.LIFECYCLE_LOCK = new Object();
        this.REGISTRY_LOCK = new Object();
        this.ENGINE = adaptivePolicyEngine == null ? new AdaptivePolicyEngine() : adaptivePolicyEngine;
        this.PERFORMANCE_TUNING_MODULE = performanceTuningModule;
        this.DIRECTIVE_REGISTRY = new LinkedHashMap<>();

        this.engineScheduler = null;
        this.DIRECTIVE_CONSUMER = null;
        this.ACTIVE = false;
        this.STOPPING = false;
        this.MEMORY_INPUT_WARNED = false;
        this.DRAIN_HOLD = null;
    }

    // GETTERS & SETTERS
    public boolean isActive() { return this.ACTIVE; }

    // TEST SEAM — exposes the stop-drain window so lifecycle tests can
    // prove start() rejection deterministically instead of racing the
    // drain timing; not part of any contract
    boolean isStopping() { return this.STOPPING; }

    // TEST SEAM — arms the drain hold consumed by the next stop(); the
    // latch must be counted down by the test or the drain ends after the
    // bounded wait; not part of any contract
    void holdDrainForTest(
        CountDownLatch drainHold
    ) {
        this.DRAIN_HOLD = drainHold;
    }

    // LIFECYCLE
    public ProcessingResult<Boolean> start() {
        try {
            long checkIntervalMs = fetchCheckIntervalMs();
            ScheduledExecutorService scheduler;

            synchronized (this.LIFECYCLE_LOCK) {
                // F36: a stop drain is outstanding — starting now would
                // race the old scheduler's termination and could leave
                // two schedulers alive; the caller may retry after the
                // drain completes
                if (this.STOPPING)
                    return ProcessingResult.error(LogStatus.WARNING, "Cannot start the adaptive policy engine module because it is stopping.");

                if (this.ACTIVE)
                    return ProcessingResult.error(LogStatus.WARNING, "Cannot start the adaptive policy engine module because it is already active.");

                scheduler = createEngineScheduler();
                scheduler.scheduleAtFixedRate(new Runnable() {
                    @Override
                    public void run() {
                        engineTick();
                    }
                }, checkIntervalMs, checkIntervalMs, TimeUnit.MILLISECONDS);

                this.engineScheduler = scheduler;
                this.ACTIVE = true;
            }

            return ProcessingResult.success(LogStatus.MESSAGE, "The adaptive policy engine module was started; check interval [" + checkIntervalMs + "] ms.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while starting the adaptive policy engine module.", e);
        }
    }

    // lifecycle-hardening b-03 — teardown ownership: perf/monitoring
    // infrastructure is CORE_INFRA; the declared CORE_INFRA/0 matches
    // the walk's former undeclared default exactly, so shutdown order
    // is unchanged — only the one-time migration WARNING goes away
    @Override
    public TeardownOwnership teardownOwnership() {
        return TeardownOwnership.CORE_INFRA;
    }

    public ProcessingResult<Boolean> stop() {
        try {
            ScheduledExecutorService schedulerSnapshot;

            synchronized (this.LIFECYCLE_LOCK) {
                if (!this.ACTIVE)
                    return ProcessingResult.error(LogStatus.WARNING, "Cannot stop the adaptive policy engine module because it is not active.");

                this.ACTIVE = false;
                this.STOPPING = true;
                schedulerSnapshot = this.engineScheduler;
                this.engineScheduler = null;
            }

            // F33: bounded drain — a live engineTick finishes inside the
            // drain window; a hung tick is interrupted through
            // shutdownNow and given one short bounded wait, so stop()
            // never returns while leaving an unbounded scheduler behind.
            // STOPPING stays set for the whole drain and is cleared in
            // finally so start() stays rejected even on the error path
            try {
                if (schedulerSnapshot != null)
                    shutdownEngineScheduler(schedulerSnapshot);

                // TEST SEAM — a held drain keeps STOPPING set so tests
                // can observe the rejection window; bounded so a leaked
                // latch cannot wedge stop() forever
                CountDownLatch drainHold = this.DRAIN_HOLD;

                if (drainHold != null) {
                    try {
                        drainHold.await(60L, TimeUnit.SECONDS);
                    }
                    catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
            }
            finally {
                synchronized (this.LIFECYCLE_LOCK) {
                    this.STOPPING = false;
                }
            }

            return ProcessingResult.success(LogStatus.MESSAGE, "The adaptive policy engine module was stopped.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while stopping the adaptive policy engine module.", e);
        }
    }

    // READ — pull side of the directive channel (sections/08 §3.2);
    // scopeId null/empty selects global-scope directives; expired
    // directives are filtered out on every read
    public ProcessingResult<List<AdaptiveDirective>> fetchActiveDirectives(
        String scopeId
    ) {
        try {
            long nowNanos = System.nanoTime();
            List<AdaptiveDirective> registrySnapshot = new ArrayList<>();

            synchronized (this.REGISTRY_LOCK) {
                // lazy eviction — expired entries are dropped on every
                // read so scoped directives cannot grow the registry
                // without bound between re-registrations (PERF-06 review);
                // purge is plain map mutation, no result construction
                purgeExpiredDirectives(nowNanos);

                registrySnapshot.addAll(this.DIRECTIVE_REGISTRY.values());
            }

            List<AdaptiveDirective> activeDirectives = new ArrayList<>();

            for (int i = 0; i < registrySnapshot.size(); i++) {
                AdaptiveDirective directive = registrySnapshot.get(i);

                if (directive.getExpiresAtNanos() <= nowNanos)
                    continue;

                if (!scopeMatches(directive.getScopeId(), scopeId))
                    continue;

                activeDirectives.add(directive);
            }

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The active adaptive directives were fetched; count [" + activeDirectives.size() + "].", activeDirectives);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching the active adaptive directives.", e);
        }
    }

    // PUSH — registers the single engine-side consumer; null clears the
    // registration (sections/08 §3.2)
    public ProcessingResult<Boolean> registerDirectiveConsumer(
        LxAdaptiveDirectiveConsumerInt consumer
    ) {
        try {
            this.DIRECTIVE_CONSUMER = consumer;

            if (consumer == null)
                return ProcessingResult.success(LogStatus.INFO, "The adaptive directive consumer was cleared.", true);

            return ProcessingResult.success(LogStatus.INFO, "The adaptive directive consumer was registered.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while registering the adaptive directive consumer.", e);
        }
    }

    // TOOLS
    private void engineTick() {
        try {
            if (!this.ACTIVE)
                return;

            PerformanceTuningModule tuningModule = fetchTuningModule();

            // defensive gate — PerfCoordinatorModule already skips the
            // start when PERF_ADAPTIVE_ENABLED=false, but a manually
            // started module must not evaluate either
            if (!tuningModule.PERF_ADAPTIVE_ENABLED)
                return;

            AdaptiveEvaluationInput input = fetchEvaluationInput();

            if (input == null)
                return;

            LxPerformanceConstraintsInt performanceConstraints = ModuleManager.getModule(LxPerformanceConstraintsInt.class);

            AdaptiveEvaluationResult evaluationResult = this.ENGINE.evaluate(
                tuningModule,
                input.heapUsedPercent,
                input.memoryPressureState,
                input.gcCollectionsPerMinute,
                performanceConstraints,
                System.nanoTime()
            );

            if (evaluationResult == null)
                return;

            if (evaluationResult.isOscillationFreezeTriggered())
                ProcessingResult.error(LogStatus.WARNING, "The adaptive policy froze adjustments for one window because the direction reversal limit was reached; heap [" + input.heapUsedPercent + "]%.");

            List<AdaptiveDirective> directives = evaluationResult.getDirectives();

            if (directives == null || directives.isEmpty())
                return;

            for (int i = 0; i < directives.size(); i++) {
                AdaptiveDirective directive = directives.get(i);

                if (directive == null)
                    continue;

                registerDirective(directive);
                pushDirective(directive);
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while running the adaptive policy engine tick.", e);
        }
    }

    private AdaptiveEvaluationInput fetchEvaluationInput() {
        try {
            LxMemoryManagementInt memoryManagement = ModuleManager.getModule(LxMemoryManagementInt.class);

            if (memoryManagement == null) {
                warnMemoryInputMissing("no memory management module is registered");
                return null;
            }

            ProcessingResult<MemorySample> sampleResult = memoryManagement.fetchLatestSample();

            if (!sampleResult.getSuccess() || sampleResult.getData() == null)
                return null;

            MemorySample memorySample = sampleResult.getData();
            double heapUsedPercent = memorySample.getHeapUsedPercent();

            if (heapUsedPercent < 0.0)
                return null;

            MemoryPressureState memoryPressureState = MemoryPressureState.NORMAL;
            ProcessingResult<MemoryPressureState> pressureResult = memoryManagement.fetchPressureState();

            if (pressureResult.getSuccess() && pressureResult.getData() != null)
                memoryPressureState = pressureResult.getData();

            // GC stats are JVM-wide context for the directive reason —
            // absent GC controller or failed snapshot degrades to
            // "unavailable" (-1), never blocks evaluation
            double gcCollectionsPerMinute = -1.0;
            LxGcMonitoringInt gcMonitoring = ModuleManager.getModule(LxGcMonitoringInt.class);

            if (gcMonitoring != null) {
                ProcessingResult<GcStatsSnapshot> gcSnapshotResult = gcMonitoring.fetchGcStatsSnapshot();

                if (gcSnapshotResult.getSuccess() && gcSnapshotResult.getData() != null)
                    gcCollectionsPerMinute = gcSnapshotResult.getData().getCollectionsPerMinute();
            }

            return new AdaptiveEvaluationInput(heapUsedPercent, memoryPressureState, gcCollectionsPerMinute);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching the adaptive evaluation input.", e);
            return null;
        }
    }

    private void warnMemoryInputMissing(
        String detail
    ) {
        try {
            if (this.MEMORY_INPUT_WARNED)
                return;

            this.MEMORY_INPUT_WARNED = true;
            ProcessingResult.error(LogStatus.WARNING, "The adaptive policy engine skipped evaluation because " + detail + "; the memory management engine is required input.");
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while logging the missing adaptive input warning.", e);
        }
    }

    private void registerDirective(
        AdaptiveDirective directive
    ) {
        try {
            String registryKey = directive.getTarget().name() + "|" +
                (directive.getScopeId() == null ? "" : directive.getScopeId());

            synchronized (this.REGISTRY_LOCK) {
                purgeExpiredDirectives(System.nanoTime());
                this.DIRECTIVE_REGISTRY.put(registryKey, directive);
            }

            ProcessingResult.success(LogStatus.INFO, "The adaptive policy emitted directive " + directive + ".", true);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while registering the adaptive directive.", e);
        }
    }

    // consumer failures are isolated — the directive stays in the
    // registry for the pull API and the tick survives (the consumer
    // contract requires implementations to isolate their own failures)
    private void pushDirective(
        AdaptiveDirective directive
    ) {
        try {
            LxAdaptiveDirectiveConsumerInt consumer = this.DIRECTIVE_CONSUMER;

            if (consumer == null)
                return;

            ProcessingResult<Boolean> consumerResult = consumer.onAdaptiveDirective(directive);

            if (consumerResult == null || !consumerResult.getSuccess())
                ProcessingResult.error(LogStatus.WARNING, "The adaptive directive consumer rejected the directive [" + directive + "].");
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while pushing the adaptive directive to the consumer.", e);
        }
    }

    // drops every expired registry entry — must be called under
    // REGISTRY_LOCK; small pure helper that cannot fail: plain map
    // mutation only, no ProcessingResult construction (T-0002). Lazy
    // eviction on read/write paths keeps the bounded-by-cooldown
    // registry from accumulating stale scoped directives (PERF-06
    // review finding 2)
    private void purgeExpiredDirectives(
        long nowNanos
    ) {
        List<String> expiredKeys = new ArrayList<>();

        for (Map.Entry<String, AdaptiveDirective> entry : this.DIRECTIVE_REGISTRY.entrySet()) {
            if (entry.getValue().getExpiresAtNanos() <= nowNanos)
                expiredKeys.add(entry.getKey());
        }

        for (int i = 0; i < expiredKeys.size(); i++)
            this.DIRECTIVE_REGISTRY.remove(expiredKeys.get(i));
    }

    // TEST SEAM — registry size so tests can verify expired-entry
    // eviction without a contract change; not part of LxAdaptivePolicyInt
    int fetchDirectiveRegistrySize() {
        try {
            synchronized (this.REGISTRY_LOCK) {
                return this.DIRECTIVE_REGISTRY.size();
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while fetching the adaptive directive registry size.", e);
            return -1;
        }
    }

    private boolean scopeMatches(
        String directiveScopeId,
        String requestedScopeId
    ) {
        try {
            if (requestedScopeId == null || requestedScopeId.isEmpty())
                return directiveScopeId == null || directiveScopeId.isEmpty();

            return requestedScopeId.equals(directiveScopeId);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while matching the adaptive directive scope.", e);
            return false;
        }
    }

    private PerformanceTuningModule fetchTuningModule() {
        try {
            PerformanceTuningModule tuningModule = this.PERFORMANCE_TUNING_MODULE;

            if (tuningModule == null)
                tuningModule = ModuleManager.getPerformanceTuningModule();

            if (tuningModule == null)
                tuningModule = DEFAULT_TUNING_MODULE;

            return tuningModule;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the performance tuning module.", e);
            return DEFAULT_TUNING_MODULE;
        }
    }

    private long fetchCheckIntervalMs() {
        try {
            long intervalMs = fetchTuningModule().PERF_ADAPTIVE_CHECK_INTERVAL_MS;

            if (intervalMs < MIN_CHECK_INTERVAL_MS)
                intervalMs = MIN_CHECK_INTERVAL_MS;

            return intervalMs;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the adaptive check interval.", e);
            return DEFAULT_CHECK_INTERVAL_MS;
        }
    }

    private ScheduledExecutorService createEngineScheduler() {
        return Executors.newSingleThreadScheduledExecutor(new ThreadFactory() {
            @Override
            public Thread newThread(
                Runnable runnable
            ) {
                Thread engineThread = new Thread(runnable);
                engineThread.setName("perf-adaptive-engine");
                engineThread.setDaemon(true);
                return engineThread;
            }
        });
    }

    // bounded drain mirrors MemoryManagerModule.shutdownSamplerScheduler /
    // GcControllerModule.shutdownControllerScheduler: a live engine tick
    // finishes inside the drain window; a hung tick is interrupted
    // through shutdownNow and given one short bounded wait, so stop()
    // never returns while leaving an unbounded scheduler behind (F33)
    private void shutdownEngineScheduler(
        ScheduledExecutorService scheduler
    ) {
        try {
            scheduler.shutdown();

            if (awaitSchedulerTermination(scheduler, SCHEDULER_SHUTDOWN_DRAIN_MS))
                return;

            ProcessingResult.error(LogStatus.WARNING, "The adaptive policy engine scheduler did not drain within [" + SCHEDULER_SHUTDOWN_DRAIN_MS + "] ms, forcing shutdownNow.");
            scheduler.shutdownNow();
            awaitSchedulerTermination(scheduler, SCHEDULER_SHUTDOWN_FORCE_AWAIT_MS);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while shutting down the adaptive policy engine scheduler.", e);
        }
    }

    private boolean awaitSchedulerTermination(
        ScheduledExecutorService scheduler,
        long timeoutMillis
    ) {
        try {
            return scheduler.awaitTermination(timeoutMillis, TimeUnit.MILLISECONDS);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            scheduler.shutdownNow();
            return false;
        }
    }

    // one tick's resolved inputs — heap% is required (negative =
    // unavailable → skip), pressure defaults NORMAL, GC rate -1 =
    // unavailable
    private static final class AdaptiveEvaluationInput {

        private final double heapUsedPercent;
        private final MemoryPressureState memoryPressureState;
        private final double gcCollectionsPerMinute;

        private AdaptiveEvaluationInput(
            double heapUsedPercent,
            MemoryPressureState memoryPressureState,
            double gcCollectionsPerMinute
        ) {
            this.heapUsedPercent = heapUsedPercent;
            this.memoryPressureState = memoryPressureState;
            this.gcCollectionsPerMinute = gcCollectionsPerMinute;
        }
    }
}
