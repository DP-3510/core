package io.github.dp3510.core.modules.perf;
// java
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.builders.ModuleBuilderControllerModule;
import io.github.dp3510.core.builders.variables.modules.PerformanceTuningModuleBuilder;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.performance.LxAdaptiveDirectiveConsumerInt;
import io.github.dp3510.core.interfaces.performance.LxAdaptivePolicyInt;
import io.github.dp3510.core.interfaces.performance.LxGcMonitoringInt;
import io.github.dp3510.core.interfaces.performance.LxMemoryManagementInt;
import io.github.dp3510.core.interfaces.performance.LxPerfMetricsInt;
import io.github.dp3510.core.interfaces.performance.LxPerfModuleInt;
import io.github.dp3510.core.interfaces.performance.LxPerformanceConstraintsInt;
import io.github.dp3510.core.interfaces.lifecycle.LxStartableInt;
import io.github.dp3510.core.interfaces.lifecycle.LxStoppableInt;
import io.github.dp3510.core.interfaces.performance.LxWorkloadPerformanceProfileInt;
import io.github.dp3510.core.modules.PerformanceTuningModule;
import io.github.dp3510.core.modules.perf.models.AdaptiveDirective;
import io.github.dp3510.core.modules.perf.models.CleanupPoint;
import io.github.dp3510.core.modules.perf.models.GcRequestContext;
import io.github.dp3510.core.modules.perf.models.GcRequestDecision;
import io.github.dp3510.core.modules.perf.models.GcStatsSnapshot;
import io.github.dp3510.core.modules.perf.models.MemoryPressureState;
import io.github.dp3510.core.modules.perf.models.MemorySample;
import io.github.dp3510.core.tools.VariablesModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class PerfCoordinatorModuleTest {

    // SUPPORT
    private final List<String> EVENTS = new ArrayList<>();

    private PerformanceTuningModule originalTuningModule;
    private LxPerfMetricsInt originalPerfMetrics;
    private LxMemoryManagementInt originalMemoryManagement;
    private LxGcMonitoringInt originalGcMonitoring;
    private LxAdaptivePolicyInt originalAdaptivePolicy;
    private LxPerformanceConstraintsInt originalPerformanceConstraints;
    private LxPerfModuleInt originalPerfModule;

    private static class FakeEngine implements LxStartableInt, LxStoppableInt {

        private final String NAME;
        private final List<String> EVENTS;
        private volatile boolean ACTIVE;
        private volatile boolean FAIL_START;
        private volatile boolean FAIL_STOP;
        private volatile CountDownLatch START_GATE;
        private volatile CountDownLatch START_ENTERED;
        private volatile CountDownLatch STOP_GATE;
        private volatile CountDownLatch STOP_ENTERED;

        private FakeEngine(
            String name,
            List<String> events
        ) {
            this.NAME = name;
            this.EVENTS = events;
            this.ACTIVE = false;
            this.FAIL_START = false;
            this.FAIL_STOP = false;
            this.START_GATE = null;
            this.START_ENTERED = null;
            this.STOP_GATE = null;
            this.STOP_ENTERED = null;
        }

        public void setFailStart(
            boolean failStart
        ) {
            this.FAIL_START = failStart;
        }

        public void setFailStop(
            boolean failStop
        ) {
            this.FAIL_STOP = failStop;
        }

        // concurrency-test seam: START_ENTERED fires when start() is
        // invoked, START_GATE blocks the call until the test releases it
        public void setStartGates(
            CountDownLatch startGate,
            CountDownLatch startEntered
        ) {
            this.START_GATE = startGate;
            this.START_ENTERED = startEntered;
        }

        // concurrency-test seam: STOP_ENTERED fires when stop() is
        // invoked, STOP_GATE blocks the call until the test releases it —
        // holds the coordinator's stop drain (inside ENGINE_CALL_LOCK)
        // open deterministically for the F36 start-during-stop tests
        public void setStopGates(
            CountDownLatch stopGate,
            CountDownLatch stopEntered
        ) {
            this.STOP_GATE = stopGate;
            this.STOP_ENTERED = stopEntered;
        }

        public ProcessingResult<Boolean> start() {
            this.EVENTS.add("start:" + this.NAME);

            if (this.START_ENTERED != null)
                this.START_ENTERED.countDown();

            if (this.START_GATE != null) {
                try {
                    this.START_GATE.await();
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return ProcessingResult.error("Fake engine [" + this.NAME + "] start was interrupted.");
                }
            }

            if (this.FAIL_START)
                return ProcessingResult.error("Fake engine [" + this.NAME + "] failed to start.");

            this.ACTIVE = true;
            return ProcessingResult.success("Fake engine [" + this.NAME + "] was started.", true);
        }

        public ProcessingResult<Boolean> stop() {
            this.EVENTS.add("stop:" + this.NAME);

            if (this.STOP_ENTERED != null)
                this.STOP_ENTERED.countDown();

            if (this.STOP_GATE != null) {
                try {
                    this.STOP_GATE.await();
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return ProcessingResult.error("Fake engine [" + this.NAME + "] stop was interrupted.");
                }
            }

            this.ACTIVE = false;

            if (this.FAIL_STOP)
                return ProcessingResult.error("Fake engine [" + this.NAME + "] failed to stop.");

            return ProcessingResult.success("Fake engine [" + this.NAME + "] was stopped.", true);
        }

        public boolean isActive() { return this.ACTIVE; }
    }

    private static final class FakePerfMetricsEngine extends FakeEngine implements LxPerfMetricsInt {
        private FakePerfMetricsEngine(String name, List<String> events) { super(name, events); }
        public ProcessingResult<Boolean> registerWorkloadProfile(LxWorkloadPerformanceProfileInt profile) { return ProcessingResult.success("ok", true); }
        public ProcessingResult<Boolean> unregisterWorkloadProfile(String workloadId) { return ProcessingResult.success("ok", true); }
        public ProcessingResult<Boolean> recordTaskLifecycle(String scopeKey, String phase, String outcome) { return ProcessingResult.success("ok", true); }
        public ProcessingResult<Boolean> recordElements(String scopeKey, long count) { return ProcessingResult.success("ok", true); }
        public ProcessingResult<Boolean> recordWorkerAllocation(String scopeKey, int allocatedWorkers, int activeWorkers) { return ProcessingResult.success("ok", true); }
        public ProcessingResult<Boolean> closeScope(String scopeKey) { return ProcessingResult.success("ok", true); }
    }

    private static final class FakeMemoryManagementEngine extends FakeEngine implements LxMemoryManagementInt {
        private FakeMemoryManagementEngine(String name, List<String> events) { super(name, events); }
        public ProcessingResult<MemoryPressureState> fetchPressureState() { return ProcessingResult.success("ok", MemoryPressureState.NORMAL); }
        public ProcessingResult<MemorySample> fetchLatestSample() { return ProcessingResult.success("ok", null); }
        public boolean isExplicitGcDisabled() { return false; }
        public ProcessingResult<Boolean> beginScope(String scopeId, long threadId) { return ProcessingResult.success("ok", true); }
        public ProcessingResult<Boolean> endScope(String scopeId) { return ProcessingResult.success("ok", true); }
        public ProcessingResult<Boolean> requestCleanup(CleanupPoint cleanupPoint, String scopeId) { return ProcessingResult.success("ok", true); }
        public ProcessingResult<Boolean> registerTempResource(String resourceId, String ownerScopeId, long estimatedBytes, Runnable releasableAction) { return ProcessingResult.success("ok", true); }
        public ProcessingResult<Boolean> releaseTempResource(String resourceId) { return ProcessingResult.success("ok", true); }
        public ProcessingResult<Boolean> sweepTempResources() { return ProcessingResult.success("ok", true); }
        public ProcessingResult<Boolean> sweepTempResources(String scopeId) { return ProcessingResult.success("ok", true); }
    }

    private static final class FakeGcMonitoringEngine extends FakeEngine implements LxGcMonitoringInt {
        private FakeGcMonitoringEngine(String name, List<String> events) { super(name, events); }
        public ProcessingResult<GcStatsSnapshot> fetchGcStatsSnapshot() { return ProcessingResult.success("ok", null); }
        public ProcessingResult<GcRequestDecision> evaluateGcRequest(GcRequestContext context) { return ProcessingResult.success("ok", null); }
        public boolean isExplicitGcDisabled() { return false; }
    }

    private static final class FakeAdaptivePolicyEngine extends FakeEngine implements LxAdaptivePolicyInt {
        private FakeAdaptivePolicyEngine(String name, List<String> events) { super(name, events); }
        public ProcessingResult<List<AdaptiveDirective>> fetchActiveDirectives(String scopeId) { return ProcessingResult.success("ok", new ArrayList<AdaptiveDirective>()); }
        public ProcessingResult<Boolean> registerDirectiveConsumer(LxAdaptiveDirectiveConsumerInt consumer) { return ProcessingResult.success("ok", true); }
    }

    // minimal LxPerfModuleInt whose stop() always fails — used to prove
    // assemblePerfModuleWithResult aborts before swapping engine slots
    private static final class FailingStopPerfModule implements LxPerfModuleInt {

        public boolean isActive() { return false; }

        public ProcessingResult<Boolean> start() {
            return ProcessingResult.success("The fake perf module was started.", true);
        }

        public ProcessingResult<Boolean> stop() {
            return ProcessingResult.error("The fake perf module failed to stop.");
        }

        public LxMemoryManagementInt getMemoryManagement() { return null; }
        public LxGcMonitoringInt getGcMonitoring() { return null; }
        public LxAdaptivePolicyInt getAdaptivePolicy() { return null; }
        public LxPerfMetricsInt getPerfMetrics() { return null; }
        public LxPerformanceConstraintsInt getPerformanceConstraints() { return null; }
    }

    @BeforeEach
    public void backupRuntimeState() {
        this.originalTuningModule = ModuleManager.getPerformanceTuningModule();
        this.originalPerfMetrics = ModuleManager.getModule(LxPerfMetricsInt.class);
        this.originalMemoryManagement = ModuleManager.getModule(LxMemoryManagementInt.class);
        this.originalGcMonitoring = ModuleManager.getModule(LxGcMonitoringInt.class);
        this.originalAdaptivePolicy = ModuleManager.getModule(LxAdaptivePolicyInt.class);
        this.originalPerformanceConstraints = ModuleManager.getModule(LxPerformanceConstraintsInt.class);
        this.originalPerfModule = ModuleManager.getModule(LxPerfModuleInt.class);

        this.EVENTS.clear();
    }

    @AfterEach
    public void restoreRuntimeState() {
        restoreTyped(LxPerfMetricsInt.class, this.originalPerfMetrics);
        restoreTyped(LxMemoryManagementInt.class, this.originalMemoryManagement);
        restoreTyped(LxGcMonitoringInt.class, this.originalGcMonitoring);
        restoreTyped(LxAdaptivePolicyInt.class, this.originalAdaptivePolicy);
        restoreTyped(LxPerformanceConstraintsInt.class, this.originalPerformanceConstraints);
        restoreTyped(LxPerfModuleInt.class, this.originalPerfModule);

        ModuleManager.setPerformanceTuningModule(this.originalTuningModule);
    }

    private <T> void restoreTyped(
        Class<T> type,
        T module
    ) {
        if (module == null)
            ModuleManager.removeModule(type);
        else
            ModuleManager.getModuleRegistry().storeModule(type, module);
    }

    private PerformanceTuningModule buildTuningModule(
        Map<String, String> overrides
    ) {
        return new PerformanceTuningModuleBuilder(VariablesModule.of(overrides)).build().getData();
    }

    // storeModule (overwrite) instead of addModule (putIfAbsent): bootstrap
    // tests may leave a real engine registered under the same contract, and
    // the fakes must win for the duration of each test — @AfterEach restores
    // the backed-up originals afterwards
    private void registerAllEngines() {
        ModuleManager.getModuleRegistry().storeModule(LxPerfMetricsInt.class, new FakePerfMetricsEngine("metrics", this.EVENTS));
        ModuleManager.getModuleRegistry().storeModule(LxMemoryManagementInt.class, new FakeMemoryManagementEngine("memory", this.EVENTS));
        ModuleManager.getModuleRegistry().storeModule(LxGcMonitoringInt.class, new FakeGcMonitoringEngine("gc", this.EVENTS));
        ModuleManager.getModuleRegistry().storeModule(LxAdaptivePolicyInt.class, new FakeAdaptivePolicyEngine("adaptive", this.EVENTS));
    }

    private int countEvents(
        String event
    ) {
        int count = 0;

        for (int i = 0; i < this.EVENTS.size(); i++) {
            if (event.equals(this.EVENTS.get(i)))
                count++;
        }

        return count;
    }

    // TESTS
    @Test
    public void testCoordinatorStartsEnginesInDependencyOrderAndStopsInReverse() {
        Map<String, String> values = new HashMap<>();
        values.put("PERF_ADAPTIVE_ENABLED", "true");
        ModuleManager.setPerformanceTuningModule(buildTuningModule(values));
        registerAllEngines();

        PerfCoordinatorModule coordinator = new PerfCoordinatorModule();

        ProcessingResult<Boolean> startResult = coordinator.start();

        assertTrue(startResult.getSuccess());
        assertTrue(coordinator.isActive());
        assertEquals(List.of("start:metrics", "start:memory", "start:gc", "start:adaptive"), this.EVENTS);

        // accessors resolve the registered engines live
        assertNotNull(coordinator.getPerfMetrics());
        assertNotNull(coordinator.getMemoryManagement());
        assertNotNull(coordinator.getGcMonitoring());
        assertNotNull(coordinator.getAdaptivePolicy());

        ProcessingResult<Boolean> stopResult = coordinator.stop();

        assertTrue(stopResult.getSuccess());
        assertFalse(coordinator.isActive());
        assertEquals(List.of(
            "start:metrics", "start:memory", "start:gc", "start:adaptive",
            "stop:adaptive", "stop:gc", "stop:memory", "stop:metrics"), this.EVENTS);
    }

    @Test
    public void testDisabledConfigEnginesAreNotStarted() {
        // defaults: PERF_ADAPTIVE_ENABLED=false, PERF_GC_MONITOR_ENABLED=true,
        // PERF_WORKLOAD_METRICS_ENABLED=true — only the adaptive engine is gated off
        ModuleManager.setPerformanceTuningModule(buildTuningModule(new HashMap<>()));
        registerAllEngines();

        PerfCoordinatorModule coordinator = new PerfCoordinatorModule();
        assertTrue(coordinator.start().getSuccess());

        assertEquals(List.of("start:metrics", "start:memory", "start:gc"), this.EVENTS);
        assertFalse(this.EVENTS.contains("start:adaptive"));

        coordinator.stop();
    }

    @Test
    public void testAllFeatureGatesDisabledLeavesOnlyMemoryEngine() {
        Map<String, String> values = new HashMap<>();
        values.put("PERF_WORKLOAD_METRICS_ENABLED", "false");
        values.put("PERF_GC_MONITOR_ENABLED", "false");
        values.put("PERF_ADAPTIVE_ENABLED", "false");
        ModuleManager.setPerformanceTuningModule(buildTuningModule(values));
        registerAllEngines();

        PerfCoordinatorModule coordinator = new PerfCoordinatorModule();
        assertTrue(coordinator.start().getSuccess());

        // memory sampling is an always-on engine — no enable flag exists
        assertEquals(List.of("start:memory"), this.EVENTS);

        coordinator.stop();
        assertEquals(List.of("start:memory", "stop:memory"), this.EVENTS);
    }

    @Test
    public void testStartIsReentrantAndPicksUpLateRegisteredEngines() {
        ModuleManager.setPerformanceTuningModule(buildTuningModule(new HashMap<>()));

        PerfCoordinatorModule coordinator = new PerfCoordinatorModule();
        assertTrue(coordinator.start().getSuccess());
        assertTrue(coordinator.isActive());
        assertTrue(this.EVENTS.isEmpty());

        // PERF-04+ style late registration: the next start() picks it up
        ModuleManager.getModuleRegistry().storeModule(LxMemoryManagementInt.class, new FakeMemoryManagementEngine("memory", this.EVENTS));
        assertTrue(coordinator.start().getSuccess());
        assertEquals(List.of("start:memory"), this.EVENTS);

        coordinator.stop();
        assertEquals(List.of("start:memory", "stop:memory"), this.EVENTS);
    }

    @Test
    public void testAccessorsReturnNullUntilEnginesAreRegistered() {
        // bootstrap tests may leave real engines registered; clear them so
        // the "not assembled" state is exercised (@AfterEach restores them)
        ModuleManager.removeModule(LxPerfMetricsInt.class);
        ModuleManager.removeModule(LxMemoryManagementInt.class);
        ModuleManager.removeModule(LxGcMonitoringInt.class);
        ModuleManager.removeModule(LxAdaptivePolicyInt.class);

        PerfCoordinatorModule coordinator = new PerfCoordinatorModule();

        assertNull(coordinator.getPerfMetrics());
        assertNull(coordinator.getMemoryManagement());
        assertNull(coordinator.getGcMonitoring());
        assertNull(coordinator.getAdaptivePolicy());
        assertFalse(coordinator.isActive());
    }

    @Test
    public void testAssemblyRegistersConstraintsAndCoordinatorAsTypedModules() {
        Map<String, String> values = new HashMap<>();
        values.put("PERF_MAX_WORKER_THREADS", "7");
        values.put("PERF_MAX_REAL_CORES", "5");
        values.put("PERF_RESERVED_CORES", "1");
        values.put("PERF_DEFAULT_WORKER_PRIORITY", "4");
        ModuleManager.setPerformanceTuningModule(buildTuningModule(values));

        ProcessingResult<Boolean> assemblyResult = new ModuleBuilderControllerModule().assemblePerfModuleWithResult();

        assertTrue(assemblyResult.getSuccess());

        ProcessingResult<LxPerformanceConstraintsInt> constraintsResult = ModuleManager.requireModule(LxPerformanceConstraintsInt.class);
        assertTrue(constraintsResult.getSuccess());
        assertEquals(7, constraintsResult.getData().getMaxWorkerThreads());
        assertEquals(5, constraintsResult.getData().getMaxRealCores());
        assertEquals(1, constraintsResult.getData().getReservedCores());
        assertEquals(4, constraintsResult.getData().getDefaultWorkerPriority());

        assertNotNull(ModuleManager.getPerfModule());
        assertTrue(ModuleManager.getPerfModule().isActive());
    }

    @Test
    public void testConstraintsModuleDelegatesToTuningConfig() {
        Map<String, String> values = new HashMap<>();
        values.put("PERF_MAX_WORKER_THREADS", "9");
        values.put("PERF_MAX_REAL_CORES", "6");
        values.put("PERF_RESERVED_CORES", "2");
        values.put("PERF_DEFAULT_WORKER_PRIORITY", "3");

        PerformanceConstraintsModule constraints = new PerformanceConstraintsModule(buildTuningModule(values));

        assertEquals(9, constraints.getMaxWorkerThreads());
        assertEquals(6, constraints.getMaxRealCores());
        assertEquals(2, constraints.getReservedCores());
        assertEquals(3, constraints.getDefaultWorkerPriority());
    }

    @Test
    public void testConstraintsModuleIsNullTolerantUnlimitedDefaults() {
        // no injected config and no registered tuning module → all zeros
        ModuleManager.setPerformanceTuningModule(null);

        PerformanceConstraintsModule constraints = new PerformanceConstraintsModule();

        assertEquals(0, constraints.getMaxWorkerThreads());
        assertEquals(0, constraints.getMaxRealCores());
        assertEquals(0, constraints.getReservedCores());
        assertEquals(0, constraints.getDefaultWorkerPriority());
    }

    @Test
    public void testConstraintsModuleFallsBackToRegisteredTuningModule() {
        Map<String, String> values = new HashMap<>();
        values.put("PERF_MAX_WORKER_THREADS", "11");
        ModuleManager.setPerformanceTuningModule(buildTuningModule(values));

        // no-arg construction resolves the registered config lazily
        PerformanceConstraintsModule constraints = new PerformanceConstraintsModule();

        assertEquals(11, constraints.getMaxWorkerThreads());
    }

    // TESTS — lifecycle failure propagation (F32/F34)
    @Test
    public void testStopPropagatesEngineStopFailureAndStopsTheRest() {
        ModuleManager.setPerformanceTuningModule(buildTuningModule(new HashMap<>()));

        FakePerfMetricsEngine metrics = new FakePerfMetricsEngine("metrics", this.EVENTS);
        FakeMemoryManagementEngine memory = new FakeMemoryManagementEngine("memory", this.EVENTS);
        FakeGcMonitoringEngine gc = new FakeGcMonitoringEngine("gc", this.EVENTS);
        gc.setFailStop(true);

        ModuleManager.getModuleRegistry().storeModule(LxPerfMetricsInt.class, metrics);
        ModuleManager.getModuleRegistry().storeModule(LxMemoryManagementInt.class, memory);
        ModuleManager.getModuleRegistry().storeModule(LxGcMonitoringInt.class, gc);
        // adaptive stays disabled by default config — not started

        PerfCoordinatorModule coordinator = new PerfCoordinatorModule();
        assertTrue(coordinator.start().getSuccess());

        ProcessingResult<Boolean> stopResult = coordinator.stop();

        // the failing gc engine is reported, not silently swallowed, and
        // the remaining engines are still stopped in reverse order
        assertFalse(stopResult.getSuccess());
        assertFalse(coordinator.isActive());
        assertEquals(List.of(
            "start:metrics", "start:memory", "start:gc",
            "stop:gc", "stop:memory", "stop:metrics"), this.EVENTS);
    }

    @Test
    public void testStartPropagatesEngineStartFailureAndRetriesOnNextStart() {
        ModuleManager.setPerformanceTuningModule(buildTuningModule(new HashMap<>()));

        FakePerfMetricsEngine metrics = new FakePerfMetricsEngine("metrics", this.EVENTS);
        metrics.setFailStart(true);

        ModuleManager.getModuleRegistry().storeModule(LxPerfMetricsInt.class, metrics);
        ModuleManager.getModuleRegistry().storeModule(LxMemoryManagementInt.class, new FakeMemoryManagementEngine("memory", this.EVENTS));
        ModuleManager.getModuleRegistry().storeModule(LxGcMonitoringInt.class, new FakeGcMonitoringEngine("gc", this.EVENTS));

        PerfCoordinatorModule coordinator = new PerfCoordinatorModule();
        ProcessingResult<Boolean> startResult = coordinator.start();

        assertFalse(startResult.getSuccess());
        assertFalse(metrics.isActive());

        // the failed engine's reservation was released, so the next
        // start() retries it instead of skipping it as already started
        metrics.setFailStart(false);
        assertTrue(coordinator.start().getSuccess());
        assertTrue(metrics.isActive());

        coordinator.stop();
    }

    @Test
    public void testRebuildAbortsWhenPreviousCoordinatorStopFails() {
        ModuleManager.setPerformanceTuningModule(buildTuningModule(new HashMap<>()));

        // sentinel engine instance proves no slot was swapped after the
        // failed stop; the failing perf module stands in for a previous
        // coordinator whose shutdown failed
        FakeMemoryManagementEngine sentinelMemory = new FakeMemoryManagementEngine("sentinel-memory", this.EVENTS);
        ModuleManager.getModuleRegistry().storeModule(LxMemoryManagementInt.class, sentinelMemory);
        ModuleManager.getModuleRegistry().storeModule(LxPerfModuleInt.class, new FailingStopPerfModule());

        ProcessingResult<Boolean> assemblyResult = new ModuleBuilderControllerModule().assemblePerfModuleWithResult();

        assertFalse(assemblyResult.getSuccess());
        assertSame(sentinelMemory, ModuleManager.getModule(LxMemoryManagementInt.class));
        assertTrue(ModuleManager.getPerfModule() instanceof FailingStopPerfModule);
    }

    // TESTS — concurrent start() reservation safety
    // two overlapping start() calls: the first reserves every engine
    // under LIFECYCLE_LOCK and then blocks inside the gated engine SPI
    // call; the second must observe the reservations, skip all engines
    // and still succeed — each engine's start() runs exactly once
    @Test
    public void testConcurrentStartCallsStartEachEngineExactlyOnce() throws Exception {
        ModuleManager.setPerformanceTuningModule(buildTuningModule(new HashMap<>()));

        FakePerfMetricsEngine metrics = new FakePerfMetricsEngine("metrics", this.EVENTS);
        FakeMemoryManagementEngine memory = new FakeMemoryManagementEngine("memory", this.EVENTS);
        FakeGcMonitoringEngine gc = new FakeGcMonitoringEngine("gc", this.EVENTS);

        CountDownLatch startGate = new CountDownLatch(1);
        CountDownLatch startEntered = new CountDownLatch(1);
        metrics.setStartGates(startGate, startEntered);

        ModuleManager.getModuleRegistry().storeModule(LxPerfMetricsInt.class, metrics);
        ModuleManager.getModuleRegistry().storeModule(LxMemoryManagementInt.class, memory);
        ModuleManager.getModuleRegistry().storeModule(LxGcMonitoringInt.class, gc);

        final PerfCoordinatorModule coordinator = new PerfCoordinatorModule();
        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            Future<ProcessingResult<Boolean>> firstStart = executor.submit(new Callable<ProcessingResult<Boolean>>() {
                @Override
                public ProcessingResult<Boolean> call() {
                    return coordinator.start();
                }
            });

            Future<ProcessingResult<Boolean>> secondStart = executor.submit(new Callable<ProcessingResult<Boolean>>() {
                @Override
                public ProcessingResult<Boolean> call() {
                    return coordinator.start();
                }
            });

            // wait until the reservation winner is provably blocked
            // inside the gated engine start() call (lock already released)
            assertTrue(startEntered.await(30L, TimeUnit.SECONDS));

            // while the winner is still blocked, the loser must have
            // already returned — it saw every engine reserved and skipped
            // the whole start loop
            long overlapDeadline = System.currentTimeMillis() + 5000L;

            while (!firstStart.isDone() && !secondStart.isDone() && System.currentTimeMillis() < overlapDeadline)
                Thread.sleep(5L);

            boolean firstFinished = firstStart.isDone();
            assertTrue(firstFinished != secondStart.isDone(), "Exactly one overlapping start() must complete while the other is blocked inside the gated engine call.");

            ProcessingResult<Boolean> earlyResult = (firstFinished ? firstStart : secondStart).get();
            assertTrue(earlyResult.getSuccess());

            startGate.countDown();

            ProcessingResult<Boolean> lateResult = (firstFinished ? secondStart : firstStart).get(30L, TimeUnit.SECONDS);
            assertTrue(lateResult.getSuccess());
        }
        finally {
            startGate.countDown();
            executor.shutdownNow();
        }

        assertEquals(1, countEvents("start:metrics"));
        assertEquals(1, countEvents("start:memory"));
        assertEquals(1, countEvents("start:gc"));

        coordinator.stop();
    }

    // TESTS — F36 STOPPING drain guard (review-perf-1 O1)
    // a start() call arriving while the engine-stop drain is
    // outstanding must be rejected instead of starting a second engine
    // pass; the gated engine stop() holds the drain (inside
    // ENGINE_CALL_LOCK) open deterministically
    @Test
    public void testStartRejectedWhileStopDrainIsOutstanding() throws Exception {
        ModuleManager.setPerformanceTuningModule(buildTuningModule(new HashMap<>()));

        FakePerfMetricsEngine metrics = new FakePerfMetricsEngine("metrics", this.EVENTS);
        FakeMemoryManagementEngine memory = new FakeMemoryManagementEngine("memory", this.EVENTS);
        // stop order is reverse start order: gc is stopped first — gate
        // its stop() to hold the drain open
        FakeGcMonitoringEngine gc = new FakeGcMonitoringEngine("gc", this.EVENTS);

        CountDownLatch stopGate = new CountDownLatch(1);
        CountDownLatch stopEntered = new CountDownLatch(1);
        gc.setStopGates(stopGate, stopEntered);

        ModuleManager.getModuleRegistry().storeModule(LxPerfMetricsInt.class, metrics);
        ModuleManager.getModuleRegistry().storeModule(LxMemoryManagementInt.class, memory);
        ModuleManager.getModuleRegistry().storeModule(LxGcMonitoringInt.class, gc);

        PerfCoordinatorModule coordinator = new PerfCoordinatorModule();
        assertTrue(coordinator.start().getSuccess());
        assertTrue(coordinator.isActive());

        ExecutorService executor = Executors.newSingleThreadExecutor();

        try {
            Future<ProcessingResult<Boolean>> stopFuture = executor.submit(new Callable<ProcessingResult<Boolean>>() {
                @Override
                public ProcessingResult<Boolean> call() {
                    return coordinator.stop();
                }
            });

            // the gated engine stop proves the drain is running;
            // STOPPING was published before the engine loop began
            assertTrue(stopEntered.await(30L, TimeUnit.SECONDS));
            assertTrue(coordinator.isStopping());
            assertFalse(stopFuture.isDone());

            ProcessingResult<Boolean> startDuringStopResult = coordinator.start();

            assertFalse(startDuringStopResult.getSuccess());
            assertTrue(startDuringStopResult.getMessage().contains("stopping"));

            // a second stop() during the drain is rejected as well —
            // it must not snapshot an empty engine set and report
            // success while the first drain still runs
            assertFalse(coordinator.stop().getSuccess());

            stopGate.countDown();

            ProcessingResult<Boolean> stopResult = stopFuture.get(30L, TimeUnit.SECONDS);

            assertTrue(stopResult.getSuccess());
            assertFalse(coordinator.isStopping());
            assertFalse(coordinator.isActive());

            // reverse-order stops still ran for every started engine
            assertEquals(List.of(
                "start:metrics", "start:memory", "start:gc",
                "stop:gc", "stop:memory", "stop:metrics"), this.EVENTS);

            // after the drain completes the coordinator can start again
            assertTrue(coordinator.start().getSuccess());
            coordinator.stop();
        }
        finally {
            stopGate.countDown();
            executor.shutdownNow();
        }
    }

    // F36/O1 — a start() already inside its engine-start loop when a
    // stop() begins must not republish ACTIVE behind the drain: the
    // gated engine.start() parks inside ENGINE_CALL_LOCK while stop()
    // sets STOPPING and waits for the lock; when the gate releases the
    // start loop finishes but the STOPPING-guarded publish skips ACTIVE,
    // and the pending stop() then stops every reserved engine
    @Test
    public void testInFlightStartDoesNotRepublishActiveDuringStop() throws Exception {
        ModuleManager.setPerformanceTuningModule(buildTuningModule(new HashMap<>()));

        FakePerfMetricsEngine metrics = new FakePerfMetricsEngine("metrics", this.EVENTS);
        FakeMemoryManagementEngine memory = new FakeMemoryManagementEngine("memory", this.EVENTS);
        FakeGcMonitoringEngine gc = new FakeGcMonitoringEngine("gc", this.EVENTS);

        // metrics is the FIRST engine started — its gated start()
        // parks the whole start loop inside ENGINE_CALL_LOCK
        CountDownLatch startGate = new CountDownLatch(1);
        CountDownLatch startEntered = new CountDownLatch(1);
        metrics.setStartGates(startGate, startEntered);

        ModuleManager.getModuleRegistry().storeModule(LxPerfMetricsInt.class, metrics);
        ModuleManager.getModuleRegistry().storeModule(LxMemoryManagementInt.class, memory);
        ModuleManager.getModuleRegistry().storeModule(LxGcMonitoringInt.class, gc);

        final PerfCoordinatorModule coordinator = new PerfCoordinatorModule();
        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            Future<ProcessingResult<Boolean>> startFuture = executor.submit(new Callable<ProcessingResult<Boolean>>() {
                @Override
                public ProcessingResult<Boolean> call() {
                    return coordinator.start();
                }
            });

            // the in-flight start is provably parked inside the gated
            // engine start() call, holding ENGINE_CALL_LOCK
            assertTrue(startEntered.await(30L, TimeUnit.SECONDS));

            Future<ProcessingResult<Boolean>> stopFuture = executor.submit(new Callable<ProcessingResult<Boolean>>() {
                @Override
                public ProcessingResult<Boolean> call() {
                    return coordinator.stop();
                }
            });

            // stop() published STOPPING under LIFECYCLE_LOCK and is now
            // blocked on ENGINE_CALL_LOCK behind the in-flight start
            long stoppingDeadline = System.currentTimeMillis() + 5000L;

            while (!coordinator.isStopping() && System.currentTimeMillis() < stoppingDeadline)
                Thread.sleep(5L);

            assertTrue(coordinator.isStopping());

            // a fresh start() during the outstanding drain is rejected
            assertFalse(coordinator.start().getSuccess());

            // release the parked engine start: the in-flight start()
            // loop finishes (all three engines start), but the
            // STOPPING-guarded publish skips ACTIVE — the pending stop()
            // then drains every reserved engine
            startGate.countDown();

            ProcessingResult<Boolean> inFlightStartResult = startFuture.get(30L, TimeUnit.SECONDS);
            ProcessingResult<Boolean> stopResult = stopFuture.get(30L, TimeUnit.SECONDS);

            // the in-flight start() reports success for its own engine
            // pass — the concurrent stop() still wins the lifecycle and
            // drains every reserved engine afterwards
            assertTrue(inFlightStartResult.getSuccess());
            assertTrue(stopResult.getSuccess());
            assertFalse(coordinator.isActive());
            assertFalse(coordinator.isStopping());
            assertFalse(metrics.isActive());
            assertFalse(memory.isActive());
            assertFalse(gc.isActive());

            // every engine was started once by the in-flight start and
            // stopped once by the drain — no engine was started twice
            // and none was left running untracked
            assertEquals(1, countEvents("start:metrics"));
            assertEquals(1, countEvents("start:memory"));
            assertEquals(1, countEvents("start:gc"));
            assertEquals(1, countEvents("stop:metrics"));
            assertEquals(1, countEvents("stop:memory"));
            assertEquals(1, countEvents("stop:gc"));

            // the coordinator is cleanly restartable afterwards
            assertTrue(coordinator.start().getSuccess());
            assertTrue(coordinator.isActive());
            coordinator.stop();
        }
        finally {
            startGate.countDown();
            executor.shutdownNow();
        }
    }
}
