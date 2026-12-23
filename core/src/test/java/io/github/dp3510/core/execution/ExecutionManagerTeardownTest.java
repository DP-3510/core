package io.github.dp3510.core.execution;
// java
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.interfaces.lifecycle.LxTeardownInt;
import io.github.dp3510.core.interfaces.lifecycle.TeardownOwnership;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// lifecycle-hardening b-03 — ExecutionManagerModule.stop() coverage:
// hook/subscription release is best-effort and failure-isolated, a
// stop() without a prior global-shutdown drain still performs the
// removals but reports a WARNING (the skipped drain stays
// observable), repeated calls are clean no-ops, and the teardown
// contract surface is pinned.
public class ExecutionManagerTeardownTest {

    @Test
    public void testStopWithoutPriorDrainWarnsButReleases() {
        // null SPI deps are legal for the stop() surface — it never
        // touches workerPool/scheduler/cycleController/configurationResolver
        ExecutionManagerModule manager = new ExecutionManagerModule(null, null, null, null);

        ProcessingResult<Boolean> stopResult = manager.stop();
        assertTrue(stopResult.getSuccess(), "stop() must succeed even without a prior drain.");
        // the WARNING data/message marks the skipped drain — observable,
        // never silent
        assertEquals(ProcessingResult.LogStatus.WARNING, stopResult.getLogStatus());
    }

    @Test
    public void testStopIsIdempotent() {
        ExecutionManagerModule manager = new ExecutionManagerModule(null, null, null, null);

        assertTrue(manager.stop().getSuccess());
        assertTrue(manager.stop().getSuccess());
        assertTrue(manager.stop().getSuccess());
    }

    @Test
    public void testTeardownContractSurface() {
        ExecutionManagerModule manager = new ExecutionManagerModule(null, null, null, null);

        assertTrue(manager instanceof LxTeardownInt);
        assertEquals(TeardownOwnership.CORE_INFRA, ((LxTeardownInt) manager).teardownOwnership());
        // -1: the manager's unsubscriptions/hook removal run BEFORE the
        // worker pool teardown (order 0) and every later surface
        assertEquals(-1, ((LxTeardownInt) manager).teardownOrder());
    }
}
