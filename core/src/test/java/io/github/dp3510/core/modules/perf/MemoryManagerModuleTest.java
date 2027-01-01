package io.github.dp3510.core.modules.perf;
// java
import java.lang.management.BufferPoolMXBean;
import java.lang.management.MemoryPoolMXBean;
import java.lang.management.MemoryType;
import java.lang.management.MemoryUsage;
import java.lang.management.MemoryMXBean;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.management.ObjectName;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.builders.variables.modules.PerformanceTuningModuleBuilder;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.performance.LxGcMonitoringInt;
import io.github.dp3510.core.modules.PerformanceTuningModule;
import io.github.dp3510.core.modules.perf.models.BufferPoolSample;
import io.github.dp3510.core.modules.perf.models.CleanupPoint;
import io.github.dp3510.core.modules.perf.models.GcRequestContext;
import io.github.dp3510.core.modules.perf.models.GcRequestDecision;
import io.github.dp3510.core.modules.perf.models.GcStatsSnapshot;
import io.github.dp3510.core.modules.perf.models.MemoryPoolSample;
import io.github.dp3510.core.modules.perf.models.MemorySample;
import io.github.dp3510.core.tools.VariablesModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class MemoryManagerModuleTest {

    // SUPPORT
    private static final class FakeMemoryMXBean implements MemoryMXBean {

        private final MemoryUsage HEAP_USAGE;
        private final MemoryUsage NON_HEAP_USAGE;

        private FakeMemoryMXBean(
            MemoryUsage heapUsage,
            MemoryUsage nonHeapUsage
        ) {
            this.HEAP_USAGE = heapUsage;
            this.NON_HEAP_USAGE = nonHeapUsage;
        }

        public MemoryUsage getHeapMemoryUsage() { return this.HEAP_USAGE; }
        public MemoryUsage getNonHeapMemoryUsage() { return this.NON_HEAP_USAGE; }
        @SuppressWarnings("deprecation")
        public int getObjectPendingFinalizationCount() { return 0; }
        public void gc() { }
        public boolean isVerbose() { return false; }
        public void setVerbose(boolean verbose) { }
        public ObjectName getObjectName() { return null; }
    }

    private static final class FakeBufferPoolMXBean implements BufferPoolMXBean {

        private final String NAME;
        private final long COUNT;
        private final long TOTAL_CAPACITY;
        private final long MEMORY_USED;

        private FakeBufferPoolMXBean(
            String name,
            long count,
            long totalCapacity,
            long memoryUsed
        ) {
            this.NAME = name;
            this.COUNT = count;
            this.TOTAL_CAPACITY = totalCapacity;
            this.MEMORY_USED = memoryUsed;
        }

        public String getName() { return this.NAME; }
        public long getCount() { return this.COUNT; }
        public long getTotalCapacity() { return this.TOTAL_CAPACITY; }
        public long getMemoryUsed() { return this.MEMORY_USED; }
        public ObjectName getObjectName() { return null; }
    }

    private static final class FakeMemoryPoolMXBean implements MemoryPoolMXBean {

        private final String NAME;
        private final MemoryType TYPE;
        private final MemoryUsage USAGE;

        private FakeMemoryPoolMXBean(
            String name,
            MemoryType type,
            MemoryUsage usage
        ) {
            this.NAME = name;
            this.TYPE = type;
            this.USAGE = usage;
        }

        public String getName() { return this.NAME; }
        public MemoryType getType() { return this.TYPE; }
        public MemoryUsage getUsage() { return this.USAGE; }
        public MemoryUsage getCollectionUsage() { return null; }
        public MemoryUsage getPeakUsage() { return this.USAGE; }
        public boolean isValid() { return true; }
        public boolean isUsageThresholdSupported() { return false; }
        public boolean isCollectionUsageThresholdSupported() { return false; }
        public long getUsageThreshold() { return 0L; }
        public void setUsageThreshold(long threshold) { }
        public long getUsageThresholdCount() { return 0L; }
        public boolean isUsageThresholdExceeded() { return false; }
        public long getCollectionUsageThreshold() { return 0L; }
        public void setCollectionUsageThreshold(long threshold) { }
        public long getCollectionUsageThresholdCount() { return 0L; }
        public boolean isCollectionUsageThresholdExceeded() { return false; }
        public String[] getMemoryManagerNames() { return new String[0]; }
        public void resetPeakUsage() { }
        public ObjectName getObjectName() { return null; }
    }

    private static final class FakeAllocationProbe implements MemoryAllocationProbeInt {

        private final boolean SUPPORTED;
        private final boolean ENABLED;
        private final Map<Long, Long> THREAD_TOTAL_BYTES;
        private long nextTotalBytes;

        private FakeAllocationProbe(
            boolean supported,
            boolean enabled,
            long firstTotalBytes
        ) {
            this.SUPPORTED = supported;
            this.ENABLED = enabled;
            this.THREAD_TOTAL_BYTES = new HashMap<>();
            this.nextTotalBytes = firstTotalBytes;
        }

        public boolean isSupported() { return this.SUPPORTED; }
        public boolean isEnabled() { return this.ENABLED; }

        public long fetchAllocatedBytesTotal() {
            if (!this.SUPPORTED || !this.ENABLED)
                return -1L;

            // each read advances the cumulative counter like a live JVM
            long totalBytes = this.nextTotalBytes;
            this.nextTotalBytes += 2_000_000L;
            return totalBytes;
        }

        // per-thread counters like ThreadMXBean.getThreadAllocatedBytes —
        // each read advances that thread's cumulative total by 2 000 000
        public long fetchAllocatedBytes(long threadId) {
            if (!this.SUPPORTED || !this.ENABLED)
                return -1L;

            Long currentBytes = this.THREAD_TOTAL_BYTES.get(Long.valueOf(threadId));

            if (currentBytes == null) {
                currentBytes = Long.valueOf(1_000_000L);
                this.THREAD_TOTAL_BYTES.put(Long.valueOf(threadId), currentBytes);
            }

            this.THREAD_TOTAL_BYTES.put(Long.valueOf(threadId), Long.valueOf(currentBytes.longValue() + 2_000_000L));
            return currentBytes.longValue();
        }
    }

    private MemoryCaptureModule buildCaptureModule(
        MemoryMXBean memoryMXBean,
        List<BufferPoolMXBean> bufferPoolMXBeans,
        List<MemoryPoolMXBean> memoryPoolMXBeans,
        MemoryAllocationProbeInt allocationProbe
    ) {
        return new MemoryCaptureModule(memoryMXBean, bufferPoolMXBeans, memoryPoolMXBeans, allocationProbe);
    }

    private PerformanceTuningModule buildTuningModule(
        long sampleIntervalMs
    ) {
        return buildTuningModule(sampleIntervalMs, new HashMap<>());
    }

    private PerformanceTuningModule buildTuningModule(
        long sampleIntervalMs,
        Map<String, String> extraValues
    ) {
        Map<String, String> values = new HashMap<>();
        values.put("PERF_MEMORY_PRESSURE_CHECK_INTERVAL_MS", String.valueOf(sampleIntervalMs));

        for (Map.Entry<String, String> entry : extraValues.entrySet())
            values.put(entry.getKey(), entry.getValue());

        return new PerformanceTuningModuleBuilder(VariablesModule.of(values)).build().getData();
    }

    private MemoryCaptureModule buildHeapCaptureModule(
        double heapUsedPercent
    ) {
        long heapMaxBytes = 1000L;
        long heapUsedBytes = (long) (heapMaxBytes * heapUsedPercent / 100.0);

        MemoryMXBean memoryMXBean = new FakeMemoryMXBean(
            new MemoryUsage(0L, heapUsedBytes, heapMaxBytes, heapMaxBytes),
            new MemoryUsage(0L, 1L, 2L, -1L)
        );

        return buildCaptureModule(memoryMXBean, new ArrayList<>(), new ArrayList<>(), new FakeAllocationProbe(true, true, 100L));
    }

    // starts the module on a 10 ms sampler and waits for the first
    // sample so requestCleanup sees a real LAST_SAMPLE heap reading
    private MemoryManagerModule startMemoryManager(
        PerformanceTuningModule tuningModule,
        MemoryCaptureModule captureModule
    ) throws InterruptedException {
        MemoryManagerModule memoryManager = new MemoryManagerModule(tuningModule, captureModule, new ArrayList<>());

        assertTrue(memoryManager.start().getSuccess());

        for (int i = 0; i < 200; i++) {
            if (memoryManager.fetchLatestSample().getSuccess())
                return memoryManager;

            Thread.sleep(10L);
        }

        memoryManager.stop();
        fail("The memory manager produced no sample within the wait window.");
        return memoryManager;
    }

    // parks inside captureSample() until the scheduler interrupt releases
    // it — the deterministic "hung sampler tick" seam for the bounded
    // shutdown drain test
    private static final class BlockingCaptureModule extends MemoryCaptureModule {

        private final CountDownLatch TICK_ENTERED;

        private BlockingCaptureModule(
            CountDownLatch tickEntered
        ) {
            super(
                new FakeMemoryMXBean(
                    new MemoryUsage(0L, 10L, 20L, 100L),
                    new MemoryUsage(0L, 1L, 2L, -1L)
                ),
                new ArrayList<>(),
                new ArrayList<>(),
                new FakeAllocationProbe(true, true, 100L)
            );
            this.TICK_ENTERED = tickEntered;
        }

        @Override
        public ProcessingResult<MemorySample> captureSample() {
            this.TICK_ENTERED.countDown();

            try {
                new CountDownLatch(1).await();
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }

            return super.captureSample();
        }
    }

    // parks inside captureSample() until RELEASE is counted down and
    // IGNORES interrupts, so shutdownNow cannot release it — the tick
    // stays stuck through the whole drain + force-await window (~2 s),
    // the deterministic STOPPING-window seam for the F36 start-during-
    // stop test
    private static final class ParkedCaptureModule extends MemoryCaptureModule {

        private final CountDownLatch TICK_ENTERED;
        private final CountDownLatch RELEASE;

        private ParkedCaptureModule(
            CountDownLatch tickEntered,
            CountDownLatch release
        ) {
            super(
                new FakeMemoryMXBean(
                    new MemoryUsage(0L, 10L, 20L, 100L),
                    new MemoryUsage(0L, 1L, 2L, -1L)
                ),
                new ArrayList<>(),
                new ArrayList<>(),
                new FakeAllocationProbe(true, true, 100L)
            );
            this.TICK_ENTERED = tickEntered;
            this.RELEASE = release;
        }

        @Override
        public ProcessingResult<MemorySample> captureSample() {
            this.TICK_ENTERED.countDown();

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

            return super.captureSample();
        }
    }

    private static final class FakeGcMonitoring implements LxGcMonitoringInt {

        private GcRequestDecision DECISION;
        private int evaluationCount;

        private FakeGcMonitoring(
            GcRequestDecision decision
        ) {
            this.DECISION = decision;
            this.evaluationCount = 0;
        }

        public ProcessingResult<GcStatsSnapshot> fetchGcStatsSnapshot() {
            return ProcessingResult.success("ok", null);
        }

        public ProcessingResult<GcRequestDecision> evaluateGcRequest(
            GcRequestContext context
        ) {
            this.evaluationCount++;
            return ProcessingResult.success("ok", this.DECISION);
        }

        public boolean isExplicitGcDisabled() { return false; }
        public boolean isActive() { return true; }
        public int fetchEvaluationCount() { return this.evaluationCount; }
    }

    // TESTS
    @Test
    public void testCaptureProducesHeapNonHeapDirectPerPoolAndAllocationFields() {
        MemoryMXBean memoryMXBean = new FakeMemoryMXBean(
            new MemoryUsage(0L, 400L, 600L, 1000L),
            new MemoryUsage(0L, 50L, 80L, -1L)
        );

        List<BufferPoolMXBean> bufferPoolMXBeans = new ArrayList<>();
        bufferPoolMXBeans.add(new FakeBufferPoolMXBean("direct", 3L, 300L, 120L));
        bufferPoolMXBeans.add(new FakeBufferPoolMXBean("mapped", 1L, 100L, 40L));

        List<MemoryPoolMXBean> memoryPoolMXBeans = new ArrayList<>();
        memoryPoolMXBeans.add(new FakeMemoryPoolMXBean("G1 Eden Space", MemoryType.HEAP, new MemoryUsage(0L, 100L, 200L, 400L)));
        memoryPoolMXBeans.add(new FakeMemoryPoolMXBean("G1 Old Gen", MemoryType.HEAP, new MemoryUsage(0L, 300L, 400L, 600L)));
        memoryPoolMXBeans.add(new FakeMemoryPoolMXBean("Metaspace", MemoryType.NON_HEAP, null));

        FakeAllocationProbe allocationProbe = new FakeAllocationProbe(true, true, 1_000_000L);
        MemoryCaptureModule captureModule = buildCaptureModule(memoryMXBean, bufferPoolMXBeans, memoryPoolMXBeans, allocationProbe);

        ProcessingResult<MemorySample> firstResult = captureModule.captureSample();

        assertTrue(firstResult.getSuccess());
        MemorySample firstSample = firstResult.getData();
        assertEquals(400L, firstSample.getHeapUsedBytes());
        assertEquals(600L, firstSample.getHeapCommittedBytes());
        assertEquals(1000L, firstSample.getHeapMaxBytes());
        assertEquals(40.0, firstSample.getHeapUsedPercent(), 0.0001);
        assertEquals(50L, firstSample.getNonHeapUsedBytes());
        assertEquals(80L, firstSample.getNonHeapCommittedBytes());
        assertEquals(4L, firstSample.getDirectBufferCount());
        assertEquals(400L, firstSample.getDirectBufferTotalCapacityBytes());
        assertEquals(160L, firstSample.getDirectBufferUsedBytes());
        assertEquals(1_000_000L, firstSample.getAllocatedTotalBytes());
        // first sample has no previous counter — rate is unknowable
        assertEquals(-1.0, firstSample.getAllocationRateBytesPerSec(), 0.0001);
        assertEquals(2, firstSample.getBufferPools().size());
        assertEquals(2, firstSample.getMemoryPools().size());
        assertEquals("direct", firstSample.getBufferPools().get(0).getName());
        assertEquals("G1 Eden Space", firstSample.getMemoryPools().get(0).getName());
        assertEquals("HEAP", firstSample.getMemoryPools().get(0).getType());

        ProcessingResult<MemorySample> secondResult = captureModule.captureSample();

        assertTrue(secondResult.getSuccess());
        MemorySample secondSample = secondResult.getData();
        assertEquals(3_000_000L, secondSample.getAllocatedTotalBytes());
        // rate = Δ2_000_000 bytes over a positive real elapsed delta
        assertTrue(secondSample.getAllocationRateBytesPerSec() > 0.0);
    }

    @Test
    public void testCaptureToleratesMissingBufferPoolMXBeans() {
        MemoryMXBean memoryMXBean = new FakeMemoryMXBean(
            new MemoryUsage(0L, 10L, 20L, 100L),
            new MemoryUsage(0L, 1L, 2L, -1L)
        );

        MemoryCaptureModule captureModule = buildCaptureModule(
            memoryMXBean,
            new ArrayList<>(),
            new ArrayList<>(),
            new FakeAllocationProbe(true, true, 500L)
        );

        ProcessingResult<MemorySample> captureResult = captureModule.captureSample();

        assertTrue(captureResult.getSuccess());
        MemorySample sample = captureResult.getData();
        assertEquals(-1L, sample.getDirectBufferCount());
        assertEquals(-1L, sample.getDirectBufferTotalCapacityBytes());
        assertEquals(-1L, sample.getDirectBufferUsedBytes());
        assertTrue(sample.getBufferPools().isEmpty());
    }

    @Test
    public void testCaptureDisablesAllocationRateWhenProbeIsUnsupported() {
        MemoryMXBean memoryMXBean = new FakeMemoryMXBean(
            new MemoryUsage(0L, 10L, 20L, 100L),
            new MemoryUsage(0L, 1L, 2L, -1L)
        );

        MemoryCaptureModule captureModule = buildCaptureModule(
            memoryMXBean,
            new ArrayList<>(),
            new ArrayList<>(),
            new FakeAllocationProbe(false, false, 0L)
        );

        ProcessingResult<MemorySample> firstResult = captureModule.captureSample();
        ProcessingResult<MemorySample> secondResult = captureModule.captureSample();

        assertTrue(firstResult.getSuccess());
        assertTrue(secondResult.getSuccess());
        assertEquals(-1L, firstResult.getData().getAllocatedTotalBytes());
        assertEquals(-1L, secondResult.getData().getAllocatedTotalBytes());
        assertEquals(-1.0, secondResult.getData().getAllocationRateBytesPerSec(), 0.0001);
    }

    @Test
    public void testAllocationRateMathIsExactAndGuardsInvalidDeltas() {
        // 500 bytes over 1000 ns → 500 * 1e9 / 1000 = 5e8 bytes/sec
        assertEquals(500_000_000.0, MemoryCaptureModule.computeAllocationRateBytesPerSec(0L, 1000L, 500L, 2000L), 0.0001);
        // first sample / missing previous side → unknown
        assertEquals(-1.0, MemoryCaptureModule.computeAllocationRateBytesPerSec(-1L, -1L, 500L, 2000L), 0.0001);
        assertEquals(-1.0, MemoryCaptureModule.computeAllocationRateBytesPerSec(100L, 1000L, -1L, 2000L), 0.0001);
        // non-positive elapsed delta → unknown
        assertEquals(-1.0, MemoryCaptureModule.computeAllocationRateBytesPerSec(100L, 2000L, 500L, 2000L), 0.0001);
        // counter reset → unknown
        assertEquals(-1.0, MemoryCaptureModule.computeAllocationRateBytesPerSec(900L, 1000L, 100L, 2000L), 0.0001);
    }

    @Test
    public void testDisableExplicitGcDetectionFromRuntimeInputArguments() {
        assertTrue(MemoryManagerModule.detectDisableExplicitGc(Arrays.asList("-Xmx1g", "-XX:+DisableExplicitGC")));
        assertTrue(MemoryManagerModule.detectDisableExplicitGc(Arrays.asList("  -XX:+DisableExplicitGC  ")));
        assertFalse(MemoryManagerModule.detectDisableExplicitGc(Arrays.asList("-XX:-DisableExplicitGC")));
        assertFalse(MemoryManagerModule.detectDisableExplicitGc(Arrays.asList("-Xmx1g", "-XX:+UseG1GC")));
        assertFalse(MemoryManagerModule.detectDisableExplicitGc(null));
        assertFalse(MemoryManagerModule.detectDisableExplicitGc(new ArrayList<>()));

        MemoryManagerModule disabledManager = new MemoryManagerModule(null, null, Arrays.asList("-XX:+DisableExplicitGC"));
        assertTrue(disabledManager.isExplicitGcDisabled());

        MemoryManagerModule enabledManager = new MemoryManagerModule(null, null, Arrays.asList("-XX:-DisableExplicitGC"));
        assertFalse(enabledManager.isExplicitGcDisabled());
    }

    @Test
    public void testSamplerLifecycleProducesLatestSampleAndStops() throws InterruptedException {
        MemoryMXBean memoryMXBean = new FakeMemoryMXBean(
            new MemoryUsage(0L, 10L, 20L, 100L),
            new MemoryUsage(0L, 1L, 2L, -1L)
        );

        MemoryCaptureModule captureModule = buildCaptureModule(
            memoryMXBean,
            new ArrayList<>(),
            new ArrayList<>(),
            new FakeAllocationProbe(true, true, 100L)
        );

        MemoryManagerModule memoryManager = new MemoryManagerModule(buildTuningModule(20L), captureModule, new ArrayList<>());

        assertFalse(memoryManager.isActive());
        assertFalse(memoryManager.fetchLatestSample().getSuccess());

        ProcessingResult<Boolean> startResult = memoryManager.start();

        assertTrue(startResult.getSuccess());
        assertTrue(memoryManager.isActive());

        MemorySample latestSample = null;
        for (int i = 0; i < 100 && latestSample == null; i++) {
            Thread.sleep(20L);
            ProcessingResult<MemorySample> sampleResult = memoryManager.fetchLatestSample();
            if (sampleResult.getSuccess())
                latestSample = sampleResult.getData();
        }

        assertNotNull(latestSample);
        assertEquals(10L, latestSample.getHeapUsedBytes());
        assertEquals(100L, latestSample.getHeapMaxBytes());

        ProcessingResult<Boolean> secondStartResult = memoryManager.start();
        assertFalse(secondStartResult.getSuccess());

        ProcessingResult<Boolean> stopResult = memoryManager.stop();

        assertTrue(stopResult.getSuccess());
        assertFalse(memoryManager.isActive());
        assertFalse(memoryManager.stop().getSuccess());
    }

    // hard-H — a sampler tick parked inside the capture layer must be
    // interrupted by shutdownNow during stop(); without the bounded
    // awaitTermination + shutdownNow path the daemon thread survives
    @Test
    public void testStopInterruptsHungSamplerTickAndDrainsScheduler() throws Exception {
        CountDownLatch tickEntered = new CountDownLatch(1);
        BlockingCaptureModule captureModule = new BlockingCaptureModule(tickEntered);
        MemoryManagerModule memoryManager = new MemoryManagerModule(buildTuningModule(50L), captureModule, new ArrayList<>());

        // other tests may leak a daemon sampler — track the baseline count
        int baselineSamplerThreads = countNamedThreadsAlive("perf-memory-manager");

        assertTrue(memoryManager.start().getSuccess());

        // wait until a sampler tick is parked inside the capture layer
        assertTrue(tickEntered.await(5000L, TimeUnit.MILLISECONDS));

        long stopStartedAt = System.currentTimeMillis();
        ProcessingResult<Boolean> stopResult = memoryManager.stop();
        long stopElapsedMillis = System.currentTimeMillis() - stopStartedAt;

        assertTrue(stopResult.getSuccess());
        // bounded: drain window plus one forced await — stop() must never
        // hang on a stuck tick
        assertTrue(stopElapsedMillis < 15000L);

        // shutdownNow interrupted the parked tick; the sampler thread
        // exits and the alive count returns to the pre-test baseline
        assertTrue(awaitNamedThreadCountAtMost("perf-memory-manager", baselineSamplerThreads, 5000L));
        assertFalse(memoryManager.isActive());
    }

    // F36 — while a stop drain is outstanding start() must be rejected
    // instead of building a second sampler; the interrupt-ignoring
    // parked tick holds the drain open deterministically (~2 s window)
    @Test
    public void testStartRejectedWhileStopDrainIsOutstanding() throws Exception {
        CountDownLatch tickEntered = new CountDownLatch(1);
        CountDownLatch releaseTick = new CountDownLatch(1);
        ParkedCaptureModule captureModule = new ParkedCaptureModule(tickEntered, releaseTick);
        MemoryManagerModule memoryManager = new MemoryManagerModule(buildTuningModule(50L), captureModule, new ArrayList<>());

        assertTrue(memoryManager.start().getSuccess());
        assertTrue(tickEntered.await(5000L, TimeUnit.MILLISECONDS));

        ExecutorService executor = Executors.newSingleThreadExecutor();

        try {
            Future<ProcessingResult<Boolean>> stopFuture = executor.submit(new Callable<ProcessingResult<Boolean>>() {
                @Override
                public ProcessingResult<Boolean> call() {
                    return memoryManager.stop();
                }
            });

            // wait until the STOPPING drain window is provably open
            long drainDeadline = System.currentTimeMillis() + 5000L;

            while (!memoryManager.isStopping() && System.currentTimeMillis() < drainDeadline)
                Thread.sleep(5L);

            assertTrue(memoryManager.isStopping());
            // stop() is still inside the bounded drain — it cannot have
            // completed while the tick stays parked
            assertFalse(stopFuture.isDone());

            ProcessingResult<Boolean> startDuringStopResult = memoryManager.start();

            assertFalse(startDuringStopResult.getSuccess());
            assertTrue(startDuringStopResult.getMessage().contains("stopping"));

            // a second stop() during the drain is rejected as well —
            // ACTIVE is already false so it reports "not active"
            assertFalse(memoryManager.stop().getSuccess());

            releaseTick.countDown();

            ProcessingResult<Boolean> stopResult = stopFuture.get(30L, TimeUnit.SECONDS);

            assertTrue(stopResult.getSuccess());
            assertFalse(memoryManager.isStopping());
            assertFalse(memoryManager.isActive());

            // after the drain completes start() works again
            assertTrue(memoryManager.start().getSuccess());
            assertTrue(memoryManager.stop().getSuccess());
        }
        finally {
            releaseTick.countDown();
            executor.shutdownNow();
        }
    }

    // F37 — the scope registry accumulates ScopeSamples for the process
    // lifetime by default; removeScope/clearScopes are the explicit
    // retention bound production callers must use
    @Test
    public void testScopeRegistryRemoveScopeAndClearScopesBoundRetention() {
        MemoryScopeRegistry scopeRegistry = new MemoryScopeRegistry(new FakeAllocationProbe(true, true, 1_000_000L));

        assertTrue(scopeRegistry.beginScope("scope-1", 1L).getSuccess());
        assertTrue(scopeRegistry.endScope("scope-1").getSuccess());
        assertTrue(scopeRegistry.beginScope("scope-2", 2L).getSuccess());
        assertTrue(scopeRegistry.endScope("scope-2").getSuccess());

        // unknown and invalid ids are errors
        assertFalse(scopeRegistry.removeScope("never-seen").getSuccess());
        assertFalse(scopeRegistry.removeScope(null).getSuccess());
        assertFalse(scopeRegistry.removeScope("").getSuccess());

        // an OPEN scope cannot be removed — end it first so
        // openScopeCount/peakConcurrentScopes stay consistent
        assertTrue(scopeRegistry.beginScope("scope-3", 3L).getSuccess());
        assertFalse(scopeRegistry.removeScope("scope-3").getSuccess());
        assertTrue(scopeRegistry.isScopeOpen("scope-3"));

        assertTrue(scopeRegistry.endScope("scope-3").getSuccess());
        assertTrue(scopeRegistry.removeScope("scope-3").getSuccess());
        assertNull(scopeRegistry.fetchScopeSample("scope-3"));
        assertFalse(scopeRegistry.isScopeOpen("scope-3"));

        // clearScopes removes every CLOSED sample but keeps open ones
        assertTrue(scopeRegistry.beginScope("scope-4", 4L).getSuccess());
        assertTrue(scopeRegistry.endScope("scope-4").getSuccess());
        assertTrue(scopeRegistry.beginScope("scope-5", 5L).getSuccess());

        assertTrue(scopeRegistry.clearScopes().getSuccess());
        assertNull(scopeRegistry.fetchScopeSample("scope-1"));
        assertNull(scopeRegistry.fetchScopeSample("scope-2"));
        assertNull(scopeRegistry.fetchScopeSample("scope-4"));
        assertNotNull(scopeRegistry.fetchScopeSample("scope-5"));
        assertTrue(scopeRegistry.isScopeOpen("scope-5"));

        // removal after clear is an error; clearing again is a no-op
        assertFalse(scopeRegistry.removeScope("scope-1").getSuccess());
        assertTrue(scopeRegistry.clearScopes().getSuccess());
    }

    // F37 — the MemoryManagerModule passthroughs reach the live scope
    // registry so production callers can bound retention without
    // touching registry internals
    @Test
    public void testModuleScopeRetentionPassthroughs() {
        MemoryManagerModule memoryManager = new MemoryManagerModule(null, null, new ArrayList<>());

        assertTrue(memoryManager.beginScope("scope-m", 7L).getSuccess());
        assertTrue(memoryManager.endScope("scope-m").getSuccess());
        assertTrue(memoryManager.fetchScopeAllocatedBytes("scope-m").getSuccess());

        assertTrue(memoryManager.removeScope("scope-m").getSuccess());
        assertFalse(memoryManager.fetchScopeAllocatedBytes("scope-m").getSuccess());

        assertTrue(memoryManager.beginScope("scope-n", 8L).getSuccess());
        assertTrue(memoryManager.endScope("scope-n").getSuccess());
        assertTrue(memoryManager.clearScopes().getSuccess());
        assertFalse(memoryManager.fetchScopeAllocatedBytes("scope-n").getSuccess());
    }

    @Test
    public void testPolicySideIsAssembledAndValidatesScopeMarkers() {
        MemoryManagerModule memoryManager = new MemoryManagerModule(null, null, new ArrayList<>());

        // pressure state errors quietly until the first sample is
        // evaluated — the module was never started here
        assertFalse(memoryManager.fetchPressureState().getSuccess());

        // scope markers delegate to the scope registry
        assertTrue(memoryManager.beginScope("scope-1", 1L).getSuccess());
        assertFalse(memoryManager.beginScope("scope-1", 1L).getSuccess());
        assertTrue(memoryManager.endScope("scope-1").getSuccess());
        assertFalse(memoryManager.endScope("scope-1").getSuccess());
        assertFalse(memoryManager.beginScope(null, 1L).getSuccess());

        // temp-resource surface is live
        AtomicInteger releaserCounter = new AtomicInteger(0);
        assertTrue(memoryManager.registerTempResource("res-1", "scope-1", 100L, new Runnable() {
            @Override
            public void run() {
                releaserCounter.incrementAndGet();
            }
        }).getSuccess());
        assertTrue(memoryManager.releaseTempResource("res-1").getSuccess());
        assertEquals(1, releaserCounter.get());
        assertTrue(memoryManager.sweepTempResources().getSuccess());
        assertTrue(memoryManager.sweepTempResources("scope-1").getSuccess());
    }

    @Test
    public void testScopeBeginEndProducesPerScopeAllocationDelta() {
        // the fake probe advances its cumulative counter by 2 000 000 on
        // every read: begin baseline 1 000 000, end reads 3 000 000
        MemoryScopeRegistry scopeRegistry = new MemoryScopeRegistry(new FakeAllocationProbe(true, true, 1_000_000L));

        assertTrue(scopeRegistry.beginScope("scope-1", 42L).getSuccess());
        assertEquals(1, scopeRegistry.fetchPeakConcurrentScopes());
        assertTrue(scopeRegistry.beginScope("scope-2", 43L).getSuccess());
        assertEquals(2, scopeRegistry.fetchPeakConcurrentScopes());

        assertTrue(scopeRegistry.endScope("scope-1").getSuccess());
        MemoryScopeRegistry.ScopeSample scopeSample = scopeRegistry.fetchScopeSample("scope-1");

        assertNotNull(scopeSample);
        assertFalse(scopeSample.isOpen());
        assertEquals(2_000_000L, scopeSample.getAllocatedDeltaBytes());
        assertEquals(2_000_000L, scopeSample.getCumulativeAllocatedBytes());
        assertEquals(1L, scopeSample.getSampleCount());
        assertTrue(scopeRegistry.isScopeOpen("scope-2"));
        assertFalse(scopeRegistry.isScopeOpen("scope-1"));
    }

    @Test
    public void testRequestCleanupRespectsGateAndHeapThresholdAndSweeps() throws InterruptedException {
        Map<String, String> tuningValues = new HashMap<>();
        tuningValues.put("PERF_CLEANUP_AFTER_TASK", "true");
        PerformanceTuningModule tuningModule = buildTuningModule(10L, tuningValues);

        // heap 85% ≥ threshold 80% but < CRITICAL 90% — WARNING pressure
        // only, so no automatic PRESSURE cleanup competes with the
        // explicit requests below
        MemoryManagerModule memoryManager = startMemoryManager(tuningModule, buildHeapCaptureModule(85.0));

        try {
            AtomicInteger releaserCounter = new AtomicInteger(0);
            assertTrue(memoryManager.registerTempResource("res-1", "scope-1", 100L, new Runnable() {
                @Override
                public void run() {
                    releaserCounter.incrementAndGet();
                }
            }).getSuccess());

            // AFTER_TASK gate enabled + heap 90% ≥ threshold 80% → the
            // sweep action runs the registered releaser
            ProcessingResult<Boolean> cleanupResult = memoryManager.requestCleanup(CleanupPoint.AFTER_TASK, "scope-1");

            assertTrue(cleanupResult.getSuccess());
            assertTrue(cleanupResult.getData());
            assertEquals(1, releaserCounter.get());

            // AFTER_CYCLE gate disabled → skipped before any action
            assertTrue(memoryManager.registerTempResource("res-2", "scope-1", 100L, new Runnable() {
                @Override
                public void run() {
                    releaserCounter.incrementAndGet();
                }
            }).getSuccess());

            ProcessingResult<Boolean> gatedResult = memoryManager.requestCleanup(CleanupPoint.AFTER_CYCLE, "scope-1");

            assertTrue(gatedResult.getSuccess());
            assertFalse(gatedResult.getData());
            assertEquals(1, releaserCounter.get());

            // explicit release is not gated
            assertTrue(memoryManager.releaseTempResource("res-2").getSuccess());
            assertEquals(2, releaserCounter.get());

            // null cleanup point is a validation error
            assertFalse(memoryManager.requestCleanup(null, "scope-1").getSuccess());
        }
        finally {
            memoryManager.stop();
        }
    }

    @Test
    public void testRequestCleanupSkipsBelowThresholdButPressureBypasses() throws InterruptedException {
        Map<String, String> tuningValues = new HashMap<>();
        tuningValues.put("PERF_CLEANUP_AFTER_TASK", "true");
        PerformanceTuningModule tuningModule = buildTuningModule(10L, tuningValues);

        // heap 50% is below the default PERF_CLEANUP_HEAP_PERCENT_THRESHOLD=80
        MemoryManagerModule memoryManager = startMemoryManager(tuningModule, buildHeapCaptureModule(50.0));

        try {
            AtomicInteger releaserCounter = new AtomicInteger(0);
            assertTrue(memoryManager.registerTempResource("res-1", "scope-1", 100L, new Runnable() {
                @Override
                public void run() {
                    releaserCounter.incrementAndGet();
                }
            }).getSuccess());

            // AFTER_TASK passes its flag gate but fails the heap
            // threshold → skipped, releaser untouched
            ProcessingResult<Boolean> thresholdResult = memoryManager.requestCleanup(CleanupPoint.AFTER_TASK, "scope-1");

            assertTrue(thresholdResult.getSuccess());
            assertFalse(thresholdResult.getData());
            assertEquals(0, releaserCounter.get());

            // MANUAL is operator-initiated but still subject to the heap
            // threshold → also skipped
            ProcessingResult<Boolean> manualResult = memoryManager.requestCleanup(CleanupPoint.MANUAL, "scope-1");

            assertTrue(manualResult.getSuccess());
            assertFalse(manualResult.getData());
            assertEquals(0, releaserCounter.get());

            // PRESSURE bypasses the threshold because pressure already
            // breached → the sweep runs despite heap 50%
            ProcessingResult<Boolean> pressureResult = memoryManager.requestCleanup(CleanupPoint.PRESSURE, "scope-1");

            assertTrue(pressureResult.getSuccess());
            assertTrue(pressureResult.getData());
            assertEquals(1, releaserCounter.get());
        }
        finally {
            memoryManager.stop();
        }
    }

    @Test
    public void testRequestCleanupDelegatesGcRequestToGcControllerVerdict() throws InterruptedException {
        Map<String, String> tuningValues = new HashMap<>();
        tuningValues.put("PERF_CLEANUP_AFTER_TASK", "true");
        tuningValues.put("PERF_EXPLICIT_GC_ENABLED", "true");
        PerformanceTuningModule tuningModule = buildTuningModule(10L, tuningValues);

        // heap 85%: above the cleanup threshold, below CRITICAL — no
        // automatic PRESSURE cleanup fires and consumes fake evaluations
        MemoryManagerModule memoryManager = startMemoryManager(tuningModule, buildHeapCaptureModule(85.0));

        LxGcMonitoringInt originalGcMonitoring = ModuleManager.getModule(LxGcMonitoringInt.class);
        FakeGcMonitoring fakeGcMonitoring = new FakeGcMonitoring(GcRequestDecision.deny("test deny"));

        try {
            ModuleManager.getModuleRegistry().storeModule(LxGcMonitoringInt.class, fakeGcMonitoring);

            // denied verdict → cleanup still succeeds (sweep+report), the
            // GC action is skipped
            ProcessingResult<Boolean> deniedResult = memoryManager.requestCleanup(CleanupPoint.AFTER_TASK, "scope-1");

            assertTrue(deniedResult.getSuccess());
            assertTrue(deniedResult.getData());
            assertEquals(1, fakeGcMonitoring.fetchEvaluationCount());

            // allowed verdict → the consumer (this pipeline) executes
            // System.gc() as the documented synchronous pause
            fakeGcMonitoring.DECISION = GcRequestDecision.allow("test allow");

            ProcessingResult<Boolean> allowedResult = memoryManager.requestCleanup(CleanupPoint.AFTER_TASK, "scope-1");

            assertTrue(allowedResult.getSuccess());
            assertTrue(allowedResult.getData());
            assertEquals(2, fakeGcMonitoring.fetchEvaluationCount());
        }
        finally {
            if (originalGcMonitoring == null)
                ModuleManager.removeModule(LxGcMonitoringInt.class);
            else
                ModuleManager.getModuleRegistry().storeModule(LxGcMonitoringInt.class, originalGcMonitoring);

            memoryManager.stop();
        }
    }

    @Test
    public void testMemorySampleListsAreDefensivelyUnmodifiable() {
        List<BufferPoolSample> bufferPools = new ArrayList<>();
        bufferPools.add(new BufferPoolSample("direct", 1L, 10L, 5L));
        List<MemoryPoolSample> memoryPools = new ArrayList<>();
        memoryPools.add(new MemoryPoolSample("pool", "HEAP", 1L, 2L, 3L));

        MemorySample sample = new MemorySample(
            1L, 1L, 1L, 1L, 1.0,
            1L, 1L,
            1L, 1L, 1L,
            1L, 1.0,
            bufferPools,
            memoryPools
        );

        bufferPools.clear();
        memoryPools.clear();

        assertEquals(1, sample.getBufferPools().size());
        assertEquals(1, sample.getMemoryPools().size());
        assertThrows(UnsupportedOperationException.class, new org.junit.jupiter.api.function.Executable() {
            @Override
            public void execute() {
                sample.getBufferPools().clear();
            }
        });
    }

    // "not provided" (null) dependencies must resolve the platform
    // MXBeans/probe — the same defaults the no-arg ctor applies; an
    // explicit empty list stays the intentional "absent" degrade
    @Test
    public void testNullCaptureDependenciesResolvePlatformBeans() {
        MemoryCaptureModule captureModule = new MemoryCaptureModule(null, null, null, null);

        ProcessingResult<MemorySample> captureResult = captureModule.captureSample();

        assertTrue(captureResult.getSuccess());
        MemorySample sample = captureResult.getData();
        assertTrue(sample.getHeapUsedBytes() >= 0L);
        assertFalse(sample.getMemoryPools().isEmpty());
    }

    // SUPPORT — thread liveness probes for the bounded-shutdown test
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
}
