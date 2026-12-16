package io.github.dp3510.core.modules.perf.models;
// java
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
// mvn
// own

/**
 * Immutable memory capture sample (sections/08 §1.1–1.2) — one completed
 * MXBean reading produced by {@code MemoryCaptureModule} on every
 * {@code PERF_MEMORY_PRESSURE_CHECK_INTERVAL_MS} tick.
 *
 * <p>Unavailable readings are reported as {@code -1} (allocation
 * counters unsupported/disabled, first-sample rate unknown, no
 * {@code BufferPoolMXBean} on the JVM); the per-pool lists are always
 * present, possibly empty. {@code allocationRateBytesPerSec} is
 * {@code ΔΣThreadMXBean.getThreadAllocatedBytes} over {@code Δt} — an
 * approximation of app allocation rate, JVM-wide, not per-workload.
 *
 * @since 2.0.0-beta
 */
public final class MemorySample {

    // VARIABLES
    private final long capturedAtEpochMilli;

    private final long heapUsedBytes;
    private final long heapCommittedBytes;
    private final long heapMaxBytes;
    private final double heapUsedPercent;

    private final long nonHeapUsedBytes;
    private final long nonHeapCommittedBytes;

    private final long directBufferCount;
    private final long directBufferTotalCapacityBytes;
    private final long directBufferUsedBytes;

    private final long allocatedTotalBytes;
    private final double allocationRateBytesPerSec;

    private final List<BufferPoolSample> bufferPools;
    private final List<MemoryPoolSample> memoryPools;

    // CONSTRUCTORS
    public MemorySample(
        long capturedAtEpochMilli,
        long heapUsedBytes,
        long heapCommittedBytes,
        long heapMaxBytes,
        double heapUsedPercent,
        long nonHeapUsedBytes,
        long nonHeapCommittedBytes,
        long directBufferCount,
        long directBufferTotalCapacityBytes,
        long directBufferUsedBytes,
        long allocatedTotalBytes,
        double allocationRateBytesPerSec,
        List<BufferPoolSample> bufferPools,
        List<MemoryPoolSample> memoryPools
    ) {
        this.capturedAtEpochMilli = capturedAtEpochMilli;

        this.heapUsedBytes = heapUsedBytes;
        this.heapCommittedBytes = heapCommittedBytes;
        this.heapMaxBytes = heapMaxBytes;
        this.heapUsedPercent = heapUsedPercent;

        this.nonHeapUsedBytes = nonHeapUsedBytes;
        this.nonHeapCommittedBytes = nonHeapCommittedBytes;

        this.directBufferCount = directBufferCount;
        this.directBufferTotalCapacityBytes = directBufferTotalCapacityBytes;
        this.directBufferUsedBytes = directBufferUsedBytes;

        this.allocatedTotalBytes = allocatedTotalBytes;
        this.allocationRateBytesPerSec = allocationRateBytesPerSec;

        this.bufferPools = Collections.unmodifiableList(
            new ArrayList<>(bufferPools == null ? Collections.emptyList() : bufferPools)
        );
        this.memoryPools = Collections.unmodifiableList(
            new ArrayList<>(memoryPools == null ? Collections.emptyList() : memoryPools)
        );
    }

    // GETTERS
    public long getCapturedAtEpochMilli() { return this.capturedAtEpochMilli; }
    public long getHeapUsedBytes() { return this.heapUsedBytes; }
    public long getHeapCommittedBytes() { return this.heapCommittedBytes; }
    public long getHeapMaxBytes() { return this.heapMaxBytes; }
    public double getHeapUsedPercent() { return this.heapUsedPercent; }
    public long getNonHeapUsedBytes() { return this.nonHeapUsedBytes; }
    public long getNonHeapCommittedBytes() { return this.nonHeapCommittedBytes; }
    public long getDirectBufferCount() { return this.directBufferCount; }
    public long getDirectBufferTotalCapacityBytes() { return this.directBufferTotalCapacityBytes; }
    public long getDirectBufferUsedBytes() { return this.directBufferUsedBytes; }
    public long getAllocatedTotalBytes() { return this.allocatedTotalBytes; }
    public double getAllocationRateBytesPerSec() { return this.allocationRateBytesPerSec; }
    public List<BufferPoolSample> getBufferPools() { return this.bufferPools; }
    public List<MemoryPoolSample> getMemoryPools() { return this.memoryPools; }
}
