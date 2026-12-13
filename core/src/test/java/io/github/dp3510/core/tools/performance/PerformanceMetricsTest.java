package io.github.dp3510.core.tools.performance;
// java
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// core
// sdk
// own

public class PerformanceMetricsTest {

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
    }

    @Test
    public void testCaptureReturnsIndependentFreshSnapshots() {
        PerformanceMetrics firstMetrics = PerformanceMetrics.capture();
        PerformanceMetrics secondMetrics = PerformanceMetrics.capture();

        assertNotSame(firstMetrics, secondMetrics);
        assertTrue(secondMetrics.UPTIME_MS >= firstMetrics.UPTIME_MS);
        assertFalse(secondMetrics.CAPTURED_AT.isBefore(firstMetrics.CAPTURED_AT));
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
