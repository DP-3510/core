package io.github.dp3510.core.modules.perf;
// java
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryUsage;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.management.Notification;
import javax.management.NotificationEmitter;
import javax.management.NotificationListener;
import javax.management.openmbean.CompositeData;
// mvn
// com.sun.management is part of the JDK jdk.management module on HotSpot
// and OpenJDK; every reference is guarded so non-HotSpot JVMs degrade to
// counter-only monitoring
import com.sun.management.GarbageCollectionNotificationInfo;
import com.sun.management.GcInfo;
// own
import io.github.dp3510.core.modules.perf.models.GcEventSummary;
import io.github.dp3510.core.modules.perf.models.GcPauseKind;
import io.github.dp3510.core.modules.perf.models.GcStatsSnapshot;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// GC monitoring capture layer (sections/08 §2.1/§2.3) — owns the
// GarbageCollectorMXBean counter reads (collection count/time per
// collector, JVM-wide — never per-task), the bounded last-N event ring
// fed by GarbageCollectionNotificationInfo notifications, and the
// immutable GcStatsSnapshot assembly consumed by GcControllerModule.
// The notification handler runs on the MXBean server thread: it parses
// the notification OUTSIDE the ring lock and performs only a short
// lock-guarded deque append inside it — no ProcessingResult is ever
// constructed under EVENT_LOCK (T-0002 lock-audit rule). Beans that do
// not implement NotificationEmitter (or JVMs without
// com.sun.management) degrade to counter-only monitoring with a
// WARNING logged once.
public class GcMonitorModule {

    // VARIABLES
    public static final String GC_NOTIFICATION_TYPE = "com.sun.management.gc.notification";
    private static final int DEFAULT_EVENT_RING_CAPACITY = 100;
    private static final double NANOS_PER_MINUTE = 60_000_000_000.0;
    private static final double NANOS_PER_MILLI = 1_000_000.0;

    private final List<GarbageCollectorMXBean> GC_MX_BEANS;
    private final int EVENT_RING_CAPACITY;
    private final int STATS_WINDOW_SIZE;
    private final int HISTORY_CAPACITY;
    private final Object EVENT_LOCK;
    private final ArrayDeque<GcEventSummary> EVENTS;
    private final NotificationListener GC_NOTIFICATION_LISTENER;

    private volatile long pauseWarningThresholdMillis;
    private volatile boolean emitterWarningLogged;

    // CONSTRUCTORS
    public GcMonitorModule() {
        this(null, 0, 0);
    }

    public GcMonitorModule(
        List<GarbageCollectorMXBean> gcMxBeans,
        int eventRingCapacity,
        int statsWindowSize
    ) {
        // "not provided" (null) resolves the platform GC beans — the same
        // default the no-arg ctor applies; an explicit empty list stays
        // respected so tests can pin the "no collectors" degrade
        this.GC_MX_BEANS = gcMxBeans == null ?
            ManagementFactory.getPlatformMXBeans(GarbageCollectorMXBean.class) : new ArrayList<>(gcMxBeans);
        this.EVENT_RING_CAPACITY = eventRingCapacity > 0 ? eventRingCapacity : DEFAULT_EVENT_RING_CAPACITY;
        this.STATS_WINDOW_SIZE = statsWindowSize > 0 ? statsWindowSize : this.EVENT_RING_CAPACITY;
        this.HISTORY_CAPACITY = Math.max(this.EVENT_RING_CAPACITY, this.STATS_WINDOW_SIZE);
        this.EVENT_LOCK = new Object();
        this.EVENTS = new ArrayDeque<>();
        this.GC_NOTIFICATION_LISTENER = new NotificationListener() {
            @Override
            public void handleNotification(
                Notification notification,
                Object handback
            ) {
                onGcNotification(notification);
            }
        };

        this.pauseWarningThresholdMillis = 0L;
        this.emitterWarningLogged = false;
    }

    // GETTERS & SETTERS
    public void setPauseWarningThresholdMillis(
        long pauseWarningThresholdMillis
    ) {
        this.pauseWarningThresholdMillis = pauseWarningThresholdMillis;
    }

    // NOTIFICATIONS
    // registers the GC listener on every bean that is a NotificationEmitter;
    // beans/JVMs without the emitter capability are skipped with a WARNING
    // once and monitoring continues on counters alone
    public ProcessingResult<Boolean> registerNotifications() {
        try {
            int registeredCount = 0;
            int failureCount = 0;
            boolean emitterAbsent = false;

            for (int i = 0; i < this.GC_MX_BEANS.size(); i++) {
                GarbageCollectorMXBean gcMxBean = this.GC_MX_BEANS.get(i);

                if (!(gcMxBean instanceof NotificationEmitter)) {
                    emitterAbsent = true;
                    continue;
                }

                // per-bean isolation: one failing emitter must not abort
                // registration on the remaining collector beans
                try {
                    NotificationEmitter emitter = (NotificationEmitter) gcMxBean;
                    emitter.addNotificationListener(this.GC_NOTIFICATION_LISTENER, null, null);
                    registeredCount++;
                }
                catch (Exception beanException) {
                    failureCount++;
                    ProcessingResult.error(LogStatus.WARNING, "The GC notification listener could not be registered on collector bean [" + i + "]; registration continued with the remaining beans.", beanException);
                }
            }

            if (emitterAbsent || this.GC_MX_BEANS.isEmpty())
                logEmitterAbsenceOnce();

            if (failureCount > 0)
                return ProcessingResult.error(LogStatus.ERROR, "The GC notification listener was registered on [" + registeredCount + "] of [" + this.GC_MX_BEANS.size() + "] collector beans; registration failed on [" + failureCount + "] beans.");

            return ProcessingResult.success(LogStatus.INFO, "The GC notification listener was registered on [" + registeredCount + "] of [" + this.GC_MX_BEANS.size() + "] collector beans.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while registering the GC notification listener.", e);
        }
    }

    // per-bean try/catch INSIDE the loop: one bean's removal failure must
    // not abort the rest — an aborted loop would leave the listener
    // attached to every later bean (JVM-level leak after "shutdown")
    public ProcessingResult<Boolean> unregisterNotifications() {
        try {
            int removedCount = 0;
            int failureCount = 0;
            int emitterCount = 0;

            for (int i = 0; i < this.GC_MX_BEANS.size(); i++) {
                GarbageCollectorMXBean gcMxBean = this.GC_MX_BEANS.get(i);

                if (!(gcMxBean instanceof NotificationEmitter))
                    continue;

                emitterCount++;

                try {
                    NotificationEmitter emitter = (NotificationEmitter) gcMxBean;
                    emitter.removeNotificationListener(this.GC_NOTIFICATION_LISTENER);
                    removedCount++;
                }
                catch (Exception beanException) {
                    failureCount++;
                    ProcessingResult.error(LogStatus.WARNING, "The GC notification listener could not be removed from collector bean [" + i + "]; removal continued with the remaining beans.", beanException);
                }
            }

            if (failureCount > 0)
                return ProcessingResult.error(LogStatus.ERROR, "The GC notification listener was removed from [" + removedCount + "] of [" + emitterCount + "] collector beans; removal failed on [" + failureCount + "] beans.");

            return ProcessingResult.success(LogStatus.INFO, "The GC notification listener was removed from [" + removedCount + "] of [" + emitterCount + "] collector beans.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while unregistering the GC notification listener.", e);
        }
    }

    // READ
    // assembles the immutable rolling-window snapshot: cumulative per-
    // collector counters come from the MXBeans (frequency = total
    // collections over monitoring uptime), pause/reclaim detail comes from
    // the bounded event ring. monitoringStartNanos is the module start
    // timestamp; non-positive values degrade to a minimal elapsed window.
    public ProcessingResult<GcStatsSnapshot> buildSnapshot(
        long monitoringStartNanos
    ) {
        try {
            if (this.GC_MX_BEANS.isEmpty())
                return ProcessingResult.error(LogStatus.ERROR, "No GarbageCollectorMXBean is available on this JVM; the GC stats snapshot cannot be built.");

            long totalCollections = 0L;
            long totalCollectionTimeMillis = 0L;
            Map<String, Long> collectionsByCollector = new LinkedHashMap<>();
            Map<String, Long> collectionTimeMillisByCollector = new LinkedHashMap<>();

            for (int i = 0; i < this.GC_MX_BEANS.size(); i++) {
                GarbageCollectorMXBean gcMxBean = this.GC_MX_BEANS.get(i);
                String collectorName = gcMxBean.getName() == null ? "unknown" : gcMxBean.getName();
                long collectionCount = gcMxBean.getCollectionCount();
                long collectionTime = gcMxBean.getCollectionTime();

                totalCollections += collectionCount;
                totalCollectionTimeMillis += collectionTime;
                collectionsByCollector.put(collectorName, collectionCount);
                collectionTimeMillisByCollector.put(collectorName, collectionTime);
            }

            long nowNanos = System.nanoTime();
            long elapsedNanos = nowNanos - monitoringStartNanos;

            if (elapsedNanos <= 0L)
                elapsedNanos = 1L;

            double elapsedMinutes = (double) elapsedNanos / NANOS_PER_MINUTE;
            double collectionsPerMinute = elapsedMinutes > 0.0 ? (double) totalCollections / elapsedMinutes : 0.0;
            double gcTimeShare = (double) totalCollectionTimeMillis * NANOS_PER_MILLI / (double) elapsedNanos;

            if (gcTimeShare > 1.0)
                gcTimeShare = 1.0;

            // rolling-window detail from the event ring: last
            // STATS_WINDOW_SIZE events (oldest→newest order preserved)
            List<GcEventSummary> windowEvents = new ArrayList<>();
            long reclaimedBytesEstimate = 0L;
            long maxPauseMillis = 0L;
            long pauseTimeMillisSum = 0L;

            synchronized (this.EVENT_LOCK) {
                int startIndex = Math.max(0, this.EVENTS.size() - this.STATS_WINDOW_SIZE);
                int index = 0;

                for (GcEventSummary event : this.EVENTS) {
                    if (index++ < startIndex)
                        continue;

                    windowEvents.add(event);
                    reclaimedBytesEstimate += event.getReclaimedBytesEstimate();

                    if (event.getDurationMillis() > maxPauseMillis)
                        maxPauseMillis = event.getDurationMillis();

                    pauseTimeMillisSum += event.getDurationMillis();
                }
            }

            double averagePauseMillis;

            if (!windowEvents.isEmpty())
                averagePauseMillis = (double) pauseTimeMillisSum / (double) windowEvents.size();
            else if (totalCollections > 0L)
                averagePauseMillis = (double) totalCollectionTimeMillis / (double) totalCollections;
            else
                averagePauseMillis = 0.0;

            List<GcEventSummary> recentEvents = new ArrayList<>();
            int eventsStartIndex = Math.max(0, windowEvents.size() - this.EVENT_RING_CAPACITY);

            for (int i = eventsStartIndex; i < windowEvents.size(); i++)
                recentEvents.add(windowEvents.get(i));

            GcStatsSnapshot snapshot = new GcStatsSnapshot(
                totalCollections,
                totalCollectionTimeMillis,
                collectionsPerMinute,
                averagePauseMillis,
                maxPauseMillis,
                reclaimedBytesEstimate,
                gcTimeShare,
                collectionsByCollector,
                collectionTimeMillisByCollector,
                recentEvents
            );

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The GC stats snapshot was built.", snapshot);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the GC stats snapshot.", e);
        }
    }

    // HOUSEKEEPING — evicts the oldest events beyond the bounded ring;
    // called by the controller scheduler tick
    public ProcessingResult<Boolean> pruneEventHistory() {
        try {
            synchronized (this.EVENT_LOCK) {
                while (this.EVENTS.size() > this.HISTORY_CAPACITY)
                    this.EVENTS.pollFirst();
            }

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The GC event history was pruned.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while pruning the GC event history.", e);
        }
    }

    // TOOLS
    // MXBean notification entry point — runs on the MXBean server thread;
    // everything expensive (CompositeData parsing, memory-usage deltas)
    // happens BEFORE the ring lock; inside the lock only the bounded deque
    // append runs and no ProcessingResult is constructed (T-0002)
    void onGcNotification(
        Notification notification
    ) {
        try {
            if (notification == null)
                return;

            if (!GC_NOTIFICATION_TYPE.equals(notification.getType()))
                return;

            Object userData = notification.getUserData();

            if (!(userData instanceof CompositeData))
                return;

            GarbageCollectionNotificationInfo gcNotificationInfo;

            try {
                gcNotificationInfo = GarbageCollectionNotificationInfo.from((CompositeData) userData);
            }
            catch (Exception parseException) {
                ProcessingResult.error(LogStatus.WARNING, "A GC notification arrived with an unparsable payload; it was skipped.", parseException);
                return;
            }

            if (gcNotificationInfo == null)
                return;

            GcInfo gcInfo = gcNotificationInfo.getGcInfo();

            if (gcInfo == null)
                return;

            String gcName = gcNotificationInfo.getGcName();
            GcPauseKind pauseKind = classifyPauseKind(gcName, gcNotificationInfo.getGcAction());
            long durationMillis = gcInfo.getDuration();
            Map<String, MemoryUsage> usageBefore = gcInfo.getMemoryUsageBeforeGc();
            Map<String, MemoryUsage> usageAfter = gcInfo.getMemoryUsageAfterGc();
            long reclaimedBytesEstimate = estimateReclaimedBytes(usageBefore, usageAfter);
            long memoryUsedBeforeBytes = sumUsedBytes(usageBefore);
            long memoryUsedAfterBytes = sumUsedBytes(usageAfter);

            GcEventSummary event = new GcEventSummary(
                notification.getTimeStamp() > 0L ? notification.getTimeStamp() : System.currentTimeMillis(),
                gcName,
                pauseKind,
                durationMillis,
                reclaimedBytesEstimate,
                memoryUsedBeforeBytes,
                memoryUsedAfterBytes
            );

            synchronized (this.EVENT_LOCK) {
                while (this.EVENTS.size() >= this.HISTORY_CAPACITY)
                    this.EVENTS.pollFirst();

                this.EVENTS.addLast(event);
            }

            long pauseWarningThreshold = this.pauseWarningThresholdMillis;

            if (pauseWarningThreshold > 0L && durationMillis > pauseWarningThreshold)
                ProcessingResult.error(LogStatus.WARNING, "A GC pause of [" + durationMillis + "] ms exceeded the pause warning threshold [" + pauseWarningThreshold + "] ms; collector [" + gcName + "].");
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while handling the GC notification.", e);
        }
    }

    // package-visible seam for tests — appends an already-parsed event
    // summary to the ring under the same eviction rule the listener uses
    void recordEvent(
        GcEventSummary event
    ) {
        if (event == null)
            return;

        synchronized (this.EVENT_LOCK) {
            while (this.EVENTS.size() >= this.HISTORY_CAPACITY)
                this.EVENTS.pollFirst();

            this.EVENTS.addLast(event);
        }
    }

    // pure pause classification kept package-visible for deterministic
    // unit tests: "young" names are scavenges, "full" names are full
    // collections, "old" names are tenured collections; concurrent-cycle
    // actions and unrecognized names land in OTHER
    static GcPauseKind classifyPauseKind(
        String gcName,
        String gcAction
    ) {
        try {
            if (gcAction != null && gcAction.toLowerCase().contains("concurrent"))
                return GcPauseKind.OTHER;

            if (gcName == null)
                return GcPauseKind.OTHER;

            String normalizedName = gcName.toLowerCase();

            if (normalizedName.contains("young"))
                return GcPauseKind.YOUNG;

            if (normalizedName.contains("full"))
                return GcPauseKind.FULL;

            if (normalizedName.contains("old"))
                return GcPauseKind.OLD;

            return GcPauseKind.OTHER;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while classifying the GC pause kind.", e);
            return GcPauseKind.OTHER;
        }
    }

    // pure reclaimed-bytes estimate kept package-visible for tests:
    // per-pool before-minus-after deltas summed over pools present in
    // BOTH maps, floored at zero — allocations during the pause and
    // pools missing on either side make this an approximation only
    static long estimateReclaimedBytes(
        Map<String, MemoryUsage> usageBefore,
        Map<String, MemoryUsage> usageAfter
    ) {
        try {
            if (usageBefore == null || usageAfter == null)
                return 0L;

            long reclaimedBytes = 0L;

            for (Map.Entry<String, MemoryUsage> entry : usageBefore.entrySet()) {
                MemoryUsage beforeUsage = entry.getValue();
                MemoryUsage afterUsage = usageAfter.get(entry.getKey());

                if (beforeUsage == null || afterUsage == null)
                    continue;

                long deltaBytes = beforeUsage.getUsed() - afterUsage.getUsed();

                if (deltaBytes > 0L)
                    reclaimedBytes += deltaBytes;
            }

            return reclaimedBytes;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while estimating the reclaimed GC bytes.", e);
            return 0L;
        }
    }

    private static long sumUsedBytes(
        Map<String, MemoryUsage> usageByPool
    ) {
        try {
            if (usageByPool == null)
                return 0L;

            long totalUsedBytes = 0L;

            for (Map.Entry<String, MemoryUsage> entry : usageByPool.entrySet()) {
                MemoryUsage usage = entry.getValue();

                if (usage == null)
                    continue;

                totalUsedBytes += usage.getUsed();
            }

            return totalUsedBytes;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while summing the GC memory usage.", e);
            return 0L;
        }
    }

    private void logEmitterAbsenceOnce() {
        if (this.emitterWarningLogged)
            return;

        this.emitterWarningLogged = true;
        ProcessingResult.error(LogStatus.WARNING, "No GarbageCollectorMXBean supports GC notifications on this JVM; monitoring continues on collection counters only.");
    }
}
