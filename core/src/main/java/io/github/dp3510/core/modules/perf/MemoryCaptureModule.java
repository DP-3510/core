package io.github.dp3510.core.modules.perf;
// java
import java.lang.management.BufferPoolMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.lang.management.MemoryPoolMXBean;
import java.lang.management.MemoryUsage;
import java.util.ArrayList;
import java.util.List;
// mvn
// own
import io.github.dp3510.core.modules.perf.models.BufferPoolSample;
import io.github.dp3510.core.modules.perf.models.MemoryPoolSample;
import io.github.dp3510.core.modules.perf.models.MemorySample;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// memory capture layer (sections/08 §1.1–1.2) — stateless-per-tick MXBean
// reader plus the allocation-rate delta state. Each captureSample() call
// produces one immutable MemorySample: heap/non-heap from MemoryMXBean,
// direct/mapped buffers from every BufferPoolMXBean (absence tolerated —
// WARNING once, direct fields report -1), per-pool breakdown from every
// MemoryPoolMXBean with a current usage, and the allocation rate computed
// as ΔΣThreadAllocatedBytes over Δt through the MemoryAllocationProbeInt
// seam. The per-tick success result is emitted WITHOUT output — the
// sampler runs every PERF_MEMORY_PRESSURE_CHECK_INTERVAL_MS and routine
// per-sample log lines would flood the sinks.
public class MemoryCaptureModule {

    // VARIABLES
    private static final double NANOS_PER_SECOND = 1_000_000_000.0;
    private static final long UNAVAILABLE = -1L;

    private final MemoryMXBean MEMORY_MX_BEAN;
    private final List<BufferPoolMXBean> BUFFER_POOL_MX_BEANS;
    private final List<MemoryPoolMXBean> MEMORY_POOL_MX_BEANS;
    private final MemoryAllocationProbeInt ALLOCATION_PROBE;

    private volatile boolean bufferPoolWarningLogged;
    private volatile boolean allocationProbeWarningLogged;
    private volatile long lastAllocatedTotalBytes;
    private volatile long lastSampleNanos;

    // CONSTRUCTORS
    public MemoryCaptureModule() {
        this(
            ManagementFactory.getMemoryMXBean(),
            ManagementFactory.getPlatformMXBeans(BufferPoolMXBean.class),
            ManagementFactory.getMemoryPoolMXBeans(),
            new ThreadAllocationProbeModule()
        );
    }

    public MemoryCaptureModule(
        MemoryMXBean memoryMXBean,
        List<BufferPoolMXBean> bufferPoolMXBeans,
        List<MemoryPoolMXBean> memoryPoolMXBeans,
        MemoryAllocationProbeInt allocationProbe
    ) {
        // "not provided" (null) resolves the platform MXBeans/probe —
        // the same defaults the no-arg ctor applies; explicit empty
        // collections stay respected so tests can pin the "absent"
        // degrade paths (WARNING once, -1 fields)
        this.MEMORY_MX_BEAN = memoryMXBean == null ?
            ManagementFactory.getMemoryMXBean() : memoryMXBean;
        this.BUFFER_POOL_MX_BEANS = bufferPoolMXBeans == null ?
            ManagementFactory.getPlatformMXBeans(BufferPoolMXBean.class) : new ArrayList<>(bufferPoolMXBeans);
        this.MEMORY_POOL_MX_BEANS = memoryPoolMXBeans == null ?
            ManagementFactory.getMemoryPoolMXBeans() : new ArrayList<>(memoryPoolMXBeans);
        this.ALLOCATION_PROBE = allocationProbe == null ?
            new ThreadAllocationProbeModule() : allocationProbe;

        this.bufferPoolWarningLogged = false;
        this.allocationProbeWarningLogged = false;
        this.lastAllocatedTotalBytes = UNAVAILABLE;
        this.lastSampleNanos = -1L;
    }

    // READ
    public ProcessingResult<MemorySample> captureSample() {
        try {
            // heap + non-heap usage
            MemoryUsage heapMemoryUsage = this.MEMORY_MX_BEAN.getHeapMemoryUsage();
            MemoryUsage nonHeapMemoryUsage = this.MEMORY_MX_BEAN.getNonHeapMemoryUsage();

            if (heapMemoryUsage == null || nonHeapMemoryUsage == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot capture the memory sample because a memory usage reading is null.");

            long heapMaxBytes = heapMemoryUsage.getMax();
            double heapUsedPercent = heapMaxBytes > 0L ?
                (double) heapMemoryUsage.getUsed() * 100.0 / (double) heapMaxBytes : 0.0;

            // direct/mapped buffer pools (BufferPoolMXBean may be absent)
            List<BufferPoolSample> bufferPoolSamples = new ArrayList<>();
            long directBufferCount = 0L;
            long directBufferTotalCapacityBytes = 0L;
            long directBufferUsedBytes = 0L;
            boolean bufferPoolsAvailable = !this.BUFFER_POOL_MX_BEANS.isEmpty();

            if (!bufferPoolsAvailable)
                logBufferPoolAbsenceOnce();

            for (int i = 0; i < this.BUFFER_POOL_MX_BEANS.size(); i++) {
                BufferPoolMXBean bufferPoolMXBean = this.BUFFER_POOL_MX_BEANS.get(i);

                BufferPoolSample bufferPoolSample = new BufferPoolSample(
                    bufferPoolMXBean.getName(),
                    bufferPoolMXBean.getCount(),
                    bufferPoolMXBean.getTotalCapacity(),
                    bufferPoolMXBean.getMemoryUsed()
                );

                bufferPoolSamples.add(bufferPoolSample);
                directBufferCount += bufferPoolSample.getCount();
                directBufferTotalCapacityBytes += bufferPoolSample.getTotalCapacityBytes();
                directBufferUsedBytes += bufferPoolSample.getMemoryUsedBytes();
            }

            if (!bufferPoolsAvailable) {
                directBufferCount = UNAVAILABLE;
                directBufferTotalCapacityBytes = UNAVAILABLE;
                directBufferUsedBytes = UNAVAILABLE;
            }

            // per-pool breakdown; pools without a current usage are skipped
            List<MemoryPoolSample> memoryPoolSamples = new ArrayList<>();

            for (int i = 0; i < this.MEMORY_POOL_MX_BEANS.size(); i++) {
                MemoryPoolMXBean memoryPoolMXBean = this.MEMORY_POOL_MX_BEANS.get(i);
                MemoryUsage poolUsage = memoryPoolMXBean.getUsage();

                if (poolUsage == null)
                    continue;

                memoryPoolSamples.add(new MemoryPoolSample(
                    memoryPoolMXBean.getName(),
                    memoryPoolMXBean.getType() == null ? "UNKNOWN" : memoryPoolMXBean.getType().name(),
                    poolUsage.getUsed(),
                    poolUsage.getCommitted(),
                    poolUsage.getMax()
                ));
            }

            // allocation rate = ΔΣThreadAllocatedBytes / Δt
            long allocatedTotalBytes = this.ALLOCATION_PROBE == null ?
                UNAVAILABLE : this.ALLOCATION_PROBE.fetchAllocatedBytesTotal();

            if (allocatedTotalBytes == UNAVAILABLE)
                logAllocationProbeAbsenceOnce();

            long nowNanos = System.nanoTime();
            double allocationRateBytesPerSec = computeAllocationRateBytesPerSec(
                this.lastAllocatedTotalBytes,
                this.lastSampleNanos,
                allocatedTotalBytes,
                nowNanos
            );

            if (allocatedTotalBytes != UNAVAILABLE) {
                this.lastAllocatedTotalBytes = allocatedTotalBytes;
                this.lastSampleNanos = nowNanos;
            }

            MemorySample memorySample = new MemorySample(
                System.currentTimeMillis(),
                heapMemoryUsage.getUsed(),
                heapMemoryUsage.getCommitted(),
                heapMaxBytes,
                heapUsedPercent,
                nonHeapMemoryUsage.getUsed(),
                nonHeapMemoryUsage.getCommitted(),
                directBufferCount,
                directBufferTotalCapacityBytes,
                directBufferUsedBytes,
                allocatedTotalBytes,
                allocationRateBytesPerSec,
                bufferPoolSamples,
                memoryPoolSamples
            );

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The memory sample was captured.", memorySample);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while capturing the memory sample.", e);
        }
    }

    // TOOLS
    // pure rate math kept package-visible for deterministic unit tests:
    // returns bytes/sec, or -1 when either side of the delta is unavailable
    static double computeAllocationRateBytesPerSec(
        long previousAllocatedTotalBytes,
        long previousSampleNanos,
        long currentAllocatedTotalBytes,
        long currentSampleNanos
    ) {
        if (previousAllocatedTotalBytes < 0L || currentAllocatedTotalBytes < 0L)
            return -1.0;

        if (currentSampleNanos <= previousSampleNanos || previousSampleNanos < 0L)
            return -1.0;

        long deltaBytes = currentAllocatedTotalBytes - previousAllocatedTotalBytes;

        // counter reset or backwards clock — rate is unknowable this tick
        if (deltaBytes < 0L)
            return -1.0;

        return (double) deltaBytes * NANOS_PER_SECOND / (double) (currentSampleNanos - previousSampleNanos);
    }

    private void logBufferPoolAbsenceOnce() {
        if (this.bufferPoolWarningLogged)
            return;

        this.bufferPoolWarningLogged = true;
        ProcessingResult.error(LogStatus.WARNING, "No BufferPoolMXBean is available on this JVM; direct/mapped buffer metrics are disabled.");
    }

    private void logAllocationProbeAbsenceOnce() {
        if (this.allocationProbeWarningLogged)
            return;

        this.allocationProbeWarningLogged = true;
        ProcessingResult.error(LogStatus.WARNING, "Thread allocation counters are unsupported or disabled on this JVM; the allocation rate is disabled.");
    }
}
