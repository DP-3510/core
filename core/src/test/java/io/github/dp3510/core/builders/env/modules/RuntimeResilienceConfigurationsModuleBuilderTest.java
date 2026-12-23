package io.github.dp3510.core.builders.env.modules;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.modules.RuntimeResilienceConfigurationsModule;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import java.util.HashMap;
import org.junit.jupiter.api.Test;

// lifecycle-hardening c-01 — RuntimeResilienceConfigurationsModuleBuilder:
// defaults, explicit overrides (incl. parseBytes suffix + boolean),
// and all-or-nothing rejection of invalid values
public class RuntimeResilienceConfigurationsModuleBuilderTest {

    @Test
    public void testRuntimeResilienceConfigurationsUsesDefaults() {
        ProcessingResult<RuntimeResilienceConfigurationsModule> result =
            new RuntimeResilienceConfigurationsModuleBuilder(EnvironmentModule.of(new HashMap<String, String>())).build();

        assertTrue(result.getSuccess());
        assertTrue(result.getData().ARE_SET);
        assertEquals(70, result.getData().RUNTIME_RESILIENCE_RECOVERY_HEAP_THRESHOLD_PERCENT);
        assertEquals(3, result.getData().RUNTIME_RESILIENCE_RECOVERY_PROBE_COUNT);
        assertEquals(30000L, result.getData().RUNTIME_RESILIENCE_RECOVERY_PROBE_INTERVAL_MS);
        assertEquals(85, result.getData().RUNTIME_RESILIENCE_PRESSURE_HEAP_PERCENT);
        assertEquals(4194304L, result.getData().RUNTIME_RESILIENCE_OOM_MEMORY_RESERVE_BYTES);
        assertEquals(0L, result.getData().RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS);
        assertEquals(250L, result.getData().RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS);
        assertEquals(60000L, result.getData().RUNTIME_RESILIENCE_LOG_SATURATION_REPORT_INTERVAL_MS);
        assertTrue(result.getData().RUNTIME_RESILIENCE_SECRET_REDACTION_ENABLED);
        assertEquals(1024, result.getData().RUNTIME_RESILIENCE_TERMINAL_SECRET_INPUT_MAX_LENGTH);
    }

    @Test
    public void testRuntimeResilienceConfigurationsUsesExplicitValues() {
        HashMap<String, String> values = new HashMap<>();
        values.put("RUNTIME_RESILIENCE_RECOVERY_HEAP_THRESHOLD_PERCENT", "60");
        values.put("RUNTIME_RESILIENCE_RECOVERY_PROBE_COUNT", "5");
        values.put("RUNTIME_RESILIENCE_RECOVERY_PROBE_INTERVAL_MS", "5000");
        values.put("RUNTIME_RESILIENCE_PRESSURE_HEAP_PERCENT", "90");
        values.put("RUNTIME_RESILIENCE_OOM_MEMORY_RESERVE_BYTES", "8MB");
        values.put("RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS", "250");
        values.put("RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS", "0");
        values.put("RUNTIME_RESILIENCE_LOG_SATURATION_REPORT_INTERVAL_MS", "30000");
        values.put("RUNTIME_RESILIENCE_SECRET_REDACTION_ENABLED", "false");
        values.put("RUNTIME_RESILIENCE_TERMINAL_SECRET_INPUT_MAX_LENGTH", "2048");

        ProcessingResult<RuntimeResilienceConfigurationsModule> result =
            new RuntimeResilienceConfigurationsModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertEquals(60, result.getData().RUNTIME_RESILIENCE_RECOVERY_HEAP_THRESHOLD_PERCENT);
        assertEquals(5, result.getData().RUNTIME_RESILIENCE_RECOVERY_PROBE_COUNT);
        assertEquals(5000L, result.getData().RUNTIME_RESILIENCE_RECOVERY_PROBE_INTERVAL_MS);
        assertEquals(90, result.getData().RUNTIME_RESILIENCE_PRESSURE_HEAP_PERCENT);
        assertEquals(8000000L, result.getData().RUNTIME_RESILIENCE_OOM_MEMORY_RESERVE_BYTES);
        assertEquals(250L, result.getData().RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS);
        assertEquals(0L, result.getData().RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS);
        assertEquals(30000L, result.getData().RUNTIME_RESILIENCE_LOG_SATURATION_REPORT_INTERVAL_MS);
        assertFalse(result.getData().RUNTIME_RESILIENCE_SECRET_REDACTION_ENABLED);
        assertEquals(2048, result.getData().RUNTIME_RESILIENCE_TERMINAL_SECRET_INPUT_MAX_LENGTH);
    }

    @Test
    public void testInvalidValuesAreRejectedAllOrNothing() {
        String[][] invalidCases = {
            {"RUNTIME_RESILIENCE_RECOVERY_HEAP_THRESHOLD_PERCENT", "0"},
            {"RUNTIME_RESILIENCE_RECOVERY_HEAP_THRESHOLD_PERCENT", "100"},
            {"RUNTIME_RESILIENCE_RECOVERY_PROBE_COUNT", "0"},
            {"RUNTIME_RESILIENCE_RECOVERY_PROBE_INTERVAL_MS", "999"},
            {"RUNTIME_RESILIENCE_PRESSURE_HEAP_PERCENT", "0"},
            {"RUNTIME_RESILIENCE_PRESSURE_HEAP_PERCENT", "101"},
            {"RUNTIME_RESILIENCE_OOM_MEMORY_RESERVE_BYTES", "-1"},
            {"RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS", "-5"},
            {"RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS", "-1"},
            {"RUNTIME_RESILIENCE_LOG_SATURATION_REPORT_INTERVAL_MS", "0"},
            {"RUNTIME_RESILIENCE_TERMINAL_SECRET_INPUT_MAX_LENGTH", "0"},
            {"RUNTIME_RESILIENCE_SECRET_REDACTION_ENABLED", "not-a-boolean"},
        };

        for (String[] invalidCase : invalidCases) {
            HashMap<String, String> values = new HashMap<>();
            values.put(invalidCase[0], invalidCase[1]);

            ProcessingResult<RuntimeResilienceConfigurationsModule> result =
                new RuntimeResilienceConfigurationsModuleBuilder(EnvironmentModule.of(values)).build();

            assertFalse(result.getSuccess(),
                "invalid value [" + invalidCase[1] + "] for [" + invalidCase[0] + "] must fail the build");
        }
    }

    @Test
    public void testUnparsableValuesAreRejected() {
        HashMap<String, String> values = new HashMap<>();
        values.put("RUNTIME_RESILIENCE_RECOVERY_PROBE_COUNT", "not-a-number");

        ProcessingResult<RuntimeResilienceConfigurationsModule> result =
            new RuntimeResilienceConfigurationsModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testDefaultPresetBuilds() {
        ProcessingResult<RuntimeResilienceConfigurationsModule> result =
            new RuntimeResilienceConfigurationsModuleBuilder(EnvironmentModule.of(new HashMap<String, String>()))
                .buildDefaultPreset();

        assertTrue(result.getSuccess());
        assertEquals(70, result.getData().RUNTIME_RESILIENCE_RECOVERY_HEAP_THRESHOLD_PERCENT);
    }
}
