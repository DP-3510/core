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
import io.github.dp3510.core.interfaces.performance.LxAdaptivePolicyInt;
import io.github.dp3510.core.interfaces.performance.LxGcMonitoringInt;
import io.github.dp3510.core.interfaces.performance.LxMemoryManagementInt;
import io.github.dp3510.core.interfaces.performance.LxPerfMetricsInt;
import io.github.dp3510.core.interfaces.performance.LxPerfModuleInt;
import io.github.dp3510.core.interfaces.performance.LxPerformanceConstraintsInt;
import io.github.dp3510.core.interfaces.performance.LxWorkloadPerformanceProfileInt;
import io.github.dp3510.core.modules.PerformanceTuningModule;
import io.github.dp3510.core.modules.perf.models.AdaptiveDirective;
import io.github.dp3510.core.modules.perf.models.GcEventSummary;
import io.github.dp3510.core.modules.perf.models.GcPauseKind;
import io.github.dp3510.core.modules.perf.models.GcRequestContext;
import io.github.dp3510.core.modules.perf.models.GcRequestDecision;
import io.github.dp3510.core.modules.perf.models.GcStatsSnapshot;
import io.github.dp3510.core.modules.perf.models.PerfSample;
import io.github.dp3510.core.modules.perf.models.WorkloadMetricSnapshot;
import io.github.dp3510.core.modules.perf.models.WorkloadPerformanceProfile;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class PerfMetricsRegistryModuleTest {

    // SUPPORT
    private PerformanceTuningModule originalTuningModule;
    private LxPerfMetricsInt originalPerfMetrics;
    private LxMemoryManagementInt originalMemoryManagement;
    private LxGcMonitoringInt originalGcMonitoring;
    private LxAdaptivePolicyInt originalAdaptivePolicy;
    private LxPerfModuleInt originalPerfModule;
    private LxPerformanceConstraintsInt originalPerformanceConstraints;

    private static final class FakeGcMonitoring implements LxGcMonitoringInt {

        private GcStatsSnapshot SNAPSHOT;

        public ProcessingResult<GcStatsSnapshot> fetchGcStatsSnapshot() {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "ok", this.SNAPSHOT);
        }

        public ProcessingResult<GcRequestDecision> evaluateGcRequest(GcRequestContext context) {
            return ProcessingResult.success("ok", null);
        }

        public boolean isExplicitGcDisabled() { return false; }
        public boolean isActive() { return true; }
    }

    private static final class FakeAdaptivePolicy implements LxAdaptivePolicyInt {

        private final List<AdaptiveDirective> DIRECTIVES = new ArrayList<>();

        public ProcessingResult<List<AdaptiveDirective>> fetchActiveDirectives(String scopeId) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "ok", new ArrayList<>(this.DIRECTIVES));
        }

        public ProcessingResult<Boolean> registerDirectiveConsumer(
            io.github.dp3510.core.interfaces.performance.LxAdaptiveDirectiveConsumerInt consumer
        ) {
            return ProcessingResult.success("ok", true);
        }

        public boolean isActive() { return true; }
    }

    @BeforeEach
    public void backupRuntimeState() {
        this.originalTuningModule = ModuleManager.getPerformanceTuningModule();
        this.originalPerfMetrics = ModuleManager.getModule(LxPerfMetricsInt.class);
        this.originalMemoryManagement = ModuleManager.getModule(LxMemoryManagementInt.class);
        this.originalGcMonitoring = ModuleManager.getModule(LxGcMonitoringInt.class);
        this.originalAdaptivePolicy = ModuleManager.getModule(LxAdaptivePolicyInt.class);
        this.originalPerfModule = ModuleManager.getModule(LxPerfModuleInt.class);
        this.originalPerformanceConstraints = ModuleManager.getModule(LxPerformanceConstraintsInt.class);
    }

    @AfterEach
    public void restoreRuntimeState() {
        restoreTyped(LxPerfMetricsInt.class, this.originalPerfMetrics);
        restoreTyped(LxMemoryManagementInt.class, this.originalMemoryManagement);
        restoreTyped(LxGcMonitoringInt.class, this.originalGcMonitoring);
        restoreTyped(LxAdaptivePolicyInt.class, this.originalAdaptivePolicy);
        restoreTyped(LxPerfModuleInt.class, this.originalPerfModule);
        restoreTyped(LxPerformanceConstraintsInt.class, this.originalPerformanceConstraints);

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

    private void removeSiblingEngines() {
        ModuleManager.removeModule(LxMemoryManagementInt.class);
        ModuleManager.removeModule(LxGcMonitoringInt.class);
        ModuleManager.removeModule(LxAdaptivePolicyInt.class);
    }

    private GcStatsSnapshot buildGcSnapshotWithEvents(
        List<GcEventSummary> events
    ) {
        return new GcStatsSnapshot(
            events.size(), 0L, 0.0, 0.0, 0L, 0L, 0.0,
            new HashMap<>(), new HashMap<>(), events
        );
    }

    // TESTS
    @Test
    public void testHeadlessStartStopAndSampleWithoutTerminal() {
        // headless acceptance: the module is instantiated and driven with
        // no Terminal/ConsoleController involvement whatsoever
        removeSiblingEngines();
        ModuleManager.setPerformanceTuningModule(buildTuningModule(new HashMap<>()));

        PerfMetricsRegistryModule registry = new PerfMetricsRegistryModule();

        assertFalse(registry.isActive());
        ProcessingResult<Boolean> startResult = registry.start();
        assertTrue(startResult.getSuccess());
        assertTrue(registry.isActive());

        // second start is rejected — lifecycle is single-active
        assertFalse(registry.start().getSuccess());

        registry.sampleTick();

        ProcessingResult<PerfSample> sampleResult = registry.fetchLatestSample();
        assertTrue(sampleResult.getSuccess());
        assertNotNull(sampleResult.getData());
        assertNotNull(sampleResult.getData().getVmName());

        // no sibling engines registered → dependent field groups degrade
        assertNull(sampleResult.getData().getMemorySample());
        assertNull(sampleResult.getData().getMemoryPressureState());
        assertEquals(-1.0, sampleResult.getData().getGcAveragePauseMillis());
        assertEquals(-1, sampleResult.getData().getActiveAdaptiveDirectiveCount());

        ProcessingResult<List<PerfSample>> historyResult = registry.fetchSampleHistory();
        assertTrue(historyResult.getSuccess());
        // the daemon scheduler fires an immediate first tick (initial
        // delay 0) plus the manual sampleTick — at least one sample
        assertTrue(historyResult.getData().size() >= 1);

        ProcessingResult<Boolean> stopResult = registry.stop();
        assertTrue(stopResult.getSuccess());
        assertFalse(registry.isActive());
        assertFalse(registry.stop().getSuccess());
    }

    @Test
    public void testHistoryIsBoundedByConfiguredWindow() {
        removeSiblingEngines();
        Map<String, String> values = new HashMap<>();
        values.put("PERF_METRICS_HISTORY_WINDOW", "3");
        values.put("PERF_MONITOR_INTERVAL_MS", "100");
        ModuleManager.setPerformanceTuningModule(buildTuningModule(values));

        PerfMetricsRegistryModule registry = new PerfMetricsRegistryModule();
        assertTrue(registry.start().getSuccess());

        for (int i = 0; i < 6; i++)
            registry.sampleTick();

        ProcessingResult<List<PerfSample>> historyResult = registry.fetchSampleHistory();
        assertTrue(historyResult.getSuccess());
        assertEquals(3, historyResult.getData().size());

        registry.stop();
    }

    @Test
    public void testRecordingApiAggregatesIntoQueryableSeries() {
        removeSiblingEngines();
        ModuleManager.setPerformanceTuningModule(buildTuningModule(new HashMap<>()));

        PerfMetricsRegistryModule registry = new PerfMetricsRegistryModule();
        assertTrue(registry.start().getSuccess());

        assertTrue(registry.recordElements("workload-a/task-1", 500L).getSuccess());
        assertTrue(registry.recordWorkerAllocation("workload-a/task-1", 4, 2).getSuccess());
        assertTrue(registry.recordTaskLifecycle("workload-a/task-1", "started", null).getSuccess());
        assertTrue(registry.recordTaskLifecycle("workload-a/task-1", "finished", "completed").getSuccess());

        ProcessingResult<WorkloadMetricSnapshot> snapshotResult = registry.fetchSeriesSnapshot("workload-a/task-1");
        assertTrue(snapshotResult.getSuccess());

        WorkloadMetricSnapshot snapshot = snapshotResult.getData();
        assertEquals("workload-a", snapshot.getWorkloadId());
        assertEquals("task-1", snapshot.getTaskId());
        assertEquals(500L, snapshot.getElementsProcessed());
        assertEquals(4L, snapshot.getAllocatedWorkers());
        assertEquals(2L, snapshot.getActiveWorkers());
        assertEquals(0L, snapshot.getInFlightTasks());
        assertEquals(1L, snapshot.getTaskDurationCount());
        assertEquals(Long.valueOf(1L), snapshot.getOutcomeCounts().get("completed"));

        registry.stop();
    }

    @Test
    public void testUnknownScopeAutoCreatesButCloseScopeRejectsUnknown() {
        removeSiblingEngines();
        ModuleManager.setPerformanceTuningModule(buildTuningModule(new HashMap<>()));

        PerfMetricsRegistryModule registry = new PerfMetricsRegistryModule();

        // recording never requires prior registration
        assertTrue(registry.recordElements("auto-scope", 10L).getSuccess());

        // closing a scope that was never recorded fails
        assertFalse(registry.closeScope("never-seen").getSuccess());

        assertTrue(registry.closeScope("auto-scope").getSuccess());
        // D18: the closed series is evicted — the scope is no longer queryable
        assertFalse(registry.fetchSeriesSnapshot("auto-scope").getSuccess());
        assertEquals(0, registry.seriesCount());
    }

    @Test
    public void testClosedScopeSeriesAreEvictedSoSeriesCountStaysBounded() {
        removeSiblingEngines();
        ModuleManager.setPerformanceTuningModule(buildTuningModule(new HashMap<>()));

        PerfMetricsRegistryModule registry = new PerfMetricsRegistryModule();

        // many unique per-taskRun scope keys — the exact leak shape from
        // ExecutionTaskLogSupport.taskScopeKey (workloadRunId/taskRunId)
        int closedScopes = 300;

        for (int i = 0; i < closedScopes; i++) {
            String scopeKey = "wl-run-" + i + "/task-run-" + i;

            assertTrue(registry.recordElements(scopeKey, 10L).getSuccess());
            assertTrue(registry.recordTaskLifecycle(scopeKey, "finished", "completed").getSuccess());
            assertTrue(registry.closeScope(scopeKey).getSuccess());
        }

        // a workload-level scope (no '/' task segment) evicts on close too
        assertTrue(registry.recordElements("wl-run-workload", 5L).getSuccess());
        assertTrue(registry.closeScope("wl-run-workload").getSuccess());

        // a few still-open scopes stay registered and queryable
        int openScopes = 3;

        for (int i = 0; i < openScopes; i++)
            assertTrue(registry.recordElements("wl-open/task-" + i, 1L).getSuccess());

        // the map holds ONLY the open scopes — closed series cannot accumulate
        assertEquals(openScopes, registry.seriesCount());
        assertEquals(openScopes, registry.fetchAllSeriesSnapshots().getData().size());

        // every closed scope reports not-found on the read paths and a
        // repeated close is an error, not a silent re-close
        assertFalse(registry.fetchSeriesSnapshot("wl-run-0/task-run-0").getSuccess());
        assertFalse(registry.closeScope("wl-run-0/task-run-0").getSuccess());
        assertTrue(registry.fetchSeriesSnapshot("wl-open/task-0").getSuccess());
    }

    @Test
    public void testWorkloadProfileRegistrationSuppliesLabelsAndUnregisterRemoves() {
        removeSiblingEngines();
        ModuleManager.setPerformanceTuningModule(buildTuningModule(new HashMap<>()));

        PerfMetricsRegistryModule registry = new PerfMetricsRegistryModule();

        Map<String, String> labels = new HashMap<>();
        labels.put("env", "test");
        WorkloadPerformanceProfile profile = new WorkloadPerformanceProfile(
            "wl", "task-1", null, 0, 0, 0, 0L, 1024L, labels
        );

        assertTrue(registry.registerWorkloadProfile(profile).getSuccess());
        assertTrue(registry.registerWorkloadProfile(WorkloadPerformanceProfile.defaults("wl")).getSuccess());

        // workload-wide default profile re-registered under "wl" scope;
        // task scope keeps its own series
        ProcessingResult<List<WorkloadMetricSnapshot>> allResult = registry.fetchAllSeriesSnapshots();
        assertTrue(allResult.getSuccess());
        assertEquals(2, allResult.getData().size());

        WorkloadMetricSnapshot taskSnapshot = registry.fetchSeriesSnapshot("wl/task-1").getData();
        assertEquals("test", taskSnapshot.getMetricLabels().get("env"));
        assertEquals(1024L, taskSnapshot.getExpectedElementsPerCycle());

        assertFalse(registry.unregisterWorkloadProfile("missing-wl").getSuccess());
        assertTrue(registry.unregisterWorkloadProfile("wl").getSuccess());
        assertTrue(registry.fetchAllSeriesSnapshots().getData().isEmpty());

        assertFalse(registry.registerWorkloadProfile(null).getSuccess());
        assertFalse(registry.registerWorkloadProfile(WorkloadPerformanceProfile.defaults("")).getSuccess());
        assertFalse(registry.recordElements("  ", 1L).getSuccess());
        assertFalse(registry.recordElements(null, 1L).getSuccess());
    }

    @Test
    public void testGcCorrelationMarksScopesActiveInsidePauseWindow() throws Exception {
        removeSiblingEngines();
        ModuleManager.setPerformanceTuningModule(buildTuningModule(new HashMap<>()));

        FakeGcMonitoring fakeGc = new FakeGcMonitoring();
        ModuleManager.getModuleRegistry().storeModule(LxGcMonitoringInt.class, fakeGc);

        PerfMetricsRegistryModule registry = new PerfMetricsRegistryModule();
        assertTrue(registry.start().getSuccess());

        // baseline tick — establishes the correlation window start; a scope
        // recorded BEFORE it goes stale for the next window. The sleep
        // guarantees the stale activity timestamp is strictly older than
        // the window start (millisecond clock resolution).
        registry.recordElements("wl-stale", 5L);
        Thread.sleep(15L);
        registry.sampleTick();

        // fresh activity inside the upcoming window
        registry.recordElements("wl-active", 100L);

        // a GC pause lands between the ticks
        Thread.sleep(15L);
        long eventTimestamp = System.currentTimeMillis();
        List<GcEventSummary> events = new ArrayList<>();
        events.add(new GcEventSummary(eventTimestamp, "G1 Young", GcPauseKind.YOUNG, 12L, 0L, 0L, 0L));
        fakeGc.SNAPSHOT = buildGcSnapshotWithEvents(events);

        registry.sampleTick();

        WorkloadMetricSnapshot activeSnapshot = registry.fetchSeriesSnapshot("wl-active").getData();
        assertEquals(1L, activeSnapshot.getGcCorrelatedPauseCount());
        assertTrue(activeSnapshot.getLastGcCorrelationEpochMillis() >= eventTimestamp);

        // wl-stale's last activity predates the window start → no hint
        WorkloadMetricSnapshot staleSnapshot = registry.fetchSeriesSnapshot("wl-stale").getData();
        assertEquals(0L, staleSnapshot.getGcCorrelatedPauseCount());
        assertEquals(-1L, staleSnapshot.getLastGcCorrelationEpochMillis());

        registry.stop();
    }

    @Test
    public void testAssemblyRegistersMetricsEngineAsTypedModule() {
        Map<String, String> values = new HashMap<>();
        values.put("PERF_WORKLOAD_METRICS_ENABLED", "true");
        ModuleManager.setPerformanceTuningModule(buildTuningModule(values));

        ProcessingResult<Boolean> assemblyResult = new ModuleBuilderControllerModule().assemblePerfModuleWithResult();
        assertTrue(assemblyResult.getSuccess());

        LxPerfMetricsInt metrics = ModuleManager.getModule(LxPerfMetricsInt.class);
        assertNotNull(metrics);
        assertTrue(metrics instanceof PerfMetricsRegistryModule);
        assertTrue(metrics.isActive());

        // coordinator resolves it as the PERF_METRICS engine
        assertNotNull(ModuleManager.getPerfModule().getPerfMetrics());
    }
}
