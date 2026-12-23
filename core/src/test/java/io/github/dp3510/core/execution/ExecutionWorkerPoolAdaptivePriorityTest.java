package io.github.dp3510.core.execution;
// java
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.execution.models.ExecutionTask;
import io.github.dp3510.core.interfaces.execution.LxAdaptiveRuntimeStateInt;
import io.github.dp3510.core.modules.ExecutionModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// adaptive-policy-targets s3 integration tests — WORKER_PRIORITY effect
// path through ExecutionWorkerPoolModule: the adaptive level (or the
// per-task priorityHint) is resolved ONCE at submit() and stamped into
// the PriorityAwareWorkerQueue entry, so pickup order follows levels
// while already-queued work is never re-prioritized. Deterministic: a
// single-worker pool (ceiling 1) plus a blocker task makes queue order
// observable; the only real-time waits are bounded latch awaits.
public class ExecutionWorkerPoolAdaptivePriorityTest {

    // SUPPORT
    private static final String OWNER_ID = "adaptive-priority-test";

    private LxAdaptiveRuntimeStateInt originalAdaptiveRuntimeState;

    @BeforeEach
    public void captureRuntimeState() {
        this.originalAdaptiveRuntimeState = ModuleManager.getModule(LxAdaptiveRuntimeStateInt.class);
    }

    @AfterEach
    public void restoreRuntimeState() {
        if (this.originalAdaptiveRuntimeState == null)
            ModuleManager.removeModule(LxAdaptiveRuntimeStateInt.class);
        else
            ModuleManager.getModuleRegistry().storeModule(LxAdaptiveRuntimeStateInt.class, this.originalAdaptiveRuntimeState);
    }

    private static ExecutionModule newExecutionModule(
        int maxConcurrency,
        int queueCapacity
    ) {
        return new ExecutionModule(
            true,
            maxConcurrency,
            8,
            4,
            -1L,
            queueCapacity,
            5000L,
            0,
            true,
            250L,
            true,
            60000L
        );
    }

    private static ExecutionWorkerPoolModule newPool(
        int maxConcurrency,
        int queueCapacity
    ) {
        return new ExecutionWorkerPoolModule(newExecutionModule(maxConcurrency, queueCapacity));
    }

    // fake adaptive state — only getWorkerPriorityLevel is meaningful;
    // every other getter returns the unconstrained sentinel
    private static final class FakeAdaptiveRuntimeState implements LxAdaptiveRuntimeStateInt {

        private volatile int WORKER_PRIORITY_LEVEL;

        void setWorkerPriorityLevel(
            int level
        ) {
            this.WORKER_PRIORITY_LEVEL = level;
        }

        @Override
        public int getConcurrencyCeiling() { return 0; }
        @Override
        public int getWorkerPriorityLevel() { return this.WORKER_PRIORITY_LEVEL; }
        @Override
        public int getSchedulingDelayMillis() { return 0; }
        @Override
        public int getMemoryThresholdHeapPercent() { return 0; }
        @Override
        public int getBatchSizeItems() { return 0; }
        @Override
        public long getAppliedDirectiveVersion() { return 0L; }
    }

    private static void storeAdaptiveState(
        FakeAdaptiveRuntimeState state
    ) {
        ModuleManager.getModuleRegistry().storeModule(LxAdaptiveRuntimeStateInt.class, state);
    }

    // records its name into `order` when the worker actually runs it —
    // pickup order == dequeue order on a ceiling-1 pool
    private static ExecutionTask recordingTask(
        String name,
        List<String> order,
        CountDownLatch done,
        int priorityHint
    ) {
        return new ExecutionTask(OWNER_ID, name, new Runnable() {
            @Override
            public void run() {
                order.add(name);
                done.countDown();
            }
        }, priorityHint);
    }

    // submits the blocker FIRST so the single worker is occupied while
    // the priority tasks queue behind it; returns once the worker is
    // inside the blocker
    private static CountDownLatch[] occupyWorker(
        ExecutionWorkerPoolModule pool
    ) throws Exception {
        final CountDownLatch started = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);

        ProcessingResult<Boolean> submitted = pool.submit(new ExecutionTask(
            OWNER_ID,
            "blocker",
            new Runnable() {
                @Override
                public void run() {
                    started.countDown();
                    try {
                        release.await(10L, TimeUnit.SECONDS);
                    }
                    catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
            },
            0
        ));

        assertTrue(submitted.getSuccess(), "blocker submit must succeed");
        assertTrue(started.await(5L, TimeUnit.SECONDS), "worker must enter the blocker");

        return new CountDownLatch[] { started, release };
    }

    private static void submitAndAssertQueued(
        ExecutionWorkerPoolModule pool,
        ExecutionTask task
    ) {
        ProcessingResult<Boolean> result = pool.submit(task);
        assertTrue(result.getSuccess(), "task [" + task.getDescription() + "] must be accepted: " + result.getMessage());
    }

    // TESTS — adaptive level ordering + directive change boundary
    @Test
    public void testAdaptiveLevelsDeterminePickupOrder() throws Exception {
        ExecutionWorkerPoolModule pool = newPool(1, 8);
        FakeAdaptiveRuntimeState state = new FakeAdaptiveRuntimeState();
        storeAdaptiveState(state);

        List<String> order = new CopyOnWriteArrayList<>();
        CountDownLatch done = new CountDownLatch(3);
        CountDownLatch[] blocker = occupyWorker(pool);

        try {
            // directive changes BETWEEN submits — each task stamps the
            // level effective at its own submit() time
            state.setWorkerPriorityLevel(3);
            submitAndAssertQueued(pool, recordingTask("low", order, done, 0));

            state.setWorkerPriorityLevel(9);
            submitAndAssertQueued(pool, recordingTask("high", order, done, 0));

            state.setWorkerPriorityLevel(5);
            submitAndAssertQueued(pool, recordingTask("mid", order, done, 0));
        }
        finally {
            blocker[1].countDown();
            pool.shutdown(5_000L);
        }

        assertTrue(done.await(10L, TimeUnit.SECONDS), "all tasks must run");

        assertEquals(3, order.size());
        assertEquals("high", order.get(0));
        assertEquals("mid", order.get(1));
        assertEquals("low", order.get(2));
    }

    @Test
    public void testQueuedEntriesKeepStampedLevelAcrossDirectiveChange() throws Exception {
        ExecutionWorkerPoolModule pool = newPool(1, 8);
        FakeAdaptiveRuntimeState state = new FakeAdaptiveRuntimeState();
        storeAdaptiveState(state);

        List<String> order = new CopyOnWriteArrayList<>();
        CountDownLatch done = new CountDownLatch(3);
        CountDownLatch[] blocker = occupyWorker(pool);

        try {
            state.setWorkerPriorityLevel(9);
            submitAndAssertQueued(pool, recordingTask("stamped-high", order, done, 0));

            // directive drops to 2 AFTER the first task queued — the
            // queued entry must NOT be re-prioritized
            state.setWorkerPriorityLevel(2);
            submitAndAssertQueued(pool, recordingTask("new-low-a", order, done, 0));
            submitAndAssertQueued(pool, recordingTask("new-low-b", order, done, 0));
        }
        finally {
            blocker[1].countDown();
            pool.shutdown(5_000L);
        }

        assertTrue(done.await(10L, TimeUnit.SECONDS), "all tasks must run");

        assertEquals(3, order.size());
        assertEquals("stamped-high", order.get(0), "already-queued level-9 entry must keep its stamped level");
        // the two level-2 submissions keep FIFO between themselves
        assertEquals("new-low-a", order.get(1));
        assertEquals("new-low-b", order.get(2));
    }

    // TESTS — default behavior regression: no adaptive module -> FIFO
    @Test
    public void testAbsentAdaptiveModuleIsStrictFifo() throws Exception {
        ModuleManager.removeModule(LxAdaptiveRuntimeStateInt.class);

        ExecutionWorkerPoolModule pool = newPool(1, 8);

        List<String> order = new CopyOnWriteArrayList<>();
        CountDownLatch done = new CountDownLatch(5);
        CountDownLatch[] blocker = occupyWorker(pool);

        try {
            for (int i = 0; i < 5; i++)
                submitAndAssertQueued(pool, recordingTask("task-" + i, order, done, 0));
        }
        finally {
            blocker[1].countDown();
            pool.shutdown(5_000L);
        }

        assertTrue(done.await(10L, TimeUnit.SECONDS), "all tasks must run");

        assertEquals(5, order.size());
        for (int i = 0; i < 5; i++)
            assertEquals("task-" + i, order.get(i), "default behavior must be pure FIFO");
    }

    @Test
    public void testAdaptiveSentinelLevelFallsBackToDefaultLane() throws Exception {
        ExecutionWorkerPoolModule pool = newPool(1, 8);
        FakeAdaptiveRuntimeState state = new FakeAdaptiveRuntimeState();
        storeAdaptiveState(state);

        List<String> order = new CopyOnWriteArrayList<>();
        CountDownLatch done = new CountDownLatch(3);
        CountDownLatch[] blocker = occupyWorker(pool);

        try {
            state.setWorkerPriorityLevel(8);
            submitAndAssertQueued(pool, recordingTask("high", order, done, 0));

            // <=0 sentinel -> default lane 5; two sentinel tasks must
            // keep pure FIFO within the default lane
            state.setWorkerPriorityLevel(0);
            submitAndAssertQueued(pool, recordingTask("default-a", order, done, 0));
            submitAndAssertQueued(pool, recordingTask("default-b", order, done, 0));
        }
        finally {
            blocker[1].countDown();
            pool.shutdown(5_000L);
        }

        assertTrue(done.await(10L, TimeUnit.SECONDS), "all tasks must run");

        assertEquals(3, order.size());
        assertEquals("high", order.get(0));
        assertEquals("default-a", order.get(1));
        assertEquals("default-b", order.get(2));
    }

    // TESTS — priorityHint precedence + clamping
    @Test
    public void testPriorityHintOverridesAdaptiveLevelAndClamps() throws Exception {
        ExecutionWorkerPoolModule pool = newPool(1, 8);
        FakeAdaptiveRuntimeState state = new FakeAdaptiveRuntimeState();
        storeAdaptiveState(state);
        state.setWorkerPriorityLevel(1);

        List<String> order = new CopyOnWriteArrayList<>();
        CountDownLatch done = new CountDownLatch(4);
        CountDownLatch[] blocker = occupyWorker(pool);

        try {
            // hint > 0 beats the adaptive level entirely
            submitAndAssertQueued(pool, recordingTask("adaptive-low", order, done, 0));
            submitAndAssertQueued(pool, recordingTask("hint-top", order, done, 10));

            // out-of-range hints clamp to the Thread scale
            submitAndAssertQueued(pool, recordingTask("hint-over", order, done, 99));

            // hint <= 0 -> falls back to the adaptive level (1)
            submitAndAssertQueued(pool, recordingTask("hint-neg", order, done, -4));
        }
        finally {
            blocker[1].countDown();
            pool.shutdown(5_000L);
        }

        assertTrue(done.await(10L, TimeUnit.SECONDS), "all tasks must run");

        assertEquals(4, order.size());
        // level-10 entries first, FIFO between them by submit order
        assertEquals("hint-top", order.get(0));
        assertEquals("hint-over", order.get(1));
        // level-1 entries (adaptive-low via hint=0, hint-neg via -4) FIFO
        assertEquals("adaptive-low", order.get(2));
        assertEquals("hint-neg", order.get(3));
    }

    // TESTS — AUD-001 rejection path unchanged under priority entries
    @Test
    public void testFullQueueRejectionUnchanged() throws Exception {
        ExecutionWorkerPoolModule pool = newPool(1, 2);

        CountDownLatch[] blocker = occupyWorker(pool);

        try {
            submitAndAssertQueued(pool, recordingTask("queued-1", new CopyOnWriteArrayList<String>(), new CountDownLatch(0), 9));
            submitAndAssertQueued(pool, recordingTask("queued-2", new CopyOnWriteArrayList<String>(), new CountDownLatch(0), 1));

            // queue at capacity -> atomic reject, never enqueue-then-throw
            ProcessingResult<Boolean> rejected = pool.submit(
                recordingTask("overflow", new CopyOnWriteArrayList<String>(), new CountDownLatch(0), 10)
            );

            assertFalse(rejected.getSuccess(), "overflow submit must be rejected");
            assertEquals(2, pool.getQueuedCount().getData().intValue());
        }
        finally {
            blocker[1].countDown();
            pool.shutdown(5_000L);
        }
    }

    // TESTS — concurrent producers, mixed levels: every task runs once
    @Test
    public void testConcurrentMixedPrioritySubmissionsAllRunOnce() throws Exception {
        ExecutionWorkerPoolModule pool = newPool(1, 32);
        FakeAdaptiveRuntimeState state = new FakeAdaptiveRuntimeState();
        storeAdaptiveState(state);
        state.setWorkerPriorityLevel(5);

        List<String> order = new CopyOnWriteArrayList<>();
        final int producers = 4;
        final int perProducer = 5;
        final CountDownLatch done = new CountDownLatch(producers * perProducer);
        CountDownLatch[] blocker = occupyWorker(pool);

        final AtomicInteger producerFailures = new AtomicInteger(0);

        try {
            List<Thread> threads = new CopyOnWriteArrayList<>();

            for (int p = 0; p < producers; p++) {
                final int producerId = p;
                Thread thread = new Thread(new Runnable() {
                    @Override
                    public void run() {
                        for (int i = 0; i < perProducer; i++) {
                            int hint = ((producerId + i) % 10) + 1;
                            ProcessingResult<Boolean> result = pool.submit(
                                recordingTask("p" + producerId + "-t" + i, order, done, hint)
                            );
                            if (!result.getSuccess())
                                producerFailures.incrementAndGet();
                        }
                    }
                });
                threads.add(thread);
                thread.start();
            }

            for (Thread thread : threads)
                thread.join(10_000L);
        }
        finally {
            blocker[1].countDown();
            pool.shutdown(5_000L);
        }

        assertTrue(done.await(15L, TimeUnit.SECONDS), "all submitted tasks must run");

        assertEquals(0, producerFailures.get(), "no submit may be rejected below capacity");
        assertEquals(producers * perProducer, order.size(), "every task must run exactly once");
        assertEquals(producers * perProducer, order.stream().distinct().count(), "no task may run twice");
    }
}
