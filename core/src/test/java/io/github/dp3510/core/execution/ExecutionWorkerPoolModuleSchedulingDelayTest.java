package io.github.dp3510.core.execution;
// java
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.execution.models.ExecutionTask;
import io.github.dp3510.core.execution.spi.ExecutionPermitInt;
import io.github.dp3510.core.interfaces.execution.LxAdaptiveRuntimeStateInt;
import io.github.dp3510.core.interfaces.execution.LxCancellationCheckpointInt;
import io.github.dp3510.core.interfaces.execution.LxCancellationTokenInt;
import io.github.dp3510.core.modules.ExecutionModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// adaptive-policy-targets s5 integration tests — SCHEDULING_DELAY effect
// path through ExecutionWorkerPoolModule.applyAdaptiveSchedulingDelay:
// every dequeued ExecutionTask parks up to the directive value in fixed
// 50 ms slices BEFORE permit acquisition. Deterministic driving: the
// worker is known to be inside the delay via LxCancellationCheckpointInt
// hooks counting "adaptive-scheduling-delay" checkpoint locations on a
// real ExecutionCancellationToken — no fixed sleeps to guess slice
// boundaries; the only real-time waits are bounded latch awaits.
public class ExecutionWorkerPoolModuleSchedulingDelayTest {

    // SUPPORT
    private static final long DELAY_SLICE_MILLIS = 50L;
    private static final String DELAY_CHECKPOINT_LOCATION = "adaptive-scheduling-delay";

    private LxAdaptiveRuntimeStateInt originalAdaptiveRuntimeState;
    private final List<ExecutionWorkerPoolModule> createdPools = new CopyOnWriteArrayList<>();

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

        for (int i = 0; i < this.createdPools.size(); i++)
            this.createdPools.get(i).shutdown(5_000L);

        this.createdPools.clear();
    }

    private ExecutionWorkerPoolModule newPool(
        int maxConcurrency,
        int queueCapacity
    ) {
        ExecutionWorkerPoolModule pool = new ExecutionWorkerPoolModule(newExecutionModule(maxConcurrency, queueCapacity));
        this.createdPools.add(pool);
        return pool;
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

    // fake adaptive state — only getSchedulingDelayMillis is meaningful;
    // every other getter returns the unconstrained sentinel. The delay
    // value and the getter-failure flag are volatile/atomic so tests can
    // mutate them from the worker thread (snapshot) or the test thread
    // (helper-failure probe)
    private static final class FakeAdaptiveRuntimeState implements LxAdaptiveRuntimeStateInt {

        private volatile int schedulingDelayMillis;
        private final AtomicBoolean failDelayGetter;

        private FakeAdaptiveRuntimeState() {
            this.schedulingDelayMillis = 0;
            this.failDelayGetter = new AtomicBoolean(false);
        }

        void setSchedulingDelayMillis(
            int delayMillis
        ) {
            this.schedulingDelayMillis = delayMillis;
        }

        void setFailDelayGetter(
            boolean fail
        ) {
            this.failDelayGetter.set(fail);
        }

        @Override
        public int getConcurrencyCeiling() { return 0; }
        @Override
        public int getWorkerPriorityLevel() { return 0; }
        @Override
        public int getSchedulingDelayMillis() {
            if (this.failDelayGetter.get())
                throw new RuntimeException("injected scheduling-delay getter failure");

            return this.schedulingDelayMillis;
        }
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

    // checkpoint hook that counts "adaptive-scheduling-delay" locations
    // and counts down `inDelay` once `threshold` slices have STARTED —
    // reaching threshold >= 2 proves at least one full 50 ms park slice
    // completed, i.e. the worker is verifiably inside the delay
    private static LxCancellationCheckpointInt delayCheckpointCounter(
        AtomicInteger adaptiveCheckpoints,
        int threshold,
        CountDownLatch inDelay
    ) {
        return new LxCancellationCheckpointInt() {
            @Override
            public void onCheckpoint(
                String location
            ) {
                if (!DELAY_CHECKPOINT_LOCATION.equals(location))
                    return;

                if (adaptiveCheckpoints.incrementAndGet() >= threshold)
                    inDelay.countDown();
            }
        };
    }

    private static ExecutionTask taskRecordingStart(
        String ownerId,
        String description,
        AtomicLong startNanos,
        CountDownLatch done
    ) {
        return new ExecutionTask(ownerId, description, new Runnable() {
            @Override
            public void run() {
                startNanos.set(System.nanoTime());
                done.countDown();
            }
        });
    }

    private static void assertSubmitted(
        ProcessingResult<Boolean> result,
        String description
    ) {
        assertTrue(result.getSuccess(), "task [" + description + "] must be accepted: " + result.getMessage());
    }

    // TESTS — disarmed paths: absent module and armed-with-zero are
    // identical: the task runs immediately and both counters stay 0
    // (the normal-load zero-added-latency acceptance criterion)
    @Test
    public void testAbsentAdaptiveModuleRunsImmediatelyWithZeroCounters() throws Exception {
        ModuleManager.removeModule(LxAdaptiveRuntimeStateInt.class);

        ExecutionWorkerPoolModule pool = newPool(2, 8);

        AtomicLong startNanos = new AtomicLong(0L);
        CountDownLatch done = new CountDownLatch(1);
        long submitNanos = System.nanoTime();

        assertSubmitted(pool.submit(taskRecordingStart("absent-owner", "absent-delay-task", startNanos, done)), "absent-delay-task");

        assertTrue(done.await(5L, TimeUnit.SECONDS), "task must run");

        long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(startNanos.get() - submitNanos);
        assertTrue(elapsedMillis < 2_000L, "disarmed task must not be delayed, elapsed [" + elapsedMillis + "] ms");
        assertEquals(0L, pool.fetchAdaptiveDelayedTaskCount(), "no task may be counted as delayed while disarmed");
        assertEquals(0L, pool.fetchAdaptiveDelayNanos(), "no delay nanos may accrue while disarmed");
    }

    @Test
    public void testZeroDelayRunsImmediatelyWithZeroCounters() throws Exception {
        FakeAdaptiveRuntimeState state = new FakeAdaptiveRuntimeState();
        state.setSchedulingDelayMillis(0);
        storeAdaptiveState(state);

        ExecutionWorkerPoolModule pool = newPool(2, 8);

        AtomicLong startNanos = new AtomicLong(0L);
        CountDownLatch done = new CountDownLatch(1);
        long submitNanos = System.nanoTime();

        assertSubmitted(pool.submit(taskRecordingStart("zero-owner", "zero-delay-task", startNanos, done)), "zero-delay-task");

        assertTrue(done.await(5L, TimeUnit.SECONDS), "task must run");

        long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(startNanos.get() - submitNanos);
        assertTrue(elapsedMillis < 2_000L, "zero-delay task must not be delayed, elapsed [" + elapsedMillis + "] ms");
        assertEquals(0L, pool.fetchAdaptiveDelayedTaskCount());
        assertEquals(0L, pool.fetchAdaptiveDelayNanos());
    }

    // TESTS — armed delay: the worker thread is occupied BEFORE permit
    // acquisition, so the task start is genuinely pushed out by ~the
    // directive value and the delayed-task counter records exactly one
    @Test
    public void testSchedulingDelayThrottlesTaskStartAndCountsDelay() throws Exception {
        FakeAdaptiveRuntimeState state = new FakeAdaptiveRuntimeState();
        state.setSchedulingDelayMillis(150);
        storeAdaptiveState(state);

        ExecutionWorkerPoolModule pool = newPool(2, 8);

        AtomicLong startNanos = new AtomicLong(0L);
        CountDownLatch done = new CountDownLatch(1);
        long submitNanos = System.nanoTime();

        assertSubmitted(pool.submit(taskRecordingStart("delay-owner", "delayed-task", startNanos, done)), "delayed-task");

        assertTrue(done.await(10L, TimeUnit.SECONDS), "task must run after the delay");

        long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(startNanos.get() - submitNanos);
        // delay is 150 ms in 50 ms slices -> >= ~120 ms lower bound
        // (3 slices), generous upper bound proves it is not re-armed
        assertTrue(elapsedMillis >= 120L, "task must wait ~the directive delay, elapsed [" + elapsedMillis + "] ms");
        assertTrue(elapsedMillis < 5_000L, "task must not overshoot the delay bound, elapsed [" + elapsedMillis + "] ms");

        assertEquals(1L, pool.fetchAdaptiveDelayedTaskCount(), "exactly one task must be counted as delayed");

        long delayNanos = pool.fetchAdaptiveDelayNanos();
        assertTrue(delayNanos >= TimeUnit.MILLISECONDS.toNanos(100L), "recorded delay nanos must reflect the real park, got [" + delayNanos + "]");
        assertTrue(delayNanos < TimeUnit.SECONDS.toNanos(10L), "recorded delay nanos must stay bounded, got [" + delayNanos + "]");
    }

    // TESTS — queue contention: a ceiling-1 pool parks the delayed task
    // in the QUEUE behind a blocker; once dequeued it still pays the
    // full delay (delay is post-dequeue, not post-submit)
    @Test
    public void testDelayAppliesAfterQueueContention() throws Exception {
        FakeAdaptiveRuntimeState state = new FakeAdaptiveRuntimeState();
        state.setSchedulingDelayMillis(0);
        storeAdaptiveState(state);

        ExecutionWorkerPoolModule pool = newPool(1, 8);

        final CountDownLatch blockerStarted = new CountDownLatch(1);
        final CountDownLatch releaseBlocker = new CountDownLatch(1);

        assertSubmitted(pool.submit(new ExecutionTask("blocker-owner", "blocker", new Runnable() {
            @Override
            public void run() {
                blockerStarted.countDown();
                try {
                    releaseBlocker.await(10L, TimeUnit.SECONDS);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        })), "blocker");

        assertTrue(blockerStarted.await(5L, TimeUnit.SECONDS), "worker must enter the blocker");

        // arm the delay only after the blocker is running so the
        // blocker itself stays disarmed
        state.setSchedulingDelayMillis(200);

        AtomicLong startNanos = new AtomicLong(0L);
        CountDownLatch done = new CountDownLatch(1);
        assertSubmitted(pool.submit(taskRecordingStart("queued-owner", "queued-delayed-task", startNanos, done)), "queued-delayed-task");

        long releaseNanos = System.nanoTime();
        releaseBlocker.countDown();

        assertTrue(done.await(10L, TimeUnit.SECONDS), "queued task must run after the delay");

        long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(startNanos.get() - releaseNanos);
        assertTrue(elapsedMillis >= 120L, "dequeued task must still pay the delay, elapsed [" + elapsedMillis + "] ms");
        assertEquals(1L, pool.fetchAdaptiveDelayedTaskCount());
    }

    // TESTS — cancel during delay: the owner token's awaitCheckpoint is
    // woken by requestCancellation, the delay exits EARLY (well before
    // the 1000 ms directive) and the task still runs exactly once with
    // its own checkpoint observing the cancellation (the pool-level
    // analogue of the terminal CANCELLED convention)
    @Test
    public void testCancelDuringDelayExitsEarlyAndRunsTaskOnce() throws Exception {
        FakeAdaptiveRuntimeState state = new FakeAdaptiveRuntimeState();
        state.setSchedulingDelayMillis(1_000);
        storeAdaptiveState(state);

        ExecutionWorkerPoolModule pool = newPool(2, 8);

        ExecutionCancellationToken token = new ExecutionCancellationToken("cancel-owner", null);
        assertTrue(pool.registerOwnerToken("cancel-owner", token).getSuccess());

        AtomicInteger adaptiveCheckpoints = new AtomicInteger(0);
        CountDownLatch inDelay = new CountDownLatch(1);
        token.registerCheckpoint(delayCheckpointCounter(adaptiveCheckpoints, 3, inDelay));

        AtomicInteger runCount = new AtomicInteger(0);
        AtomicBoolean cancelledSeenByTask = new AtomicBoolean(false);
        CountDownLatch done = new CountDownLatch(1);
        AtomicLong startNanos = new AtomicLong(0L);
        long submitNanos = System.nanoTime();

        assertSubmitted(pool.submit(new ExecutionTask("cancel-owner", "cancelled-delay-task", new Runnable() {
            @Override
            public void run() {
                startNanos.set(System.nanoTime());
                runCount.incrementAndGet();
                // the task's own checkpoint observes the cancel — the
                // same signal that produces terminal CANCELLED in the
                // scheduler path
                cancelledSeenByTask.set(!token.checkpoint("test-task-body"));
                done.countDown();
            }
        })), "cancelled-delay-task");

        assertTrue(inDelay.await(5L, TimeUnit.SECONDS), "worker must reach the adaptive delay");

        assertTrue(token.requestCancellation("test-cancel", false).getSuccess(), "cancellation must be requested");

        assertTrue(done.await(5L, TimeUnit.SECONDS), "task must still run after the delay exits early");

        long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(startNanos.get() - submitNanos);
        assertTrue(elapsedMillis < 900L, "cancel must exit the delay well before the 1000 ms directive, elapsed [" + elapsedMillis + " ms]");
        assertEquals(1, runCount.get(), "the task must run exactly once");
        assertTrue(cancelledSeenByTask.get(), "the task's own checkpoint must observe the cancellation");
        // >= 2 completed slices before the cancel -> exactly one delayed
        // task recorded with a bounded partial delay
        assertEquals(1L, pool.fetchAdaptiveDelayedTaskCount());
        assertTrue(pool.fetchAdaptiveDelayNanos() < TimeUnit.SECONDS.toNanos(5L));

        assertTrue(pool.unregisterOwnerToken("cancel-owner").getSuccess());
    }

    // TESTS — interrupt during delay (token path): interrupting the
    // worker thread makes awaitCheckpoint restore the interrupt flag
    // and return an error result; the delay breaks, the flag stays set
    // through permit acquisition, and the task still runs
    @Test
    public void testInterruptDuringDelayViaTokenPathRestoresFlagAndRunsTask() throws Exception {
        FakeAdaptiveRuntimeState state = new FakeAdaptiveRuntimeState();
        state.setSchedulingDelayMillis(0);
        storeAdaptiveState(state);

        ExecutionWorkerPoolModule pool = newPool(1, 8);

        final AtomicReference<Thread> workerThread = new AtomicReference<>();
        final CountDownLatch blockerStarted = new CountDownLatch(1);
        final CountDownLatch releaseBlocker = new CountDownLatch(1);

        assertSubmitted(pool.submit(new ExecutionTask("blocker-owner", "blocker", new Runnable() {
            @Override
            public void run() {
                workerThread.set(Thread.currentThread());
                blockerStarted.countDown();
                try {
                    releaseBlocker.await(10L, TimeUnit.SECONDS);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        })), "blocker");

        assertTrue(blockerStarted.await(5L, TimeUnit.SECONDS), "worker must enter the blocker");

        state.setSchedulingDelayMillis(2_000);

        ExecutionCancellationToken token = new ExecutionCancellationToken("interrupt-owner", null);
        assertTrue(pool.registerOwnerToken("interrupt-owner", token).getSuccess());

        AtomicInteger adaptiveCheckpoints = new AtomicInteger(0);
        CountDownLatch inDelay = new CountDownLatch(1);
        token.registerCheckpoint(delayCheckpointCounter(adaptiveCheckpoints, 3, inDelay));

        AtomicBoolean interruptedSeenByTask = new AtomicBoolean(false);
        CountDownLatch done = new CountDownLatch(1);
        AtomicLong startNanos = new AtomicLong(0L);
        long submitNanos = System.nanoTime();

        assertSubmitted(pool.submit(new ExecutionTask("interrupt-owner", "interrupted-delay-task", new Runnable() {
            @Override
            public void run() {
                startNanos.set(System.nanoTime());
                interruptedSeenByTask.set(Thread.currentThread().isInterrupted());
                done.countDown();
            }
        })), "interrupted-delay-task");

        // release the blocker so the single worker dequeues the delayed
        // task, then wait until it is verifiably inside the delay
        releaseBlocker.countDown();
        assertTrue(inDelay.await(5L, TimeUnit.SECONDS), "worker must reach the adaptive delay");

        Thread worker = workerThread.get();
        assertNotNull(worker, "the blocker must have captured the worker thread");
        worker.interrupt();

        assertTrue(done.await(5L, TimeUnit.SECONDS), "task must still run after the interrupt");

        long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(startNanos.get() - submitNanos);
        assertTrue(elapsedMillis < 1_900L, "interrupt must exit the delay before the 2000 ms directive, elapsed [" + elapsedMillis + " ms]");
        assertTrue(interruptedSeenByTask.get(), "the interrupt flag must be restored and observable inside the task");

        assertTrue(pool.unregisterOwnerToken("interrupt-owner").getSuccess());
    }

    // TESTS — interrupt during delay (no-token Thread.sleep path): an
    // owner without a registered token parks via Thread.sleep slices;
    // interrupting the worker restores the flag and exits the delay.
    // The worker is known to be inside the delay because the interrupt
    // lands ~250 ms into a 3000 ms directive (>= 5 full slices of
    // margin on both sides — even heavy scheduling jitter cannot push
    // it outside the delay window)
    @Test
    public void testInterruptDuringDelayNoTokenPathRestoresFlagAndRunsTask() throws Exception {
        FakeAdaptiveRuntimeState state = new FakeAdaptiveRuntimeState();
        state.setSchedulingDelayMillis(0);
        storeAdaptiveState(state);

        ExecutionWorkerPoolModule pool = newPool(1, 8);

        final AtomicReference<Thread> workerThread = new AtomicReference<>();
        final CountDownLatch blockerStarted = new CountDownLatch(1);
        final CountDownLatch releaseBlocker = new CountDownLatch(1);

        assertSubmitted(pool.submit(new ExecutionTask("blocker-owner", "blocker", new Runnable() {
            @Override
            public void run() {
                workerThread.set(Thread.currentThread());
                blockerStarted.countDown();
                try {
                    releaseBlocker.await(10L, TimeUnit.SECONDS);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        })), "blocker");

        assertTrue(blockerStarted.await(5L, TimeUnit.SECONDS), "worker must enter the blocker");

        state.setSchedulingDelayMillis(3_000);

        AtomicBoolean interruptedSeenByTask = new AtomicBoolean(false);
        CountDownLatch done = new CountDownLatch(1);
        AtomicLong startNanos = new AtomicLong(0L);
        long submitNanos = System.nanoTime();

        assertSubmitted(pool.submit(new ExecutionTask("no-token-owner", "no-token-interrupted-task", new Runnable() {
            @Override
            public void run() {
                startNanos.set(System.nanoTime());
                interruptedSeenByTask.set(Thread.currentThread().isInterrupted());
                done.countDown();
            }
        })), "no-token-interrupted-task");

        releaseBlocker.countDown();

        // bounded settle window: the worker must dequeue and park
        // several 50 ms slices before the interrupt arrives
        Thread.sleep(6L * DELAY_SLICE_MILLIS);

        Thread worker = workerThread.get();
        assertNotNull(worker, "the blocker must have captured the worker thread");
        worker.interrupt();

        assertTrue(done.await(5L, TimeUnit.SECONDS), "task must still run after the interrupt");

        long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(startNanos.get() - submitNanos);
        assertTrue(elapsedMillis < 2_900L, "interrupt must exit the delay before the 3000 ms directive, elapsed [" + elapsedMillis + " ms]");
        assertTrue(interruptedSeenByTask.get(), "the interrupt flag must be restored and observable inside the task");
    }

    // TESTS — shutdown during delay: the shutdownFlag pre-check exits
    // the park within one 50 ms slice of shutdown initiation, the task
    // still runs, and the pool drains normally — total time is bounded
    // far below the remaining 5000 ms directive
    @Test
    public void testShutdownDuringDelayExitsWithinSliceAndDrains() throws Exception {
        FakeAdaptiveRuntimeState state = new FakeAdaptiveRuntimeState();
        state.setSchedulingDelayMillis(5_000);
        storeAdaptiveState(state);

        ExecutionWorkerPoolModule pool = newPool(2, 8);

        ExecutionCancellationToken token = new ExecutionCancellationToken("shutdown-owner", null);
        assertTrue(pool.registerOwnerToken("shutdown-owner", token).getSuccess());

        AtomicInteger adaptiveCheckpoints = new AtomicInteger(0);
        CountDownLatch inDelay = new CountDownLatch(1);
        token.registerCheckpoint(delayCheckpointCounter(adaptiveCheckpoints, 3, inDelay));

        AtomicInteger runCount = new AtomicInteger(0);
        CountDownLatch done = new CountDownLatch(1);

        assertSubmitted(pool.submit(new ExecutionTask("shutdown-owner", "shutdown-delay-task", new Runnable() {
            @Override
            public void run() {
                runCount.incrementAndGet();
                done.countDown();
            }
        })), "shutdown-delay-task");

        assertTrue(inDelay.await(5L, TimeUnit.SECONDS), "worker must reach the adaptive delay");

        long shutdownNanos = System.nanoTime();
        ProcessingResult<Boolean> shutdownResult = pool.shutdown(10_000L);
        long shutdownElapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - shutdownNanos);

        assertTrue(shutdownResult.getSuccess(), "the pool must drain cleanly: " + shutdownResult.getMessage());
        assertTrue(done.await(5L, TimeUnit.SECONDS), "the delayed task must still run during shutdown");
        assertEquals(1, runCount.get(), "the task must run exactly once");
        assertTrue(shutdownElapsedMillis < 2_000L,
            "shutdown must exit the delay within ~one slice, not wait out the 5000 ms directive; elapsed [" + shutdownElapsedMillis + " ms]");
    }

    // TESTS — snapshot semantics: the delay value is read ONCE at
    // dequeue; mutating the fake mid-delay neither shortens (800 -> 50)
    // nor extends (800 -> 30000) the in-flight park. The mutation is
    // driven deterministically by the checkpoint hook on the 3rd
    // adaptive-scheduling-delay slice
    @Test
    public void testDelaySnapshotIsFixedAtDequeue() throws Exception {
        FakeAdaptiveRuntimeState state = new FakeAdaptiveRuntimeState();
        state.setSchedulingDelayMillis(800);
        storeAdaptiveState(state);

        ExecutionWorkerPoolModule pool = newPool(1, 8);

        // phase A — shrink mid-delay: must NOT shorten the park
        ExecutionCancellationToken tokenA = new ExecutionCancellationToken("snap-a", null);
        assertTrue(pool.registerOwnerToken("snap-a", tokenA).getSuccess());

        AtomicInteger checkpointsA = new AtomicInteger(0);
        CountDownLatch inDelayA = new CountDownLatch(1);
        tokenA.registerCheckpoint(new LxCancellationCheckpointInt() {
            @Override
            public void onCheckpoint(
                String location
            ) {
                if (!DELAY_CHECKPOINT_LOCATION.equals(location))
                    return;

                if (checkpointsA.incrementAndGet() == 3)
                    state.setSchedulingDelayMillis(50);
            }
        });

        AtomicLong startA = new AtomicLong(0L);
        CountDownLatch doneA = new CountDownLatch(1);
        long submitA = System.nanoTime();

        assertSubmitted(pool.submit(taskRecordingStart("snap-a", "snapshot-shrink-task", startA, doneA)), "snapshot-shrink-task");
        assertTrue(doneA.await(10L, TimeUnit.SECONDS), "phase A task must run");

        long elapsedA = TimeUnit.NANOSECONDS.toMillis(startA.get() - submitA);
        assertTrue(elapsedA >= 600L, "a mid-delay directive shrink must not shorten the in-flight delay, elapsed [" + elapsedA + " ms]");

        // phase B — grow mid-delay: must NOT extend the park
        state.setSchedulingDelayMillis(800);

        ExecutionCancellationToken tokenB = new ExecutionCancellationToken("snap-b", null);
        assertTrue(pool.registerOwnerToken("snap-b", tokenB).getSuccess());

        AtomicInteger checkpointsB = new AtomicInteger(0);
        CountDownLatch inDelayB = new CountDownLatch(1);
        tokenB.registerCheckpoint(new LxCancellationCheckpointInt() {
            @Override
            public void onCheckpoint(
                String location
            ) {
                if (!DELAY_CHECKPOINT_LOCATION.equals(location))
                    return;

                if (checkpointsB.incrementAndGet() == 3) {
                    state.setSchedulingDelayMillis(30_000);
                    inDelayB.countDown();
                }
            }
        });

        AtomicLong startB = new AtomicLong(0L);
        CountDownLatch doneB = new CountDownLatch(1);
        long submitB = System.nanoTime();

        assertSubmitted(pool.submit(taskRecordingStart("snap-b", "snapshot-grow-task", startB, doneB)), "snapshot-grow-task");
        assertTrue(doneB.await(10L, TimeUnit.SECONDS), "phase B task must run without waiting out the grown directive");

        long elapsedB = TimeUnit.NANOSECONDS.toMillis(startB.get() - submitB);
        assertTrue(elapsedB >= 600L, "phase B must still pay the original delay, elapsed [" + elapsedB + " ms]");
        assertTrue(elapsedB < 4_000L, "a mid-delay directive growth must not extend the in-flight delay, elapsed [" + elapsedB + " ms]");

        assertEquals(2L, pool.fetchAdaptiveDelayedTaskCount(), "both snapshot tasks must be counted as delayed");

        assertTrue(pool.unregisterOwnerToken("snap-a").getSuccess());
        assertTrue(pool.unregisterOwnerToken("snap-b").getSuccess());
    }

    // TESTS — fail-open: a throwing scheduling-delay getter is caught,
    // logged as EXCEPTION and the task runs undelayed — a scheduling
    // delay can never kill a task
    @Test
    public void testDelayHelperFailureRunsTaskUndelayed() throws Exception {
        FakeAdaptiveRuntimeState state = new FakeAdaptiveRuntimeState();
        state.setSchedulingDelayMillis(500);
        state.setFailDelayGetter(true);
        storeAdaptiveState(state);

        ExecutionWorkerPoolModule pool = newPool(2, 8);

        AtomicInteger runCount = new AtomicInteger(0);
        CountDownLatch done = new CountDownLatch(1);
        AtomicLong startNanos = new AtomicLong(0L);
        long submitNanos = System.nanoTime();

        assertSubmitted(pool.submit(new ExecutionTask("fail-owner", "fail-delay-task", new Runnable() {
            @Override
            public void run() {
                startNanos.set(System.nanoTime());
                runCount.incrementAndGet();
                done.countDown();
            }
        })), "fail-delay-task");

        assertTrue(done.await(5L, TimeUnit.SECONDS), "the task must run even when the delay helper throws");

        long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(startNanos.get() - submitNanos);
        assertTrue(elapsedMillis < 2_000L, "a failed delay helper must not delay the task, elapsed [" + elapsedMillis + " ms]");
        assertEquals(1, runCount.get(), "the task must run exactly once");
        assertEquals(0L, pool.fetchAdaptiveDelayedTaskCount(), "a failed delay must not be counted");
        assertEquals(0L, pool.fetchAdaptiveDelayNanos(), "a failed delay must not accrue nanos");
    }

    // TESTS — granularity: the delay is per submitted ExecutionTask —
    // one task pays one delay, N tasks pay N delays (counter proof)
    @Test
    public void testEachSubmittedTaskPaysDelay() throws Exception {
        FakeAdaptiveRuntimeState state = new FakeAdaptiveRuntimeState();
        state.setSchedulingDelayMillis(150);
        storeAdaptiveState(state);

        ExecutionWorkerPoolModule pool = newPool(2, 8);

        // single task -> exactly one delay
        CountDownLatch first = new CountDownLatch(1);
        assertSubmitted(pool.submit(taskRecordingStart("granular-owner", "single-task", new AtomicLong(0L), first)), "single-task");
        assertTrue(first.await(10L, TimeUnit.SECONDS), "single task must run");
        assertEquals(1L, pool.fetchAdaptiveDelayedTaskCount(), "one submitted task must record one delay");

        // N concurrent tasks -> N delays
        final int parallel = 3;
        CountDownLatch all = new CountDownLatch(parallel);

        for (int i = 0; i < parallel; i++)
            assertSubmitted(pool.submit(taskRecordingStart("granular-owner", "parallel-task-" + i, new AtomicLong(0L), all)), "parallel-task-" + i);

        assertTrue(all.await(15L, TimeUnit.SECONDS), "all parallel tasks must run");
        assertEquals(1L + parallel, pool.fetchAdaptiveDelayedTaskCount(), "every submitted task must record its own delay");
    }

    // TESTS — permit-acquisition interaction: the delay runs BEFORE
    // permit acquisition, so a delayed task holds NO permit units while
    // parked. Ceiling 2 with a blocker holding one permit leaves one
    // free unit; a probe acquisition DURING the delayed task's park
    // (proven in-delay via the checkpoint latch) must succeed, and the
    // delayed task then composes delay + permit wait honestly
    @Test
    public void testDelayedTaskHoldsNoPermitUnits() throws Exception {
        FakeAdaptiveRuntimeState state = new FakeAdaptiveRuntimeState();
        state.setSchedulingDelayMillis(0);
        storeAdaptiveState(state);

        ExecutionWorkerPoolModule pool = newPool(2, 8);

        final CountDownLatch blockerStarted = new CountDownLatch(1);
        final CountDownLatch releaseBlocker = new CountDownLatch(1);

        // blocker occupies worker 1 and holds 1 of the 2 permit units
        // for the whole probe window
        assertSubmitted(pool.submit(new ExecutionTask("blocker-owner", "permit-blocker", new Runnable() {
            @Override
            public void run() {
                blockerStarted.countDown();
                try {
                    releaseBlocker.await(10L, TimeUnit.SECONDS);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        })), "permit-blocker");

        assertTrue(blockerStarted.await(5L, TimeUnit.SECONDS), "worker must enter the blocker");

        state.setSchedulingDelayMillis(400);

        ExecutionCancellationToken token = new ExecutionCancellationToken("permit-delay-owner", null);
        assertTrue(pool.registerOwnerToken("permit-delay-owner", token).getSuccess());

        AtomicInteger adaptiveCheckpoints = new AtomicInteger(0);
        CountDownLatch inDelay = new CountDownLatch(1);
        token.registerCheckpoint(delayCheckpointCounter(adaptiveCheckpoints, 3, inDelay));

        AtomicLong startNanos = new AtomicLong(0L);
        CountDownLatch done = new CountDownLatch(1);
        long submitNanos = System.nanoTime();

        assertSubmitted(pool.submit(taskRecordingStart("permit-delay-owner", "permit-delayed-task", startNanos, done)), "permit-delayed-task");

        assertTrue(inDelay.await(5L, TimeUnit.SECONDS), "worker must reach the adaptive delay");

        // probe WHILE the delayed task is parked: the single remaining
        // permit unit must still be grantable — the delayed task holds
        // nothing before acquisition
        ProcessingResult<ExecutionPermitInt> probe = pool.acquirePermit("probe-owner", 1);
        assertTrue(probe.getSuccess(), "a permit must be grantable while another task is inside the scheduling delay — the delay holds no permit units");
        assertTrue(pool.releasePermit(probe.getData()).getSuccess());

        releaseBlocker.countDown();

        assertTrue(done.await(10L, TimeUnit.SECONDS), "the delayed task must run once the permit frees");

        long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(startNanos.get() - submitNanos);
        assertTrue(elapsedMillis >= 300L, "the task must still pay its delay before permit acquisition, elapsed [" + elapsedMillis + " ms]");
        assertEquals(1L, pool.fetchAdaptiveDelayedTaskCount());

        assertTrue(pool.unregisterOwnerToken("permit-delay-owner").getSuccess());
    }

    // TESTS — s7 delay + priority independence: the SCHEDULING_DELAY
    // directive is GLOBAL (one value per dequeue, no per-level
    // exemption), so a high-priority queue entry still pays the full
    // delay — priority changes DEQUEUE order, never the delay itself.
    // Deterministic driving: blocker occupies the single worker while
    // a low-hint and a high-hint task queue; on release the high-hint
    // task dequeues FIRST (s3 ordering) yet its start is still >= the
    // delay bound after the blocker release, and BOTH tasks are
    // counted as delayed
    @Test
    public void testHighPriorityTaskStillPaysGlobalDelay() throws Exception {
        FakeAdaptiveRuntimeState state = new FakeAdaptiveRuntimeState();
        state.setSchedulingDelayMillis(0);
        storeAdaptiveState(state);

        ExecutionWorkerPoolModule pool = newPool(1, 8);

        // occupy the single worker — armed with delay 0 so the blocker
        // itself is NOT counted; the delay is armed only after the
        // blocker is verifiably inside run() (dequeue-time snapshot
        // semantics: already-dequeued work is unaffected)
        final CountDownLatch blockerStarted = new CountDownLatch(1);
        final CountDownLatch releaseBlocker = new CountDownLatch(1);
        final AtomicLong releaseNanos = new AtomicLong(0L);

        assertSubmitted(pool.submit(new ExecutionTask("prio-delay-owner", "blocker", new Runnable() {
            @Override
            public void run() {
                blockerStarted.countDown();
                try {
                    releaseBlocker.await(10L, TimeUnit.SECONDS);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }, 0)), "blocker");

        assertTrue(blockerStarted.await(5L, TimeUnit.SECONDS), "worker must enter the blocker");

        // arm the global delay now — only subsequently dequeued tasks
        // (low/high) pay it
        state.setSchedulingDelayMillis(150);

        // queue low-hint FIRST then high-hint — the high-hint entry
        // must dequeue first once the worker frees (s3 lane order)
        final List<String> order = new CopyOnWriteArrayList<>();
        final CountDownLatch lowDone = new CountDownLatch(1);
        final CountDownLatch highDone = new CountDownLatch(1);
        final AtomicLong highStartNanos = new AtomicLong(0L);
        final AtomicLong lowStartNanos = new AtomicLong(0L);

        assertSubmitted(pool.submit(new ExecutionTask("prio-delay-owner", "low-task", new Runnable() {
            @Override
            public void run() {
                lowStartNanos.set(System.nanoTime());
                order.add("low");
                lowDone.countDown();
            }
        }, 1)), "low-task");

        assertSubmitted(pool.submit(new ExecutionTask("prio-delay-owner", "high-task", new Runnable() {
            @Override
            public void run() {
                highStartNanos.set(System.nanoTime());
                order.add("high");
                highDone.countDown();
            }
        }, 10)), "high-task");

        releaseNanos.set(System.nanoTime());
        releaseBlocker.countDown();

        assertTrue(highDone.await(10L, TimeUnit.SECONDS), "high-priority task must run");
        assertTrue(lowDone.await(10L, TimeUnit.SECONDS), "low-priority task must run");

        // s3 ordering held: the level-10 entry dequeued before level-1
        assertEquals(List.of("high", "low"), order,
            "priority ordering must be unaffected by the scheduling delay");

        // ...but the delay is global: the FIRST dequeued (high) task
        // still parked ~150 ms before its runnable ran — measured from
        // the blocker release, a generous lower bound (dequeue itself
        // is prompt on an idle worker)
        long highDelayMillis = TimeUnit.NANOSECONDS.toMillis(highStartNanos.get() - releaseNanos.get());
        assertTrue(highDelayMillis >= 120L,
            "a high-priority task must still pay the global scheduling delay, observed [" + highDelayMillis + " ms]");
        assertTrue(highDelayMillis < 5_000L,
            "the delay must stay bounded, observed [" + highDelayMillis + " ms]");

        // both dequeued tasks paid their own delay
        assertEquals(2L, pool.fetchAdaptiveDelayedTaskCount(),
            "every dequeued task pays the global delay regardless of priority");
    }
}
