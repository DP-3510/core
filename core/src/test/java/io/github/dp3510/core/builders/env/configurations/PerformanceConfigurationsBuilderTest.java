package io.github.dp3510.core.builders.env.configurations;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.configs.PerformanceConfigurations;
import io.github.dp3510.core.tools.Environment;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import java.util.HashMap;
import org.junit.jupiter.api.Test;

public class PerformanceConfigurationsBuilderTest {

    @Test
    public void testPerformanceConfigurationsUseDefaults() {

        ProcessingResult<PerformanceConfigurations> result = PerformanceConfigurationsBuilder.processing(Environment.of(new HashMap<String, String>()));

        assertTrue(result.getSuccess());
        assertTrue(result.getData().PERF_STATS_LOG_ENABLED);
        assertEquals(60000L, result.getData().PERF_STATS_LOG_INTERVAL_MS);
        assertTrue(result.getData().ARE_SET);
    }

    @Test
    public void testPerformanceConfigurationsUseExplicitValues() {
        HashMap<String, String> values = new HashMap<>();
        values.put("PERF_STATS_LOG_ENABLED", "false");
        values.put("PERF_STATS_LOG_INTERVAL_MS", "5000");

        ProcessingResult<PerformanceConfigurations> result = PerformanceConfigurationsBuilder.processing(Environment.of(values));

        assertTrue(result.getSuccess());
        assertFalse(result.getData().PERF_STATS_LOG_ENABLED);
        assertEquals(5000L, result.getData().PERF_STATS_LOG_INTERVAL_MS);
    }

    @Test
    public void testZeroIntervalFailsWhenEnabled() {
        HashMap<String, String> values = new HashMap<>();
        values.put("PERF_STATS_LOG_INTERVAL_MS", "0");

        ProcessingResult<PerformanceConfigurations> result = PerformanceConfigurationsBuilder.processing(Environment.of(values));

        assertFalse(result.getSuccess());
    }

    @Test
    public void testNegativeIntervalFailsWhenEnabled() {
        HashMap<String, String> values = new HashMap<>();
        values.put("PERF_STATS_LOG_INTERVAL_MS", "-1000");

        ProcessingResult<PerformanceConfigurations> result = PerformanceConfigurationsBuilder.processing(Environment.of(values));

        assertFalse(result.getSuccess());
    }

    @Test
    public void testNonPositiveIntervalAcceptedWhenDisabled() {
        HashMap<String, String> values = new HashMap<>();
        values.put("PERF_STATS_LOG_ENABLED", "false");
        values.put("PERF_STATS_LOG_INTERVAL_MS", "0");

        ProcessingResult<PerformanceConfigurations> result = PerformanceConfigurationsBuilder.processing(Environment.of(values));

        assertTrue(result.getSuccess());
        assertFalse(result.getData().PERF_STATS_LOG_ENABLED);
        assertEquals(0L, result.getData().PERF_STATS_LOG_INTERVAL_MS);
    }

    @Test
    public void testUnparsableIntervalFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("PERF_STATS_LOG_INTERVAL_MS", "abc");

        ProcessingResult<PerformanceConfigurations> result = PerformanceConfigurationsBuilder.processing(Environment.of(values));

        assertFalse(result.getSuccess());
    }

    @Test
    public void testNoArgConstructorExposesSafeDefaults() {

        PerformanceConfigurations configurations = new PerformanceConfigurations();

        assertFalse(configurations.ARE_SET);
        assertTrue(configurations.PERF_STATS_LOG_ENABLED);
        assertEquals(60000L, configurations.PERF_STATS_LOG_INTERVAL_MS);
    }
}
