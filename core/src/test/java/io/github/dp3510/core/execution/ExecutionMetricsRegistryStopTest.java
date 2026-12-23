package io.github.dp3510.core.execution;
// java
import java.util.List;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.execution.models.ExecutionMetricsSnapshot;
import io.github.dp3510.core.interfaces.execution.LxExecutionMetricsInt;
import io.github.dp3510.core.interfaces.lifecycle.LxTeardownInt;
import io.github.dp3510.core.interfaces.lifecycle.TeardownOwnership;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// lifecycle-hardening b-03 — ExecutionMetricsRegistryModule.stop()
// coverage: bounded-map release, the stopped latch routing straggler
// writes to the quiet success-skip path, idempotence, and the
// teardown contract surface (LAST data producer, order +30).
public class ExecutionMetricsRegistryStopTest {

    @Test
    public void testStopClearsTrackedScopes() {
        ExecutionMetricsRegistryModule registry = new ExecutionMetricsRegistryModule();

        ProcessingResult<LxExecutionMetricsInt> handleResult = registry.createMetricsHandle("scope-a");
        assertTrue(handleResult.getSuccess());
        assertTrue(handleResult.getData().incrementCounter("hits", 1).getSuccess());

        List<ExecutionMetricsSnapshot> before = registry.fetchAllMetricsSnapshots().getData();
        assertFalse(before.isEmpty(), "The recorded scope must be visible before stop.");

        assertTrue(registry.stop().getSuccess());

        List<ExecutionMetricsSnapshot> after = registry.fetchAllMetricsSnapshots().getData();
        assertTrue(after.isEmpty(), "stop() must release every tracked scope.");
    }

    @Test
    public void testPostStopWritesTakeQuietSuccessSkip() {
        ExecutionMetricsRegistryModule registry = new ExecutionMetricsRegistryModule();
        assertTrue(registry.stop().getSuccess());

        // every record path returns success WITHOUT recreating a series
        assertTrue(registry.incrementCounter("late.counter", 1).getSuccess());
        assertTrue(registry.recordDurationNanos("late.duration", 10L).getSuccess());
        assertTrue(registry.setGauge("late.gauge", 5L).getSuccess());

        ProcessingResult<LxExecutionMetricsInt> handleResult = registry.createMetricsHandle("late-scope");
        assertTrue(handleResult.getSuccess());
        assertTrue(handleResult.getData().incrementCounter("late.scoped", 1).getSuccess());

        assertTrue(registry.fetchAllMetricsSnapshots().getData().isEmpty(),
            "Post-stop writes must not recreate series — the stopped latch wins.");
    }

    @Test
    public void testStopIsIdempotent() {
        ExecutionMetricsRegistryModule registry = new ExecutionMetricsRegistryModule();
        registry.incrementCounter("c", 1);

        assertTrue(registry.stop().getSuccess());
        assertTrue(registry.stop().getSuccess());
        assertTrue(registry.stop().getSuccess());
    }

    @Test
    public void testTeardownContractSurface() {
        ExecutionMetricsRegistryModule registry = new ExecutionMetricsRegistryModule();

        assertTrue(registry instanceof LxTeardownInt);
        assertEquals(TeardownOwnership.CORE_INFRA, ((LxTeardownInt) registry).teardownOwnership());
        // +30: the LAST data producer — every module that can still
        // record metrics stops before it; the log pipeline adapter
        // (+40) outlives even this
        assertEquals(30, ((LxTeardownInt) registry).teardownOrder());
    }
}
