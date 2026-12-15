package io.github.dp3510.core.builders.env.modules;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.modules.PerformanceModule;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import java.util.HashMap;
import org.junit.jupiter.api.Test;

public class PerformanceModuleBuilderTest {

    @Test
    public void testPerformanceModuleUsesDefaults() {

        ProcessingResult<PerformanceModule> result = new PerformanceModuleBuilder(EnvironmentModule.of(new HashMap<String, String>())).build();

        assertTrue(result.getSuccess());
        assertTrue(result.getData().PERF_STATS_LOG_ENABLED);
        assertEquals(60000L, result.getData().PERF_STATS_LOG_INTERVAL_MS);
        assertTrue(result.getData().ARE_SET);
    }

    @Test
    public void testPerformanceModuleUsesExplicitValues() {
        HashMap<String, String> values = new HashMap<>();
        values.put("PERFORMANCE_MODULE_STATS_LOG_ENABLED", "false");
        values.put("PERFORMANCE_MODULE_STATS_LOG_INTERVAL_MS", "5000");

        ProcessingResult<PerformanceModule> result = new PerformanceModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertFalse(result.getData().PERF_STATS_LOG_ENABLED);
        assertEquals(5000L, result.getData().PERF_STATS_LOG_INTERVAL_MS);
    }

    @Test
    public void testZeroIntervalFailsWhenEnabled() {
        HashMap<String, String> values = new HashMap<>();
        values.put("PERFORMANCE_MODULE_STATS_LOG_INTERVAL_MS", "0");

        ProcessingResult<PerformanceModule> result = new PerformanceModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testNegativeIntervalFailsWhenEnabled() {
        HashMap<String, String> values = new HashMap<>();
        values.put("PERFORMANCE_MODULE_STATS_LOG_INTERVAL_MS", "-1000");

        ProcessingResult<PerformanceModule> result = new PerformanceModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testNonPositiveIntervalAcceptedWhenDisabled() {
        HashMap<String, String> values = new HashMap<>();
        values.put("PERFORMANCE_MODULE_STATS_LOG_ENABLED", "false");
        values.put("PERFORMANCE_MODULE_STATS_LOG_INTERVAL_MS", "0");

        ProcessingResult<PerformanceModule> result = new PerformanceModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertFalse(result.getData().PERF_STATS_LOG_ENABLED);
        assertEquals(0L, result.getData().PERF_STATS_LOG_INTERVAL_MS);
    }

    @Test
    public void testUnparsableIntervalFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("PERFORMANCE_MODULE_STATS_LOG_INTERVAL_MS", "abc");

        ProcessingResult<PerformanceModule> result = new PerformanceModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testNoArgConstructorExposesSafeDefaults() {

        PerformanceModule module = new PerformanceModule();

        assertFalse(module.ARE_SET);
        assertTrue(module.PERF_STATS_LOG_ENABLED);
        assertEquals(60000L, module.PERF_STATS_LOG_INTERVAL_MS);
    }
}
