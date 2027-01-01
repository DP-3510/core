package io.github.dp3510.core.modules.perf;
// java
import java.lang.management.OperatingSystemMXBean;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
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
import io.github.dp3510.core.tools.VariablesModule;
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
        return new PerformanceTuningModuleBuilder(VariablesModule.of(overrides)).build().getData();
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
        labels.put("var", "test");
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
        assertEquals("test", taskSnapshot.getMetricLabels().get("var"));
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

    // B-NO-RSS-METRIC — the sampler reads
    // com.sun.management.OperatingSystemMXBean.getCommittedVirtualMemorySize
    // as the process-RSS proxy; a plain java.lang.management bean (the
    // non-HotSpot shape) must degrade the field to -1
    @Test
    public void testSampleReportsUnavailableProcessRssOnPlainOsBean() {
        removeSiblingEngines();
        Map<String, String> values = new HashMap<>();
        values.put("PERF_MONITOR_INTERVAL_MS", "100");
        ModuleManager.setPerformanceTuningModule(buildTuningModule(values));

        OperatingSystemMXBean plainOsBean = new OperatingSystemMXBean() {
            @Override
            public double getSystemLoadAverage() { return -1.0; }
            @Override
            public String getArch() { return "test"; }
            @Override
            public int getAvailableProcessors() { return 4; }
            @Override
            public String getName() { return "test"; }
            @Override
            public String getVersion() { return "test"; }
            @Override
            public javax.management.ObjectName getObjectName() { return null; }
        };

        PerfMetricsRegistryModule registry = new PerfMetricsRegistryModule(
            buildTuningModule(values), null, null, plainOsBean, null
        );
        assertTrue(registry.start().getSuccess());
        registry.sampleTick();

        ProcessingResult<PerfSample> sampleResult = registry.fetchLatestSample();
        assertTrue(sampleResult.getSuccess());
        assertEquals(-1L, sampleResult.getData().getProcessRssBytes());

        registry.stop();
    }

    @Test
    public void testSampleCapturesCommittedVirtualMemoryAsProcessRss() {
        removeSiblingEngines();
        Map<String, String> values = new HashMap<>();
        values.put("PERF_MONITOR_INTERVAL_MS", "100");
        ModuleManager.setPerformanceTuningModule(buildTuningModule(values));

        final long expectedRssBytes = 4321L;

        OperatingSystemMXBean sunOsBean = newSunOsBeanProxy(new InvocationHandler() {
            @Override
            public Object invoke(
                Object proxy,
                Method method,
                Object[] args
            ) {
                if ("getCommittedVirtualMemorySize".equals(method.getName()))
                    return expectedRssBytes;

                return defaultProxyValue(method.getReturnType());
            }
        });

        PerfMetricsRegistryModule registry = new PerfMetricsRegistryModule(
            buildTuningModule(values), null, null, sunOsBean, null
        );
        assertTrue(registry.start().getSuccess());
        registry.sampleTick();

        ProcessingResult<PerfSample> sampleResult = registry.fetchLatestSample();
        assertTrue(sampleResult.getSuccess());
        assertEquals(expectedRssBytes, sampleResult.getData().getProcessRssBytes());

        registry.stop();
    }

    // B-STOP-NO-AWAIT — a sampler tick parked inside the OS bean must be
    // interrupted by shutdownNow during stop(); without the bounded
    // awaitTermination + shutdownNow path the daemon thread survives
    @Test
    public void testStopInterruptsHungSamplerTickAndDrainsScheduler() throws Exception {
        removeSiblingEngines();
        Map<String, String> values = new HashMap<>();
        values.put("PERF_MONITOR_INTERVAL_MS", "100");
        ModuleManager.setPerformanceTuningModule(buildTuningModule(values));

        final CountDownLatch tickEntered = new CountDownLatch(1);

        OperatingSystemMXBean blockingOsBean = newSunOsBeanProxy(new InvocationHandler() {
            @Override
            public Object invoke(
                Object proxy,
                Method method,
                Object[] args
            ) throws Exception {
                if ("getSystemLoadAverage".equals(method.getName())) {
                    tickEntered.countDown();

                    try {
                        new CountDownLatch(1).await();
                    }
                    catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }

                    return -1.0;
                }

                return defaultProxyValue(method.getReturnType());
            }
        });

        PerfMetricsRegistryModule registry = new PerfMetricsRegistryModule(
            buildTuningModule(values), null, null, blockingOsBean, null
        );

        // other tests may leak a daemon sampler (e.g. the assembly test
        // starts one without stopping) — track the baseline count
        int baselineSamplerThreads = countNamedThreadsAlive("perf-metrics-registry");

        assertTrue(registry.start().getSuccess());

        // wait until a sampler tick is parked inside the OS bean
        assertTrue(tickEntered.await(5000L, TimeUnit.MILLISECONDS));

        long stopStartedAt = System.currentTimeMillis();
        ProcessingResult<Boolean> stopResult = registry.stop();
        long stopElapsedMillis = System.currentTimeMillis() - stopStartedAt;

        assertTrue(stopResult.getSuccess());
        // bounded: drain window plus one forced await — stop() must never
        // hang on a stuck tick
        assertTrue(stopElapsedMillis < 15000L);

        // shutdownNow interrupted the parked tick; this registry's sampler
        // thread exits and the alive count returns to the pre-test baseline
        assertTrue(awaitNamedThreadCountAtMost("perf-metrics-registry", baselineSamplerThreads, 5000L));
        assertFalse(registry.isActive());
    }

    // F36 — while a stop drain is outstanding start() must be rejected
    // instead of building a second sampler; the interrupt-ignoring
    // parked OS-bean read holds the sampler tick — and therefore the
    // drain — open deterministically (~2 s window)
    @Test
    public void testStartRejectedWhileStopDrainIsOutstanding() throws Exception {
        removeSiblingEngines();
        Map<String, String> values = new HashMap<>();
        values.put("PERF_MONITOR_INTERVAL_MS", "100");
        ModuleManager.setPerformanceTuningModule(buildTuningModule(values));

        final CountDownLatch tickEntered = new CountDownLatch(1);
        final CountDownLatch releaseTick = new CountDownLatch(1);

        OperatingSystemMXBean parkedOsBean = newSunOsBeanProxy(new InvocationHandler() {
            @Override
            public Object invoke(
                Object proxy,
                Method method,
                Object[] args
            ) {
                if ("getSystemLoadAverage".equals(method.getName())) {
                    tickEntered.countDown();

                    while (releaseTick.getCount() > 0L) {
                        try {
                            releaseTick.await(50L, TimeUnit.MILLISECONDS);
                        }
                        catch (InterruptedException e) {
                            // shutdownNow interrupts must not release the
                            // park — the loop simply re-parks until the
                            // test releases it
                        }
                    }

                    return -1.0;
                }

                return defaultProxyValue(method.getReturnType());
            }
        });

        PerfMetricsRegistryModule registry = new PerfMetricsRegistryModule(
            buildTuningModule(values), null, null, parkedOsBean, null
        );

        assertTrue(registry.start().getSuccess());
        assertTrue(tickEntered.await(5000L, TimeUnit.MILLISECONDS));

        ExecutorService executor = Executors.newSingleThreadExecutor();

        try {
            Future<ProcessingResult<Boolean>> stopFuture = executor.submit(new Callable<ProcessingResult<Boolean>>() {
                @Override
                public ProcessingResult<Boolean> call() {
                    return registry.stop();
                }
            });

            // wait until the STOPPING drain window is provably open
            long drainDeadline = System.currentTimeMillis() + 5000L;

            while (!registry.isStopping() && System.currentTimeMillis() < drainDeadline)
                Thread.sleep(5L);

            assertTrue(registry.isStopping());
            // stop() is still inside the bounded drain — it cannot have
            // completed while the tick stays parked
            assertFalse(stopFuture.isDone());

            ProcessingResult<Boolean> startDuringStopResult = registry.start();

            assertFalse(startDuringStopResult.getSuccess());
            assertTrue(startDuringStopResult.getMessage().contains("stopping"));

            // a second stop() during the drain is rejected as well —
            // ACTIVE is already false so it reports "not active"
            assertFalse(registry.stop().getSuccess());

            releaseTick.countDown();

            ProcessingResult<Boolean> stopResult = stopFuture.get(30L, TimeUnit.SECONDS);

            assertTrue(stopResult.getSuccess());
            assertFalse(registry.isStopping());
            assertFalse(registry.isActive());

            // after the drain completes the module can start again
            assertTrue(registry.start().getSuccess());
            assertTrue(registry.stop().getSuccess());
        }
        finally {
            releaseTick.countDown();
            executor.shutdownNow();
        }
    }

    // SUPPORT
    private OperatingSystemMXBean newSunOsBeanProxy(
        InvocationHandler invocationHandler
    ) {
        return (OperatingSystemMXBean) Proxy.newProxyInstance(
            getClass().getClassLoader(),
            new Class<?>[] { com.sun.management.OperatingSystemMXBean.class },
            invocationHandler
        );
    }

    private static Object defaultProxyValue(
        Class<?> returnType
    ) {
        if (returnType == long.class || returnType == Long.class)
            return 0L;

        if (returnType == int.class || returnType == Integer.class)
            return 0;

        if (returnType == double.class || returnType == Double.class)
            return -1.0;

        if (returnType == boolean.class || returnType == Boolean.class)
            return false;

        if (returnType == String.class)
            return "test";

        return null;
    }

    private boolean awaitNamedThreadCountAtMost(
        String threadName,
        int maximumCount,
        long timeoutMillis
    ) {
        long deadline = System.currentTimeMillis() + timeoutMillis;

        while (System.currentTimeMillis() < deadline) {
            if (countNamedThreadsAlive(threadName) <= maximumCount)
                return true;

            try {
                Thread.sleep(10);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }

        return countNamedThreadsAlive(threadName) <= maximumCount;
    }

    private int countNamedThreadsAlive(
        String threadName
    ) {
        int count = 0;

        for (Thread thread : Thread.getAllStackTraces().keySet()) {
            if (threadName.equals(thread.getName()) && thread.isAlive())
                count++;
        }

        return count;
    }

    private boolean isNamedThreadAlive(
        String threadName
    ) {
        for (Thread thread : Thread.getAllStackTraces().keySet()) {
            if (threadName.equals(thread.getName()) && thread.isAlive())
                return true;
        }

        return false;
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
