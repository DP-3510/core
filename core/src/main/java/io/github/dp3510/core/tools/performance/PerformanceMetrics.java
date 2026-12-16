package io.github.dp3510.core.tools.performance;
// java
import java.lang.management.BufferPoolMXBean;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.lang.management.MemoryUsage;
import java.lang.management.OperatingSystemMXBean;
import java.lang.management.RuntimeMXBean;
import java.lang.management.ThreadMXBean;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
// mvn
// own
import io.github.dp3510.core.modules.perf.models.MemorySample;
import io.github.dp3510.core.modules.perf.models.PerfSample;

public final class PerformanceMetrics {

    // VARIABLES
    public static final long UNAVAILABLE_BYTES = -1L;
    public static final double UNAVAILABLE_RATE = -1.0;

    public final ZonedDateTime CAPTURED_AT;

    public final long HEAP_USED_BYTES;
    public final long HEAP_COMMITTED_BYTES;
    public final long HEAP_MAX_BYTES;
    public final double HEAP_USED_PERCENT;

    public final long NON_HEAP_USED_BYTES;
    public final long NON_HEAP_COMMITTED_BYTES;

    public final long DIRECT_BUFFER_USED_BYTES;

    public final double ALLOCATION_RATE_BYTES_PER_SEC;

    public final long GC_COLLECTION_COUNT;
    public final long GC_COLLECTION_TIME_MS;

    public final int THREAD_COUNT;
    public final int DAEMON_THREAD_COUNT;
    public final int PEAK_THREAD_COUNT;

    public final long UPTIME_MS;
    public final long START_TIME_MS;
    public final String VM_NAME;

    public final double SYSTEM_LOAD_AVERAGE;
    public final int AVAILABLE_PROCESSORS;
    public final double PROCESS_CPU_LOAD;
    public final double SYSTEM_CPU_LOAD;
    public final long PROCESS_RSS_BYTES;

    // CONSTRUCTORS
    private PerformanceMetrics() {
        this.CAPTURED_AT = ZonedDateTime.now();

        MemoryMXBean memoryMXBean = ManagementFactory.getMemoryMXBean();
        MemoryUsage heapMemoryUsage = memoryMXBean.getHeapMemoryUsage();
        MemoryUsage nonHeapMemoryUsage = memoryMXBean.getNonHeapMemoryUsage();

        this.HEAP_USED_BYTES = heapMemoryUsage.getUsed();
        this.HEAP_COMMITTED_BYTES = heapMemoryUsage.getCommitted();
        this.HEAP_MAX_BYTES = heapMemoryUsage.getMax();
        this.HEAP_USED_PERCENT = this.HEAP_MAX_BYTES > 0 ?
            (double) this.HEAP_USED_BYTES * 100.0 / (double) this.HEAP_MAX_BYTES : 0.0;

        this.NON_HEAP_USED_BYTES = nonHeapMemoryUsage.getUsed();
        this.NON_HEAP_COMMITTED_BYTES = nonHeapMemoryUsage.getCommitted();

        // a single instantaneous snapshot cannot derive an allocation rate —
        // the rate is only available through the perf-metrics registry sample
        this.DIRECT_BUFFER_USED_BYTES = captureDirectBufferUsedBytes();
        this.ALLOCATION_RATE_BYTES_PER_SEC = UNAVAILABLE_RATE;

        List<GarbageCollectorMXBean> garbageCollectorMXBeans = ManagementFactory.getGarbageCollectorMXBeans();
        long gcCollectionCount = 0;
        long gcCollectionTimeMs = 0;

        for (int i = 0; i < garbageCollectorMXBeans.size(); i++) {
            GarbageCollectorMXBean garbageCollectorMXBean = garbageCollectorMXBeans.get(i);
            long collectionCount = garbageCollectorMXBean.getCollectionCount();
            long collectionTime = garbageCollectorMXBean.getCollectionTime();

            if (collectionCount > 0)
                gcCollectionCount += collectionCount;

            if (collectionTime > 0)
                gcCollectionTimeMs += collectionTime;
        }

        this.GC_COLLECTION_COUNT = gcCollectionCount;
        this.GC_COLLECTION_TIME_MS = gcCollectionTimeMs;

        ThreadMXBean threadMXBean = ManagementFactory.getThreadMXBean();
        this.THREAD_COUNT = threadMXBean.getThreadCount();
        this.DAEMON_THREAD_COUNT = threadMXBean.getDaemonThreadCount();
        this.PEAK_THREAD_COUNT = threadMXBean.getPeakThreadCount();

        RuntimeMXBean runtimeMXBean = ManagementFactory.getRuntimeMXBean();
        this.UPTIME_MS = runtimeMXBean.getUptime();
        this.START_TIME_MS = runtimeMXBean.getStartTime();
        this.VM_NAME = runtimeMXBean.getVmName();

        OperatingSystemMXBean operatingSystemMXBean = ManagementFactory.getOperatingSystemMXBean();
        this.SYSTEM_LOAD_AVERAGE = operatingSystemMXBean.getSystemLoadAverage();
        this.AVAILABLE_PROCESSORS = operatingSystemMXBean.getAvailableProcessors();

        double processCpuLoad = -1.0;
        double systemCpuLoad = -1.0;

        if (operatingSystemMXBean instanceof com.sun.management.OperatingSystemMXBean) {
            com.sun.management.OperatingSystemMXBean sunOperatingSystemMXBean =
                (com.sun.management.OperatingSystemMXBean) operatingSystemMXBean;
            processCpuLoad = sanitizeCpuLoad(sunOperatingSystemMXBean.getProcessCpuLoad());
            systemCpuLoad = sanitizeCpuLoad(sunOperatingSystemMXBean.getCpuLoad());
        }

        this.PROCESS_CPU_LOAD = processCpuLoad;
        this.SYSTEM_CPU_LOAD = systemCpuLoad;
        this.PROCESS_RSS_BYTES = captureProcessRssBytes(operatingSystemMXBean);
    }

    // PERF-09 — maps the headless PerfMetricsRegistryModule sample onto the
    // footer/stats value type so the display reads the registry instead of
    // capturing MXBeans itself; a null embedded MemorySample degrades the
    // memory field group to the "n/a" rendering path (HEAP_MAX_BYTES = 0)
    private PerformanceMetrics(
        PerfSample perfSample
    ) {
        long capturedAtEpochMillis = perfSample.getCapturedAtEpochMilli();

        this.CAPTURED_AT = ZonedDateTime.ofInstant(
            Instant.ofEpochMilli(capturedAtEpochMillis), ZoneId.systemDefault()
        );

        MemorySample memorySample = perfSample.getMemorySample();

        if (memorySample == null) {
            this.HEAP_USED_BYTES = 0L;
            this.HEAP_COMMITTED_BYTES = 0L;
            this.HEAP_MAX_BYTES = 0L;
            this.HEAP_USED_PERCENT = 0.0;

            this.NON_HEAP_USED_BYTES = 0L;
            this.NON_HEAP_COMMITTED_BYTES = 0L;

            this.DIRECT_BUFFER_USED_BYTES = UNAVAILABLE_BYTES;
            this.ALLOCATION_RATE_BYTES_PER_SEC = UNAVAILABLE_RATE;
        }
        else {
            this.HEAP_USED_BYTES = memorySample.getHeapUsedBytes();
            this.HEAP_COMMITTED_BYTES = memorySample.getHeapCommittedBytes();
            this.HEAP_MAX_BYTES = memorySample.getHeapMaxBytes();
            this.HEAP_USED_PERCENT = memorySample.getHeapUsedPercent();

            this.NON_HEAP_USED_BYTES = memorySample.getNonHeapUsedBytes();
            this.NON_HEAP_COMMITTED_BYTES = memorySample.getNonHeapCommittedBytes();

            this.DIRECT_BUFFER_USED_BYTES = memorySample.getDirectBufferUsedBytes();
            this.ALLOCATION_RATE_BYTES_PER_SEC = memorySample.getAllocationRateBytesPerSec();
        }

        this.GC_COLLECTION_COUNT = perfSample.getGcCollectionCount();
        this.GC_COLLECTION_TIME_MS = perfSample.getGcCollectionTimeMillis();

        this.THREAD_COUNT = perfSample.getThreadCount();
        this.DAEMON_THREAD_COUNT = perfSample.getDaemonThreadCount();
        this.PEAK_THREAD_COUNT = perfSample.getPeakThreadCount();

        this.UPTIME_MS = perfSample.getUptimeMillis();

        // the sample carries uptime, not the JVM start timestamp — derive it
        long uptimeMillis = perfSample.getUptimeMillis();
        this.START_TIME_MS = uptimeMillis >= 0L ?
            Math.max(0L, capturedAtEpochMillis - uptimeMillis) : capturedAtEpochMillis;

        this.VM_NAME = perfSample.getVmName();

        this.SYSTEM_LOAD_AVERAGE = perfSample.getSystemLoadAverage();
        this.AVAILABLE_PROCESSORS = perfSample.getAvailableProcessors();
        this.PROCESS_CPU_LOAD = perfSample.getProcessCpuLoad();
        this.SYSTEM_CPU_LOAD = perfSample.getSystemCpuLoad();
        this.PROCESS_RSS_BYTES = perfSample.getProcessRssBytes();
    }

    // IMPL
    public static PerformanceMetrics capture() {
        return new PerformanceMetrics();
    }

    // PERF-09 — builds the display snapshot from the latest headless
    // registry sample; callers fall back to capture() when the registry is
    // absent, inactive or has not produced a sample yet
    public static PerformanceMetrics fromPerfSample(
        PerfSample perfSample
    ) {
        if (perfSample == null)
            return capture();

        return new PerformanceMetrics(perfSample);
    }

    // TOOLS
    // sums memoryUsed across every registered BufferPoolMXBean (direct and
    // mapped); -1 when the JVM exposes no buffer pools or the read fails
    private static long captureDirectBufferUsedBytes() {
        try {
            List<BufferPoolMXBean> bufferPoolMXBeans =
                ManagementFactory.getPlatformMXBeans(BufferPoolMXBean.class);

            if (bufferPoolMXBeans == null || bufferPoolMXBeans.isEmpty())
                return UNAVAILABLE_BYTES;

            long directBufferUsedBytes = 0L;

            for (int i = 0; i < bufferPoolMXBeans.size(); i++) {
                BufferPoolMXBean bufferPoolMXBean = bufferPoolMXBeans.get(i);

                if (bufferPoolMXBean != null)
                    directBufferUsedBytes += bufferPoolMXBean.getMemoryUsed();
            }

            return directBufferUsedBytes;
        }
        catch (Exception e) {
            return UNAVAILABLE_BYTES;
        }
    }

    // process RSS proxy — com.sun.management.OperatingSystemMXBean exposes
    // the committed virtual memory size, the closest portable reading to
    // process RSS; a plain java.lang.management bean on a non-HotSpot JVM
    // degrades the field to -1
    private static long captureProcessRssBytes(
        OperatingSystemMXBean operatingSystemMXBean
    ) {
        try {
            if (!(operatingSystemMXBean instanceof com.sun.management.OperatingSystemMXBean))
                return UNAVAILABLE_BYTES;

            return ((com.sun.management.OperatingSystemMXBean) operatingSystemMXBean).getCommittedVirtualMemorySize();
        }
        catch (Exception e) {
            return UNAVAILABLE_BYTES;
        }
    }

    private static double sanitizeCpuLoad(
        double cpuLoad
    ) {
        if (cpuLoad < 0.0 || Double.isNaN(cpuLoad))
            return -1.0;

        return cpuLoad;
    }
}
