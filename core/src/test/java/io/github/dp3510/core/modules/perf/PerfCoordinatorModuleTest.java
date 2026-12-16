package io.github.dp3510.core.modules.perf;
// java
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.builders.ModuleBuilderControllerModule;
import io.github.dp3510.core.builders.env.modules.PerformanceTuningModuleBuilder;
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
import io.github.dp3510.core.tools.EnvironmentModule;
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

        private FakeEngine(
            String name,
            List<String> events
        ) {
            this.NAME = name;
            this.EVENTS = events;
            this.ACTIVE = false;
        }

        public ProcessingResult<Boolean> start() {
            this.ACTIVE = true;
            this.EVENTS.add("start:" + this.NAME);
            return ProcessingResult.success("Fake engine [" + this.NAME + "] was started.", true);
        }

        public ProcessingResult<Boolean> stop() {
            this.ACTIVE = false;
            this.EVENTS.add("stop:" + this.NAME);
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
        return new PerformanceTuningModuleBuilder(EnvironmentModule.of(overrides)).build().getData();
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
}
