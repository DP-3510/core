package io.github.dp3510.core.builders.env.modules;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.modules.PerformanceTuningModule;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import java.util.HashMap;
import org.junit.jupiter.api.Test;

public class PerformanceTuningModuleBuilderTest {

    @Test
    public void testPerformanceTuningModuleUsesDefaults() {

        ProcessingResult<PerformanceTuningModule> result = new PerformanceTuningModuleBuilder(EnvironmentModule.of(new HashMap<String, String>())).build();

        assertTrue(result.getSuccess());
        assertTrue(result.getData().ARE_SET);

        assertEquals(0, result.getData().PERF_MAX_REAL_CORES);
        assertEquals(0, result.getData().PERF_RESERVED_CORES);
        assertEquals(0, result.getData().PERF_MAX_WORKER_THREADS);
        assertEquals(0, result.getData().PERF_DEFAULT_WORKER_PRIORITY);

        assertEquals(75, result.getData().PERF_HEAP_WARNING_PERCENT);
        assertEquals(90, result.getData().PERF_HEAP_CRITICAL_PERCENT);
        assertEquals(0, result.getData().PERF_NON_HEAP_WARNING_BYTES);
        assertEquals(0, result.getData().PERF_DIRECT_MEMORY_WARNING_BYTES);
        assertEquals(5000, result.getData().PERF_MEMORY_PRESSURE_CHECK_INTERVAL_MS);
        assertEquals(0, result.getData().PERF_ALLOCATION_RATE_WARNING_BYTES_PER_SEC);

        assertFalse(result.getData().PERF_CLEANUP_AFTER_BATCH);
        assertFalse(result.getData().PERF_CLEANUP_AFTER_TASK);
        assertFalse(result.getData().PERF_CLEANUP_AFTER_CYCLE);
        assertEquals(80, result.getData().PERF_CLEANUP_HEAP_PERCENT_THRESHOLD);
        assertFalse(result.getData().PERF_EXPLICIT_GC_ENABLED);
        assertTrue(result.getData().PERF_TEMP_RESOURCE_SWEEP_ENABLED);

        assertTrue(result.getData().PERF_GC_MONITOR_ENABLED);
        assertTrue(result.getData().PERF_GC_NOTIFICATION_ENABLED);
        assertFalse(result.getData().PERF_GC_AUTO_REQUEST_ENABLED);
        assertEquals(85, result.getData().PERF_GC_AUTO_REQUEST_HEAP_PERCENT);
        assertEquals(60000, result.getData().PERF_GC_REQUEST_COOLDOWN_MS);
        assertEquals(3, result.getData().PERF_GC_REQUEST_MAX_PER_WINDOW);
        assertEquals(0, result.getData().PERF_GC_PAUSE_WARNING_MS);

        assertFalse(result.getData().PERF_ADAPTIVE_ENABLED);
        assertEquals(10000, result.getData().PERF_ADAPTIVE_CHECK_INTERVAL_MS);
        assertEquals(85, result.getData().PERF_ADAPTIVE_HEAP_HIGH_PERCENT);
        assertEquals(60, result.getData().PERF_ADAPTIVE_HEAP_LOW_PERCENT);
        assertEquals(25, result.getData().PERF_ADAPTIVE_MAX_STEP_PERCENT);
        assertEquals(30000, result.getData().PERF_ADAPTIVE_COOLDOWN_MS);
        assertEquals(3, result.getData().PERF_ADAPTIVE_STABILIZATION_SAMPLES);
        assertEquals(30000L, result.getData().PERF_ADAPTIVE_MAX_SCHEDULING_DELAY_MILLIS);

        assertEquals(1000, result.getData().PERF_MONITOR_INTERVAL_MS);
        assertEquals(300, result.getData().PERF_METRICS_HISTORY_WINDOW);
        assertTrue(result.getData().PERF_WORKLOAD_METRICS_ENABLED);
        assertFalse(result.getData().PERF_WORKLOAD_METRICS_FILE_LOG_ENABLED);
        assertEquals(60000, result.getData().PERF_WORKLOAD_METRICS_FILE_LOG_INTERVAL_MS);
    }

    @Test
    public void testPerformanceTuningModuleUsesExplicitValues() {
        HashMap<String, String> values = new HashMap<>();
        values.put("PERF_MAX_REAL_CORES", "8");
        values.put("PERF_RESERVED_CORES", "2");
        values.put("PERF_MAX_WORKER_THREADS", "16");
        values.put("PERF_DEFAULT_WORKER_PRIORITY", "5");
        values.put("PERF_HEAP_WARNING_PERCENT", "70");
        values.put("PERF_HEAP_CRITICAL_PERCENT", "95");
        values.put("PERF_CLEANUP_AFTER_BATCH", "true");
        values.put("PERF_EXPLICIT_GC_ENABLED", "true");
        values.put("PERF_ADAPTIVE_ENABLED", "true");
        values.put("PERF_ADAPTIVE_HEAP_LOW_PERCENT", "50");
        values.put("PERF_ADAPTIVE_HEAP_HIGH_PERCENT", "90");
        values.put("PERF_ADAPTIVE_MAX_SCHEDULING_DELAY_MILLIS", "15000");
        values.put("PERF_WORKLOAD_METRICS_FILE_LOG_ENABLED", "true");
        values.put("PERF_WORKLOAD_METRICS_FILE_LOG_INTERVAL_MS", "30000");

        ProcessingResult<PerformanceTuningModule> result = new PerformanceTuningModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertEquals(8, result.getData().PERF_MAX_REAL_CORES);
        assertEquals(2, result.getData().PERF_RESERVED_CORES);
        assertEquals(16, result.getData().PERF_MAX_WORKER_THREADS);
        assertEquals(5, result.getData().PERF_DEFAULT_WORKER_PRIORITY);
        assertEquals(70, result.getData().PERF_HEAP_WARNING_PERCENT);
        assertEquals(95, result.getData().PERF_HEAP_CRITICAL_PERCENT);
        assertTrue(result.getData().PERF_CLEANUP_AFTER_BATCH);
        assertTrue(result.getData().PERF_EXPLICIT_GC_ENABLED);
        assertTrue(result.getData().PERF_ADAPTIVE_ENABLED);
        assertEquals(50, result.getData().PERF_ADAPTIVE_HEAP_LOW_PERCENT);
        assertEquals(90, result.getData().PERF_ADAPTIVE_HEAP_HIGH_PERCENT);
        assertEquals(15000L, result.getData().PERF_ADAPTIVE_MAX_SCHEDULING_DELAY_MILLIS);
        assertTrue(result.getData().PERF_WORKLOAD_METRICS_FILE_LOG_ENABLED);
        assertEquals(30000, result.getData().PERF_WORKLOAD_METRICS_FILE_LOG_INTERVAL_MS);
    }

    @Test
    public void testHeapWarningNotBelowCriticalFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("PERF_HEAP_WARNING_PERCENT", "90");
        values.put("PERF_HEAP_CRITICAL_PERCENT", "90");

        ProcessingResult<PerformanceTuningModule> result = new PerformanceTuningModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testHeapWarningAboveCriticalFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("PERF_HEAP_WARNING_PERCENT", "95");
        values.put("PERF_HEAP_CRITICAL_PERCENT", "90");

        ProcessingResult<PerformanceTuningModule> result = new PerformanceTuningModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testAdaptiveLowNotBelowHighFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("PERF_ADAPTIVE_HEAP_LOW_PERCENT", "85");
        values.put("PERF_ADAPTIVE_HEAP_HIGH_PERCENT", "85");

        ProcessingResult<PerformanceTuningModule> result = new PerformanceTuningModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    // s6 K2 — the scheduling-delay ceiling must stay >= the 100 ms seed
    @Test
    public void testAdaptiveMaxSchedulingDelayBelowSeedFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("PERF_ADAPTIVE_MAX_SCHEDULING_DELAY_MILLIS", "99");

        ProcessingResult<PerformanceTuningModule> result = new PerformanceTuningModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testZeroAdaptiveMaxSchedulingDelayFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("PERF_ADAPTIVE_MAX_SCHEDULING_DELAY_MILLIS", "0");

        ProcessingResult<PerformanceTuningModule> result = new PerformanceTuningModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testUnparsableAdaptiveMaxSchedulingDelayFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("PERF_ADAPTIVE_MAX_SCHEDULING_DELAY_MILLIS", "abc");

        ProcessingResult<PerformanceTuningModule> result = new PerformanceTuningModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testAdaptiveMaxSchedulingDelayAtSeedBoundaryPasses() {
        HashMap<String, String> values = new HashMap<>();
        values.put("PERF_ADAPTIVE_MAX_SCHEDULING_DELAY_MILLIS", "100");

        ProcessingResult<PerformanceTuningModule> result = new PerformanceTuningModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertEquals(100L, result.getData().PERF_ADAPTIVE_MAX_SCHEDULING_DELAY_MILLIS);
    }

    @Test
    public void testNonPositivePressureCheckIntervalFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("PERF_MEMORY_PRESSURE_CHECK_INTERVAL_MS", "0");

        ProcessingResult<PerformanceTuningModule> result = new PerformanceTuningModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testNonPositiveMonitorIntervalFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("PERF_MONITOR_INTERVAL_MS", "-1");

        ProcessingResult<PerformanceTuningModule> result = new PerformanceTuningModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testNonPositiveAdaptiveIntervalFailsWhenEnabled() {
        HashMap<String, String> values = new HashMap<>();
        values.put("PERF_ADAPTIVE_ENABLED", "true");
        values.put("PERF_ADAPTIVE_CHECK_INTERVAL_MS", "0");

        ProcessingResult<PerformanceTuningModule> result = new PerformanceTuningModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testNonPositiveAdaptiveIntervalAcceptedWhenDisabled() {
        HashMap<String, String> values = new HashMap<>();
        values.put("PERF_ADAPTIVE_ENABLED", "false");
        values.put("PERF_ADAPTIVE_CHECK_INTERVAL_MS", "0");

        ProcessingResult<PerformanceTuningModule> result = new PerformanceTuningModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertEquals(0, result.getData().PERF_ADAPTIVE_CHECK_INTERVAL_MS);
    }

    @Test
    public void testNonPositiveGcCooldownFailsWhenAutoRequestEnabled() {
        HashMap<String, String> values = new HashMap<>();
        values.put("PERF_GC_AUTO_REQUEST_ENABLED", "true");
        values.put("PERF_GC_REQUEST_COOLDOWN_MS", "0");

        ProcessingResult<PerformanceTuningModule> result = new PerformanceTuningModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testNonPositiveWorkloadFileLogIntervalFailsWhenEnabled() {
        HashMap<String, String> values = new HashMap<>();
        values.put("PERF_WORKLOAD_METRICS_FILE_LOG_ENABLED", "true");
        values.put("PERF_WORKLOAD_METRICS_FILE_LOG_INTERVAL_MS", "0");

        ProcessingResult<PerformanceTuningModule> result = new PerformanceTuningModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    // byte-size env values accept human-friendly KB/MB/GB decimal suffixes
    @Test
    public void testPerformanceTuningModuleParsesByteSizeSuffixes() {
        HashMap<String, String> values = new HashMap<>();
        values.put("PERF_NON_HEAP_WARNING_BYTES", "64MB");
        values.put("PERF_DIRECT_MEMORY_WARNING_BYTES", "128 mb");
        values.put("PERF_ALLOCATION_RATE_WARNING_BYTES_PER_SEC", "10MB");

        ProcessingResult<PerformanceTuningModule> result = new PerformanceTuningModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertEquals(64000000L, result.getData().PERF_NON_HEAP_WARNING_BYTES);
        assertEquals(128000000L, result.getData().PERF_DIRECT_MEMORY_WARNING_BYTES);
        assertEquals(10000000L, result.getData().PERF_ALLOCATION_RATE_WARNING_BYTES_PER_SEC);
    }

    @Test
    public void testPerformanceTuningModuleRejectsInvalidByteSize() {
        HashMap<String, String> values = new HashMap<>();
        values.put("PERF_NON_HEAP_WARNING_BYTES", "64XB");

        ProcessingResult<PerformanceTuningModule> result = new PerformanceTuningModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testUnparsableValueFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("PERF_MAX_REAL_CORES", "abc");

        ProcessingResult<PerformanceTuningModule> result = new PerformanceTuningModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testNoArgConstructorExposesSafeDefaults() {

        PerformanceTuningModule module = new PerformanceTuningModule();

        assertFalse(module.ARE_SET);
        assertEquals(0, module.PERF_MAX_REAL_CORES);
        assertEquals(75, module.PERF_HEAP_WARNING_PERCENT);
        assertEquals(90, module.PERF_HEAP_CRITICAL_PERCENT);
        assertEquals(1000, module.PERF_MONITOR_INTERVAL_MS);
    }
}
