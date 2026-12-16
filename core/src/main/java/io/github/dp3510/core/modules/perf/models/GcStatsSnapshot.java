package io.github.dp3510.core.modules.perf.models;
// java
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
// mvn
// own

/**
 * Immutable rolling-window GC statistics snapshot (sections/08 §2.3) —
 * JVM-wide aggregates only; GC events are never attributable to a
 * specific task/workload, correlation is temporal via the metrics
 * registry.
 *
 * @since 2.0.0-beta
 */
public final class GcStatsSnapshot {

    // VARIABLES
    private final long totalCollections;
    private final long totalCollectionTimeMillis;
    private final double collectionsPerMinute;
    private final double averagePauseMillis;
    private final long maxPauseMillis;
    private final long reclaimedBytesEstimate;
    private final double gcTimeShare;
    private final Map<String, Long> collectionsByCollector;
    private final Map<String, Long> collectionTimeMillisByCollector;
    private final List<GcEventSummary> recentEvents;

    // CONSTRUCTORS
    public GcStatsSnapshot(
        long totalCollections,
        long totalCollectionTimeMillis,
        double collectionsPerMinute,
        double averagePauseMillis,
        long maxPauseMillis,
        long reclaimedBytesEstimate,
        double gcTimeShare,
        Map<String, Long> collectionsByCollector,
        Map<String, Long> collectionTimeMillisByCollector,
        List<GcEventSummary> recentEvents
    ) {
        this.totalCollections = totalCollections;
        this.totalCollectionTimeMillis = totalCollectionTimeMillis;
        this.collectionsPerMinute = collectionsPerMinute;
        this.averagePauseMillis = averagePauseMillis;
        this.maxPauseMillis = maxPauseMillis;
        this.reclaimedBytesEstimate = reclaimedBytesEstimate;
        this.gcTimeShare = gcTimeShare;
        this.collectionsByCollector = Collections.unmodifiableMap(
            new LinkedHashMap<>(collectionsByCollector == null ? Collections.emptyMap() : collectionsByCollector)
        );
        this.collectionTimeMillisByCollector = Collections.unmodifiableMap(
            new LinkedHashMap<>(collectionTimeMillisByCollector == null ? Collections.emptyMap() : collectionTimeMillisByCollector)
        );
        this.recentEvents = Collections.unmodifiableList(
            recentEvents == null ? Collections.emptyList() : new ArrayList<>(recentEvents)
        );
    }

    // GETTERS
    public long getTotalCollections() { return this.totalCollections; }
    public long getTotalCollectionTimeMillis() { return this.totalCollectionTimeMillis; }
    public double getCollectionsPerMinute() { return this.collectionsPerMinute; }
    public double getAveragePauseMillis() { return this.averagePauseMillis; }
    public long getMaxPauseMillis() { return this.maxPauseMillis; }
    public long getReclaimedBytesEstimate() { return this.reclaimedBytesEstimate; }
    public double getGcTimeShare() { return this.gcTimeShare; }
    public Map<String, Long> getCollectionsByCollector() { return this.collectionsByCollector; }
    public Map<String, Long> getCollectionTimeMillisByCollector() { return this.collectionTimeMillisByCollector; }
    public List<GcEventSummary> getRecentEvents() { return this.recentEvents; }

    // OTHER
    public String toString() {
        StringBuilder sb = new StringBuilder("GcStatsSnapshot [");

        sb.append("totalCollections=").append(this.totalCollections);
        sb.append(", totalCollectionTimeMillis=").append(this.totalCollectionTimeMillis);
        sb.append(", collectionsPerMinute=").append(this.collectionsPerMinute);
        sb.append(", averagePauseMillis=").append(this.averagePauseMillis);
        sb.append(", maxPauseMillis=").append(this.maxPauseMillis);
        sb.append(", reclaimedBytesEstimate=").append(this.reclaimedBytesEstimate);
        sb.append(", gcTimeShare=").append(this.gcTimeShare);
        sb.append(", collectionsByCollector=").append(this.collectionsByCollector);
        sb.append(", collectionTimeMillisByCollector=").append(this.collectionTimeMillisByCollector);
        sb.append(", recentEventsCount=").append(this.recentEvents.size());
        sb.append(']');

        return sb.toString();
    }
}
