package io.github.dp3510.core.modules.perf.models;
// java
// mvn
// own

/**
 * Immutable perf-metrics sample (sections/09 §2.1) — one completed
 * reading produced by {@code PerfMetricsRegistryModule} on every
 * {@code PERF_MONITOR_INTERVAL_MS} tick.
 *
 * <p>Combines the PERF-04a {@link MemorySample} (heap/non-heap,
 * per-pool and buffer-pool breakdown, direct-buffer usage, allocation
 * rate — the field may be {@code null} when the memory engine is not
 * registered), JVM-wide runtime readings (threads, uptime, CPU loads,
 * process RSS via the committed virtual memory size),
 * cumulative GC counters plus the per-window deltas, rolling GC pause
 * stats from the PERF-05 snapshot, the PERF-04b memory-pressure state
 * and the PERF-06 active adaptive-directive count. Unavailable readings
 * are reported as {@code -1} (no GC controller, first delta unknown, CPU
 * load unsupported, engine absent).
 *
 * @since 2.0.0-beta
 */
public final class PerfSample {

    // VARIABLES
    private final long capturedAtEpochMilli;

    private final MemorySample memorySample;

    private final long gcCollectionCount;
    private final long gcCollectionTimeMillis;
    private final long gcCollectionCountDelta;
    private final long gcCollectionTimeMillisDelta;
    private final double gcAveragePauseMillis;
    private final long gcMaxPauseMillis;
    private final long gcRecentEventCount;

    private final int threadCount;
    private final int daemonThreadCount;
    private final int peakThreadCount;

    private final long uptimeMillis;
    private final String vmName;
    private final double systemLoadAverage;
    private final int availableProcessors;
    private final double processCpuLoad;
    private final double systemCpuLoad;
    private final long processRssBytes;

    private final MemoryPressureState memoryPressureState;
    private final int activeAdaptiveDirectiveCount;

    // CONSTRUCTORS
    public PerfSample(
        long capturedAtEpochMilli,
        MemorySample memorySample,
        long gcCollectionCount,
        long gcCollectionTimeMillis,
        long gcCollectionCountDelta,
        long gcCollectionTimeMillisDelta,
        double gcAveragePauseMillis,
        long gcMaxPauseMillis,
        long gcRecentEventCount,
        int threadCount,
        int daemonThreadCount,
        int peakThreadCount,
        long uptimeMillis,
        String vmName,
        double systemLoadAverage,
        int availableProcessors,
        double processCpuLoad,
        double systemCpuLoad,
        long processRssBytes,
        MemoryPressureState memoryPressureState,
        int activeAdaptiveDirectiveCount
    ) {
        this.capturedAtEpochMilli = capturedAtEpochMilli;
        this.memorySample = memorySample;

        this.gcCollectionCount = gcCollectionCount;
        this.gcCollectionTimeMillis = gcCollectionTimeMillis;
        this.gcCollectionCountDelta = gcCollectionCountDelta;
        this.gcCollectionTimeMillisDelta = gcCollectionTimeMillisDelta;
        this.gcAveragePauseMillis = gcAveragePauseMillis;
        this.gcMaxPauseMillis = gcMaxPauseMillis;
        this.gcRecentEventCount = gcRecentEventCount;

        this.threadCount = threadCount;
        this.daemonThreadCount = daemonThreadCount;
        this.peakThreadCount = peakThreadCount;

        this.uptimeMillis = uptimeMillis;
        this.vmName = vmName;
        this.systemLoadAverage = systemLoadAverage;
        this.availableProcessors = availableProcessors;
        this.processCpuLoad = processCpuLoad;
        this.systemCpuLoad = systemCpuLoad;
        this.processRssBytes = processRssBytes;

        this.memoryPressureState = memoryPressureState;
        this.activeAdaptiveDirectiveCount = activeAdaptiveDirectiveCount;
    }

    // GETTERS
    public long getCapturedAtEpochMilli() { return this.capturedAtEpochMilli; }
    public MemorySample getMemorySample() { return this.memorySample; }
    public long getGcCollectionCount() { return this.gcCollectionCount; }
    public long getGcCollectionTimeMillis() { return this.gcCollectionTimeMillis; }
    public long getGcCollectionCountDelta() { return this.gcCollectionCountDelta; }
    public long getGcCollectionTimeMillisDelta() { return this.gcCollectionTimeMillisDelta; }
    public double getGcAveragePauseMillis() { return this.gcAveragePauseMillis; }
    public long getGcMaxPauseMillis() { return this.gcMaxPauseMillis; }
    public long getGcRecentEventCount() { return this.gcRecentEventCount; }
    public int getThreadCount() { return this.threadCount; }
    public int getDaemonThreadCount() { return this.daemonThreadCount; }
    public int getPeakThreadCount() { return this.peakThreadCount; }
    public long getUptimeMillis() { return this.uptimeMillis; }
    public String getVmName() { return this.vmName; }
    public double getSystemLoadAverage() { return this.systemLoadAverage; }
    public int getAvailableProcessors() { return this.availableProcessors; }
    public double getProcessCpuLoad() { return this.processCpuLoad; }
    public double getSystemCpuLoad() { return this.systemCpuLoad; }
    public long getProcessRssBytes() { return this.processRssBytes; }
    public MemoryPressureState getMemoryPressureState() { return this.memoryPressureState; }
    public int getActiveAdaptiveDirectiveCount() { return this.activeAdaptiveDirectiveCount; }

    // OTHER
    public String toString() {
        StringBuilder sb = new StringBuilder("PerfSample [");

        sb.append("capturedAtEpochMilli=").append(this.capturedAtEpochMilli);
        sb.append(", memorySample=").append(this.memorySample == null ? "null" : "present");
        sb.append(", gcCollectionCount=").append(this.gcCollectionCount);
        sb.append(", gcCollectionTimeMillis=").append(this.gcCollectionTimeMillis);
        sb.append(", gcCollectionCountDelta=").append(this.gcCollectionCountDelta);
        sb.append(", gcCollectionTimeMillisDelta=").append(this.gcCollectionTimeMillisDelta);
        sb.append(", gcAveragePauseMillis=").append(this.gcAveragePauseMillis);
        sb.append(", gcMaxPauseMillis=").append(this.gcMaxPauseMillis);
        sb.append(", gcRecentEventCount=").append(this.gcRecentEventCount);
        sb.append(", threadCount=").append(this.threadCount);
        sb.append(", daemonThreadCount=").append(this.daemonThreadCount);
        sb.append(", peakThreadCount=").append(this.peakThreadCount);
        sb.append(", uptimeMillis=").append(this.uptimeMillis);
        sb.append(", vmName=").append(this.vmName);
        sb.append(", systemLoadAverage=").append(this.systemLoadAverage);
        sb.append(", availableProcessors=").append(this.availableProcessors);
        sb.append(", processCpuLoad=").append(this.processCpuLoad);
        sb.append(", systemCpuLoad=").append(this.systemCpuLoad);
        sb.append(", processRssBytes=").append(this.processRssBytes);
        sb.append(", memoryPressureState=").append(this.memoryPressureState);
        sb.append(", activeAdaptiveDirectiveCount=").append(this.activeAdaptiveDirectiveCount);
        sb.append(']');

        return sb.toString();
    }
}
