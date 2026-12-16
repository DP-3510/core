package io.github.dp3510.core.tools.performance;
// java
import java.util.ArrayList;
import java.util.List;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// core
// sdk
// own
import io.github.dp3510.core.modules.perf.models.BufferPoolSample;
import io.github.dp3510.core.modules.perf.models.MemoryPoolSample;
import io.github.dp3510.core.modules.perf.models.MemorySample;
import io.github.dp3510.core.modules.perf.models.MemoryPressureState;
import io.github.dp3510.core.modules.perf.models.PerfSample;

public class PerformanceMetricsTest {

    private static final long ONE_MEGABYTE = 1048576L;

    @Test
    public void testCaptureReturnsFullyPopulatedSnapshot() {
        PerformanceMetrics metrics = PerformanceMetrics.capture();

        assertNotNull(metrics);
        assertNotNull(metrics.CAPTURED_AT);

        assertTrue(metrics.HEAP_USED_BYTES > 0);
        assertTrue(metrics.HEAP_COMMITTED_BYTES > 0);
        assertTrue(metrics.HEAP_MAX_BYTES > 0);
        // HEAP_USED_PERCENT is a percent value in the range [0, 100]
        assertTrue(metrics.HEAP_USED_PERCENT >= 0.0 && metrics.HEAP_USED_PERCENT <= 100.0);

        assertTrue(metrics.NON_HEAP_USED_BYTES >= 0);
        assertTrue(metrics.NON_HEAP_COMMITTED_BYTES >= 0);

        // a single capture cannot derive an allocation rate; direct-buffer
        // usage is -1 only when the JVM exposes no buffer pools
        assertEquals(-1.0, metrics.ALLOCATION_RATE_BYTES_PER_SEC);
        assertTrue(metrics.DIRECT_BUFFER_USED_BYTES >= -1L);

        assertTrue(metrics.GC_COLLECTION_COUNT >= 0);
        assertTrue(metrics.GC_COLLECTION_TIME_MS >= 0);

        assertTrue(metrics.THREAD_COUNT >= 1);
        assertTrue(metrics.DAEMON_THREAD_COUNT >= 0);
        assertTrue(metrics.PEAK_THREAD_COUNT >= metrics.THREAD_COUNT);

        assertTrue(metrics.UPTIME_MS > 0);
        assertTrue(metrics.START_TIME_MS > 0);
        assertNotNull(metrics.VM_NAME);
        assertFalse(metrics.VM_NAME.trim().isEmpty());

        assertTrue(metrics.AVAILABLE_PROCESSORS >= 1);
        assertCpuLoadWithinRange(metrics.PROCESS_CPU_LOAD);
        assertCpuLoadWithinRange(metrics.SYSTEM_CPU_LOAD);

        // process RSS is -1 only on JVMs without the com.sun.management
        // OS bean; the HotSpot CI/dev JVM always reports a positive size
        assertTrue(metrics.PROCESS_RSS_BYTES > 0L);
    }

    @Test
    public void testCaptureReturnsIndependentFreshSnapshots() {
        PerformanceMetrics firstMetrics = PerformanceMetrics.capture();
        PerformanceMetrics secondMetrics = PerformanceMetrics.capture();

        assertNotSame(firstMetrics, secondMetrics);
        assertTrue(secondMetrics.UPTIME_MS >= firstMetrics.UPTIME_MS);
        assertFalse(secondMetrics.CAPTURED_AT.isBefore(firstMetrics.CAPTURED_AT));
    }

    @Test
    public void testFromPerfSampleMapsRegistrySampleFields() {
        List<BufferPoolSample> bufferPools = new ArrayList<>();
        bufferPools.add(new BufferPoolSample("direct", 2L, 3L * ONE_MEGABYTE, 2L * ONE_MEGABYTE));

        List<MemoryPoolSample> memoryPools = new ArrayList<>();
        memoryPools.add(new MemoryPoolSample("G1 Eden Space", "HEAP", 400L * ONE_MEGABYTE, 500L * ONE_MEGABYTE, 800L * ONE_MEGABYTE));

        MemorySample memorySample = new MemorySample(
            90000L,
            500L * ONE_MEGABYTE,
            600L * ONE_MEGABYTE,
            1000L * ONE_MEGABYTE,
            50.0,
            10L * ONE_MEGABYTE,
            20L * ONE_MEGABYTE,
            2L,
            3L * ONE_MEGABYTE,
            2L * ONE_MEGABYTE,
            4096L * ONE_MEGABYTE,
            5.5 * ONE_MEGABYTE,
            bufferPools,
            memoryPools
        );

        PerfSample perfSample = new PerfSample(
            100000L,
            memorySample,
            7L, 70L, 2L, 20L, 1.5, 30L, 4L,
            11, 5, 9,
            60000L, "RegistryVM", 1.5, 8, 0.42, 0.77, 4321L,
            MemoryPressureState.WARNING, 3
        );

        PerformanceMetrics metrics = PerformanceMetrics.fromPerfSample(perfSample);

        assertNotNull(metrics.CAPTURED_AT);
        assertEquals(500L * ONE_MEGABYTE, metrics.HEAP_USED_BYTES);
        assertEquals(600L * ONE_MEGABYTE, metrics.HEAP_COMMITTED_BYTES);
        assertEquals(1000L * ONE_MEGABYTE, metrics.HEAP_MAX_BYTES);
        assertEquals(50.0, metrics.HEAP_USED_PERCENT);
        assertEquals(10L * ONE_MEGABYTE, metrics.NON_HEAP_USED_BYTES);
        assertEquals(20L * ONE_MEGABYTE, metrics.NON_HEAP_COMMITTED_BYTES);
        assertEquals(2L * ONE_MEGABYTE, metrics.DIRECT_BUFFER_USED_BYTES);
        assertEquals(5.5 * ONE_MEGABYTE, metrics.ALLOCATION_RATE_BYTES_PER_SEC);
        assertEquals(7L, metrics.GC_COLLECTION_COUNT);
        assertEquals(70L, metrics.GC_COLLECTION_TIME_MS);
        assertEquals(11, metrics.THREAD_COUNT);
        assertEquals(5, metrics.DAEMON_THREAD_COUNT);
        assertEquals(9, metrics.PEAK_THREAD_COUNT);
        assertEquals(60000L, metrics.UPTIME_MS);
        // START_TIME_MS is derived: capturedAt - uptime
        assertEquals(40000L, metrics.START_TIME_MS);
        assertEquals("RegistryVM", metrics.VM_NAME);
        assertEquals(1.5, metrics.SYSTEM_LOAD_AVERAGE);
        assertEquals(8, metrics.AVAILABLE_PROCESSORS);
        assertEquals(0.42, metrics.PROCESS_CPU_LOAD);
        assertEquals(0.77, metrics.SYSTEM_CPU_LOAD);
        assertEquals(4321L, metrics.PROCESS_RSS_BYTES);
    }

    @Test
    public void testFromPerfSampleDegradesMemoryGroupWhenSampleMissing() {
        PerfSample perfSample = new PerfSample(
            100000L,
            null,
            -1L, -1L, -1L, -1L, -1.0, -1L, 0L,
            3, 1, 4,
            1000L, "BareVM", -1.0, 4, -1.0, -1.0, -1L,
            null, -1
        );

        PerformanceMetrics metrics = PerformanceMetrics.fromPerfSample(perfSample);

        // HEAP_MAX_BYTES = 0 drives the builder's "n/a" rendering path
        assertEquals(0L, metrics.HEAP_MAX_BYTES);
        assertEquals(0L, metrics.HEAP_USED_BYTES);
        assertEquals(-1L, metrics.DIRECT_BUFFER_USED_BYTES);
        assertEquals(-1.0, metrics.ALLOCATION_RATE_BYTES_PER_SEC);
        assertEquals(-1L, metrics.GC_COLLECTION_COUNT);
        assertEquals("BareVM", metrics.VM_NAME);
        assertEquals(-1L, metrics.PROCESS_RSS_BYTES);
    }

    @Test
    public void testFromPerfSampleWithNullFallsBackToCapture() {
        PerformanceMetrics metrics = PerformanceMetrics.fromPerfSample(null);

        assertNotNull(metrics);
        assertTrue(metrics.HEAP_USED_BYTES > 0);
        assertEquals(-1.0, metrics.ALLOCATION_RATE_BYTES_PER_SEC);
    }

    // TOOLS
    private void assertCpuLoadWithinRange(
        double cpuLoad
    ) {
        // -1.0 marks an unavailable load reading on this platform
        if (cpuLoad == -1.0)
            return;

        assertTrue(cpuLoad >= 0.0 && cpuLoad <= 1.0);
    }
}
