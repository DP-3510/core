package io.github.dp3510.core.execution;

// java
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
import org.junit.jupiter.api.Test;
// core
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.execution.models.BatchDistributionMode;
import io.github.dp3510.core.execution.models.DataStrategyType;
import io.github.dp3510.core.execution.models.ExecutionStrategyType;
import io.github.dp3510.core.execution.models.ExecutionTask;
import io.github.dp3510.core.execution.models.TaskRun;
import io.github.dp3510.core.execution.models.TaskRunOutcome;
import io.github.dp3510.core.execution.models.TaskRunState;
import io.github.dp3510.core.execution.models.TaskSchedulingMode;
import io.github.dp3510.core.execution.models.WorkloadOutcome;
import io.github.dp3510.core.execution.models.WorkloadRun;
import io.github.dp3510.core.execution.models.WorkloadRunResult;
import io.github.dp3510.core.execution.spi.ExecutionPermitInt;
import io.github.dp3510.core.execution.spi.WorkerPoolInt;
import io.github.dp3510.core.interfaces.execution.LxCancellationCheckpointInt;
import io.github.dp3510.core.interfaces.execution.LxCancellationTokenInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionListenerInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionProfileInt;
import io.github.dp3510.core.interfaces.performance.LxPerformanceConstraintsInt;
import io.github.dp3510.core.interfaces.configuration.LxWorkloadConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadContextInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionMetricsInt;
import io.github.dp3510.core.interfaces.progress.LxProgressSessionInt;
import io.github.dp3510.core.modules.ExecutionModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
// own

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

public class ExecutionWorkerPoolAndSchedulerTest {

    // HELPERS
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
        int maxConcurrency
    ) {
        return new ExecutionWorkerPoolModule(newExecutionModule(maxConcurrency, 16));
    }

    // F18 — bounded permit wait module: same defaults as
    // newExecutionModule but with EXECUTION_MODULE_PERMIT_WAIT_ENABLED
    private static ExecutionModule newBoundedWaitExecutionModule(
        int maxConcurrency,
        int queueCapacity,
        long permitWaitMillis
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
            0L,
            250L,
            true,
            60000L,
            true,
            permitWaitMillis
        );
    }

    private static LxExecutionProfileInt newProfile(
        ExecutionStrategyType strategy
    ) {
        return new io.github.dp3510.core.execution.models.ExecutionProfile(
            1, 1, 1, 1, 1,
            DataStrategyType.SHARED_READ_ONLY,
            null,
            false, false, false,
            -1L, 0L, 0L,
            null,
            1, -1,
            BatchDistributionMode.DYNAMIC,
            false,
            TaskSchedulingMode.SEQUENTIAL,
            strategy,
            0, 0L, 0.0,
            false,
            0L,
            true,
            0L
        );
    }

    private static WorkloadRun newWorkloadRun(
        String runId,
        int taskCount,
        LxExecutionProfileInt profile
    ) {
        WorkloadRun run = new WorkloadRun(runId, new FakeWorkload());

        for (int i = 0; i < taskCount; i++) {
            TaskRun taskRun = new TaskRun("task-run-" + runId + "-" + i, i, null, run);

            if (profile != null)
                taskRun.setProfile(profile);

            run.addTaskRun(taskRun);
        }

        return run;
    }

    private static void await(
        CountDownLatch latch
    ) throws InterruptedException {
        assertTrue(latch.await(10L, TimeUnit.SECONDS), "timed out waiting for latch");
    }

    // FAKE WORKLOAD / CONTEXT / TOKEN / LISTENER / PERF CONSTRAINTS
    private static class FakeWorkload implements LxWorkloadInt {

        @Override
        public String getWorkloadId() { return "fake-workload"; }
        @Override
        public String getWorkloadName() { return "Fake Workload"; }
        @Override
        public ProcessingResult<List<io.github.dp3510.core.interfaces.execution.LxTaskInt>> fetchTasks() {
            return ProcessingResult.success(new ArrayList<>());
        }
        @Override
        public LxWorkloadConfigurationInt getConfiguration() { return null; }
        @Override
        public ProcessingResult<Boolean> validate() {
            return ProcessingResult.success(true);
        }
    }

    private static class FakeWorkloadContext implements LxWorkloadContextInt {

        private final LxCancellationTokenInt token;

        private FakeWorkloadContext(
            LxCancellationTokenInt token
        ) {
            this.token = token;
        }

        @Override
        public String getWorkloadId() { return "fake-workload"; }
        @Override
        public LxCancellationTokenInt getCancellationToken() { return this.token; }
        @Override
        public LxCancellationTokenInt getWorkloadCancellationToken() { return this.token; }
        @Override
        public LxExecutionMetricsInt getMetrics() { return null; }
        @Override
        public LxProgressSessionInt getWorkloadProgress() { return null; }
        @Override
        public LxWorkloadConfigurationInt getConfiguration() { return null; }
        @Override
        public ProcessingResult<Boolean> requestWorkloadTermination(
            String reason
        ) {
            return ProcessingResult.success(true);
        }
    }

    private static class FakeCancellationToken implements LxCancellationTokenInt {

        private final AtomicBoolean cancelled;

        private FakeCancellationToken() {
            this.cancelled = new AtomicBoolean(false);
        }

        @Override
        public boolean isCancellationRequested() { return this.cancelled.get(); }
        @Override
        public String getCancellationReason() { return this.isCancellationRequested() ? "test-cancel" : null; }
        @Override
        public boolean checkpoint(
            String location
        ) {
            return !this.isCancellationRequested();
        }
        @Override
        public ProcessingResult<Boolean> requestCancellation(
            String reason
        ) {
            this.cancelled.set(true);
            return ProcessingResult.success(true);
        }
        @Override
        public ProcessingResult<Boolean> requestCancellation(
            String reason,
            boolean interruptThreads
        ) {
            this.cancelled.set(true);
            return ProcessingResult.success(true);
        }
        @Override
        public void registerCheckpoint(
            LxCancellationCheckpointInt checkpoint
        ) {
        }
        @Override
        public ProcessingResult<Boolean> awaitCheckpoint(
            long timeoutMillis
        ) {
            return ProcessingResult.success(!this.isCancellationRequested());
        }
        @Override
        public LxCancellationTokenInt getParentToken() { return null; }
    }

    private static class FakeListener implements LxExecutionListenerInt {

        private final CountDownLatch workloadLatch;
        private final List<String> finishedTaskRunIds;

        private FakeListener() {
            this.workloadLatch = new CountDownLatch(1);
            this.finishedTaskRunIds = new CopyOnWriteArrayList<>();
        }

        @Override
        public void onTaskRunFinished(
            io.github.dp3510.core.execution.models.TaskRunResult result
        ) {
            this.finishedTaskRunIds.add(result.getTaskRunId());
        }

        @Override
        public void onWorkloadFinished(
            io.github.dp3510.core.execution.models.WorkloadRunResult result
        ) {
            this.workloadLatch.countDown();
        }
    }

    private static class FakePerformanceConstraints implements LxPerformanceConstraintsInt {

        private final AtomicInteger maxWorkerThreads;
        private final AtomicInteger maxRealCores;
        private final AtomicInteger reservedCores;
        private final AtomicInteger defaultWorkerPriority;

        private FakePerformanceConstraints() {
            this.maxWorkerThreads = new AtomicInteger(0);
            this.maxRealCores = new AtomicInteger(0);
            this.reservedCores = new AtomicInteger(0);
            this.defaultWorkerPriority = new AtomicInteger(0);
        }

        @Override
        public int getMaxWorkerThreads() { return this.maxWorkerThreads.get(); }
        @Override
        public int getMaxRealCores() { return this.maxRealCores.get(); }
        @Override
        public int getReservedCores() { return this.reservedCores.get(); }
        @Override
        public int getDefaultWorkerPriority() { return this.defaultWorkerPriority.get(); }
    }

    // never-running pool for deterministic scheduler bookkeeping tests
    private static class IdleWorkerPool implements WorkerPoolInt {

        private final List<ExecutionTask> submitted;
        private final AtomicBoolean shutdown;

        private IdleWorkerPool() {
            this.submitted = new CopyOnWriteArrayList<>();
            this.shutdown = new AtomicBoolean(false);
        }

        @Override
        public ProcessingResult<ExecutionPermitInt> acquirePermit(
            String ownerId,
            int maxConcurrency
        ) {
            return ProcessingResult.success(new FakePermit(ownerId, maxConcurrency));
        }

        @Override
        public ProcessingResult<Boolean> releasePermit(
            ExecutionPermitInt permit
        ) {
            return ProcessingResult.success(true);
        }

        @Override
        public ProcessingResult<Boolean> submit(
            ExecutionTask task
        ) {
            this.submitted.add(task);
            return ProcessingResult.success(true);
        }

        @Override
        public ProcessingResult<Integer> getActiveWorkerCount() {
            return ProcessingResult.success(0);
        }

        @Override
        public ProcessingResult<Integer> getQueuedCount() {
            return ProcessingResult.success(this.submitted.size());
        }

        @Override
        public ProcessingResult<Boolean> shutdown(
            long timeoutMillis
        ) {
            this.shutdown.set(true);
            return ProcessingResult.success(true);
        }

        @Override
        public ProcessingResult<Boolean> isShutdown() {
            return ProcessingResult.success(this.shutdown.get());
        }
    }

    // real pool whose permit gate throws an injected Error on the first
    // acquisition only — reproduces the ki-16/R-1 slot-leak path without
    // touching production seams
    private static class ErrorThrowingPermitPool extends ExecutionWorkerPoolModule {

        private final AtomicBoolean failNext;
        private final Error injected;

        private ErrorThrowingPermitPool(
            ExecutionModule executionModule,
            Error injected
        ) {
            super("error-throwing-permit-pool", executionModule);
            this.failNext = new AtomicBoolean(true);
            this.injected = injected;
        }

        @Override
        public ProcessingResult<ExecutionPermitInt> acquirePermit(
            String ownerId,
            int maxConcurrency
        ) {
            if (this.failNext.compareAndSet(true, false))
                throw this.injected;

            return super.acquirePermit(ownerId, maxConcurrency);
        }
    }

    private static class FakePermit implements ExecutionPermitInt {

        private final String ownerId;
        private final int maxConcurrency;

        private FakePermit(
            String ownerId,
            int maxConcurrency
        ) {
            this.ownerId = ownerId;
            this.maxConcurrency = maxConcurrency;
        }

        @Override
        public String getPermitId() { return "fake-permit-" + this.ownerId; }
        @Override
        public String getOwnerId() { return this.ownerId; }
        @Override
        public int getMaxConcurrency() { return this.maxConcurrency; }
    }

    // POOL — permit bound, release, double-release
    @Test
    public void permitAcquisitionRespectsCeilingAndReleases() throws Exception {
        ExecutionWorkerPoolModule pool = newPool(2);

        try {
            assumeTrue(pool.getPoolCeiling() >= 2, "test requires pool ceiling >= 2");

            ProcessingResult<ExecutionPermitInt> first = pool.acquirePermit("owner-a", 2);
            assertTrue(first.getSuccess());
            assertEquals(2, first.getData().getMaxConcurrency());

            ExecutorService waiter = Executors.newSingleThreadExecutor();

            try {
                Future<ProcessingResult<ExecutionPermitInt>> secondFuture = waiter.submit(new java.util.concurrent.Callable<ProcessingResult<ExecutionPermitInt>>() {
                    @Override
                    public ProcessingResult<ExecutionPermitInt> call() {
                        return pool.acquirePermit("owner-b", 1);
                    }
                });

                Thread.sleep(400L);
                assertFalse(secondFuture.isDone(), "second acquisition must wait while the ceiling is saturated");

                ProcessingResult<Boolean> releaseResult = pool.releasePermit(first.getData());
                assertTrue(releaseResult.getSuccess());

                ProcessingResult<ExecutionPermitInt> second = secondFuture.get(5L, TimeUnit.SECONDS);
                assertTrue(second.getSuccess());
                assertEquals(1, second.getData().getMaxConcurrency());

                // double release must not inflate the permit count
                ProcessingResult<Boolean> doubleRelease = pool.releasePermit(second.getData());
                assertTrue(doubleRelease.getSuccess());
                assertFalse(pool.releasePermit(second.getData()).getSuccess(), "second release of the same permit must fail");
            }
            finally {
                waiter.shutdownNow();
            }
        }
        finally {
            pool.shutdown(5000L);
        }
    }

    // POOL — cancellation during permit wait returns promptly with WARNING
    @Test
    public void permitAcquisitionCancelledWhileWaiting() throws Exception {
        ExecutionWorkerPoolModule pool = newPool(1);

        try {
            assumeTrue(pool.getPoolCeiling() >= 1);

            ProcessingResult<ExecutionPermitInt> held = pool.acquirePermit("owner-a", 1);
            assertTrue(held.getSuccess());

            FakeCancellationToken token = new FakeCancellationToken();
            assertTrue(pool.registerOwnerToken("owner-b", token).getSuccess());

            ExecutorService waiter = Executors.newSingleThreadExecutor();

            try {
                Future<ProcessingResult<ExecutionPermitInt>> future = waiter.submit(new java.util.concurrent.Callable<ProcessingResult<ExecutionPermitInt>>() {
                    @Override
                    public ProcessingResult<ExecutionPermitInt> call() {
                        return pool.acquirePermit("owner-b", 1);
                    }
                });

                Thread.sleep(200L);
                token.requestCancellation("test-cancel");

                ProcessingResult<ExecutionPermitInt> result = future.get(5L, TimeUnit.SECONDS);
                assertFalse(result.getSuccess(), "cancelled acquisition must not grant a permit");
                assertEquals(LogStatus.WARNING, result.getLogStatus());
            }
            finally {
                waiter.shutdownNow();
                pool.unregisterOwnerToken("owner-b");
                pool.releasePermit(held.getData());
            }
        }
        finally {
            pool.shutdown(5000L);
        }
    }

    // POOL — F18 bounded wait: a saturated ceiling fails the waiter with
    // WARNING after EXECUTION_MODULE_PERMIT_WAIT_MILLIS instead of
    // parking forever; no permit units leak on the timeout path
    @Test
    public void permitAcquisitionTimesOutWhenBoundedWaitEnabled() throws Exception {
        ExecutionWorkerPoolModule pool = new ExecutionWorkerPoolModule(
            "bounded-wait-pool",
            newBoundedWaitExecutionModule(1, 16, 300L)
        );

        try {
            assumeTrue(pool.getPoolCeiling() >= 1, "test requires pool ceiling >= 1");

            ProcessingResult<ExecutionPermitInt> held = pool.acquirePermit("owner-a", 1);
            assertTrue(held.getSuccess());

            ExecutorService waiter = Executors.newSingleThreadExecutor();

            try {
                long startNanos = System.nanoTime();

                Future<ProcessingResult<ExecutionPermitInt>> future = waiter.submit(new java.util.concurrent.Callable<ProcessingResult<ExecutionPermitInt>>() {
                    @Override
                    public ProcessingResult<ExecutionPermitInt> call() {
                        return pool.acquirePermit("owner-b", 1);
                    }
                });

                ProcessingResult<ExecutionPermitInt> result = future.get(10L, TimeUnit.SECONDS);
                long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);

                assertFalse(result.getSuccess(), "bounded acquisition must fail once the wait bound elapses");
                assertEquals(LogStatus.WARNING, result.getLogStatus());
                assertTrue(elapsedMillis >= 250L, "waiter returned too early [" + elapsedMillis + " ms], bound is 300 ms");
                assertTrue(elapsedMillis < 5000L, "waiter overshot the bound badly [" + elapsedMillis + " ms]");

                // the timed-out acquisition must not have consumed permit
                // units: releasing the held permit frees the ceiling for
                // a fresh owner immediately
                assertTrue(pool.releasePermit(held.getData()).getSuccess());

                ProcessingResult<ExecutionPermitInt> after = pool.acquirePermit("owner-c", 1);
                assertTrue(after.getSuccess(), "ceiling must be intact after a bounded-wait timeout");
                assertTrue(pool.releasePermit(after.getData()).getSuccess());
            }
            finally {
                waiter.shutdownNow();
            }
        }
        finally {
            pool.shutdown(5000L);
        }
    }

    // POOL — F18 bounded wait keeps the cancellation checkpoint: a token
    // cancel during the wait still ends the acquisition promptly even
    // when the configured bound is far in the future
    @Test
    public void permitAcquisitionBoundedWaitStillHonoursCancellation() throws Exception {
        ExecutionWorkerPoolModule pool = new ExecutionWorkerPoolModule(
            "bounded-wait-cancel-pool",
            newBoundedWaitExecutionModule(1, 16, 60000L)
        );

        try {
            assumeTrue(pool.getPoolCeiling() >= 1, "test requires pool ceiling >= 1");

            ProcessingResult<ExecutionPermitInt> held = pool.acquirePermit("owner-a", 1);
            assertTrue(held.getSuccess());

            FakeCancellationToken token = new FakeCancellationToken();
            assertTrue(pool.registerOwnerToken("owner-b", token).getSuccess());

            ExecutorService waiter = Executors.newSingleThreadExecutor();

            try {
                Future<ProcessingResult<ExecutionPermitInt>> future = waiter.submit(new java.util.concurrent.Callable<ProcessingResult<ExecutionPermitInt>>() {
                    @Override
                    public ProcessingResult<ExecutionPermitInt> call() {
                        return pool.acquirePermit("owner-b", 1);
                    }
                });

                Thread.sleep(200L);
                token.requestCancellation("test-cancel");

                ProcessingResult<ExecutionPermitInt> result = future.get(5L, TimeUnit.SECONDS);
                assertFalse(result.getSuccess(), "cancelled bounded acquisition must not grant a permit");
                assertEquals(LogStatus.WARNING, result.getLogStatus());
            }
            finally {
                waiter.shutdownNow();
                pool.unregisterOwnerToken("owner-b");
                pool.releasePermit(held.getData());
            }
        }
        finally {
            pool.shutdown(5000L);
        }
    }

    // POOL — F18 unbounded mode is unchanged: with
    // EXECUTION_MODULE_PERMIT_WAIT_ENABLED=false (the default) a waiter
    // parks past any finite bound until a permit frees or it is cancelled
    @Test
    public void permitAcquisitionUnboundedModeWaitsUntilPermitFreed() throws Exception {
        ExecutionWorkerPoolModule pool = newPool(1);

        try {
            assumeTrue(pool.getPoolCeiling() >= 1, "test requires pool ceiling >= 1");

            ProcessingResult<ExecutionPermitInt> held = pool.acquirePermit("owner-a", 1);
            assertTrue(held.getSuccess());

            ExecutorService waiter = Executors.newSingleThreadExecutor();

            try {
                Future<ProcessingResult<ExecutionPermitInt>> future = waiter.submit(new java.util.concurrent.Callable<ProcessingResult<ExecutionPermitInt>>() {
                    @Override
                    public ProcessingResult<ExecutionPermitInt> call() {
                        return pool.acquirePermit("owner-b", 1);
                    }
                });

                // far beyond any plausible bounded wait — the unbounded
                // default must still be parked
                Thread.sleep(1200L);
                assertFalse(future.isDone(), "unbounded waiter must still be parked after 1200 ms");

                assertTrue(pool.releasePermit(held.getData()).getSuccess());

                ProcessingResult<ExecutionPermitInt> result = future.get(5L, TimeUnit.SECONDS);
                assertTrue(result.getSuccess(), "unbounded waiter must be granted once the ceiling frees");
                assertTrue(pool.releasePermit(result.getData()).getSuccess());
            }
            finally {
                waiter.shutdownNow();
            }
        }
        finally {
            pool.shutdown(5000L);
        }
    }

    // POOL — owner token registration is putIfAbsent (F42): a
    // same-instance re-register is idempotent, but a DIFFERENT token for
    // an already-registered owner is rejected with SECURITY and never
    // overwrites the live binding; after unregister the owner id frees
    @Test
    public void ownerTokenDoubleRegistrationIsRejected() throws Exception {
        ExecutionWorkerPoolModule pool = newPool(1);

        try {
            assumeTrue(pool.getPoolCeiling() >= 1, "test requires pool ceiling >= 1");

            FakeCancellationToken first = new FakeCancellationToken();
            FakeCancellationToken second = new FakeCancellationToken();

            assertTrue(pool.registerOwnerToken("owner-x", first).getSuccess());
            assertTrue(pool.registerOwnerToken("owner-x", first).getSuccess(), "same-instance re-register must be idempotent");

            ProcessingResult<Boolean> rejected = pool.registerOwnerToken("owner-x", second);
            assertFalse(rejected.getSuccess(), "a different token for a registered owner must be rejected");
            assertEquals(LogStatus.SECURITY, rejected.getLogStatus());

            // prove the live binding was NOT overwritten: saturate the
            // ceiling, park owner-x in the permit wait loop, and cancel
            // through `first` — only the originally registered token is
            // consulted, so the waiter must end WARNING promptly
            ProcessingResult<ExecutionPermitInt> held = pool.acquirePermit("owner-held", 1);
            assertTrue(held.getSuccess());

            ExecutorService waiter = Executors.newSingleThreadExecutor();

            try {
                Future<ProcessingResult<ExecutionPermitInt>> future = waiter.submit(new java.util.concurrent.Callable<ProcessingResult<ExecutionPermitInt>>() {
                    @Override
                    public ProcessingResult<ExecutionPermitInt> call() {
                        return pool.acquirePermit("owner-x", 1);
                    }
                });

                Thread.sleep(200L);
                first.requestCancellation("test-cancel");

                ProcessingResult<ExecutionPermitInt> result = future.get(5L, TimeUnit.SECONDS);
                assertFalse(result.getSuccess(), "the original token must still drive the wait loop — the rejected registration must not have overwritten it");
                assertEquals(LogStatus.WARNING, result.getLogStatus());
            }
            finally {
                waiter.shutdownNow();
                pool.releasePermit(held.getData());
            }

            // unregister frees the owner id for a fresh token
            assertTrue(pool.unregisterOwnerToken("owner-x").getSuccess());
            assertTrue(pool.registerOwnerToken("owner-x", second).getSuccess());
        }
        finally {
            pool.shutdown(5000L);
        }
    }

    // POOL — worker threads are daemon and named execution-worker-<pool>-<n>
    @Test
    public void workerThreadsAreDaemonAndNamed() throws Exception {
        ExecutionWorkerPoolModule pool = newPool(2);

        try {
            final List<String> threadNames = new CopyOnWriteArrayList<>();
            final List<Boolean> daemonFlags = new CopyOnWriteArrayList<>();
            final CountDownLatch done = new CountDownLatch(2);

            for (int i = 0; i < 2; i++) {
                pool.submit(new ExecutionTask("daemon-check", "daemon-task-" + i, new Runnable() {
                    @Override
                    public void run() {
                        Thread current = Thread.currentThread();
                        threadNames.add(current.getName());
                        daemonFlags.add(current.isDaemon());
                        done.countDown();
                    }
                }));
            }

            await(done);

            assertEquals(2, threadNames.size());

            for (int i = 0; i < threadNames.size(); i++) {
                assertTrue(threadNames.get(i).startsWith("execution-worker-"), "unexpected worker thread name [" + threadNames.get(i) + "]");
                assertTrue(daemonFlags.get(i), "worker thread [" + threadNames.get(i) + "] must be daemon");
            }
        }
        finally {
            pool.shutdown(5000L);
        }
    }

    // POOL — drain shutdown then reject new submissions
    @Test
    public void shutdownDrainsStopsAndRejects() throws Exception {
        ExecutionWorkerPoolModule pool = newPool(2);

        final CountDownLatch done = new CountDownLatch(2);

        for (int i = 0; i < 2; i++) {
            pool.submit(new ExecutionTask("shutdown-check", "shutdown-task-" + i, new Runnable() {
                @Override
                public void run() {
                    done.countDown();
                }
            }));
        }

        await(done);

        ProcessingResult<Boolean> shutdownResult = pool.shutdown(5000L);
        assertTrue(shutdownResult.getSuccess());
        assertTrue(shutdownResult.getData(), "clean drain expected");

        assertTrue(pool.isShutdown().getData());
        assertFalse(pool.submit(new ExecutionTask("late", "late-task", new Runnable() {
            @Override
            public void run() {
            }
        })).getSuccess(), "submit after shutdown must fail");

        // idempotent second shutdown
        assertTrue(pool.shutdown(1000L).getSuccess());
    }

    // POOL — force-stop with still-active workers is a refused clean drain:
    // error(WARNING) with a false payload (D16 convention)
    @Test
    public void shutdownForceStopWithActiveWorkersReportsWarningError() throws Exception {
        ExecutionWorkerPoolModule pool = newPool(1);

        final CountDownLatch workerStarted = new CountDownLatch(1);
        final CountDownLatch releaseWorker = new CountDownLatch(1);

        pool.submit(new ExecutionTask("force-stop-check", "force-stop-task", new Runnable() {
            @Override
            public void run() {
                workerStarted.countDown();
                try {
                    releaseWorker.await();
                }
                catch (InterruptedException e) {
                    // swallow the shutdownNow interrupt so the worker stays
                    // occupied for the duration of the drain window
                }
            }
        }));

        await(workerStarted);

        // the blocked worker cannot drain inside the tiny window, so the
        // pool takes the force-stop path and reports error(WARNING)
        ProcessingResult<Boolean> shutdownResult = pool.shutdown(50L);

        assertFalse(shutdownResult.getSuccess());
        assertFalse(shutdownResult.getData());
        assertEquals(LogStatus.WARNING, shutdownResult.getLogStatus());

        releaseWorker.countDown();
    }

    // POOL — ki-16/R-1: an Error escaping the permit gate must not skip
    // task.run() — the remainingTaskRuns slot is consumed only inside the
    // task body, so the task still runs permit-free and the workload
    // reaches onWorkloadFinished; the worker thread survives
    @Test
    public void permitGateErrorStillRunsTaskAndConsumesSlot() throws Exception {
        ErrorThrowingPermitPool pool = new ErrorThrowingPermitPool(
            newExecutionModule(2, 16),
            new StackOverflowError("injected permit-gate failure")
        );

        try {
            ParallelTaskSchedulerModule scheduler = new ParallelTaskSchedulerModule(pool);

            WorkloadRun run = newWorkloadRun("run-permit-error", 2, null);
            FakeListener listener = new FakeListener();
            run.addListener(listener);

            ProcessingResult<Boolean> result = scheduler.scheduleTasks(run.getTaskRuns(), new FakeWorkloadContext(new FakeCancellationToken()));
            assertTrue(result.getSuccess());

            // every slot consumed -> workload-finished fired exactly once
            await(listener.workloadLatch);

            // the injected Error fired only once — the permit gate and
            // the worker pool are intact afterwards
            ProcessingResult<ExecutionPermitInt> permit = pool.acquirePermit("post-check", 1);
            assertTrue(permit.getSuccess());
            assertTrue(pool.releasePermit(permit.getData()).getSuccess());

            // a follow-up submission still executes on a live worker
            final CountDownLatch ran = new CountDownLatch(1);

            assertTrue(pool.submit(new ExecutionTask("post-check", "post-task", new Runnable() {
                @Override
                public void run() {
                    ran.countDown();
                }
            })).getSuccess());

            await(ran);
        }
        finally {
            pool.shutdown(5000L);
        }
    }

    // POOL — live perf ceiling tightens NEW acquisitions immediately
    @Test
    public void livePerfCeilingTightensNewAcquisitions() throws Exception {
        FakePerformanceConstraints constraints = new FakePerformanceConstraints();
        // storeModule (overwrite) instead of addModule (putIfAbsent): other
        // bootstrap tests may leave a real engine registered under the same
        // contract depending on suite ordering — the fake must win for the
        // duration of this test and the original is restored afterwards
        LxPerformanceConstraintsInt originalConstraints = ModuleManager.getModule(LxPerformanceConstraintsInt.class);
        ModuleManager.getModuleRegistry().storeModule(LxPerformanceConstraintsInt.class, constraints);

        ExecutionWorkerPoolModule pool = newPool(4);

        try {
            assumeTrue(pool.getPoolCeiling() >= 2, "test requires pool ceiling >= 2");

            ProcessingResult<ExecutionPermitInt> held = pool.acquirePermit("owner-a", 1);
            assertTrue(held.getSuccess());

            // tighten the live ceiling below the already-held units
            constraints.maxWorkerThreads.set(1);

            ExecutorService waiter = Executors.newSingleThreadExecutor();

            try {
                Future<ProcessingResult<ExecutionPermitInt>> future = waiter.submit(new java.util.concurrent.Callable<ProcessingResult<ExecutionPermitInt>>() {
                    @Override
                    public ProcessingResult<ExecutionPermitInt> call() {
                        return pool.acquirePermit("owner-b", 4);
                    }
                });

                Thread.sleep(400L);
                assertFalse(future.isDone(), "tightened ceiling must block NEW acquisitions while units are held");

                pool.releasePermit(held.getData());

                ProcessingResult<ExecutionPermitInt> granted = future.get(5L, TimeUnit.SECONDS);
                assertTrue(granted.getSuccess());
                assertEquals(1, granted.getData().getMaxConcurrency(), "grant must clamp to the tightened live ceiling");

                pool.releasePermit(granted.getData());
            }
            finally {
                waiter.shutdownNow();
            }
        }
        finally {
            pool.shutdown(5000L);

            if (originalConstraints == null)
                ModuleManager.removeModule(LxPerformanceConstraintsInt.class);
            else
                ModuleManager.getModuleRegistry().storeModule(LxPerformanceConstraintsInt.class, originalConstraints);
        }
    }

    // SCHEDULER — sequential fallback + bookkeeping transitions
    @Test
    public void schedulerSequentialFallbackTracksBookkeeping() {
        IdleWorkerPool pool = new IdleWorkerPool();

        List<io.github.dp3510.core.execution.spi.TaskSchedulerInt> schedulers = new ArrayList<>();
        schedulers.add(new SequentialTaskSchedulerModule(pool));

        ExecutionSchedulerModule scheduler = new ExecutionSchedulerModule(new ArrayList<io.github.dp3510.core.execution.spi.ExecutionStrategyInt>(), schedulers);

        WorkloadRun run = newWorkloadRun("run-seq", 2, null);
        FakeWorkloadContext context = new FakeWorkloadContext(new FakeCancellationToken());

        ProcessingResult<Boolean> result = scheduler.scheduleWorkload(run, context);
        assertTrue(result.getSuccess());
        assertEquals(1, pool.submitted.size(), "sequential mode must submit exactly one execution task");

        // bookkeeping: both task runs QUEUED
        ProcessingResult<Map<String, TaskRunState>> statesResult = scheduler.fetchWorkloadStates("run-seq");
        assertTrue(statesResult.getSuccess());
        assertEquals(2, statesResult.getData().size());

        String firstId = run.getTaskRuns().get(0).getTaskRunId();
        assertEquals(TaskRunState.QUEUED, scheduler.fetchTaskRunState(firstId).getData());

        // explicit transitions
        assertTrue(scheduler.markTaskRunRunning(firstId).getSuccess());
        assertEquals(TaskRunState.RUNNING, scheduler.fetchTaskRunState(firstId).getData());

        assertTrue(scheduler.markTaskRunFinished(firstId, TaskRunOutcome.COMPLETED).getSuccess());
        assertEquals(TaskRunState.COMPLETED, scheduler.fetchTaskRunState(firstId).getData());

        // unknown ids error out
        assertFalse(scheduler.fetchTaskRunState("unknown").getSuccess());
        assertFalse(scheduler.markTaskRunFinished("unknown", TaskRunOutcome.COMPLETED).getSuccess());

        // release is idempotent
        assertTrue(scheduler.releaseWorkload("run-seq").getSuccess());
        assertTrue(scheduler.releaseWorkload("run-seq").getSuccess());
        assertTrue(scheduler.fetchWorkloadStates("run-seq").getData().isEmpty());
    }

    // SCHEDULER — batch strategy dispatch + listener-driven terminal states
    @Test
    public void schedulerDispatchesBatchStrategyAndTracksTerminalStates() throws Exception {
        ExecutionWorkerPoolModule pool = newPool(2);

        try {
            List<io.github.dp3510.core.execution.spi.ExecutionStrategyInt> strategies = new ArrayList<>();
            strategies.add(new BatchDistributionStrategyModule(pool));

            ExecutionSchedulerModule scheduler = new ExecutionSchedulerModule(strategies, new ArrayList<io.github.dp3510.core.execution.spi.TaskSchedulerInt>());

            WorkloadRun run = newWorkloadRun("run-batch", 2, newProfile(ExecutionStrategyType.BATCH_DISTRIBUTION));
            FakeListener listener = new FakeListener();
            run.addListener(listener);

            ProcessingResult<Boolean> result = scheduler.scheduleWorkload(run, new FakeWorkloadContext(new FakeCancellationToken()));
            assertTrue(result.getSuccess());

            await(listener.workloadLatch);

            ProcessingResult<Map<String, TaskRunState>> statesResult = scheduler.fetchWorkloadStates("run-batch");
            assertTrue(statesResult.getSuccess());
            assertEquals(2, statesResult.getData().size());

            // tasks carry no execution context -> FAILED terminal state via
            // the scheduler's bookkeeping listener
            for (int i = 0; i < run.getTaskRuns().size(); i++) {
                String taskRunId = run.getTaskRuns().get(i).getTaskRunId();
                assertEquals(TaskRunState.FAILED, statesResult.getData().get(taskRunId), "task run [" + taskRunId + "] must be FAILED");
            }
        }
        finally {
            pool.shutdown(5000L);
        }
    }

    // SCHEDULER — D6/ki-12 diagnostic projection: the onWorkloadFinished
    // fold terminates bookkeeping entries still QUEUED/RUNNING (stragglers
    // whose per-task notification never arrived, e.g. force-finalize)
    // so fetches never report a live state for a finished run
    @Test
    public void schedulerFoldsStragglersToTerminatedOnWorkloadFinished() {
        IdleWorkerPool pool = new IdleWorkerPool();

        List<io.github.dp3510.core.execution.spi.TaskSchedulerInt> schedulers = new ArrayList<>();
        schedulers.add(new SequentialTaskSchedulerModule(pool));

        ExecutionSchedulerModule scheduler = new ExecutionSchedulerModule(new ArrayList<io.github.dp3510.core.execution.spi.ExecutionStrategyInt>(), schedulers);

        WorkloadRun run = newWorkloadRun("run-fold", 2, null);
        FakeWorkloadContext context = new FakeWorkloadContext(new FakeCancellationToken());

        assertTrue(scheduler.scheduleWorkload(run, context).getSuccess());

        String firstId = run.getTaskRuns().get(0).getTaskRunId();
        String secondId = run.getTaskRuns().get(1).getTaskRunId();

        // one straggler reported RUNNING, the other stays QUEUED — the
        // idle pool never executes so no per-task notification can fire
        assertTrue(scheduler.markTaskRunRunning(firstId).getSuccess());
        assertEquals(TaskRunState.RUNNING, scheduler.fetchTaskRunState(firstId).getData());
        assertEquals(TaskRunState.QUEUED, scheduler.fetchTaskRunState(secondId).getData());

        // drive the bookkeeping listener directly — the same event the
        // engine fires through notifyWorkloadFinishedListeners
        WorkloadRunResult finished = new WorkloadRunResult(
            "run-fold",
            "fake-workload",
            WorkloadOutcome.COMPLETED,
            0L,
            2, 2, 0, 0, 0L, null
        );

        List<LxExecutionListenerInt> listeners = run.getListeners();

        for (int i = 0; i < listeners.size(); i++)
            listeners.get(i).onWorkloadFinished(finished);

        assertEquals(TaskRunState.TERMINATED, scheduler.fetchTaskRunState(firstId).getData());
        assertEquals(TaskRunState.TERMINATED, scheduler.fetchTaskRunState(secondId).getData());
    }

    // SCHEDULER — mixed strategies rejected, missing strategy module errors
    @Test
    public void schedulerRejectsMixedStrategiesAndMissingModules() {
        IdleWorkerPool pool = new IdleWorkerPool();
        List<io.github.dp3510.core.execution.spi.TaskSchedulerInt> schedulers = new ArrayList<>();
        schedulers.add(new SequentialTaskSchedulerModule(pool));

        List<io.github.dp3510.core.execution.spi.ExecutionStrategyInt> strategies = new ArrayList<>();
        strategies.add(new BatchDistributionStrategyModule(pool));

        ExecutionSchedulerModule scheduler = new ExecutionSchedulerModule(strategies, schedulers);

        // mixed strategies across task runs -> error
        WorkloadRun mixed = new WorkloadRun("run-mixed", new FakeWorkload());
        TaskRun first = new TaskRun("mixed-1", 0, null, mixed);
        first.setProfile(newProfile(ExecutionStrategyType.BATCH_DISTRIBUTION));
        TaskRun second = new TaskRun("mixed-2", 1, null, mixed);
        second.setProfile(newProfile(ExecutionStrategyType.PARTITIONING));
        mixed.addTaskRun(first);
        mixed.addTaskRun(second);

        assertFalse(scheduler.scheduleWorkload(mixed, new FakeWorkloadContext(new FakeCancellationToken())).getSuccess());

        // PARTITIONING requested but no partitioning strategy registered -> error
        WorkloadRun partitioned = newWorkloadRun("run-partitioned", 1, newProfile(ExecutionStrategyType.PARTITIONING));
        assertFalse(scheduler.scheduleWorkload(partitioned, new FakeWorkloadContext(new FakeCancellationToken())).getSuccess());

        // null args -> error
        assertFalse(scheduler.scheduleWorkload(null, new FakeWorkloadContext(new FakeCancellationToken())).getSuccess());
        assertFalse(scheduler.scheduleWorkload(newWorkloadRun("run-null-ctx", 1, null), null).getSuccess());
    }

    // POOL — shutdown aborts a BLOCKED permit acquisition: the wait loop
    // checkpoints shutdownFlag on every slice, so a waiter parked on a
    // saturated ceiling returns WARNING promptly — it can never be granted
    // a permit after shutdown nor hang forever
    @Test
    public void shutdownAbortsWaitingPermitAcquisition() throws Exception {
        ExecutionWorkerPoolModule pool = newPool(1);

        try {
            assumeTrue(pool.getPoolCeiling() >= 1, "test requires pool ceiling >= 1");

            ProcessingResult<ExecutionPermitInt> held = pool.acquirePermit("owner-held", 1);
            assertTrue(held.getSuccess());

            ExecutorService waiter = Executors.newSingleThreadExecutor();

            try {
                Future<ProcessingResult<ExecutionPermitInt>> future = waiter.submit(new java.util.concurrent.Callable<ProcessingResult<ExecutionPermitInt>>() {
                    @Override
                    public ProcessingResult<ExecutionPermitInt> call() {
                        return pool.acquirePermit("owner-waiter", 1);
                    }
                });

                // deterministic either way: whether the waiter parked
                // before or after the shutdown flag flipped, the
                // acquisition must end WARNING with no permit granted
                pool.shutdown(5000L);
                assertTrue(pool.isShutdown().getData());

                ProcessingResult<ExecutionPermitInt> result = future.get(15L, TimeUnit.SECONDS);
                assertFalse(result.getSuccess(), "a permit acquisition racing shutdown must not be granted");
                assertEquals(LogStatus.WARNING, result.getLogStatus());
            }
            finally {
                waiter.shutdownNow();
                pool.releasePermit(held.getData());
            }
        }
        finally {
            pool.shutdown(1000L);
        }
    }

    // POOL — force-stop shutdown mid-execution: with a single worker the
    // first task occupies it and the second stays QUEUED; shutdownNow
    // drains the queue (the queued task is discarded, never executed) and
    // interrupts the active worker — both observable without sleeps
    @Test
    public void shutdownForceStopDiscardsQueuedTaskAndInterruptsWorker() throws Exception {
        ExecutionWorkerPoolModule pool = newPool(1);

        final CountDownLatch workerStarted = new CountDownLatch(1);
        final CountDownLatch releaseWorker = new CountDownLatch(1);
        final CountDownLatch workerDone = new CountDownLatch(1);
        final AtomicBoolean workerInterrupted = new AtomicBoolean(false);
        final AtomicBoolean queuedTaskRan = new AtomicBoolean(false);

        pool.submit(new ExecutionTask("force-stop-active", "active-task", new Runnable() {
            @Override
            public void run() {
                workerStarted.countDown();
                try {
                    releaseWorker.await();
                }
                catch (InterruptedException e) {
                    workerInterrupted.set(true);
                }
                finally {
                    workerDone.countDown();
                }
            }
        }));

        pool.submit(new ExecutionTask("force-stop-queued", "queued-task", new Runnable() {
            @Override
            public void run() {
                queuedTaskRan.set(true);
            }
        }));

        await(workerStarted);

        // the blocked worker cannot drain inside the tiny window, so the
        // pool takes the force-stop path: shutdownNow interrupts the
        // worker and drains the still-queued second task
        ProcessingResult<Boolean> shutdownResult = pool.shutdown(50L);

        assertFalse(shutdownResult.getSuccess());
        assertFalse(shutdownResult.getData());
        assertEquals(LogStatus.WARNING, shutdownResult.getLogStatus());

        // join the interrupted worker deterministically, then prove both
        // mid-execution effects: interrupt observed, queued task discarded
        await(workerDone);
        assertTrue(workerInterrupted.get(), "shutdownNow must interrupt the active worker.");
        assertFalse(queuedTaskRan.get(), "the still-queued task must be discarded by shutdownNow, never executed.");

        releaseWorker.countDown();

        assertTrue(pool.isShutdown().getData());
        assertFalse(pool.submit(new ExecutionTask("late", "late-task", new Runnable() {
            @Override
            public void run() {
            }
        })).getSuccess(), "submit after shutdown must fail");

        // second shutdown on the terminated pool is a clean no-op success
        assertTrue(pool.shutdown(1000L).getSuccess());
    }

    // POOL — submit racing shutdown (bounded stress loop, labeled): every
    // submission resolves to either an accepted INFO result or a WARNING
    // rejection (shutdown flag or full queue) — never ERROR/EXCEPTION —
    // and once shutdown completes every later submission is rejected
    @Test
    public void concurrentSubmitAndShutdownResolvesEveryCall() throws Exception {
        ExecutionWorkerPoolModule pool = newPool(2);

        final int submitters = 6;
        final int maxSubmitsPerThread = 400;
        final CountDownLatch start = new CountDownLatch(1);
        final CountDownLatch firstRoundDone = new CountDownLatch(submitters);
        final AtomicInteger attempts = new AtomicInteger(0);
        final AtomicInteger accepted = new AtomicInteger(0);
        final AtomicInteger rejected = new AtomicInteger(0);
        final AtomicInteger unexpected = new AtomicInteger(0);
        final AtomicInteger ranTasks = new AtomicInteger(0);

        Thread[] threads = new Thread[submitters];
        for (int t = 0; t < threads.length; t++) {
            final int index = t;
            threads[t] = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        start.await();

                        for (int i = 0; i < maxSubmitsPerThread; i++) {
                            if (i == 0)
                                firstRoundDone.countDown();

                            // stop early once the shutdown flag is visible
                            // so the bounded loop cannot spin on a dead pool
                            if (i > 0 && pool.isShutdown().getData())
                                break;

                            attempts.incrementAndGet();

                            ProcessingResult<Boolean> result = pool.submit(new ExecutionTask("race-" + index, "race-task-" + index + "-" + i, new Runnable() {
                                @Override
                                public void run() {
                                    ranTasks.incrementAndGet();
                                }
                            }));

                            if (result.getSuccess())
                                accepted.incrementAndGet();
                            else if (result.getLogStatus() == LogStatus.WARNING)
                                rejected.incrementAndGet();
                            else
                                unexpected.incrementAndGet();
                        }
                    }
                    catch (Exception ignored) {

                    }
                }
            });
            threads[t].start();
        }

        start.countDown();

        // wait until every submitter completed its first submission so the
        // shutdown genuinely overlaps the submit storm, then shut down —
        // the generous drain window lets accepted trivial tasks finish
        assertTrue(firstRoundDone.await(15L, TimeUnit.SECONDS), "timed out waiting for the first submit round");
        pool.shutdown(5000L);

        for (int t = 0; t < threads.length; t++) {
            threads[t].join(TimeUnit.SECONDS.toMillis(60));
            assertFalse(threads[t].isAlive(), "Submitter [" + t + "] did not finish.");
        }

        assertEquals(0, unexpected.get(), "Submissions must only fail via WARNING rejections (shutdown or full queue).");
        assertEquals(attempts.get(), accepted.get() + rejected.get(), "Every submission must resolve to exactly one outcome.");
        assertTrue(attempts.get() > 0, "The race must have executed submissions.");
        assertTrue(ranTasks.get() <= accepted.get(), "A task can only run when its submission was accepted.");
        assertTrue(pool.isShutdown().getData());

        assertFalse(pool.submit(new ExecutionTask("late", "late-task", new Runnable() {
            @Override
            public void run() {
            }
        })).getSuccess(), "Submission after shutdown must be rejected.");
    }
}
