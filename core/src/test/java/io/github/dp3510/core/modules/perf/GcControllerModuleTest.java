package io.github.dp3510.core.modules.perf;
// java
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.MemoryUsage;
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
import javax.management.MBeanNotificationInfo;
import javax.management.Notification;
import javax.management.NotificationEmitter;
import javax.management.NotificationListener;
import javax.management.ObjectName;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.builders.env.modules.PerformanceTuningModuleBuilder;
import io.github.dp3510.core.modules.PerformanceTuningModule;
import io.github.dp3510.core.modules.perf.models.CleanupPoint;
import io.github.dp3510.core.modules.perf.models.GcEventSummary;
import io.github.dp3510.core.modules.perf.models.GcPauseKind;
import io.github.dp3510.core.modules.perf.models.GcRequestContext;
import io.github.dp3510.core.modules.perf.models.GcRequestDecision;
import io.github.dp3510.core.modules.perf.models.GcStatsSnapshot;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class GcControllerModuleTest {

    // SUPPORT
    private static class FakeGcMxBean implements GarbageCollectorMXBean {

        private final String NAME;
        private final long COLLECTION_COUNT;
        private final long COLLECTION_TIME;

        private FakeGcMxBean(
            String name,
            long collectionCount,
            long collectionTime
        ) {
            this.NAME = name;
            this.COLLECTION_COUNT = collectionCount;
            this.COLLECTION_TIME = collectionTime;
        }

        public String getName() { return this.NAME; }
        public long getCollectionCount() { return this.COLLECTION_COUNT; }
        public long getCollectionTime() { return this.COLLECTION_TIME; }
        public String[] getMemoryPoolNames() { return new String[0]; }
        public boolean isValid() { return true; }
        public ObjectName getObjectName() { return null; }
    }

    private static class FakeEmitterGcMxBean extends FakeGcMxBean implements NotificationEmitter {

        private NotificationListener registeredListener;
        private int removeCalls;

        private FakeEmitterGcMxBean(
            String name,
            long collectionCount,
            long collectionTime
        ) {
            super(name, collectionCount, collectionTime);
            this.registeredListener = null;
            this.removeCalls = 0;
        }

        public void addNotificationListener(
            NotificationListener listener,
            javax.management.NotificationFilter filter,
            Object handback
        ) {
            this.registeredListener = listener;
        }

        public void removeNotificationListener(
            NotificationListener listener
        ) {
            this.removeCalls++;

            if (this.registeredListener == listener)
                this.registeredListener = null;
        }

        public void removeNotificationListener(
            NotificationListener listener,
            javax.management.NotificationFilter filter,
            Object handback
        ) {
            removeNotificationListener(listener);
        }

        public MBeanNotificationInfo[] getNotificationInfo() { return new MBeanNotificationInfo[0]; }
    }

    private PerformanceTuningModule buildTuningModule(
        Map<String, String> overrides
    ) {
        return new PerformanceTuningModuleBuilder(EnvironmentModule.of(overrides)).build().getData();
    }

    private Map<String, String> explicitGcEnabledValues() {
        Map<String, String> values = new HashMap<>();
        values.put("PERF_EXPLICIT_GC_ENABLED", "true");
        return values;
    }

    private GcRequestContext manualContext() {
        return new GcRequestContext(10, 0L, null, null, false);
    }

    private GcRequestContext automaticContext(
        int heapUsedPercent,
        long allocationRateBytesPerSec,
        CleanupPoint cleanupPoint
    ) {
        return new GcRequestContext(heapUsedPercent, allocationRateBytesPerSec, cleanupPoint, null, true);
    }

    private GcEventSummary event(
        long timestampMillis,
        String collectorName,
        GcPauseKind pauseKind,
        long durationMillis,
        long reclaimedBytes
    ) {
        return new GcEventSummary(timestampMillis, collectorName, pauseKind, durationMillis, reclaimedBytes, 1000L, 400L);
    }

    // fires [threadCount] evaluateGcRequest calls released by a shared
    // start latch and returns how many were allowed — deterministic
    // post-fix because the rate-limit check-and-record is atomic
    private int countAllowedConcurrentEvaluations(
        GcControllerModule controller,
        int threadCount
    ) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);

        try {
            CountDownLatch startLatch = new CountDownLatch(1);
            List<Future<Boolean>> futures = new ArrayList<>();

            for (int i = 0; i < threadCount; i++) {
                futures.add(executor.submit(new Callable<Boolean>() {
                    @Override
                    public Boolean call() throws Exception {
                        startLatch.await();

                        ProcessingResult<GcRequestDecision> result = controller.evaluateGcRequest(manualContext());

                        return result.getSuccess() && result.getData().isAllowed();
                    }
                }));
            }

            startLatch.countDown();

            int allowedCount = 0;

            for (int i = 0; i < futures.size(); i++) {
                if (futures.get(i).get(30L, TimeUnit.SECONDS).booleanValue())
                    allowedCount++;
            }

            return allowedCount;
        }
        finally {
            executor.shutdown();
        }
    }

    // TESTS — policy gates
    @Test
    public void testPolicyDeniesWhenExplicitGcDisabledByConfig() {
        // defaults: PERF_EXPLICIT_GC_ENABLED=false
        GcControllerModule controller = new GcControllerModule(buildTuningModule(new HashMap<>()), false, new ArrayList<>(), 0, 0);

        ProcessingResult<GcRequestDecision> result = controller.evaluateGcRequest(manualContext());

        assertTrue(result.getSuccess());
        assertNotNull(result.getData());
        assertFalse(result.getData().isAllowed());
        assertTrue(result.getData().getReason().contains("PERF_EXPLICIT_GC_ENABLED"));
    }

    @Test
    public void testPolicyAllowsManualRequestWhenExplicitGcEnabled() {
        GcControllerModule controller = new GcControllerModule(buildTuningModule(explicitGcEnabledValues()), false, new ArrayList<>(), 0, 0);

        ProcessingResult<GcRequestDecision> result = controller.evaluateGcRequest(manualContext());

        assertTrue(result.getSuccess());
        assertTrue(result.getData().isAllowed());
    }

    @Test
    public void testPolicyDeniesAutomaticRequestWhenAutoRequestDisabled() {
        // PERF_GC_AUTO_REQUEST_ENABLED defaults to false even with explicit GC on
        GcControllerModule controller = new GcControllerModule(buildTuningModule(explicitGcEnabledValues()), false, new ArrayList<>(), 0, 0);

        ProcessingResult<GcRequestDecision> result = controller.evaluateGcRequest(automaticContext(99, 0L, null));

        assertTrue(result.getSuccess());
        assertFalse(result.getData().isAllowed());
        assertTrue(result.getData().getReason().contains("PERF_GC_AUTO_REQUEST_ENABLED"));
    }

    @Test
    public void testPolicyDeniesWhenJvmDisableExplicitGcFlagSet() {
        GcControllerModule controller = new GcControllerModule(buildTuningModule(explicitGcEnabledValues()), true, new ArrayList<>(), 0, 0);

        assertTrue(controller.isExplicitGcDisabled());

        ProcessingResult<GcRequestDecision> result = controller.evaluateGcRequest(manualContext());

        assertTrue(result.getSuccess());
        assertFalse(result.getData().isAllowed());
        assertTrue(result.getData().getReason().contains("DisableExplicitGC"));
    }

    @Test
    public void testCooldownDeniesImmediateSecondRequest() throws InterruptedException {
        Map<String, String> values = explicitGcEnabledValues();
        values.put("PERF_GC_REQUEST_COOLDOWN_MS", "60000");
        GcControllerModule controller = new GcControllerModule(buildTuningModule(values), false, new ArrayList<>(), 0, 0);

        assertTrue(controller.evaluateGcRequest(manualContext()).getData().isAllowed());

        ProcessingResult<GcRequestDecision> secondResult = controller.evaluateGcRequest(manualContext());

        assertTrue(secondResult.getSuccess());
        assertFalse(secondResult.getData().isAllowed());
        assertTrue(secondResult.getData().getReason().contains("cooldown"));
    }

    @Test
    public void testMaxPerWindowDeniesBeyondLimit() throws InterruptedException {
        Map<String, String> values = explicitGcEnabledValues();
        values.put("PERF_GC_REQUEST_COOLDOWN_MS", "1");
        values.put("PERF_GC_REQUEST_MAX_PER_WINDOW", "2");
        GcControllerModule controller = new GcControllerModule(buildTuningModule(values), false, new ArrayList<>(), 0, 0);

        assertTrue(controller.evaluateGcRequest(manualContext()).getData().isAllowed());
        Thread.sleep(5L);
        assertTrue(controller.evaluateGcRequest(manualContext()).getData().isAllowed());
        Thread.sleep(5L);

        ProcessingResult<GcRequestDecision> thirdResult = controller.evaluateGcRequest(manualContext());

        assertTrue(thirdResult.getSuccess());
        assertFalse(thirdResult.getData().isAllowed());
        assertTrue(thirdResult.getData().getReason().contains("window"));
    }

    @Test
    public void testConcurrentEvaluateGcRequestNeverExceedsMaxPerWindow() throws Exception {
        Map<String, String> values = explicitGcEnabledValues();
        // cooldown off so only the window limit gates the race; the
        // window floor is 60 s so all concurrent calls land inside it
        values.put("PERF_GC_REQUEST_COOLDOWN_MS", "0");
        values.put("PERF_GC_REQUEST_MAX_PER_WINDOW", "3");
        GcControllerModule controller = new GcControllerModule(buildTuningModule(values), false, new ArrayList<>(), 0, 0);

        int allowedCount = countAllowedConcurrentEvaluations(controller, 16);

        // check-and-record is atomic: exactly the window limit allows,
        // never more — pre-fix concurrent evaluators could all pass the
        // size check before any of them recorded
        assertEquals(3, allowedCount);
    }

    @Test
    public void testConcurrentEvaluateGcRequestRespectsCooldown() throws Exception {
        Map<String, String> values = explicitGcEnabledValues();
        values.put("PERF_GC_REQUEST_COOLDOWN_MS", "60000");
        values.put("PERF_GC_REQUEST_MAX_PER_WINDOW", "0");
        GcControllerModule controller = new GcControllerModule(buildTuningModule(values), false, new ArrayList<>(), 0, 0);

        int allowedCount = countAllowedConcurrentEvaluations(controller, 16);

        // the cooldown read and the allowed-request recording share one
        // critical section: exactly one concurrent request may pass
        assertEquals(1, allowedCount);
    }

    // TESTS — automatic triggers
    @Test
    public void testAutomaticRequestRequiresTriggerCondition() {
        Map<String, String> values = explicitGcEnabledValues();
        values.put("PERF_GC_AUTO_REQUEST_ENABLED", "true");
        values.put("PERF_GC_REQUEST_COOLDOWN_MS", "1");
        values.put("PERF_GC_AUTO_REQUEST_HEAP_PERCENT", "85");
        GcControllerModule controller = new GcControllerModule(buildTuningModule(values), false, new ArrayList<>(), 0, 0);

        // heap below threshold, no cleanup point, no allocation spike → deny
        ProcessingResult<GcRequestDecision> lowHeapResult = controller.evaluateGcRequest(automaticContext(50, 0L, null));

        assertTrue(lowHeapResult.getSuccess());
        assertFalse(lowHeapResult.getData().isAllowed());
        assertTrue(lowHeapResult.getData().getReason().contains("trigger"));

        // heap at/above threshold → allow (cooldown 1 ms may still deny on
        // a same-millisecond second call, so use a fresh controller)
        GcControllerModule freshController = new GcControllerModule(buildTuningModule(values), false, new ArrayList<>(), 0, 0);
        ProcessingResult<GcRequestDecision> highHeapResult = freshController.evaluateGcRequest(automaticContext(90, 0L, null));

        assertTrue(highHeapResult.getSuccess());
        assertTrue(highHeapResult.getData().isAllowed());
    }

    @Test
    public void testCleanupPointRequestCountsAsTrigger() {
        Map<String, String> values = explicitGcEnabledValues();
        values.put("PERF_GC_AUTO_REQUEST_ENABLED", "true");
        values.put("PERF_GC_REQUEST_COOLDOWN_MS", "1");
        GcControllerModule controller = new GcControllerModule(buildTuningModule(values), false, new ArrayList<>(), 0, 0);

        ProcessingResult<GcRequestDecision> result = controller.evaluateGcRequest(automaticContext(10, 0L, CleanupPoint.PRESSURE));

        assertTrue(result.getSuccess());
        assertTrue(result.getData().isAllowed());
    }

    @Test
    public void testAllocationRateSpikeCountsAsTrigger() {
        Map<String, String> values = explicitGcEnabledValues();
        values.put("PERF_GC_AUTO_REQUEST_ENABLED", "true");
        values.put("PERF_GC_REQUEST_COOLDOWN_MS", "1");
        values.put("PERF_GC_AUTO_REQUEST_HEAP_PERCENT", "85");
        values.put("PERF_ALLOCATION_RATE_WARNING_BYTES_PER_SEC", "1000");
        GcControllerModule controller = new GcControllerModule(buildTuningModule(values), false, new ArrayList<>(), 0, 0);

        // 1500 B/s is below 2x the 1000 B/s ceiling → no trigger
        ProcessingResult<GcRequestDecision> mildResult = controller.evaluateGcRequest(automaticContext(10, 1500L, null));

        assertTrue(mildResult.getSuccess());
        assertFalse(mildResult.getData().isAllowed());

        // 3000 B/s exceeds 2x the ceiling → spike trigger
        GcControllerModule freshController = new GcControllerModule(buildTuningModule(values), false, new ArrayList<>(), 0, 0);
        ProcessingResult<GcRequestDecision> spikeResult = freshController.evaluateGcRequest(automaticContext(10, 3000L, null));

        assertTrue(spikeResult.getSuccess());
        assertTrue(spikeResult.getData().isAllowed());
    }

    @Test
    public void testNullContextIsRejected() {
        GcControllerModule controller = new GcControllerModule(buildTuningModule(explicitGcEnabledValues()), false, new ArrayList<>(), 0, 0);

        ProcessingResult<GcRequestDecision> result = controller.evaluateGcRequest(null);

        assertFalse(result.getSuccess());
    }

    // hard-H — the cooldown/window bookkeeping runs on monotonic
    // nanoTime: the recorded timestamp is a nanoTime reading (never the
    // MIN_VALUE sentinel once a request is allowed) and a denied request
    // must not move it
    @Test
    public void testAllowedRequestRecordsMonotonicTimestampOnlyOnAllow() {
        Map<String, String> values = explicitGcEnabledValues();
        values.put("PERF_GC_REQUEST_COOLDOWN_MS", "0");
        values.put("PERF_GC_REQUEST_MAX_PER_WINDOW", "0");
        GcControllerModule controller = new GcControllerModule(buildTuningModule(values), false, new ArrayList<>(), 0, 0);

        // nothing recorded yet — the sentinel, not a clock reading
        assertEquals(Long.MIN_VALUE, controller.getLastAllowedRequestTimeNanos());

        assertTrue(controller.evaluateGcRequest(manualContext()).getData().isAllowed());

        long recordedNanos = controller.getLastAllowedRequestTimeNanos();
        assertNotEquals(Long.MIN_VALUE, recordedNanos);
        // a nanoTime-scale reading: it must sit inside a plausible
        // monotonic window around the current nanoTime()
        assertTrue(Math.abs(System.nanoTime() - recordedNanos) < TimeUnit.DAYS.toNanos(1L));

        // a denied request (explicit GC off by default config) leaves
        // the recorded timestamp untouched
        GcControllerModule deniedController = new GcControllerModule(buildTuningModule(new HashMap<>()), false, new ArrayList<>(), 0, 0);

        assertFalse(deniedController.evaluateGcRequest(manualContext()).getData().isAllowed());
        assertEquals(Long.MIN_VALUE, deniedController.getLastAllowedRequestTimeNanos());
    }

    // TESTS — monitoring capture + snapshot
    @Test
    public void testSnapshotAggregatesCountersAndEventRing() {
        List<GarbageCollectorMXBean> beans = new ArrayList<>();
        beans.add(new FakeGcMxBean("G1 Young Generation", 10L, 200L));
        beans.add(new FakeGcMxBean("G1 Old Generation", 4L, 800L));

        GcMonitorModule monitor = new GcMonitorModule(beans, 3, 10);
        long startNanos = System.nanoTime() - 60_000_000_000L; // 60 s ago

        monitor.recordEvent(event(1000L, "G1 Young Generation", GcPauseKind.YOUNG, 20L, 500L));
        monitor.recordEvent(event(2000L, "G1 Old Generation", GcPauseKind.OLD, 200L, 3000L));
        monitor.recordEvent(event(3000L, "G1 Young Generation", GcPauseKind.YOUNG, 10L, 100L));
        monitor.recordEvent(event(4000L, "G1 Young Generation", GcPauseKind.YOUNG, 30L, 200L));
        monitor.recordEvent(event(5000L, "G1 Old Generation", GcPauseKind.OLD, 400L, 4000L));

        ProcessingResult<GcStatsSnapshot> snapshotResult = monitor.buildSnapshot(startNanos);

        assertTrue(snapshotResult.getSuccess());
        GcStatsSnapshot snapshot = snapshotResult.getData();
        assertEquals(14L, snapshot.getTotalCollections());
        assertEquals(1000L, snapshot.getTotalCollectionTimeMillis());
        assertEquals(10L, snapshot.getCollectionsByCollector().get("G1 Young Generation").longValue());
        assertEquals(4L, snapshot.getCollectionsByCollector().get("G1 Old Generation").longValue());
        assertEquals(800L, snapshot.getCollectionTimeMillisByCollector().get("G1 Old Generation").longValue());
        // deque capacity = max(ring 3, window 10) = 10 → all 5 events are
        // in the stats window; the snapshot exposes only the last
        // EVENT_RING_CAPACITY=3 of them
        assertEquals(3, snapshot.getRecentEvents().size());
        assertEquals(3000L, snapshot.getRecentEvents().get(0).getTimestampEpochMillis());
        assertEquals(7800L, snapshot.getReclaimedBytesEstimate());
        assertEquals(400L, snapshot.getMaxPauseMillis());
        assertEquals(132.0, snapshot.getAveragePauseMillis(), 0.001);
        assertTrue(snapshot.getCollectionsPerMinute() > 0.0);
        assertTrue(snapshot.getGcTimeShare() > 0.0);
        assertTrue(snapshot.getGcTimeShare() < 1.0);
    }

    @Test
    public void testEventRingEvictsOldestBeyondCapacity() {
        List<GarbageCollectorMXBean> beans = new ArrayList<>();
        beans.add(new FakeGcMxBean("G1 Young Generation", 1L, 10L));

        GcMonitorModule monitor = new GcMonitorModule(beans, 2, 2);

        for (int i = 0; i < 5; i++)
            monitor.recordEvent(event(1000L + i, "G1 Young Generation", GcPauseKind.YOUNG, 10L, 100L));

        ProcessingResult<GcStatsSnapshot> snapshotResult = monitor.buildSnapshot(System.nanoTime() - 60_000_000_000L);

        assertTrue(snapshotResult.getSuccess());
        List<GcEventSummary> events = snapshotResult.getData().getRecentEvents();

        assertEquals(2, events.size());
        assertEquals(1003L, events.get(0).getTimestampEpochMillis());
        assertEquals(1004L, events.get(1).getTimestampEpochMillis());
    }

    @Test
    public void testSnapshotFailsWithoutCollectorBeans() {
        GcMonitorModule monitor = new GcMonitorModule(new ArrayList<>(), 0, 0);

        ProcessingResult<GcStatsSnapshot> result = monitor.buildSnapshot(System.nanoTime());

        assertFalse(result.getSuccess());
    }

    @Test
    public void testPauseKindClassification() {
        assertEquals(GcPauseKind.YOUNG, GcMonitorModule.classifyPauseKind("G1 Young Generation", "end of GC"));
        assertEquals(GcPauseKind.OLD, GcMonitorModule.classifyPauseKind("G1 Old Generation", "end of GC"));
        assertEquals(GcPauseKind.FULL, GcMonitorModule.classifyPauseKind("G1 Full GC", "end of GC"));
        assertEquals(GcPauseKind.OTHER, GcMonitorModule.classifyPauseKind("G1 Concurrent Cycle", "end of concurrent GC"));
        assertEquals(GcPauseKind.OTHER, GcMonitorModule.classifyPauseKind(null, null));
        assertEquals(GcPauseKind.OTHER, GcMonitorModule.classifyPauseKind("Unknown Collector", "end of GC"));
    }

    @Test
    public void testReclaimedBytesEstimateSumsPositivePerPoolDeltas() {
        Map<String, MemoryUsage> before = new HashMap<>();
        before.put("heap", new MemoryUsage(0L, 800L, 1000L, 1000L));
        before.put("nonheap", new MemoryUsage(0L, 200L, 300L, -1L));

        Map<String, MemoryUsage> after = new HashMap<>();
        after.put("heap", new MemoryUsage(0L, 300L, 1000L, 1000L));
        after.put("nonheap", new MemoryUsage(0L, 250L, 300L, -1L));

        // heap delta +500, nonheap delta -50 (ignored) → 500
        assertEquals(500L, GcMonitorModule.estimateReclaimedBytes(before, after));
        assertEquals(0L, GcMonitorModule.estimateReclaimedBytes(null, after));
        assertEquals(0L, GcMonitorModule.estimateReclaimedBytes(before, null));
    }

    // TESTS — lifecycle + notification registration
    @Test
    public void testLifecycleRegistersAndUnregistersNotificationListener() {
        FakeEmitterGcMxBean emitterBean = new FakeEmitterGcMxBean("G1 Young Generation", 1L, 10L);
        List<GarbageCollectorMXBean> beans = new ArrayList<>();
        beans.add(emitterBean);

        Map<String, String> values = new HashMap<>();
        values.put("PERF_MONITOR_INTERVAL_MS", "50");
        GcControllerModule controller = new GcControllerModule(buildTuningModule(values), false, beans, 0, 0);

        assertFalse(controller.isActive());

        ProcessingResult<Boolean> startResult = controller.start();

        assertTrue(startResult.getSuccess());
        assertTrue(controller.isActive());
        assertNotNull(emitterBean.registeredListener);

        // non-GC notification types and unparsable payloads are ignored
        NotificationListener listener = emitterBean.registeredListener;
        listener.handleNotification(new Notification("other.type", this, 1L), null);
        Notification gcTypeNotification = new Notification(GcMonitorModule.GC_NOTIFICATION_TYPE, this, 2L);
        gcTypeNotification.setUserData("not-a-composite-data");
        listener.handleNotification(gcTypeNotification, null);

        ProcessingResult<GcStatsSnapshot> snapshotResult = controller.fetchGcStatsSnapshot();

        assertTrue(snapshotResult.getSuccess());
        assertTrue(snapshotResult.getData().getRecentEvents().isEmpty());

        assertFalse(controller.start().getSuccess());

        ProcessingResult<Boolean> stopResult = controller.stop();

        assertTrue(stopResult.getSuccess());
        assertFalse(controller.isActive());
        assertNull(emitterBean.registeredListener);
        assertEquals(1, emitterBean.removeCalls);
        assertFalse(controller.stop().getSuccess());
    }

    @Test
    public void testDisabledGcNotificationConfigSkipsListenerRegistration() {
        FakeEmitterGcMxBean emitterBean = new FakeEmitterGcMxBean("G1 Young Generation", 2L, 20L);
        List<GarbageCollectorMXBean> beans = new ArrayList<>();
        beans.add(emitterBean);

        Map<String, String> values = new HashMap<>();
        values.put("PERF_GC_NOTIFICATION_ENABLED", "false");
        GcControllerModule controller = new GcControllerModule(buildTuningModule(values), false, beans, 0, 0);

        ProcessingResult<Boolean> startResult = controller.start();

        assertTrue(startResult.getSuccess());
        assertTrue(controller.isActive());
        // counter-only monitoring: no listener was ever attached
        assertNull(emitterBean.registeredListener);
        assertEquals(0, emitterBean.removeCalls);

        // counters still flow — the snapshot is unaffected by the gate
        ProcessingResult<GcStatsSnapshot> snapshotResult = controller.fetchGcStatsSnapshot();

        assertTrue(snapshotResult.getSuccess());
        assertEquals(2L, snapshotResult.getData().getTotalCollections());

        ProcessingResult<Boolean> stopResult = controller.stop();

        assertTrue(stopResult.getSuccess());
    }

    @Test
    public void testNonEmitterBeansDegradeToCounterOnlyMonitoring() {
        List<GarbageCollectorMXBean> beans = new ArrayList<>();
        beans.add(new FakeGcMxBean("G1 Young Generation", 3L, 30L));

        GcControllerModule controller = new GcControllerModule(buildTuningModule(new HashMap<>()), false, beans, 0, 0);

        ProcessingResult<Boolean> startResult = controller.start();

        assertTrue(startResult.getSuccess());
        assertTrue(controller.isActive());

        ProcessingResult<GcStatsSnapshot> snapshotResult = controller.fetchGcStatsSnapshot();

        assertTrue(snapshotResult.getSuccess());
        assertEquals(3L, snapshotResult.getData().getTotalCollections());

        controller.stop();
    }
}
