package io.github.dp3510.core.execution;
// java
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.execution.models.ExecutionTask;
import io.github.dp3510.core.interfaces.lifecycle.LxTeardownInt;
import io.github.dp3510.core.interfaces.lifecycle.TeardownOwnership;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// lifecycle-hardening b-03 — ExecutionWorkerPoolModule.stop()
// coverage: delegates to the idempotent shutdown(drain) path, is safe
// on a never-used pool, rejects post-stop submit/acquirePermit with
// clean error results (never exceptions), and exposes the
// LxTeardownInt contract surface.
public class ExecutionWorkerPoolStopTest {

    @Test
    public void testStopIsIdempotent() {
        ExecutionWorkerPoolModule pool = new ExecutionWorkerPoolModule();

        assertTrue(pool.stop().getSuccess());
        assertTrue(pool.stop().getSuccess());
        assertTrue(pool.stop().getSuccess());
        assertTrue(pool.isShutdown().getData());
    }

    @Test
    public void testStopOnNeverUsedPoolIsSuccess() {
        // the executor is built eagerly in the ctor; stop() on a pool
        // that never ran a task still drains cleanly
        ExecutionWorkerPoolModule pool = new ExecutionWorkerPoolModule("never-used", null);

        ProcessingResult<Boolean> stopResult = pool.stop();
        assertTrue(stopResult.getSuccess());
        assertTrue(pool.isShutdown().getData());
    }

    @Test
    public void testPostStopSubmitAndAcquireFailCleanly() {
        ExecutionWorkerPoolModule pool = new ExecutionWorkerPoolModule("post-stop", null);
        assertTrue(pool.stop().getSuccess());

        // submit must return an error ProcessingResult — the
        // accept-or-reject contract forbids enqueue-then-throw
        ProcessingResult<Boolean> submitResult = pool.submit(new ExecutionTask("owner", "task", new Runnable() {
            @Override
            public void run() { }
        }));
        assertFalse(submitResult.getSuccess(), "Post-stop submit must be rejected.");

        ProcessingResult<?> permitResult = pool.acquirePermit("owner", 1);
        assertFalse(permitResult.getSuccess(), "Post-stop acquirePermit must be rejected.");
    }

    @Test
    public void testStopDrainsQueuedWork() throws Exception {
        ExecutionWorkerPoolModule pool = new ExecutionWorkerPoolModule("drain", null);
        final java.util.concurrent.CountDownLatch ran = new java.util.concurrent.CountDownLatch(1);

        assertTrue(pool.submit(new ExecutionTask("owner", "task", new Runnable() {
            @Override
            public void run() {
                ran.countDown();
            }
        })).getSuccess());

        assertTrue(pool.stop().getSuccess());
        assertTrue(ran.await(5, java.util.concurrent.TimeUnit.SECONDS), "The queued task must run during the bounded drain.");
        assertEquals(0, pool.getQueuedCount().getData().intValue());
    }

    @Test
    public void testTeardownContractSurface() {
        ExecutionWorkerPoolModule pool = new ExecutionWorkerPoolModule();

        assertTrue(pool instanceof LxTeardownInt);
        assertEquals(TeardownOwnership.CORE_INFRA, ((LxTeardownInt) pool).teardownOwnership());
        // order 0: after ExecutionManagerModule (-1), before the
        // progress/terminal/log surfaces
        assertEquals(0, ((LxTeardownInt) pool).teardownOrder());
    }
}
