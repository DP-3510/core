package io.github.dp3510.core.execution;
// java
import io.github.dp3510.core.interfaces.execution.LxCancellationCheckpointInt;
import io.github.dp3510.core.interfaces.execution.LxCancellationTokenInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

public class ExecutionCancellationTokenModuleTest {

    private final ExecutionCancellationTokenModule module = new ExecutionCancellationTokenModule();

    private volatile boolean interruptObserved;
    private volatile ProcessingResult<Boolean> awaitResult;

    @Test
    public void testCheckpointReturnsTrueUntilCancelledAndRecordsLocation() {
        ExecutionCancellationToken token = new ExecutionCancellationToken("t1", null);

        assertTrue(token.checkpoint("before-batch"));
        assertEquals("before-batch", token.getLastCheckpointLocation());
        assertFalse(token.isCancellationRequested());

        ProcessingResult<Boolean> cancelResult = token.requestCancellation("stop", false);
        assertTrue(cancelResult.getSuccess());
        assertTrue(cancelResult.getData());

        assertFalse(token.checkpoint("after-batch"));
        assertEquals("after-batch", token.getLastCheckpointLocation());
        assertTrue(token.isCancellationRequested());
        assertEquals("stop", token.getCancellationReason());
    }

    @Test
    public void testRequestCancellationIsIdempotentAndKeepsFirstReason() {
        ExecutionCancellationToken token = new ExecutionCancellationToken("t2", null);

        assertTrue(token.requestCancellation("first", false).getSuccess());
        assertTrue(token.requestCancellation("second", false).getSuccess());

        assertEquals("first", token.getCancellationReason());
        assertTrue(token.isCancellationRequested());
    }

    @Test
    public void testChildCancellationStaysLocalAndParentCancelCascades() {
        ProcessingResult<ExecutionCancellationToken> workloadResult = this.module.createToken("wl-1");
        assertTrue(workloadResult.getSuccess());
        ExecutionCancellationToken workload = workloadResult.getData();

        ProcessingResult<ExecutionCancellationToken> taskOneResult = workload.createChildToken("task-1");
        ProcessingResult<ExecutionCancellationToken> taskTwoResult = workload.createChildToken("task-2");
        ExecutionCancellationToken taskOne = taskOneResult.getData();
        ExecutionCancellationToken taskTwo = taskTwoResult.getData();

        assertEquals(workload, taskOne.getParentToken());
        assertEquals(this.module, workload.getParentToken());
        assertNull(this.module.getParentToken());

        // child cancel affects only that child
        taskOne.requestCancellation("task-fail", false);
        assertTrue(taskOne.isCancellationRequested());
        assertFalse(workload.isCancellationRequested());
        assertFalse(taskTwo.isCancellationRequested());
        assertFalse(this.module.isCancellationRequested());

        // parent cancel cascades to every descendant at check time
        workload.requestCancellation("wl-stop", false);
        assertTrue(taskTwo.isCancellationRequested());
        assertEquals("wl-stop", taskTwo.getCancellationReason());
        assertFalse(taskTwo.checkpoint("still-running"));

        // global root cancel reaches the whole tree
        ExecutionCancellationTokenModule secondModule = new ExecutionCancellationTokenModule();
        ExecutionCancellationToken orphan = new ExecutionCancellationToken("orphan", null);
        secondModule.requestCancellation("global-stop", false);
        assertTrue(secondModule.isCancellationRequested());
        assertFalse(orphan.isCancellationRequested());
    }

    @Test
    public void testInterruptEscalationReachesTrackedThreadsOnlyWhenFlagged() {
        ProcessingResult<ExecutionCancellationToken> workloadResult = this.module.createToken("wl-2");
        ExecutionCancellationToken workload = workloadResult.getData();
        ExecutionCancellationToken task = workload.createChildToken("task-x").getData();

        this.interruptObserved = false;
        final Thread worker = new Thread(new Runnable() {
            @Override
            public void run() {
                task.trackCurrentThread();
                try {
                    Thread.sleep(60000);
                }
                catch (InterruptedException e) {
                    ExecutionCancellationTokenModuleTest.this.interruptObserved = true;
                    Thread.currentThread().interrupt();
                }
                finally {
                    task.untrackCurrentThread();
                }
            }
        });
        worker.setDaemon(true);
        worker.start();

        this.waitForTrackedThreads(task, 1);
        assertEquals(1, task.getTrackedThreadCount());

        // cooperative cancel without escalation leaves the worker parked
        workload.requestCancellation("drain", false);
        try {
            worker.join(400);
            assertTrue(worker.isAlive());
            assertFalse(this.interruptObserved);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            fail("Test thread interrupted.");
        }

        // interrupt escalation on the parent reaches the tracked descendant thread
        workload.requestCancellation("drain", true);
        try {
            worker.join(5000);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            fail("Test thread interrupted.");
        }

        assertFalse(worker.isAlive());
        assertTrue(this.interruptObserved);
        assertEquals(0, task.getTrackedThreadCount());
        assertEquals(0, workload.getTrackedThreadCount());
        assertEquals(0, this.module.getTrackedThreadCount());
    }

    @Test
    public void testAwaitCheckpointWakesOnCheckpoint() {
        ExecutionCancellationToken token = new ExecutionCancellationToken("t3", null);
        this.awaitResult = null;

        Thread waiter = new Thread(new Runnable() {
            @Override
            public void run() {
                ExecutionCancellationTokenModuleTest.this.awaitResult = token.awaitCheckpoint(10000);
            }
        });
        waiter.setDaemon(true);
        waiter.start();

        try {
            Thread.sleep(200);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            fail("Test thread interrupted.");
        }

        token.checkpoint("tick");

        try {
            waiter.join(5000);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            fail("Test thread interrupted.");
        }

        assertFalse(waiter.isAlive());
        assertNotNull(this.awaitResult);
        assertTrue(this.awaitResult.getSuccess());
        assertEquals(Boolean.TRUE, this.awaitResult.getData());
    }

    @Test
    public void testAwaitCheckpointTimesOut() {
        ExecutionCancellationToken token = new ExecutionCancellationToken("t4", null);

        ProcessingResult<Boolean> result = token.awaitCheckpoint(50);

        assertTrue(result.getSuccess());
        assertEquals(Boolean.FALSE, result.getData());
    }

    @Test
    public void testAwaitCheckpointNonPositiveTimeoutDoesNotPark() {
        ExecutionCancellationToken token = new ExecutionCancellationToken("t5", null);

        ProcessingResult<Boolean> result = token.awaitCheckpoint(0);

        assertTrue(result.getSuccess());
        assertEquals(Boolean.FALSE, result.getData());
    }

    @Test
    public void testAwaitCheckpointReturnsOnCancellation() {
        ExecutionCancellationToken token = new ExecutionCancellationToken("t6", null);
        this.awaitResult = null;

        Thread waiter = new Thread(new Runnable() {
            @Override
            public void run() {
                ExecutionCancellationTokenModuleTest.this.awaitResult = token.awaitCheckpoint(10000);
            }
        });
        waiter.setDaemon(true);
        waiter.start();

        try {
            Thread.sleep(200);
            token.requestCancellation("stop", false);
            waiter.join(5000);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            fail("Test thread interrupted.");
        }

        assertFalse(waiter.isAlive());
        assertNotNull(this.awaitResult);
        assertFalse(this.awaitResult.getSuccess());
        assertEquals(Boolean.FALSE, this.awaitResult.getData());
    }

    @Test
    public void testRegisterCheckpointHookReceivesLocations() {
        ExecutionCancellationToken token = new ExecutionCancellationToken("t7", null);
        final List<String> seenLocations = new ArrayList<>();

        token.registerCheckpoint(new LxCancellationCheckpointInt() {
            @Override
            public void onCheckpoint(String location) {
                seenLocations.add(location);
            }
        });

        token.checkpoint("before-batch");
        token.checkpoint("after-batch");

        assertEquals(2, seenLocations.size());
        assertEquals("before-batch", seenLocations.get(0));
        assertEquals("after-batch", seenLocations.get(1));
    }

    @Test
    public void testConcurrentCheckpointsProduceDistinctVersions() {
        ExecutionCancellationToken token = new ExecutionCancellationToken("t8", null);
        long initialVersion = readCheckpointVersion(token);

        final int threadCount = 8;
        final int checkpointsPerThread = 250;
        final CountDownLatch startLatch = new CountDownLatch(1);
        final CountDownLatch doneLatch = new CountDownLatch(threadCount);
        final List<Thread> workers = new ArrayList<>();

        for (int t = 0; t < threadCount; t++) {
            Thread worker = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        startLatch.await();
                        for (int i = 0; i < checkpointsPerThread; i++)
                            token.checkpoint("concurrent-tick");
                    }
                    catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    finally {
                        doneLatch.countDown();
                    }
                }
            });
            worker.setDaemon(true);
            workers.add(worker);
            worker.start();
        }

        startLatch.countDown();
        try {
            assertTrue(doneLatch.await(30000, java.util.concurrent.TimeUnit.MILLISECONDS));
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            fail("Test thread interrupted.");
        }

        long finalVersion = readCheckpointVersion(token);
        assertEquals(initialVersion + (long) threadCount * checkpointsPerThread, finalVersion);
    }

    @Test
    public void testAwaitCheckpointObservesConcurrentCheckpointBurst() {
        ExecutionCancellationToken token = new ExecutionCancellationToken("t9", null);
        this.awaitResult = null;

        Thread waiter = new Thread(new Runnable() {
            @Override
            public void run() {
                ExecutionCancellationTokenModuleTest.this.awaitResult = token.awaitCheckpoint(15000);
            }
        });
        waiter.setDaemon(true);
        waiter.start();

        try {
            Thread.sleep(200);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            fail("Test thread interrupted.");
        }

        // burst of concurrent checkpoints while the waiter is parked — a lost
        // increment could leave the observed version unchanged
        final int threadCount = 4;
        final int checkpointsPerThread = 100;
        final CountDownLatch startLatch = new CountDownLatch(1);
        final CountDownLatch doneLatch = new CountDownLatch(threadCount);
        for (int t = 0; t < threadCount; t++) {
            Thread worker = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        startLatch.await();
                        for (int i = 0; i < checkpointsPerThread; i++)
                            token.checkpoint("burst-tick");
                    }
                    catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    finally {
                        doneLatch.countDown();
                    }
                }
            });
            worker.setDaemon(true);
            worker.start();
        }
        startLatch.countDown();

        try {
            doneLatch.await(30000, java.util.concurrent.TimeUnit.MILLISECONDS);
            waiter.join(10000);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            fail("Test thread interrupted.");
        }

        assertFalse(waiter.isAlive());
        assertNotNull(this.awaitResult);
        assertTrue(this.awaitResult.getSuccess());
        assertEquals(Boolean.TRUE, this.awaitResult.getData());
    }

    @Test
    public void testCreateChildTokenValidation() {
        assertFalse(this.module.createChildToken((String) null).getSuccess());
        assertFalse(this.module.createChildToken((LxCancellationTokenInt) null, "x").getSuccess());
    }

    @Test
    public void testCheckpointHooksAreBoundedAndUnregisterable() {
        ExecutionCancellationToken token = new ExecutionCancellationToken("hooked", null);

        // fill the hook list to the declared bound with no-op hooks
        List<LxCancellationCheckpointInt> noOpHooks = new ArrayList<>();
        for (int i = 0; i < ExecutionCancellationToken.MAX_CHECKPOINT_HOOKS; i++) {
            LxCancellationCheckpointInt noOpHook = new LxCancellationCheckpointInt() {
                @Override
                public void onCheckpoint(String location) {
                }
            };
            token.registerCheckpoint(noOpHook);
            noOpHooks.add(noOpHook);
        }

        // registrations past the bound are rejected: the hook never runs
        final AtomicLong rejectedHookCalls = new AtomicLong(0);
        LxCancellationCheckpointInt rejectedHook = new LxCancellationCheckpointInt() {
            @Override
            public void onCheckpoint(String location) {
                rejectedHookCalls.incrementAndGet();
            }
        };
        token.registerCheckpoint(rejectedHook);
        token.checkpoint("bounded-check");
        assertEquals(0, rejectedHookCalls.get(), "A hook registered past MAX_CHECKPOINT_HOOKS must never run.");

        // unregister releases a slot; a previously rejected hook can then
        // be registered and fires on the next checkpoint
        assertTrue(token.unregisterCheckpoint(noOpHooks.get(0)));
        token.registerCheckpoint(rejectedHook);
        token.checkpoint("after-unregister");
        assertEquals(1, rejectedHookCalls.get());

        // unregister is identity-based, null-safe, and actually removes
        // the hook from the hot path
        assertTrue(token.unregisterCheckpoint(rejectedHook));
        token.checkpoint("after-second-unregister");
        assertEquals(1, rejectedHookCalls.get(), "An unregistered hook must not run on later checkpoints.");

        assertFalse(token.unregisterCheckpoint(noOpHooks.get(0)));
        assertFalse(token.unregisterCheckpoint(null));
    }

    // TOOLS
    private long readCheckpointVersion(
        ExecutionCancellationToken token
    ) {
        try {
            Field field = ExecutionCancellationToken.class.getDeclaredField("checkpointVersion");
            field.setAccessible(true);
            return ((AtomicLong) field.get(token)).get();
        }
        catch (Exception e) {
            fail("Cannot read checkpointVersion: " + e.getMessage());
            return -1L;
        }
    }

    private void waitForTrackedThreads(
        ExecutionCancellationToken token,
        int expected
    ) {
        long deadline = System.currentTimeMillis() + 5000;
        while (token.getTrackedThreadCount() < expected && System.currentTimeMillis() < deadline) {
            try {
                Thread.sleep(10);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }
}
