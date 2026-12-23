package io.github.dp3510.core.modules;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.execution.models.ExecutionFailurePolicy;
import org.junit.jupiter.api.Test;

public class ExecutionModuleTest {

    @Test
    public void testNoArgConstructorUsesSection63Defaults() {

        ExecutionModule module = new ExecutionModule();

        assertFalse(module.ARE_SET);
        assertTrue(module.EXECUTION_MODULE_ENABLED);
        assertEquals(Runtime.getRuntime().availableProcessors(), module.EXECUTION_MODULE_MAX_CONCURRENCY);
        assertEquals(8, module.EXECUTION_MODULE_MAX_WORKLOADS);
        assertEquals(4, module.EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD);
        assertEquals(-1L, module.EXECUTION_MODULE_MAX_CYCLES);
        assertEquals(1024, module.EXECUTION_MODULE_QUEUE_CAPACITY);
        assertEquals(5000L, module.EXECUTION_MODULE_SHUTDOWN_DRAIN_MS);
        assertEquals(ExecutionFailurePolicy.FAIL_FAST.ordinal(), module.EXECUTION_MODULE_FAILURE_POLICY);
        assertTrue(module.EXECUTION_MODULE_CANCELLATION_ENABLED);
        assertEquals(0L, module.EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS);
        assertEquals(250L, module.EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS);
        assertTrue(module.EXECUTION_MODULE_METRICS_ENABLED);
        assertEquals(60000L, module.EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS);
        assertFalse(module.EXECUTION_MODULE_PERMIT_WAIT_ENABLED);
        assertEquals(30000L, module.EXECUTION_MODULE_PERMIT_WAIT_MILLIS);
        assertEquals(1024, module.EXECUTION_MODULE_BATCH_QUEUE_CAPACITY);
        assertEquals(30000L, module.EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS);
    }

    @Test
    public void testFullConstructorSetsAllFieldsAndAreSet() {

        ExecutionModule module = new ExecutionModule(
            false,
            16,
            4,
            2,
            10L,
            2048,
            3000L,
            ExecutionFailurePolicy.RETRY_ONCE.ordinal(),

            false,
            500L,
            false,
            0L
        );

        assertTrue(module.ARE_SET);
        assertFalse(module.EXECUTION_MODULE_ENABLED);
        assertEquals(16, module.EXECUTION_MODULE_MAX_CONCURRENCY);
        assertEquals(4, module.EXECUTION_MODULE_MAX_WORKLOADS);
        assertEquals(2, module.EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD);
        assertEquals(10L, module.EXECUTION_MODULE_MAX_CYCLES);
        assertEquals(2048, module.EXECUTION_MODULE_QUEUE_CAPACITY);
        assertEquals(3000L, module.EXECUTION_MODULE_SHUTDOWN_DRAIN_MS);
        assertEquals(ExecutionFailurePolicy.RETRY_ONCE.ordinal(), module.EXECUTION_MODULE_FAILURE_POLICY);
        assertFalse(module.EXECUTION_MODULE_CANCELLATION_ENABLED);
        assertEquals(0L, module.EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS);
        assertEquals(500L, module.EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS);
        assertFalse(module.EXECUTION_MODULE_METRICS_ENABLED);
        assertEquals(0L, module.EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS);
        assertFalse(module.EXECUTION_MODULE_PERMIT_WAIT_ENABLED);
        assertEquals(30000L, module.EXECUTION_MODULE_PERMIT_WAIT_MILLIS);
    }

    @Test
    public void testFullConstructorWithDefaultValuesMatchesNoArgExceptAreSet() {

        ExecutionModule defaults = new ExecutionModule();
        ExecutionModule built = new ExecutionModule(
            defaults.EXECUTION_MODULE_ENABLED,
            defaults.EXECUTION_MODULE_MAX_CONCURRENCY,
            defaults.EXECUTION_MODULE_MAX_WORKLOADS,
            defaults.EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD,
            defaults.EXECUTION_MODULE_MAX_CYCLES,
            defaults.EXECUTION_MODULE_QUEUE_CAPACITY,
            defaults.EXECUTION_MODULE_SHUTDOWN_DRAIN_MS,
            defaults.EXECUTION_MODULE_FAILURE_POLICY,

            defaults.EXECUTION_MODULE_CANCELLATION_ENABLED,
            defaults.EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS,
            defaults.EXECUTION_MODULE_METRICS_ENABLED,
            defaults.EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS
        );

        assertFalse(defaults.ARE_SET);
        assertTrue(built.ARE_SET);
        assertEquals(defaults.EXECUTION_MODULE_ENABLED, built.EXECUTION_MODULE_ENABLED);
        assertEquals(defaults.EXECUTION_MODULE_MAX_CONCURRENCY, built.EXECUTION_MODULE_MAX_CONCURRENCY);
        assertEquals(defaults.EXECUTION_MODULE_MAX_WORKLOADS, built.EXECUTION_MODULE_MAX_WORKLOADS);
        assertEquals(defaults.EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD, built.EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD);
        assertEquals(defaults.EXECUTION_MODULE_MAX_CYCLES, built.EXECUTION_MODULE_MAX_CYCLES);
        assertEquals(defaults.EXECUTION_MODULE_QUEUE_CAPACITY, built.EXECUTION_MODULE_QUEUE_CAPACITY);
        assertEquals(defaults.EXECUTION_MODULE_SHUTDOWN_DRAIN_MS, built.EXECUTION_MODULE_SHUTDOWN_DRAIN_MS);
        assertEquals(defaults.EXECUTION_MODULE_FAILURE_POLICY, built.EXECUTION_MODULE_FAILURE_POLICY);
        assertEquals(defaults.EXECUTION_MODULE_CANCELLATION_ENABLED, built.EXECUTION_MODULE_CANCELLATION_ENABLED);
        assertEquals(defaults.EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS, built.EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS);
        assertEquals(defaults.EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS, built.EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS);
        assertEquals(defaults.EXECUTION_MODULE_METRICS_ENABLED, built.EXECUTION_MODULE_METRICS_ENABLED);
        assertEquals(defaults.EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS, built.EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS);
    }

    @Test
    public void testFullConstructorAcceptsAbandonTimeout() {

        ExecutionModule module = new ExecutionModule(
            true,
            4,
            8,
            4,
            -1L,
            1024,
            5000L,
            ExecutionFailurePolicy.FAIL_FAST.ordinal(),

            true,
            750L,
            250L,
            true,
            60000L
        );

        assertTrue(module.ARE_SET);
        assertEquals(750L, module.EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS);
    }

    @Test
    public void testFullConstructorAcceptsPermitWaitBound() {

        ExecutionModule module = new ExecutionModule(
            true,
            4,
            8,
            4,
            -1L,
            1024,
            5000L,
            ExecutionFailurePolicy.FAIL_FAST.ordinal(),

            true,
            0L,
            250L,
            true,
            60000L,
            true,
            1500L
        );

        assertTrue(module.ARE_SET);
        assertTrue(module.EXECUTION_MODULE_PERMIT_WAIT_ENABLED);
        assertEquals(1500L, module.EXECUTION_MODULE_PERMIT_WAIT_MILLIS);
        // pre-knob signatures default the batch-distributor bounds
        assertEquals(1024, module.EXECUTION_MODULE_BATCH_QUEUE_CAPACITY);
        assertEquals(30000L, module.EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS);
    }

    @Test
    public void testFullestConstructorAcceptsBatchDistributorBounds() {

        ExecutionModule module = new ExecutionModule(
            true,
            4,
            8,
            4,
            -1L,
            1024,
            5000L,
            ExecutionFailurePolicy.FAIL_FAST.ordinal(),

            true,
            0L,
            250L,
            true,
            60000L,
            false,
            30000L,
            64,
            0L,
            512
        );

        assertTrue(module.ARE_SET);
        assertEquals(64, module.EXECUTION_MODULE_BATCH_QUEUE_CAPACITY);
        assertEquals(0L, module.EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS);
        assertEquals(512, module.EXECUTION_MODULE_ABANDONED_RUNS_MAX);
    }

    @Test
    public void testThirteenArgConstructorDefaultsPermitWaitToUnbounded() {

        ExecutionModule module = new ExecutionModule(
            true,
            4,
            8,
            4,
            -1L,
            1024,
            5000L,
            ExecutionFailurePolicy.FAIL_FAST.ordinal(),

            true,
            0L,
            250L,
            true,
            60000L
        );

        assertTrue(module.ARE_SET);
        assertFalse(module.EXECUTION_MODULE_PERMIT_WAIT_ENABLED);
        assertEquals(30000L, module.EXECUTION_MODULE_PERMIT_WAIT_MILLIS);
    }

    @Test
    public void testFailurePolicyOrdinalsRoundTrip() {

        ExecutionFailurePolicy[] policies = ExecutionFailurePolicy.values();

        assertEquals(3, policies.length);
        assertEquals(ExecutionFailurePolicy.FAIL_FAST, policies[ExecutionFailurePolicy.FAIL_FAST.ordinal()]);
        assertEquals(ExecutionFailurePolicy.CONTINUE_INDEPENDENT, policies[ExecutionFailurePolicy.CONTINUE_INDEPENDENT.ordinal()]);
        assertEquals(ExecutionFailurePolicy.RETRY_ONCE, policies[ExecutionFailurePolicy.RETRY_ONCE.ordinal()]);
    }
}
