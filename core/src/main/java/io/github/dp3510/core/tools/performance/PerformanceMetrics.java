package io.github.dp3510.core.tools.performance;
// java
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.lang.management.MemoryUsage;
import java.lang.management.OperatingSystemMXBean;
import java.lang.management.RuntimeMXBean;
import java.lang.management.ThreadMXBean;
import java.time.ZonedDateTime;
import java.util.List;
// mvn
// own

public final class PerformanceMetrics {

    // VARIABLES
    public final ZonedDateTime CAPTURED_AT;

    public final long HEAP_USED_BYTES;
    public final long HEAP_COMMITTED_BYTES;
    public final long HEAP_MAX_BYTES;
    public final double HEAP_USED_PERCENT;

    public final long NON_HEAP_USED_BYTES;
    public final long NON_HEAP_COMMITTED_BYTES;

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
    }

    // IMPL
    public static PerformanceMetrics capture() {
        return new PerformanceMetrics();
    }

    // TOOLS
    private static double sanitizeCpuLoad(
        double cpuLoad
    ) {
        if (cpuLoad < 0.0 || Double.isNaN(cpuLoad))
            return -1.0;

        return cpuLoad;
    }
}
