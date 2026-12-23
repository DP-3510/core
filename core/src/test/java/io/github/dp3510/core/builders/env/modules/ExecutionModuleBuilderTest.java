package io.github.dp3510.core.builders.env.modules;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.execution.models.ExecutionFailurePolicy;
import io.github.dp3510.core.modules.ExecutionModule;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import java.util.HashMap;
import org.junit.jupiter.api.Test;

public class ExecutionModuleBuilderTest {

    @Test
    public void testExecutionModuleUsesDefaults() {

        ProcessingResult<ExecutionModule> result = new ExecutionModuleBuilder(EnvironmentModule.of(new HashMap<String, String>())).build();

        assertTrue(result.getSuccess());
        assertTrue(result.getData().EXECUTION_MODULE_ENABLED);
        assertEquals(Runtime.getRuntime().availableProcessors(), result.getData().EXECUTION_MODULE_MAX_CONCURRENCY);
        assertEquals(8, result.getData().EXECUTION_MODULE_MAX_WORKLOADS);
        assertEquals(4, result.getData().EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD);
        assertEquals(-1L, result.getData().EXECUTION_MODULE_MAX_CYCLES);
        assertEquals(1024, result.getData().EXECUTION_MODULE_QUEUE_CAPACITY);
        assertEquals(500L, result.getData().EXECUTION_MODULE_PRIORITY_AGING_STEP_MILLIS);
        assertEquals(5000L, result.getData().EXECUTION_MODULE_SHUTDOWN_DRAIN_MS);
        assertEquals(ExecutionFailurePolicy.FAIL_FAST.ordinal(), result.getData().EXECUTION_MODULE_FAILURE_POLICY);
        assertTrue(result.getData().EXECUTION_MODULE_CANCELLATION_ENABLED);
        assertEquals(0L, result.getData().EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS);
        assertEquals(250L, result.getData().EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS);
        assertTrue(result.getData().EXECUTION_MODULE_METRICS_ENABLED);
        assertEquals(60000L, result.getData().EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS);
        assertFalse(result.getData().EXECUTION_MODULE_PERMIT_WAIT_ENABLED);
        assertEquals(30000L, result.getData().EXECUTION_MODULE_PERMIT_WAIT_MILLIS);
        assertEquals(1024, result.getData().EXECUTION_MODULE_BATCH_QUEUE_CAPACITY);
        assertEquals(30000L, result.getData().EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS);
        assertTrue(result.getData().ARE_SET);
    }

    @Test
    public void testExecutionModuleUsesExplicitValues() {
        HashMap<String, String> values = new HashMap<>();
        values.put("EXECUTION_MODULE_ENABLED", "false");
        values.put("EXECUTION_MODULE_MAX_CONCURRENCY", "16");
        values.put("EXECUTION_MODULE_MAX_WORKLOADS", "4");
        values.put("EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD", "2");
        values.put("EXECUTION_MODULE_MAX_CYCLES", "100");
        values.put("EXECUTION_MODULE_QUEUE_CAPACITY", "256");
        values.put("EXECUTION_MODULE_PRIORITY_AGING_STEP_MILLIS", "250");
        values.put("EXECUTION_MODULE_SHUTDOWN_DRAIN_MS", "1000");
        values.put("EXECUTION_MODULE_FAILURE_POLICY", "CONTINUE_INDEPENDENT");
        values.put("EXECUTION_MODULE_CANCELLATION_ENABLED", "false");
        values.put("EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS", "750");
        values.put("EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS", "500");
        values.put("EXECUTION_MODULE_METRICS_ENABLED", "false");
        values.put("EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS", "0");
        values.put("EXECUTION_MODULE_PERMIT_WAIT_ENABLED", "true");
        values.put("EXECUTION_MODULE_PERMIT_WAIT_MILLIS", "1500");
        values.put("EXECUTION_MODULE_BATCH_QUEUE_CAPACITY", "64");
        values.put("EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS", "0");

        ProcessingResult<ExecutionModule> result = new ExecutionModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertFalse(result.getData().EXECUTION_MODULE_ENABLED);
        assertEquals(16, result.getData().EXECUTION_MODULE_MAX_CONCURRENCY);
        assertEquals(4, result.getData().EXECUTION_MODULE_MAX_WORKLOADS);
        assertEquals(2, result.getData().EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD);
        assertEquals(100L, result.getData().EXECUTION_MODULE_MAX_CYCLES);
        assertEquals(256, result.getData().EXECUTION_MODULE_QUEUE_CAPACITY);
        assertEquals(250L, result.getData().EXECUTION_MODULE_PRIORITY_AGING_STEP_MILLIS);
        assertEquals(1000L, result.getData().EXECUTION_MODULE_SHUTDOWN_DRAIN_MS);
        assertEquals(ExecutionFailurePolicy.CONTINUE_INDEPENDENT.ordinal(), result.getData().EXECUTION_MODULE_FAILURE_POLICY);
        assertFalse(result.getData().EXECUTION_MODULE_CANCELLATION_ENABLED);
        assertEquals(750L, result.getData().EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS);
        assertEquals(500L, result.getData().EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS);
        assertFalse(result.getData().EXECUTION_MODULE_METRICS_ENABLED);
        assertEquals(0L, result.getData().EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS);
        assertTrue(result.getData().EXECUTION_MODULE_PERMIT_WAIT_ENABLED);
        assertEquals(1500L, result.getData().EXECUTION_MODULE_PERMIT_WAIT_MILLIS);
        assertEquals(64, result.getData().EXECUTION_MODULE_BATCH_QUEUE_CAPACITY);
        assertEquals(0L, result.getData().EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS);
        assertTrue(result.getData().ARE_SET);
    }

    @Test
    public void testFailurePolicyIsCaseInsensitive() {
        HashMap<String, String> values = new HashMap<>();
        values.put("EXECUTION_MODULE_FAILURE_POLICY", "retry_once");

        ProcessingResult<ExecutionModule> result = new ExecutionModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertEquals(ExecutionFailurePolicy.RETRY_ONCE.ordinal(), result.getData().EXECUTION_MODULE_FAILURE_POLICY);
    }

    @Test
    public void testZeroMaxConcurrencyFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("EXECUTION_MODULE_MAX_CONCURRENCY", "0");

        ProcessingResult<ExecutionModule> result = new ExecutionModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    // EXECUTION_MODULE_MAX_WORKLOADS <= 0 means unlimited — the env
    // builder accepts the same semantics the programmatic
    // ExecutionModule carries (known-issues ws-a env parity)
    @Test
    public void testZeroMaxWorkloadsMeansUnlimited() {
        HashMap<String, String> values = new HashMap<>();
        values.put("EXECUTION_MODULE_MAX_WORKLOADS", "0");

        ProcessingResult<ExecutionModule> result = new ExecutionModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertEquals(0, result.getData().EXECUTION_MODULE_MAX_WORKLOADS);
    }

    @Test
    public void testNegativeMaxWorkloadsMeansUnlimited() {
        HashMap<String, String> values = new HashMap<>();
        values.put("EXECUTION_MODULE_MAX_WORKLOADS", "-3");

        ProcessingResult<ExecutionModule> result = new ExecutionModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertEquals(-3, result.getData().EXECUTION_MODULE_MAX_WORKLOADS);
    }

    @Test
    public void testUnparsableMaxWorkloadsFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("EXECUTION_MODULE_MAX_WORKLOADS", "abc");

        ProcessingResult<ExecutionModule> result = new ExecutionModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testZeroQueueCapacityFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("EXECUTION_MODULE_QUEUE_CAPACITY", "0");

        ProcessingResult<ExecutionModule> result = new ExecutionModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testNegativeShutdownDrainMsFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("EXECUTION_MODULE_SHUTDOWN_DRAIN_MS", "-1");

        ProcessingResult<ExecutionModule> result = new ExecutionModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testNegativeCancellationAbandonTimeoutFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS", "-1");

        ProcessingResult<ExecutionModule> result = new ExecutionModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testActivityWatchIntervalBelowMinimumFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS", "49");

        ProcessingResult<ExecutionModule> result = new ExecutionModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testNegativeMetricsLogIntervalFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS", "-1");

        ProcessingResult<ExecutionModule> result = new ExecutionModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testNegativePermitWaitMillisFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("EXECUTION_MODULE_PERMIT_WAIT_MILLIS", "-1");

        ProcessingResult<ExecutionModule> result = new ExecutionModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testZeroBatchQueueCapacityFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("EXECUTION_MODULE_BATCH_QUEUE_CAPACITY", "0");

        ProcessingResult<ExecutionModule> result = new ExecutionModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testUnparsableBatchOfferTimeoutFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS", "abc");

        ProcessingResult<ExecutionModule> result = new ExecutionModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testZeroPriorityAgingStepFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("EXECUTION_MODULE_PRIORITY_AGING_STEP_MILLIS", "0");

        ProcessingResult<ExecutionModule> result = new ExecutionModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testNegativePriorityAgingStepFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("EXECUTION_MODULE_PRIORITY_AGING_STEP_MILLIS", "-5");

        ProcessingResult<ExecutionModule> result = new ExecutionModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testUnparsablePriorityAgingStepFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("EXECUTION_MODULE_PRIORITY_AGING_STEP_MILLIS", "abc");

        ProcessingResult<ExecutionModule> result = new ExecutionModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testUnknownFailurePolicyFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("EXECUTION_MODULE_FAILURE_POLICY", "RETRY_FOREVER");

        ProcessingResult<ExecutionModule> result = new ExecutionModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testUnparsableValueFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("EXECUTION_MODULE_MAX_CONCURRENCY", "abc");

        ProcessingResult<ExecutionModule> result = new ExecutionModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testNoArgConstructorExposesSafeDefaults() {

        ExecutionModule module = new ExecutionModule();

        assertFalse(module.ARE_SET);
        assertEquals(Runtime.getRuntime().availableProcessors(), module.EXECUTION_MODULE_MAX_CONCURRENCY);
        assertEquals(ExecutionFailurePolicy.FAIL_FAST.ordinal(), module.EXECUTION_MODULE_FAILURE_POLICY);
    }
}
