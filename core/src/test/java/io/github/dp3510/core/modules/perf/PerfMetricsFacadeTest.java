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
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.performance.LxAdaptiveDirectiveConsumerInt;
import io.github.dp3510.core.interfaces.performance.LxAdaptivePolicyInt;
import io.github.dp3510.core.interfaces.performance.LxMemoryManagementInt;
import io.github.dp3510.core.interfaces.performance.LxPerfMetricsInt;
import io.github.dp3510.core.modules.perf.models.AdaptiveDirective;
import io.github.dp3510.core.modules.perf.models.AdaptiveDirectiveTarget;
import io.github.dp3510.core.modules.perf.models.CleanupPoint;
import io.github.dp3510.core.modules.perf.models.MemoryPressureState;
import io.github.dp3510.core.modules.perf.models.MemorySample;
import io.github.dp3510.core.modules.perf.models.WorkloadMetricSnapshot;
import io.github.dp3510.core.modules.perf.models.WorkloadPerformanceProfile;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// PERF-10 facade tests (sections/09 §2.4) — the engine-facing adapter
// must record every §2.4 event through one entry point, degrade to
// quiet-path no-op success results when the perf plane is absent, and
// expose the global+scope UNION semantics for adaptive directives
public class PerfMetricsFacadeTest {

    // SUPPORT
    private LxPerfMetricsInt originalPerfMetrics;
    private LxMemoryManagementInt originalMemoryManagement;
    private LxAdaptivePolicyInt originalAdaptivePolicy;

    private static final class FakeMemoryManagement implements LxMemoryManagementInt {

        private final List<String> CALLS = new ArrayList<>();
        private String lastScopeId;
        private CleanupPoint lastCleanupPoint;

        public ProcessingResult<MemoryPressureState> fetchPressureState() {
            return ProcessingResult.success("ok", MemoryPressureState.NORMAL);
        }

        public ProcessingResult<MemorySample> fetchLatestSample() {
            return ProcessingResult.success("ok", null);
        }

        public boolean isExplicitGcDisabled() { return false; }

        public ProcessingResult<Boolean> beginScope(String scopeId, long threadId) {
            this.CALLS.add("beginScope");
            this.lastScopeId = scopeId;
            return ProcessingResult.success("ok", true);
        }

        public ProcessingResult<Boolean> endScope(String scopeId) {
            this.CALLS.add("endScope");
            this.lastScopeId = scopeId;
            return ProcessingResult.success("ok", true);
        }

        public ProcessingResult<Boolean> requestCleanup(CleanupPoint cleanupPoint, String scopeId) {
            this.CALLS.add("requestCleanup");
            this.lastCleanupPoint = cleanupPoint;
            this.lastScopeId = scopeId;
            return ProcessingResult.success("ok", true);
        }

        public ProcessingResult<Boolean> registerTempResource(String resourceId, String ownerScopeId, long estimatedBytes, Runnable releasableAction) {
            this.CALLS.add("registerTempResource");
            return ProcessingResult.success("ok", true);
        }

        public ProcessingResult<Boolean> releaseTempResource(String resourceId) {
            this.CALLS.add("releaseTempResource");
            return ProcessingResult.success("ok", true);
        }

        public ProcessingResult<Boolean> sweepTempResources() {
            this.CALLS.add("sweepTempResources");
            return ProcessingResult.success("ok", true);
        }

        public ProcessingResult<Boolean> sweepTempResources(String scopeId) {
            this.CALLS.add("sweepTempResourcesScoped");
            this.lastScopeId = scopeId;
            return ProcessingResult.success("ok", true);
        }

        public boolean isActive() { return true; }
    }

    private static final class FakeAdaptivePolicy implements LxAdaptivePolicyInt {

        private final Map<String, List<AdaptiveDirective>> DIRECTIVES_BY_SCOPE = new HashMap<>();
        private LxAdaptiveDirectiveConsumerInt registeredConsumer;

        private AdaptiveDirective directive(
            String scopeId,
            long suggestedValue
        ) {
            return new AdaptiveDirective(
                AdaptiveDirectiveTarget.CONCURRENCY, scopeId, suggestedValue,
                "test", System.nanoTime() + 60_000_000_000L, 10
            );
        }

        public void putDirectives(
            String scopeId,
            List<AdaptiveDirective> directives
        ) {
            this.DIRECTIVES_BY_SCOPE.put(scopeId == null ? "" : scopeId, directives);
        }

        public ProcessingResult<List<AdaptiveDirective>> fetchActiveDirectives(String scopeId) {
            List<AdaptiveDirective> directives = this.DIRECTIVES_BY_SCOPE.get(scopeId == null ? "" : scopeId);
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "ok", directives == null ? new ArrayList<>() : new ArrayList<>(directives));
        }

        public ProcessingResult<Boolean> registerDirectiveConsumer(LxAdaptiveDirectiveConsumerInt consumer) {
            this.registeredConsumer = consumer;
            return ProcessingResult.success("ok", true);
        }

        public boolean isActive() { return true; }
    }

    @BeforeEach
    public void backupRuntimeState() {
        this.originalPerfMetrics = ModuleManager.getModule(LxPerfMetricsInt.class);
        this.originalMemoryManagement = ModuleManager.getModule(LxMemoryManagementInt.class);
        this.originalAdaptivePolicy = ModuleManager.getModule(LxAdaptivePolicyInt.class);
    }

    @AfterEach
    public void restoreRuntimeState() {
        restoreTyped(LxPerfMetricsInt.class, this.originalPerfMetrics);
        restoreTyped(LxMemoryManagementInt.class, this.originalMemoryManagement);
        restoreTyped(LxAdaptivePolicyInt.class, this.originalAdaptivePolicy);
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

    private void removePerfPlane() {
        ModuleManager.removeModule(LxPerfMetricsInt.class);
        ModuleManager.removeModule(LxMemoryManagementInt.class);
        ModuleManager.removeModule(LxAdaptivePolicyInt.class);
    }

    // TESTS
    @Test
    public void testAbsentPerfPlaneDegradesEveryMethodToNoOpSuccess() {
        removePerfPlane();
        PerfMetricsFacade facade = new PerfMetricsFacade();

        assertFalse(facade.isActive());

        // contract passthroughs → NullPerfMetrics quiet-path successes
        assertTrue(facade.registerWorkloadProfile(WorkloadPerformanceProfile.defaults("wl")).getSuccess());
        assertTrue(facade.unregisterWorkloadProfile("wl").getSuccess());
        assertTrue(facade.recordTaskStarted("wl/task").getSuccess());
        assertTrue(facade.recordTaskFinished("wl/task", "completed").getSuccess());
        assertTrue(facade.recordTaskLifecycle("wl/task", "phase", "outcome").getSuccess());
        assertTrue(facade.recordElements("wl/task", 10L).getSuccess());
        assertTrue(facade.recordWorkerAllocation("wl/task", 2, 1).getSuccess());
        assertTrue(facade.closeScope("wl/task").getSuccess());

        // memory/adaptive delegates → engine-absent skips
        assertTrue(facade.beginScope("scope-1", 42L).getSuccess());
        assertTrue(facade.endScope("scope-1").getSuccess());
        assertTrue(facade.requestCleanup(CleanupPoint.AFTER_TASK, "scope-1").getSuccess());
        assertTrue(facade.sweepTempResources("scope-1").getSuccess());
        assertTrue(facade.sweepTempResources(null).getSuccess());
        assertTrue(facade.registerAdaptiveDirectiveConsumer(null).getSuccess());

        ProcessingResult<List<AdaptiveDirective>> directivesResult = facade.fetchActiveDirectives("wl");
        assertTrue(directivesResult.getSuccess());
        assertTrue(directivesResult.getData().isEmpty());

        // extended §2.2 surface → skip-success without a registry impl
        assertTrue(facade.recordBytesProcessed("wl/task", 1024L).getSuccess());
        assertTrue(facade.recordCleanupActions("wl/task", 1L).getSuccess());
        assertTrue(facade.recordTempResourcesSwept("wl/task", 2L, 4096L).getSuccess());
        assertTrue(facade.recordCycleCompleted("wl/task", 1_000_000L).getSuccess());
        assertTrue(facade.recordQueueWait("wl/task", 500_000L).getSuccess());
        assertTrue(facade.recordBatchSize("wl/task", 128L).getSuccess());
        assertTrue(facade.recordGcEvent("wl/task").getSuccess());
        assertTrue(facade.recordPressureEvent("wl/task", MemoryPressureState.WARNING).getSuccess());

        // invalid scope keys still surface as errors, never throws
        assertFalse(facade.recordTaskStarted(null).getSuccess());
        assertFalse(facade.recordBytesProcessed("  ", 1L).getSuccess());
        assertFalse(facade.recordPressureEvent("wl", null).getSuccess());
    }

    @Test
    public void testFacadeRecordsAllSection24EventsIntoRegistrySeries() {
        PerfMetricsRegistryModule registry = new PerfMetricsRegistryModule();
        ModuleManager.getModuleRegistry().storeModule(LxPerfMetricsInt.class, registry);

        FakeMemoryManagement memoryManagement = new FakeMemoryManagement();
        ModuleManager.getModuleRegistry().storeModule(LxMemoryManagementInt.class, memoryManagement);

        PerfMetricsFacade facade = new PerfMetricsFacade();
        // registry not started → facade reports inactive but stays usable
        assertFalse(facade.isActive());

        Map<String, String> labels = new HashMap<>();
        labels.put("env", "test");
        WorkloadPerformanceProfile profile = new WorkloadPerformanceProfile(
            "wl", "task-1", null, 0, 0, 0, 0L, 1024L, labels
        );
        assertTrue(facade.registerWorkloadProfile(profile).getSuccess());

        assertTrue(facade.recordTaskStarted("wl/task-1").getSuccess());
        assertTrue(facade.recordElements("wl/task-1", 500L).getSuccess());
        assertTrue(facade.recordWorkerAllocation("wl/task-1", 4, 2).getSuccess());
        assertTrue(facade.recordBytesProcessed("wl/task-1", 2_097_152L).getSuccess());
        assertTrue(facade.recordCleanupActions("wl/task-1", 2L).getSuccess());
        assertTrue(facade.recordTempResourcesSwept("wl/task-1", 3L, 8192L).getSuccess());
        assertTrue(facade.recordCycleCompleted("wl/task-1", 10_000_000L).getSuccess());
        assertTrue(facade.recordQueueWait("wl/task-1", 1_000_000L).getSuccess());
        assertTrue(facade.recordBatchSize("wl/task-1", 256L).getSuccess());
        assertTrue(facade.recordGcEvent("wl/task-1").getSuccess());
        assertTrue(facade.recordPressureEvent("wl/task-1", MemoryPressureState.CRITICAL).getSuccess());
        assertTrue(facade.recordTaskFinished("wl/task-1", "completed").getSuccess());

        // snapshot is captured BEFORE closeScope — D18 evicts the series
        // on close, so the closed scope is no longer queryable afterwards
        // (closed-state coverage lives in WorkloadMetricSeriesTest)
        ProcessingResult<WorkloadMetricSnapshot> snapshotResult = registry.fetchSeriesSnapshot("wl/task-1");
        assertTrue(snapshotResult.getSuccess());

        WorkloadMetricSnapshot snapshot = snapshotResult.getData();
        assertEquals("test", snapshot.getMetricLabels().get("env"));
        assertEquals(500L, snapshot.getElementsProcessed());
        assertEquals(0L, snapshot.getInFlightTasks());
        assertEquals(1L, snapshot.getTaskDurationCount());
        assertEquals(Long.valueOf(1L), snapshot.getOutcomeCounts().get("completed"));
        assertFalse(snapshot.isClosed());

        // memory-plane delegates reached the fake engine
        assertTrue(facade.beginScope("mem-scope", 7L).getSuccess());
        assertTrue(facade.endScope("mem-scope").getSuccess());
        assertTrue(facade.requestCleanup(CleanupPoint.AFTER_CYCLE, "mem-scope").getSuccess());
        assertTrue(facade.sweepTempResources("mem-scope").getSuccess());
        assertTrue(facade.sweepTempResources(null).getSuccess());
        assertEquals("mem-scope", memoryManagement.lastScopeId);
        assertTrue(memoryManagement.CALLS.contains("beginScope"));
        assertTrue(memoryManagement.CALLS.contains("endScope"));
        assertTrue(memoryManagement.CALLS.contains("requestCleanup"));
        assertTrue(memoryManagement.CALLS.contains("sweepTempResourcesScoped"));
        assertTrue(memoryManagement.CALLS.contains("sweepTempResources"));

        assertTrue(facade.closeScope("wl/task-1").getSuccess());
        // D18: the closed series was evicted — the scope reports not-found
        assertFalse(registry.fetchSeriesSnapshot("wl/task-1").getSuccess());

        // extended §2.2 surface landed on the series
        assertEquals(2_097_152L, snapshot.getNamedCounters().get(PerfMetricsFacade.METRIC_BYTES_PROCESSED).longValue());
        assertEquals(2L, snapshot.getNamedCounters().get(PerfMetricsFacade.METRIC_CLEANUP_ACTIONS).longValue());
        assertEquals(3L, snapshot.getNamedCounters().get(PerfMetricsFacade.METRIC_TEMP_RESOURCES_SWEPT).longValue());
        assertEquals(8192L, snapshot.getNamedCounters().get(PerfMetricsFacade.METRIC_TEMP_BYTES_RELEASED).longValue());
        assertEquals(1L, snapshot.getNamedCounters().get(PerfMetricsFacade.METRIC_GC_EVENTS).longValue());
        assertEquals(1L, snapshot.getNamedCounters().get(PerfMetricsFacade.METRIC_PRESSURE_EVENTS_PREFIX + "critical").longValue());
        assertEquals(256L, snapshot.getNamedGauges().get(PerfMetricsFacade.GAUGE_BATCH_SIZE).longValue());
        assertEquals(1L, snapshot.getNamedTimers().get(PerfMetricsFacade.TIMER_CYCLE_DURATION_NANOS).getCount());
        assertEquals(10_000_000L, snapshot.getNamedTimers().get(PerfMetricsFacade.TIMER_CYCLE_DURATION_NANOS).getTotalNanos());
        assertEquals(1L, snapshot.getNamedTimers().get(PerfMetricsFacade.TIMER_QUEUE_WAIT_NANOS).getCount());

        // the series was already evicted by closeScope, so there is no
        // remaining registration for the workload id to remove
        assertFalse(facade.unregisterWorkloadProfile("wl").getSuccess());
        assertTrue(registry.fetchAllSeriesSnapshots().getData().isEmpty());
    }

    @Test
    public void testScopedDirectivePullReturnsGlobalPlusScopeUnion() {
        FakeAdaptivePolicy adaptivePolicy = new FakeAdaptivePolicy();

        AdaptiveDirective globalConcurrency = adaptivePolicy.directive(null, 8L);
        AdaptiveDirective globalBatch = adaptivePolicy.directive(null, 512L);
        AdaptiveDirective scopedConcurrency = adaptivePolicy.directive("wl-a", 4L);
        AdaptiveDirective scopedOther = adaptivePolicy.directive("wl-b", 2L);

        List<AdaptiveDirective> globalDirectives = new ArrayList<>();
        globalDirectives.add(globalConcurrency);
        // the same directive object is served under both keys by a
        // union-aware foreign impl — the facade must deduplicate it
        globalDirectives.add(globalBatch);

        List<AdaptiveDirective> wlADirectives = new ArrayList<>();
        wlADirectives.add(globalConcurrency);
        wlADirectives.add(scopedConcurrency);

        adaptivePolicy.putDirectives(null, globalDirectives);
        adaptivePolicy.putDirectives("wl-a", wlADirectives);
        List<AdaptiveDirective> wlBDirectives = new ArrayList<>();
        wlBDirectives.add(scopedOther);
        adaptivePolicy.putDirectives("wl-b", wlBDirectives);

        ModuleManager.getModuleRegistry().storeModule(LxAdaptivePolicyInt.class, adaptivePolicy);

        PerfMetricsFacade facade = new PerfMetricsFacade();

        // null scope → global directives only (contract semantics)
        ProcessingResult<List<AdaptiveDirective>> globalResult = facade.fetchActiveDirectives(null);
        assertTrue(globalResult.getSuccess());
        assertEquals(2, globalResult.getData().size());

        // scoped pull → global + scope UNION, deduplicated: the two
        // globals plus the wl-a-scoped directive (globalConcurrency is
        // served by both pulls and must appear once)
        ProcessingResult<List<AdaptiveDirective>> wlAResult = facade.fetchActiveDirectives("wl-a");
        assertTrue(wlAResult.getSuccess());
        assertEquals(3, wlAResult.getData().size());
        assertTrue(wlAResult.getData().contains(globalConcurrency));
        assertTrue(wlAResult.getData().contains(globalBatch));
        assertTrue(wlAResult.getData().contains(scopedConcurrency));
        assertFalse(wlAResult.getData().contains(scopedOther));

        ProcessingResult<List<AdaptiveDirective>> wlBResult = facade.fetchActiveDirectives("wl-b");
        assertTrue(wlBResult.getData().contains(globalConcurrency));
        assertTrue(wlBResult.getData().contains(globalBatch));
        assertTrue(wlBResult.getData().contains(scopedOther));
        assertEquals(3, wlBResult.getData().size());

        // push side delegates to the registered engine
        LxAdaptiveDirectiveConsumerInt consumer = new LxAdaptiveDirectiveConsumerInt() {
            public ProcessingResult<Boolean> onAdaptiveDirective(AdaptiveDirective directive) {
                return ProcessingResult.success("ok", true);
            }
        };
        assertTrue(facade.registerAdaptiveDirectiveConsumer(consumer).getSuccess());
        assertSame(consumer, adaptivePolicy.registeredConsumer);
    }

    @Test
    public void testNullPerfMetricsNoOpImplAndForeignMetricsSkipNamedSurface() {
        // NullPerfMetrics registered as the metrics engine → every
        // contract call is a quiet no-op success and named metrics skip
        ModuleManager.getModuleRegistry().storeModule(LxPerfMetricsInt.class, NullPerfMetrics.INSTANCE);

        PerfMetricsFacade facade = new PerfMetricsFacade();
        assertFalse(facade.isActive());

        assertTrue(facade.recordTaskStarted("wl/task").getSuccess());
        assertTrue(facade.recordElements("wl/task", 5L).getSuccess());
        assertTrue(facade.recordBytesProcessed("wl/task", 100L).getSuccess());
        assertTrue(facade.recordBatchSize("wl/task", 64L).getSuccess());

        // NullPerfMetrics contract methods directly — all quiet success
        NullPerfMetrics nullMetrics = new NullPerfMetrics();
        assertTrue(nullMetrics.registerWorkloadProfile(null).getSuccess());
        assertTrue(nullMetrics.unregisterWorkloadProfile("wl").getSuccess());
        assertTrue(nullMetrics.recordTaskLifecycle("wl", "p", "o").getSuccess());
        assertTrue(nullMetrics.recordElements("wl", 1L).getSuccess());
        assertTrue(nullMetrics.recordWorkerAllocation("wl", 1, 1).getSuccess());
        assertTrue(nullMetrics.closeScope("wl").getSuccess());
        assertFalse(nullMetrics.isActive());
    }
}
