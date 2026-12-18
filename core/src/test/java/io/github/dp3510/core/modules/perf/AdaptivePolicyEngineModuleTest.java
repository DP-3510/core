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
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.builders.env.modules.PerformanceTuningModuleBuilder;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.performance.LxAdaptiveDirectiveConsumerInt;
import io.github.dp3510.core.interfaces.performance.LxAdaptivePolicyInt;
import io.github.dp3510.core.interfaces.performance.LxGcMonitoringInt;
import io.github.dp3510.core.interfaces.performance.LxMemoryManagementInt;
import io.github.dp3510.core.interfaces.performance.LxPerformanceConstraintsInt;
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

// PERF-06 module tests (sections/08 §3.2) — lifecycle, the PERF_ADAPTIVE_*
// enable gate, pull/push directive delivery, expiry filtering and
// consumer-failure isolation against fake perf engines registered in
// ModuleManager
public class AdaptivePolicyEngineModuleTest {

    // SUPPORT
    private LxMemoryManagementInt originalMemoryManagement;
    private LxGcMonitoringInt originalGcMonitoring;
    private LxPerformanceConstraintsInt originalPerformanceConstraints;
    private LxAdaptivePolicyInt originalAdaptivePolicy;

    private static final class FakeMemoryManagement implements LxMemoryManagementInt {

        private volatile MemorySample LAST_SAMPLE;
        private volatile MemoryPressureState PRESSURE_STATE;

        private FakeMemoryManagement(
            double heapUsedPercent
        ) {
            this.LAST_SAMPLE = buildSample(heapUsedPercent);
            this.PRESSURE_STATE = MemoryPressureState.NORMAL;
        }

        private static MemorySample buildSample(
            double heapUsedPercent
        ) {
            return new MemorySample(
                1L, 1L, 1L, 1L, heapUsedPercent,
                1L, 1L,
                1L, 1L, 1L,
                1L, 12.5,
                null, null
            );
        }

        public ProcessingResult<MemoryPressureState> fetchPressureState() {
            return ProcessingResult.success("ok", this.PRESSURE_STATE);
        }

        public ProcessingResult<MemorySample> fetchLatestSample() {
            return ProcessingResult.success("ok", this.LAST_SAMPLE);
        }

        public boolean isExplicitGcDisabled() { return false; }
        public ProcessingResult<Boolean> beginScope(String scopeId, long threadId) { return ProcessingResult.success("ok", true); }
        public ProcessingResult<Boolean> endScope(String scopeId) { return ProcessingResult.success("ok", true); }
        public ProcessingResult<Boolean> requestCleanup(CleanupPoint cleanupPoint, String scopeId) { return ProcessingResult.success("ok", true); }
        public ProcessingResult<Boolean> registerTempResource(String resourceId, String ownerScopeId, long estimatedBytes, Runnable releasableAction) { return ProcessingResult.success("ok", true); }
        public ProcessingResult<Boolean> releaseTempResource(String resourceId) { return ProcessingResult.success("ok", true); }
        public ProcessingResult<Boolean> sweepTempResources() { return ProcessingResult.success("ok", true); }
        public ProcessingResult<Boolean> sweepTempResources(String scopeId) { return ProcessingResult.success("ok", true); }
        public boolean isActive() { return true; }
    }

    // parks inside fetchLatestSample() until RELEASE is counted down and
    // IGNORES interrupts, so shutdownNow cannot release it — the engine
    // tick stays stuck through the whole drain + force-await window
    // (~2 s), the deterministic F33/F36 seam: stop() must await the
    // in-flight tick inside the bounded drain and hold STOPPING so
    // start() is rejected while the drain is outstanding
    private static final class ParkedMemoryManagement implements LxMemoryManagementInt {

        private final CountDownLatch SAMPLE_ENTERED;
        private final CountDownLatch RELEASE;

        private ParkedMemoryManagement(
            CountDownLatch sampleEntered,
            CountDownLatch release
        ) {
            this.SAMPLE_ENTERED = sampleEntered;
            this.RELEASE = release;
        }

        public ProcessingResult<MemoryPressureState> fetchPressureState() {
            return ProcessingResult.success("ok", MemoryPressureState.NORMAL);
        }

        public ProcessingResult<MemorySample> fetchLatestSample() {
            this.SAMPLE_ENTERED.countDown();

            while (this.RELEASE.getCount() > 0L) {
                try {
                    this.RELEASE.await(50L, TimeUnit.MILLISECONDS);
                }
                catch (InterruptedException e) {
                    // shutdownNow interrupts must not release the park —
                    // the interrupt flag is consumed by await() and the
                    // loop simply re-parks until the test releases it
                }
            }

            return ProcessingResult.success("ok", null);
        }

        public boolean isExplicitGcDisabled() { return false; }
        public ProcessingResult<Boolean> beginScope(String scopeId, long threadId) { return ProcessingResult.success("ok", true); }
        public ProcessingResult<Boolean> endScope(String scopeId) { return ProcessingResult.success("ok", true); }
        public ProcessingResult<Boolean> requestCleanup(CleanupPoint cleanupPoint, String scopeId) { return ProcessingResult.success("ok", true); }
        public ProcessingResult<Boolean> registerTempResource(String resourceId, String ownerScopeId, long estimatedBytes, Runnable releasableAction) { return ProcessingResult.success("ok", true); }
        public ProcessingResult<Boolean> releaseTempResource(String resourceId) { return ProcessingResult.success("ok", true); }
        public ProcessingResult<Boolean> sweepTempResources() { return ProcessingResult.success("ok", true); }
        public ProcessingResult<Boolean> sweepTempResources(String scopeId) { return ProcessingResult.success("ok", true); }
        public boolean isActive() { return true; }
    }

    private static final class FakeGcMonitoring implements LxGcMonitoringInt {

        public ProcessingResult<GcStatsSnapshot> fetchGcStatsSnapshot() {
            return ProcessingResult.success("ok", new GcStatsSnapshot(0L, 0L, 12.5, 0.0, 0L, 0L, 0.0, null, null, null));
        }

        public ProcessingResult<GcRequestDecision> evaluateGcRequest(GcRequestContext context) { return ProcessingResult.success("ok", null); }
        public boolean isExplicitGcDisabled() { return false; }
        public boolean isActive() { return true; }
    }

    private static final class FakePerformanceConstraints implements LxPerformanceConstraintsInt {

        private final int maxWorkerThreads;

        private FakePerformanceConstraints(
            int maxWorkerThreads
        ) {
            this.maxWorkerThreads = maxWorkerThreads;
        }

        public int getMaxWorkerThreads() { return this.maxWorkerThreads; }
        public int getMaxRealCores() { return 0; }
        public int getReservedCores() { return 0; }
        public int getDefaultWorkerPriority() { return 0; }
    }

    private static final class CollectingConsumer implements LxAdaptiveDirectiveConsumerInt {

        private final List<AdaptiveDirective> RECEIVED = new ArrayList<>();
        private final boolean THROW_ON_RECEIVE;

        private CollectingConsumer(
            boolean throwOnReceive
        ) {
            this.THROW_ON_RECEIVE = throwOnReceive;
        }

        public ProcessingResult<Boolean> onAdaptiveDirective(
            AdaptiveDirective directive
        ) {
            if (this.THROW_ON_RECEIVE)
                throw new RuntimeException("consumer failure");

            this.RECEIVED.add(directive);
            return ProcessingResult.success("ok", true);
        }
    }

    @BeforeEach
    public void backupRuntimeState() {
        this.originalMemoryManagement = ModuleManager.getModule(LxMemoryManagementInt.class);
        this.originalGcMonitoring = ModuleManager.getModule(LxGcMonitoringInt.class);
        this.originalPerformanceConstraints = ModuleManager.getModule(LxPerformanceConstraintsInt.class);
        this.originalAdaptivePolicy = ModuleManager.getModule(LxAdaptivePolicyInt.class);
    }

    @AfterEach
    public void restoreRuntimeState() {
        restoreTyped(LxMemoryManagementInt.class, this.originalMemoryManagement);
        restoreTyped(LxGcMonitoringInt.class, this.originalGcMonitoring);
        restoreTyped(LxPerformanceConstraintsInt.class, this.originalPerformanceConstraints);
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

    private PerformanceTuningModule buildTuningModule(
        Map<String, String> values
    ) {
        return new PerformanceTuningModuleBuilder(EnvironmentModule.of(values)).build().getData();
    }

    private PerformanceTuningModule buildEnabledTuningModule() {
        Map<String, String> values = new HashMap<>();
        values.put("PERF_ADAPTIVE_ENABLED", "true");
        values.put("PERF_ADAPTIVE_CHECK_INTERVAL_MS", "100");
        values.put("PERF_ADAPTIVE_STABILIZATION_SAMPLES", "1");
        return buildTuningModule(values);
    }

    private List<AdaptiveDirective> pollDirectives(
        AdaptivePolicyEngineModule module,
        long timeoutMillis
    ) {
        return pollDirectives(module, timeoutMillis, 1);
    }

    private List<AdaptiveDirective> pollDirectives(
        AdaptivePolicyEngineModule module,
        long timeoutMillis,
        int minSize
    ) {
        long deadline = System.currentTimeMillis() + timeoutMillis;

        while (System.currentTimeMillis() < deadline) {
            ProcessingResult<List<AdaptiveDirective>> result = module.fetchActiveDirectives(null);

            if (result.getSuccess() && result.getData() != null && result.getData().size() >= minSize)
                return result.getData();

            try {
                Thread.sleep(50L);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return new ArrayList<>();
            }
        }

        return new ArrayList<>();
    }

    // TESTS
    @Test
    public void testDisabledConfigStartsButEmitsNoDirectives() {
        // PERF_ADAPTIVE_ENABLED defaults to false — the dangerous-feature
        // gate; the coordinator would never start the engine, and even a
        // manually started module must not evaluate
        AdaptivePolicyEngineModule module = new AdaptivePolicyEngineModule(new PerformanceTuningModule());
        ModuleManager.getModuleRegistry().storeModule(LxMemoryManagementInt.class, new FakeMemoryManagement(95.0));

        assertTrue(module.start().getSuccess());
        assertTrue(module.isActive());

        try {
            Thread.sleep(500L);

            ProcessingResult<List<AdaptiveDirective>> result = module.fetchActiveDirectives(null);
            assertTrue(result.getSuccess());
            assertTrue(result.getData().isEmpty());
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            fail("Interrupted while waiting for the disabled adaptive engine.");
        }
        finally {
            module.stop();
        }
    }

    @Test
    public void testEnabledEngineEmitsPushesAndServesDirectives() {
        // the concurrency directive needs a ceiling above 1 to step down
        assumeTrue(Runtime.getRuntime().availableProcessors() >= 2);

        AdaptivePolicyEngineModule module = new AdaptivePolicyEngineModule(buildEnabledTuningModule());
        ModuleManager.getModuleRegistry().storeModule(LxMemoryManagementInt.class, new FakeMemoryManagement(95.0));
        ModuleManager.getModuleRegistry().storeModule(LxGcMonitoringInt.class, new FakeGcMonitoring());
        ModuleManager.getModuleRegistry().storeModule(LxPerformanceConstraintsInt.class, new FakePerformanceConstraints(4));

        CollectingConsumer consumer = new CollectingConsumer(false);
        assertTrue(module.registerDirectiveConsumer(consumer).getSuccess());
        assertTrue(module.start().getSuccess());

        try {
            // min 2: the engine emits CONCURRENCY + BATCH_SIZE in one
            // evaluation, but a mid-tick poll can observe only the first
            // registered directive — wait for the complete pair
            List<AdaptiveDirective> directives = pollDirectives(module, 10_000L, 2);

            assertFalse(directives.isEmpty());
            assertEquals(2, directives.size());

            long nowNanos = System.nanoTime();

            for (int i = 0; i < directives.size(); i++) {
                AdaptiveDirective directive = directives.get(i);

                assertNull(directive.getScopeId());
                assertTrue(directive.getExpiresAtNanos() > nowNanos);
                assertTrue(directive.getReason().contains("95.0"));
            }

            // push side received the same emission
            assertEquals(2, consumer.RECEIVED.size());

            // scope-filtered pull returns only matching scopes — global
            // directives are not visible under a workload scopeId
            ProcessingResult<List<AdaptiveDirective>> scopedResult = module.fetchActiveDirectives("workload-x");
            assertTrue(scopedResult.getSuccess());
            assertTrue(scopedResult.getData().isEmpty());
        }
        finally {
            module.stop();
        }
    }

    @Test
    public void testConsumerFailureIsIsolatedAndDirectiveStaysRegistered() {
        AdaptivePolicyEngineModule module = new AdaptivePolicyEngineModule(buildEnabledTuningModule());
        ModuleManager.getModuleRegistry().storeModule(LxMemoryManagementInt.class, new FakeMemoryManagement(95.0));

        CollectingConsumer failingConsumer = new CollectingConsumer(true);
        assertTrue(module.registerDirectiveConsumer(failingConsumer).getSuccess());
        assertTrue(module.start().getSuccess());

        try {
            // the consumer throws on every push — the tick must survive
            // and the pull API must still serve the directives
            List<AdaptiveDirective> directives = pollDirectives(module, 10_000L);
            assertFalse(directives.isEmpty());
        }
        finally {
            module.stop();
        }
    }

    @Test
    public void testExpiredDirectivesArePurgedFromRegistry() {
        // PERF-06 review finding 2: expired registry entries must be
        // evicted, not kept until overwritten — cooldown 0 + 100 ms check
        // interval gives the minimum 1 s directive TTL
        Map<String, String> values = new HashMap<>();
        values.put("PERF_ADAPTIVE_ENABLED", "true");
        values.put("PERF_ADAPTIVE_CHECK_INTERVAL_MS", "100");
        values.put("PERF_ADAPTIVE_STABILIZATION_SAMPLES", "1");
        values.put("PERF_ADAPTIVE_COOLDOWN_MS", "1");

        AdaptivePolicyEngineModule module = new AdaptivePolicyEngineModule(buildTuningModule(values));
        ModuleManager.getModuleRegistry().storeModule(LxMemoryManagementInt.class, new FakeMemoryManagement(95.0));

        assertTrue(module.start().getSuccess());

        try {
            List<AdaptiveDirective> directives = pollDirectives(module, 10_000L, 1);
            assertFalse(directives.isEmpty());
            assertTrue(module.fetchDirectiveRegistrySize() >= 1);
        }
        finally {
            module.stop();
        }

        try {
            // outlive the 1 s TTL with the engine stopped so no tick
            // re-registers fresh directives; the next pull lazily purges
            Thread.sleep(1_300L);

            ProcessingResult<List<AdaptiveDirective>> result = module.fetchActiveDirectives(null);
            assertTrue(result.getSuccess());
            assertTrue(result.getData().isEmpty());
            assertEquals(0, module.fetchDirectiveRegistrySize());
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            fail("Interrupted while waiting for directive expiry.");
        }
    }

    @Test
    public void testLifecycleAndMissingMemoryInput() {
        AdaptivePolicyEngineModule module = new AdaptivePolicyEngineModule(buildEnabledTuningModule());

        // no LxMemoryManagementInt registered → ticks skip quietly after
        // one WARNING; lifecycle still works
        assertTrue(module.start().getSuccess());

        try {
            Thread.sleep(400L);

            ProcessingResult<List<AdaptiveDirective>> result = module.fetchActiveDirectives(null);
            assertTrue(result.getSuccess());
            assertTrue(result.getData().isEmpty());
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            fail("Interrupted while waiting for the adaptive engine tick.");
        }
        finally {
            assertTrue(module.stop().getSuccess());
            assertFalse(module.isActive());
            assertFalse(module.stop().getSuccess());
        }
    }

    // F33/F36 — stop() must await the in-flight engineTick inside the
    // bounded drain (never return while a tick still mutates the
    // directive registry) and must hold STOPPING so start() is rejected
    // while the drain is outstanding; the parked memory read holds the
    // tick — and therefore the drain — open deterministically
    @Test
    public void testStopDrainsInFlightTickAndRejectsStartDuringDrain() throws Exception {
        Map<String, String> values = new HashMap<>();
        values.put("PERF_ADAPTIVE_ENABLED", "true");
        values.put("PERF_ADAPTIVE_CHECK_INTERVAL_MS", "100");
        values.put("PERF_ADAPTIVE_STABILIZATION_SAMPLES", "1");

        CountDownLatch sampleEntered = new CountDownLatch(1);
        CountDownLatch releaseSample = new CountDownLatch(1);
        AdaptivePolicyEngineModule module = new AdaptivePolicyEngineModule(buildTuningModule(values));

        ModuleManager.getModuleRegistry().storeModule(LxMemoryManagementInt.class, new ParkedMemoryManagement(sampleEntered, releaseSample));

        assertTrue(module.start().getSuccess());

        // wait until a tick is provably parked inside the memory read
        assertTrue(sampleEntered.await(5000L, TimeUnit.MILLISECONDS));

        ExecutorService executor = Executors.newSingleThreadExecutor();
        ExecutorService observerExecutor = Executors.newSingleThreadExecutor();

        try {
            long stopSubmitNanos = System.nanoTime();

            Future<ProcessingResult<Boolean>> stopFuture = executor.submit(new Callable<ProcessingResult<Boolean>>() {
                @Override
                public ProcessingResult<Boolean> call() {
                    return module.stop();
                }
            });

            // dedicated observer samples the whole drain window instead
            // of the test thread polling transient flags once — ACTIVE is
            // cleared in the same critical section that sets STOPPING and
            // stays cleared for the whole ~2 s bounded drain, so once it
            // flips every start()/stop() must be rejected until
            // stopFuture completes; sampling repeatedly makes the check
            // immune to test-thread descheduling on starved CI runners
            Future<boolean[]> drainChecksFuture = observerExecutor.submit(new Callable<boolean[]>() {
                @Override
                public boolean[] call() throws Exception {
                    long waitDeadline = System.currentTimeMillis() + 30000L;

                    while (module.isActive() && System.currentTimeMillis() < waitDeadline)
                        Thread.sleep(1L);

                    boolean stopRejected = false;
                    boolean startRejected = false;
                    long checksDeadline = System.currentTimeMillis() + 30000L;

                    while (!stopFuture.isDone() && System.currentTimeMillis() < checksDeadline) {
                        if (!stopRejected)
                            stopRejected = !module.stop().getSuccess();

                        if (!startRejected) {
                            ProcessingResult<Boolean> startResult = module.start();

                            startRejected = !startResult.getSuccess() && startResult.getMessage().contains("stopping");
                        }

                        if (stopRejected && startRejected)
                            break;

                        Thread.sleep(1L);
                    }

                    return new boolean[]{stopRejected, startRejected};
                }
            });

            ProcessingResult<Boolean> stopResult = stopFuture.get(30L, TimeUnit.SECONDS);
            boolean[] drainChecks = drainChecksFuture.get(30L, TimeUnit.SECONDS);

            // the parked tick holds the scheduler worker, so the bounded
            // drain cannot finish faster than its two 1000 ms awaits —
            // a lower bound proves stop() really waited for the tick
            // instead of returning immediately after shutdown()
            long stopElapsedMillis = (System.nanoTime() - stopSubmitNanos) / 1_000_000L;

            releaseSample.countDown();

            assertTrue(stopResult.getSuccess());
            assertTrue(stopElapsedMillis >= 1500L);
            assertTrue(drainChecks[0], "a second stop() during the drain must be rejected.");
            assertTrue(drainChecks[1], "start() during the drain must be rejected.");
            assertFalse(module.isStopping());
            assertFalse(module.isActive());

            // after the drain completes the module can start again
            assertTrue(module.start().getSuccess());
            assertTrue(module.stop().getSuccess());
        }
        finally {
            releaseSample.countDown();
            executor.shutdownNow();
            observerExecutor.shutdownNow();
            module.stop();
        }
    }
}
