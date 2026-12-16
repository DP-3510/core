package io.github.dp3510.core.execution;

// java
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
import org.junit.jupiter.api.Test;
// core
import io.github.dp3510.core.execution.models.DataStrategyType;
import io.github.dp3510.core.execution.models.ExecutionLifecycleState;
import io.github.dp3510.core.execution.models.ExecutionStrategyType;
import io.github.dp3510.core.execution.models.ExecutionTask;
import io.github.dp3510.core.execution.models.TaskRun;
import io.github.dp3510.core.execution.models.TaskRunOutcome;
import io.github.dp3510.core.execution.models.TaskRunResult;
import io.github.dp3510.core.execution.models.WorkloadOutcome;
import io.github.dp3510.core.execution.models.WorkloadRun;
import io.github.dp3510.core.execution.models.WorkloadRunResult;
import io.github.dp3510.core.execution.spi.BatchDistributorInt;
import io.github.dp3510.core.execution.spi.ExecutionPermitInt;
import io.github.dp3510.core.execution.spi.WorkerPoolInt;
import io.github.dp3510.core.interfaces.execution.LxCancellationCheckpointInt;
import io.github.dp3510.core.interfaces.execution.LxCancellationTokenInt;
import io.github.dp3510.core.interfaces.configuration.LxConcurrencyConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionCheckpointInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionContextInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionCycleInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionListenerInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionMetricsInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionProfileInt;
import io.github.dp3510.core.interfaces.progress.LxProgressSessionInt;
import io.github.dp3510.core.interfaces.configuration.LxTaskConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxTaskInt;
import io.github.dp3510.core.interfaces.execution.LxTaskProcessorInt;
import io.github.dp3510.core.interfaces.configuration.LxWorkloadConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadContextInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
// own

import static org.junit.jupiter.api.Assertions.*;

public class ExecutionStrategyAndSchedulersTest {

    // FAKE WORKER POOL — bounded ExecutorService behind the WorkerPoolInt
    // SPI; a Semaphore gates in-flight executions so tests can observe the
    // concurrency bound; tasks are also recorded for inspection
    private static class FakeWorkerPool implements WorkerPoolInt {

        private final ExecutorService executor;
        private final Semaphore permits;
        private final int maxConcurrency;
        private final List<ExecutionTask> submittedTasks;
        private final AtomicInteger inFlight;
        private final AtomicInteger maxInFlight;
        private final AtomicInteger queuedCount;
        private final AtomicBoolean shutdownFlag;
        private final AtomicBoolean rejectSubmissions;

        private FakeWorkerPool(
            int maxConcurrency
        ) {
            this.maxConcurrency = maxConcurrency;
            this.executor = Executors.newFixedThreadPool(Math.max(1, maxConcurrency));
            this.permits = new Semaphore(maxConcurrency);
            this.submittedTasks = new CopyOnWriteArrayList<>();
            this.inFlight = new AtomicInteger(0);
            this.maxInFlight = new AtomicInteger(0);
            this.queuedCount = new AtomicInteger(0);
            this.shutdownFlag = new AtomicBoolean(false);
            this.rejectSubmissions = new AtomicBoolean(false);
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
            try {
                if (this.shutdownFlag.get() || this.rejectSubmissions.get())
                    return ProcessingResult.error("Pool rejected the submission.");

                this.submittedTasks.add(task);
                this.queuedCount.incrementAndGet();

                this.executor.execute(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            FakeWorkerPool.this.permits.acquire();
                        }
                        catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            FakeWorkerPool.this.queuedCount.decrementAndGet();
                            return;
                        }

                        try {
                            int active = FakeWorkerPool.this.inFlight.incrementAndGet();
                            trackMax(FakeWorkerPool.this.maxInFlight, active);
                            task.run();
                        }
                        finally {
                            FakeWorkerPool.this.inFlight.decrementAndGet();
                            FakeWorkerPool.this.queuedCount.decrementAndGet();
                            FakeWorkerPool.this.permits.release();
                        }
                    }
                });

                return ProcessingResult.success(true);
            }
            catch (Exception e) {
                return ProcessingResult.error(LogStatus.EXCEPTION, "Submit failed.", e);
            }
        }

        @Override
        public ProcessingResult<Integer> getActiveWorkerCount() {
            return ProcessingResult.success(this.inFlight.get());
        }

        @Override
        public ProcessingResult<Integer> getQueuedCount() {
            return ProcessingResult.success(this.queuedCount.get());
        }

        @Override
        public ProcessingResult<Boolean> shutdown(
            long timeoutMillis
        ) {
            try {
                this.shutdownFlag.set(true);
                this.executor.shutdown();
                this.executor.awaitTermination(Math.max(1L, timeoutMillis), TimeUnit.MILLISECONDS);
                return ProcessingResult.success(true);
            }
            catch (Exception e) {
                return ProcessingResult.error(LogStatus.EXCEPTION, "Shutdown failed.", e);
            }
        }

        @Override
        public ProcessingResult<Boolean> isShutdown() {
            return ProcessingResult.success(this.shutdownFlag.get());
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
        public String getPermitId() { return "permit-" + this.ownerId; }
        @Override
        public String getOwnerId() { return this.ownerId; }
        @Override
        public int getMaxConcurrency() { return this.maxConcurrency; }
    }

    // FAKE LISTENER — collects results, optional throw modes
    private static class FakeListener implements LxExecutionListenerInt {

        private final List<TaskRunResult> taskResults;
        private final List<WorkloadRunResult> workloadResults;
        private final CountDownLatch workloadLatch;
        private final AtomicBoolean throwOnTask;
        private final AtomicBoolean throwOnWorkload;

        private FakeListener(
            int expectedTaskRuns
        ) {
            this.taskResults = new CopyOnWriteArrayList<>();
            this.workloadResults = new CopyOnWriteArrayList<>();
            this.workloadLatch = new CountDownLatch(1);
            this.throwOnTask = new AtomicBoolean(false);
            this.throwOnWorkload = new AtomicBoolean(false);
        }

        @Override
        public void onTaskRunFinished(
            TaskRunResult result
        ) {
            if (this.throwOnTask.get())
                throw new RuntimeException("listener failure");

            this.taskResults.add(result);
        }

        @Override
        public void onWorkloadFinished(
            WorkloadRunResult result
        ) {
            if (this.throwOnWorkload.get())
                throw new RuntimeException("listener failure");

            this.workloadResults.add(result);
            this.workloadLatch.countDown();
        }
    }

    // FAKE TASK — LxTaskInt + LxTaskProcessorInt; records execution order,
    // supports failure/exception modes and an optional in-flight tracker
    private static class FakeTask implements LxTaskInt, LxTaskProcessorInt {

        private final String taskId;
        private final List<String> executionOrder;
        private final AtomicInteger inFlight;
        private final AtomicInteger maxInFlight;
        private final long sleepMillis;
        private final boolean fail;
        private final boolean throwException;

        private FakeTask(
            String taskId,
            List<String> executionOrder
        ) {
            this(taskId, executionOrder, null, null, 0L, false, false);
        }

        private FakeTask(
            String taskId,
            List<String> executionOrder,
            AtomicInteger inFlight,
            AtomicInteger maxInFlight,
            long sleepMillis,
            boolean fail,
            boolean throwException
        ) {
            this.taskId = taskId;
            this.executionOrder = executionOrder;
            this.inFlight = inFlight;
            this.maxInFlight = maxInFlight;
            this.sleepMillis = sleepMillis;
            this.fail = fail;
            this.throwException = throwException;
        }

        @Override
        public String getTaskId() { return this.taskId; }

        @Override
        public LxTaskConfigurationInt getConfiguration() { return null; }

        @Override
        public ProcessingResult<Boolean> validate() {
            return ProcessingResult.success(true);
        }

        @Override
        public ProcessingResult<Boolean> processTask(
            LxExecutionContextInt context
        ) {
            try {
                if (this.executionOrder != null)
                    this.executionOrder.add(this.taskId);

                if (this.inFlight != null) {
                    int active = this.inFlight.incrementAndGet();
                    trackMax(this.maxInFlight, active);
                }

                if (this.sleepMillis > 0L)
                    Thread.sleep(this.sleepMillis);

                if (this.throwException)
                    throw new RuntimeException("task failure");

                if (this.fail)
                    return ProcessingResult.error("fake task failure");

                return ProcessingResult.success(true);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return ProcessingResult.error(LogStatus.WARNING, "Task was interrupted.", e);
            }
            finally {
                if (this.inFlight != null)
                    this.inFlight.decrementAndGet();
            }
        }
    }

    // FAKE WORKLOAD / CONTEXTS / TOKEN
    private static class FakeWorkload implements LxWorkloadInt {

        @Override
        public String getWorkloadId() { return "fake-workload"; }
        @Override
        public String getWorkloadName() { return "Fake Workload"; }
        @Override
        public ProcessingResult<List<LxTaskInt>> fetchTasks() {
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
        private final LxWorkloadConfigurationInt configuration;

        private FakeWorkloadContext(
            LxCancellationTokenInt token,
            LxWorkloadConfigurationInt configuration
        ) {
            this.token = token;
            this.configuration = configuration;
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
        public LxWorkloadConfigurationInt getConfiguration() { return this.configuration; }
        @Override
        public ProcessingResult<Boolean> requestWorkloadTermination(
            String reason
        ) {
            return ProcessingResult.success(true);
        }
    }

    private static class FakeExecutionContext extends FakeWorkloadContext implements LxExecutionContextInt {

        private final String taskId;
        private final LxExecutionProfileInt profile;

        private FakeExecutionContext(
            String taskId,
            LxCancellationTokenInt token,
            LxExecutionProfileInt profile
        ) {
            super(token, null);
            this.taskId = taskId;
            this.profile = profile;
        }

        @Override
        public String getTaskId() { return this.taskId; }
        @Override
        public LxExecutionProfileInt getProfile() { return this.profile; }
        @Override
        public LxProgressSessionInt getTaskProgress() { return null; }
        @Override
        public LxExecutionCycleInt getCurrentCycle() { return null; }
        @Override
        public ProcessingResult<LxExecutionCheckpointInt> fetchCheckpoint() {
            return ProcessingResult.success((LxExecutionCheckpointInt) null);
        }
        @Override
        public ProcessingResult<Boolean> saveCheckpoint(
            LxExecutionCheckpointInt checkpoint
        ) {
            return ProcessingResult.success(true);
        }
        @Override
        public LxCancellationTokenInt getTaskCancellationToken() { return this.getCancellationToken(); }
    }

    private static class FakeCancellationToken implements LxCancellationTokenInt {

        private final AtomicBoolean cancelled;
        private final String reason;

        private FakeCancellationToken() {
            this(new AtomicBoolean(false), null);
        }

        private FakeCancellationToken(
            AtomicBoolean cancelled,
            String reason
        ) {
            this.cancelled = cancelled;
            this.reason = reason;
        }

        private FakeCancellationToken cancelled() {
            this.cancelled.set(true);
            return this;
        }

        @Override
        public boolean isCancellationRequested() { return this.cancelled.get(); }
        @Override
        public String getCancellationReason() { return this.reason; }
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

    // HELPERS
    private static void trackMax(
        AtomicInteger maxValue,
        int candidate
    ) {
        int seen = maxValue.get();

        while (candidate > seen && !maxValue.compareAndSet(seen, candidate))
            seen = maxValue.get();
    }

    private static WorkloadRun newWorkloadRun(
        String runId
    ) {
        return new WorkloadRun(runId, new FakeWorkload());
    }

    private static TaskRun newTaskRun(
        WorkloadRun run,
        int index,
        LxTaskInt task,
        LxCancellationTokenInt token
    ) {
        TaskRun taskRun = new TaskRun("task-run-" + index, index, task, run);
        taskRun.setContext(new FakeExecutionContext(task.getTaskId(), token, null));
        taskRun.setCancellationToken(token);
        return taskRun;
    }

    private static List<TaskRun> newTaskRuns(
        WorkloadRun run,
        List<LxTaskInt> tasks,
        LxCancellationTokenInt token
    ) {
        List<TaskRun> taskRuns = new ArrayList<>();

        for (int i = 0; i < tasks.size(); i++)
            taskRuns.add(newTaskRun(run, i, tasks.get(i), token));

        return taskRuns;
    }

    private static void awaitWorkload(
        FakeListener listener
    ) throws InterruptedException {
        assertTrue(listener.workloadLatch.await(10L, TimeUnit.SECONDS), "workload finished was not fired");
    }

    // SEQUENTIAL SCHEDULER — declared order preserved, listeners exactly-once
    @Test
    public void sequentialSchedulerPreservesOrderAndNotifiesOnce() throws Exception {
        FakeWorkerPool pool = new FakeWorkerPool(2);
        SequentialTaskSchedulerModule scheduler = new SequentialTaskSchedulerModule(pool);

        WorkloadRun run = newWorkloadRun("run-seq");
        FakeListener listener = new FakeListener(3);
        run.addListener(listener);

        FakeCancellationToken token = new FakeCancellationToken();
        List<String> order = new CopyOnWriteArrayList<>();

        List<LxTaskInt> tasks = new ArrayList<>();
        tasks.add(new FakeTask("task-a", order));
        tasks.add(new FakeTask("task-b", order));
        tasks.add(new FakeTask("task-c", order));

        List<TaskRun> taskRuns = newTaskRuns(run, tasks, token);

        for (int i = 0; i < taskRuns.size(); i++)
            run.addTaskRun(taskRuns.get(i));

        ProcessingResult<Boolean> result = scheduler.scheduleTasks(taskRuns, new FakeWorkloadContext(token, null));

        assertTrue(result.getSuccess());
        assertEquals(1, pool.submittedTasks.size(), "sequential dispatch must submit exactly one execution task");

        awaitWorkload(listener);
        pool.shutdown(5000L);

        assertEquals(Arrays.asList("task-a", "task-b", "task-c"), order);
        assertEquals(3, listener.taskResults.size());

        for (int i = 0; i < listener.taskResults.size(); i++) {
            TaskRunResult taskResult = listener.taskResults.get(i);
            assertEquals(TaskRunOutcome.COMPLETED, taskResult.getOutcome());
            assertEquals(i, taskResult.getTaskIndex());
        }

        assertEquals(1, listener.workloadResults.size());
        WorkloadRunResult workloadResult = listener.workloadResults.get(0);
        assertEquals(WorkloadOutcome.COMPLETED, workloadResult.getOutcome());
        assertEquals(3, workloadResult.getTotalTasks());
        assertEquals(3, workloadResult.getCompletedTasks());
        assertEquals(ExecutionLifecycleState.COMPLETED, run.getState());
    }

    // PARALLEL SCHEDULER — bounded by the injected worker pool
    @Test
    public void parallelSchedulerIsBoundedByWorkerPool() throws Exception {
        FakeWorkerPool pool = new FakeWorkerPool(2);
        ParallelTaskSchedulerModule scheduler = new ParallelTaskSchedulerModule(pool);

        WorkloadRun run = newWorkloadRun("run-par");
        FakeListener listener = new FakeListener(5);
        run.addListener(listener);

        FakeCancellationToken token = new FakeCancellationToken();
        AtomicInteger inFlight = new AtomicInteger(0);
        AtomicInteger maxInFlight = new AtomicInteger(0);

        List<LxTaskInt> tasks = new ArrayList<>();

        for (int i = 0; i < 5; i++)
            tasks.add(new FakeTask("task-" + i, null, inFlight, maxInFlight, 40L, false, false));

        List<TaskRun> taskRuns = newTaskRuns(run, tasks, token);

        for (int i = 0; i < taskRuns.size(); i++)
            run.addTaskRun(taskRuns.get(i));

        ProcessingResult<Boolean> result = scheduler.scheduleTasks(taskRuns, new FakeWorkloadContext(token, null));

        assertTrue(result.getSuccess());
        assertEquals(5, pool.submittedTasks.size());

        awaitWorkload(listener);
        pool.shutdown(5000L);

        assertTrue(maxInFlight.get() <= 2, "parallel dispatch exceeded the pool bound: " + maxInFlight.get());
        assertEquals(5, listener.taskResults.size());
        assertEquals(1, listener.workloadResults.size());
        assertEquals(WorkloadOutcome.COMPLETED, listener.workloadResults.get(0).getOutcome());
    }

    // FAILURE PATH — processor error + thrown exception -> FAILED outcomes,
    // listeners still exactly-once, workload FAILED
    @Test
    public void failurePathsStillNotifyExactlyOnce() throws Exception {
        FakeWorkerPool pool = new FakeWorkerPool(2);
        ParallelTaskSchedulerModule scheduler = new ParallelTaskSchedulerModule(pool);

        WorkloadRun run = newWorkloadRun("run-fail");
        FakeListener listener = new FakeListener(3);
        run.addListener(listener);

        FakeCancellationToken token = new FakeCancellationToken();
        List<LxTaskInt> tasks = new ArrayList<>();
        tasks.add(new FakeTask("ok-task", null));
        tasks.add(new FakeTask("fail-task", null, null, null, 0L, true, false));
        tasks.add(new FakeTask("throw-task", null, null, null, 0L, false, true));

        List<TaskRun> taskRuns = newTaskRuns(run, tasks, token);

        for (int i = 0; i < taskRuns.size(); i++)
            run.addTaskRun(taskRuns.get(i));

        assertTrue(scheduler.scheduleTasks(taskRuns, new FakeWorkloadContext(token, null)).getSuccess());

        awaitWorkload(listener);
        pool.shutdown(5000L);

        assertEquals(3, listener.taskResults.size());

        int completed = 0;
        int failed = 0;

        for (int i = 0; i < listener.taskResults.size(); i++) {
            TaskRunOutcome outcome = listener.taskResults.get(i).getOutcome();

            if (outcome == TaskRunOutcome.COMPLETED)
                completed++;
            else if (outcome == TaskRunOutcome.FAILED)
                failed++;
        }

        assertEquals(1, completed);
        assertEquals(2, failed);

        assertEquals(1, listener.workloadResults.size());
        WorkloadRunResult workloadResult = listener.workloadResults.get(0);
        assertEquals(WorkloadOutcome.FAILED, workloadResult.getOutcome());
        assertEquals(1, workloadResult.getCompletedTasks());
        assertEquals(2, workloadResult.getFailedTasks());
        assertEquals(ExecutionLifecycleState.FAILED, run.getState());
    }

    // THROWING LISTENER — must not affect the run outcome
    @Test
    public void throwingListenerDoesNotAffectOutcome() throws Exception {
        FakeWorkerPool pool = new FakeWorkerPool(1);
        SequentialTaskSchedulerModule scheduler = new SequentialTaskSchedulerModule(pool);

        WorkloadRun run = newWorkloadRun("run-throw-listener");
        FakeListener listener = new FakeListener(1);
        listener.throwOnTask.set(true);
        listener.throwOnWorkload.set(true);
        run.addListener(listener);

        FakeCancellationToken token = new FakeCancellationToken();
        List<LxTaskInt> tasks = new ArrayList<>();
        tasks.add(new FakeTask("task-a", null));

        List<TaskRun> taskRuns = newTaskRuns(run, tasks, token);
        run.addTaskRun(taskRuns.get(0));

        assertTrue(scheduler.scheduleTasks(taskRuns, new FakeWorkloadContext(token, null)).getSuccess());

        // listener throws on both callbacks — the workload-finished latch is
        // never counted down by the throwing listener, so wait on run state
        long deadline = System.currentTimeMillis() + 10000L;

        while (run.getState() != ExecutionLifecycleState.COMPLETED && System.currentTimeMillis() < deadline)
            Thread.sleep(10L);

        pool.shutdown(5000L);

        assertEquals(ExecutionLifecycleState.COMPLETED, run.getState());
        assertEquals(WorkloadOutcome.COMPLETED, run.getOutcome());
        assertEquals(0, listener.taskResults.size());
        assertEquals(0, listener.workloadResults.size());
    }

    // CANCELLATION — pre-cancelled token -> CANCELLED outcomes, workload CANCELLED
    @Test
    public void cancelledTokenProducesCancelledOutcomes() throws Exception {
        FakeWorkerPool pool = new FakeWorkerPool(2);
        ParallelTaskSchedulerModule scheduler = new ParallelTaskSchedulerModule(pool);

        WorkloadRun run = newWorkloadRun("run-cancel");
        FakeListener listener = new FakeListener(2);
        run.addListener(listener);

        FakeCancellationToken token = new FakeCancellationToken().cancelled();
        List<LxTaskInt> tasks = new ArrayList<>();
        tasks.add(new FakeTask("task-a", null));
        tasks.add(new FakeTask("task-b", null));

        List<TaskRun> taskRuns = newTaskRuns(run, tasks, token);

        for (int i = 0; i < taskRuns.size(); i++)
            run.addTaskRun(taskRuns.get(i));

        assertTrue(scheduler.scheduleTasks(taskRuns, new FakeWorkloadContext(token, null)).getSuccess());

        awaitWorkload(listener);
        pool.shutdown(5000L);

        assertEquals(2, listener.taskResults.size());

        for (int i = 0; i < listener.taskResults.size(); i++)
            assertEquals(TaskRunOutcome.CANCELLED, listener.taskResults.get(i).getOutcome());

        assertEquals(1, listener.workloadResults.size());
        assertEquals(WorkloadOutcome.CANCELLED, listener.workloadResults.get(0).getOutcome());
        assertEquals(2, listener.workloadResults.get(0).getCancelledTasks());
    }

    // VALIDATION — null/empty inputs
    @Test
    public void scheduleTasksValidatesInput() {
        FakeWorkerPool pool = new FakeWorkerPool(1);
        ParallelTaskSchedulerModule scheduler = new ParallelTaskSchedulerModule(pool);
        LxWorkloadContextInt context = new FakeWorkloadContext(new FakeCancellationToken(), null);

        assertFalse(scheduler.scheduleTasks(null, context).getSuccess());
        assertFalse(scheduler.scheduleTasks(new ArrayList<TaskRun>(), null).getSuccess());
        assertTrue(scheduler.scheduleTasks(new ArrayList<TaskRun>(), context).getSuccess());

        SequentialTaskSchedulerModule sequential = new SequentialTaskSchedulerModule(pool);
        assertFalse(sequential.scheduleTasks(null, context).getSuccess());

        pool.shutdown(5000L);
    }

    // STRATEGY SELECTION RULE — §4.6 deterministic helper
    @Test
    public void strategySelectionFollowsSection46Rule() {
        // PARTITIONING only when explicitly requested AND supported
        assertEquals(ExecutionStrategyType.PARTITIONING, ExecutionStrategySelector.selectStrategy(ExecutionStrategyType.PARTITIONING, DataStrategyType.SHARED_READ_ONLY, 4));
        assertEquals(ExecutionStrategyType.PARTITIONING, ExecutionStrategySelector.selectStrategy(ExecutionStrategyType.PARTITIONING, DataStrategyType.COPY_PER_TASK, 4));
        assertEquals(ExecutionStrategyType.BATCH_DISTRIBUTION, ExecutionStrategySelector.selectStrategy(ExecutionStrategyType.PARTITIONING, DataStrategyType.SHARED_MUTABLE, 4));
        assertEquals(ExecutionStrategyType.BATCH_DISTRIBUTION, ExecutionStrategySelector.selectStrategy(ExecutionStrategyType.PARTITIONING, DataStrategyType.RELOAD_PER_TASK, 4));
        assertEquals(ExecutionStrategyType.BATCH_DISTRIBUTION, ExecutionStrategySelector.selectStrategy(ExecutionStrategyType.PARTITIONING, null, 4));

        // otherwise BATCH_DISTRIBUTION when maxParallelTasks > 1
        assertEquals(ExecutionStrategyType.BATCH_DISTRIBUTION, ExecutionStrategySelector.selectStrategy(null, DataStrategyType.SHARED_READ_ONLY, 2));
        assertEquals(ExecutionStrategyType.BATCH_DISTRIBUTION, ExecutionStrategySelector.selectStrategy(ExecutionStrategyType.BATCH_DISTRIBUTION, DataStrategyType.SHARED_MUTABLE, 8));

        // else implicit SEQUENTIAL_SINGLE
        assertEquals(ExecutionStrategyType.SEQUENTIAL_SINGLE, ExecutionStrategySelector.selectStrategy(null, DataStrategyType.SHARED_READ_ONLY, 1));
        assertEquals(ExecutionStrategyType.SEQUENTIAL_SINGLE, ExecutionStrategySelector.selectStrategy(ExecutionStrategyType.PARTITIONING, DataStrategyType.SHARED_MUTABLE, 1));
        assertEquals(ExecutionStrategyType.SEQUENTIAL_SINGLE, ExecutionStrategySelector.selectStrategy(null, null, 0));
    }

    // BATCH DISTRIBUTION STRATEGY — dynamic per-task-run dispatch + distributor
    @Test
    public void batchDistributionStrategyDispatchesAllTaskRuns() throws Exception {
        FakeWorkerPool pool = new FakeWorkerPool(2);
        BatchDistributionStrategyModule strategy = new BatchDistributionStrategyModule(pool);

        assertEquals(ExecutionStrategyType.BATCH_DISTRIBUTION, strategy.getType());

        WorkloadRun run = newWorkloadRun("run-batch");
        FakeListener listener = new FakeListener(3);
        run.addListener(listener);

        FakeCancellationToken token = new FakeCancellationToken();
        List<LxTaskInt> tasks = new ArrayList<>();
        tasks.add(new FakeTask("task-a", null));
        tasks.add(new FakeTask("task-b", null));
        tasks.add(new FakeTask("task-c", null));

        List<TaskRun> taskRuns = newTaskRuns(run, tasks, token);

        for (int i = 0; i < taskRuns.size(); i++)
            run.addTaskRun(taskRuns.get(i));

        assertTrue(strategy.executeWorkload(run, new FakeWorkloadContext(token, null)).getSuccess());
        assertEquals(3, pool.submittedTasks.size());

        awaitWorkload(listener);
        pool.shutdown(5000L);

        assertEquals(3, listener.taskResults.size());
        assertEquals(1, listener.workloadResults.size());
        assertEquals(WorkloadOutcome.COMPLETED, listener.workloadResults.get(0).getOutcome());
    }

    @Test
    public void batchDistributorDrainsThenReportsTerminal() {
        BatchDistributionStrategyModule strategy = new BatchDistributionStrategyModule(new FakeWorkerPool(1));
        BatchDistributorInt distributor = strategy.createBatchDistributor();

        assertNotNull(distributor);

        assertTrue(distributor.offerBatch("batch-1").getSuccess());
        assertTrue(distributor.offerBatch("batch-2").getSuccess());
        assertFalse(distributor.offerBatch(null).getSuccess());
        assertFalse(distributor.takeBatch(-1L).getSuccess());

        ProcessingResult<Object> first = distributor.takeBatch(1000L);
        ProcessingResult<Object> second = distributor.takeBatch(1000L);

        assertTrue(first.getSuccess());
        assertTrue(second.getSuccess());
        assertNotEquals(first.getData(), second.getData());

        // not finished yet -> timeout error, not the drained error
        ProcessingResult<Object> timeout = distributor.takeBatch(20L);
        assertFalse(timeout.getSuccess());

        assertTrue(distributor.finish().getSuccess());
        assertTrue(distributor.finish().getSuccess(), "finish must be idempotent");
        assertFalse(distributor.offerBatch("batch-3").getSuccess());

        ProcessingResult<Object> drained = distributor.takeBatch(1000L);
        assertFalse(drained.getSuccess());
        assertTrue(drained.getMessage().contains("drained"));
    }

    // PARTITIONING STRATEGY — pinned contiguous groups + DatasetPartitionerInt
    @Test
    public void partitioningStrategyPinsGroupsAndPartitionsDataset() throws Exception {
        FakeWorkerPool pool = new FakeWorkerPool(4);
        PartitioningStrategyModule strategy = new PartitioningStrategyModule(pool);

        assertEquals(ExecutionStrategyType.PARTITIONING, strategy.getType());

        WorkloadRun run = newWorkloadRun("run-part");
        FakeListener listener = new FakeListener(4);
        run.addListener(listener);

        FakeCancellationToken token = new FakeCancellationToken();
        List<LxTaskInt> tasks = new ArrayList<>();

        for (int i = 0; i < 4; i++)
            tasks.add(new FakeTask("task-" + i, null));

        List<TaskRun> taskRuns = newTaskRuns(run, tasks, token);

        for (int i = 0; i < taskRuns.size(); i++)
            run.addTaskRun(taskRuns.get(i));

        // no profiles and no workload config -> single partition fallback
        assertTrue(strategy.executeWorkload(run, new FakeWorkloadContext(token, null)).getSuccess());
        assertEquals(1, pool.submittedTasks.size());

        awaitWorkload(listener);
        pool.shutdown(5000L);

        assertEquals(4, listener.taskResults.size());
        assertEquals(WorkloadOutcome.COMPLETED, listener.workloadResults.get(0).getOutcome());

        // DatasetPartitionerInt — deterministic contiguous split of a List
        List<Object> dataset = new ArrayList<>();

        for (int i = 0; i < 10; i++)
            dataset.add("element-" + i);

        ProcessingResult<Integer> countResult = strategy.resolvePartitionCount(dataset, 3);
        assertTrue(countResult.getSuccess());
        assertEquals(3, countResult.getData());

        ProcessingResult<Integer> clamped = strategy.resolvePartitionCount(dataset, 100);
        assertEquals(10, clamped.getData());

        ProcessingResult<Object> partition0 = strategy.fetchPartition(dataset, 0, 3);
        ProcessingResult<Object> partition1 = strategy.fetchPartition(dataset, 1, 3);
        ProcessingResult<Object> partition2 = strategy.fetchPartition(dataset, 2, 3);

        assertTrue(partition0.getSuccess());
        assertTrue(partition1.getSuccess());
        assertTrue(partition2.getSuccess());

        List<?> p0 = (List<?>) partition0.getData();
        List<?> p1 = (List<?>) partition1.getData();
        List<?> p2 = (List<?>) partition2.getData();

        assertEquals(3, p0.size());
        assertEquals(3, p1.size());
        assertEquals(4, p2.size());
        assertEquals("element-0", p0.get(0));
        assertEquals("element-9", p2.get(p2.size() - 1));

        // unsupported dataset type -> error, never silent fallback
        assertFalse(strategy.resolvePartitionCount(new Object(), 3).getSuccess());
        assertFalse(strategy.fetchPartition(dataset, 3, 3).getSuccess());
        assertFalse(strategy.fetchPartition(null, 0, 3).getSuccess());
    }

    // REJECTED DISPATCH (B-1 regression) — a WorkerPoolInt.submit rejection
    // must still terminate every scheduled slot: synthesized FAILED
    // TaskRunResults, exactly-once onTaskRunFinished and the
    // onWorkloadFinished latch must fire so the run can go terminal
    @Test
    public void parallelSchedulerRejectedDispatchStillTerminatesWorkload() throws Exception {
        FakeWorkerPool pool = new FakeWorkerPool(2);
        pool.rejectSubmissions.set(true);
        ParallelTaskSchedulerModule scheduler = new ParallelTaskSchedulerModule(pool);

        WorkloadRun run = newWorkloadRun("run-reject-par");
        FakeListener listener = new FakeListener(3);
        run.addListener(listener);

        FakeCancellationToken token = new FakeCancellationToken();
        List<LxTaskInt> tasks = new ArrayList<>();
        tasks.add(new FakeTask("task-a", null));
        tasks.add(new FakeTask("task-b", null));
        tasks.add(new FakeTask("task-c", null));

        List<TaskRun> taskRuns = newTaskRuns(run, tasks, token);

        for (int i = 0; i < taskRuns.size(); i++)
            run.addTaskRun(taskRuns.get(i));

        assertFalse(scheduler.scheduleTasks(taskRuns, new FakeWorkloadContext(token, null)).getSuccess());

        // all rejections are terminated synchronously on the caller thread —
        // the workload-finished latch must already be satisfied
        awaitWorkload(listener);
        pool.shutdown(5000L);

        assertEquals(3, listener.taskResults.size());

        for (int i = 0; i < listener.taskResults.size(); i++) {
            TaskRunResult taskResult = listener.taskResults.get(i);
            assertEquals(TaskRunOutcome.FAILED, taskResult.getOutcome());
            assertTrue(taskResult.getErrorMessage().contains("rejected"));
        }

        assertEquals(1, listener.workloadResults.size());
        WorkloadRunResult workloadResult = listener.workloadResults.get(0);
        assertEquals(WorkloadOutcome.FAILED, workloadResult.getOutcome());
        assertEquals(3, workloadResult.getTotalTasks());
        assertEquals(3, workloadResult.getFailedTasks());
        assertEquals(ExecutionLifecycleState.FAILED, run.getState());
    }

    @Test
    public void batchStrategyRejectedDispatchStillTerminatesWorkload() throws Exception {
        FakeWorkerPool pool = new FakeWorkerPool(2);
        pool.rejectSubmissions.set(true);
        BatchDistributionStrategyModule strategy = new BatchDistributionStrategyModule(pool);

        WorkloadRun run = newWorkloadRun("run-reject-batch");
        FakeListener listener = new FakeListener(2);
        run.addListener(listener);

        FakeCancellationToken token = new FakeCancellationToken();
        List<LxTaskInt> tasks = new ArrayList<>();
        tasks.add(new FakeTask("task-a", null));
        tasks.add(new FakeTask("task-b", null));

        List<TaskRun> taskRuns = newTaskRuns(run, tasks, token);

        for (int i = 0; i < taskRuns.size(); i++)
            run.addTaskRun(taskRuns.get(i));

        assertFalse(strategy.executeWorkload(run, new FakeWorkloadContext(token, null)).getSuccess());

        awaitWorkload(listener);
        pool.shutdown(5000L);

        assertEquals(2, listener.taskResults.size());

        for (int i = 0; i < listener.taskResults.size(); i++)
            assertEquals(TaskRunOutcome.FAILED, listener.taskResults.get(i).getOutcome());

        assertEquals(1, listener.workloadResults.size());
        assertEquals(WorkloadOutcome.FAILED, listener.workloadResults.get(0).getOutcome());
        assertEquals(2, listener.workloadResults.get(0).getFailedTasks());
    }

    @Test
    public void sequentialSchedulerRejectedDispatchStillTerminatesWorkload() throws Exception {
        FakeWorkerPool pool = new FakeWorkerPool(1);
        pool.rejectSubmissions.set(true);
        SequentialTaskSchedulerModule scheduler = new SequentialTaskSchedulerModule(pool);

        WorkloadRun run = newWorkloadRun("run-reject-seq");
        FakeListener listener = new FakeListener(2);
        run.addListener(listener);

        FakeCancellationToken token = new FakeCancellationToken();
        List<LxTaskInt> tasks = new ArrayList<>();
        tasks.add(new FakeTask("task-a", null));
        tasks.add(new FakeTask("task-b", null));

        List<TaskRun> taskRuns = newTaskRuns(run, tasks, token);

        for (int i = 0; i < taskRuns.size(); i++)
            run.addTaskRun(taskRuns.get(i));

        assertFalse(scheduler.scheduleTasks(taskRuns, new FakeWorkloadContext(token, null)).getSuccess());

        awaitWorkload(listener);
        pool.shutdown(5000L);

        assertEquals(2, listener.taskResults.size());

        for (int i = 0; i < listener.taskResults.size(); i++)
            assertEquals(TaskRunOutcome.FAILED, listener.taskResults.get(i).getOutcome());

        assertEquals(1, listener.workloadResults.size());
        assertEquals(WorkloadOutcome.FAILED, listener.workloadResults.get(0).getOutcome());
        assertEquals(2, listener.workloadResults.get(0).getFailedTasks());
    }
}
