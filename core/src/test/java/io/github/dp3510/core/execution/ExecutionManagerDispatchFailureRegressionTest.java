package io.github.dp3510.core.execution;

// java
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// core
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.execution.models.ExecutionFailurePolicy;
import io.github.dp3510.core.execution.models.ExecutionTask;
import io.github.dp3510.core.execution.models.TaskRun;
import io.github.dp3510.core.execution.models.TaskRunOutcome;
import io.github.dp3510.core.execution.models.TaskRunResult;
import io.github.dp3510.core.execution.models.TaskRunState;
import io.github.dp3510.core.execution.models.WorkloadOutcome;
import io.github.dp3510.core.execution.models.WorkloadRun;
import io.github.dp3510.core.execution.models.WorkloadRunResult;
import io.github.dp3510.core.execution.spi.ConfigurationResolverInt;
import io.github.dp3510.core.execution.spi.CycleControllerInt;
import io.github.dp3510.core.execution.spi.ExecutionPermitInt;
import io.github.dp3510.core.execution.spi.ExecutionSchedulerInt;
import io.github.dp3510.core.execution.spi.ExecutionStrategyInt;
import io.github.dp3510.core.execution.spi.TaskSchedulerInt;
import io.github.dp3510.core.execution.spi.WorkerPoolInt;
import io.github.dp3510.core.interfaces.configuration.LxBatchConfigurationInt;
import io.github.dp3510.core.interfaces.configuration.LxCancellationConfigurationInt;
import io.github.dp3510.core.interfaces.configuration.LxConcurrencyConfigurationInt;
import io.github.dp3510.core.interfaces.configuration.LxCycleConfigurationInt;
import io.github.dp3510.core.interfaces.configuration.LxDataConfigurationInt;
import io.github.dp3510.core.interfaces.configuration.LxResourceConfigurationInt;
import io.github.dp3510.core.interfaces.configuration.LxTaskConfigurationInt;
import io.github.dp3510.core.interfaces.configuration.LxWorkloadConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxDataStrategyInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionContextInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionListenerInt;
import io.github.dp3510.core.interfaces.execution.LxTaskInt;
import io.github.dp3510.core.interfaces.execution.LxTaskProcessorInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadContextInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadInt;
import io.github.dp3510.core.modules.ExecutionModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
// own

import static org.junit.jupiter.api.Assertions.*;

// DEV-001 regression (plan/universal-registry ur-14), re-aligned to the
// AUD-001 marking contract (core-2-0-stage-1 D-EXE-4/D-EXE-5): acceptance
// intent is expressed through TaskRun dispatch-state marks and the
// manager's schedule-error branch distinguishes proven-zero-accepted
// from ambiguous foreign dispatch — the terminalTaskCount heuristic and
// the unconditional failAllTaskRuns are gone:
//   1. scheduleWorkload error with every slot marked REJECTED (proven
//      zero-accepted) -> failDispatchRejectedTaskRuns synchronously
//      terminates every slot FAILED ("schedule-failed: ...") and the
//      runWorkload call reports the "could not be dispatched" error;
//      the run still emits exactly one onWorkloadFinished;
//   2. scheduleWorkload error AFTER partial dispatch -> WARNING only, the
//      runWorkload call still reports dispatched and the run finalizes
//      through the listener aggregation path exactly once;
//   3. a per-slot WorkerPoolInt.submit rejection -> that slot reaches a
//      terminal FAILED notification exactly once while accepted siblings
//      complete normally; a fully rejected dispatch is proven
//      zero-accepted, so runWorkload reports the dispatch error while
//      the listener events still fire exactly once.
public class ExecutionManagerDispatchFailureRegressionTest {

    // HELPERS
    // every real pool created by the wiring helpers is tracked here so
    // @AfterEach can drain it — leaked execution-worker-* threads would
    // trip ExecutionModuleWiringTest's global thread-name scan
    private static final List<WorkerPoolInt> CREATED_POOLS = new CopyOnWriteArrayList<>();

    private static ExecutionModule newExecutionModule(
        int failurePolicyOrdinal
    ) {
        return newExecutionModule(failurePolicyOrdinal, 8);
    }

    private static ExecutionModule newExecutionModule(
        int failurePolicyOrdinal,
        int maxWorkloads
    ) {
        return new ExecutionModule(
            true,
            4,
            maxWorkloads,
            4,
            -1L,
            64,
            5000L,
            failurePolicyOrdinal,
            true,
            250L,
            true,
            60000L
        );
    }

    private static ExecutionSchedulerInt newScheduler(
        WorkerPoolInt workerPool
    ) {
        List<ExecutionStrategyInt> strategies = new ArrayList<>();
        strategies.add(new BatchDistributionStrategyModule(workerPool));
        strategies.add(new PartitioningStrategyModule(workerPool));

        List<TaskSchedulerInt> taskSchedulers = new ArrayList<>();
        taskSchedulers.add(new SequentialTaskSchedulerModule(workerPool));
        taskSchedulers.add(new ParallelTaskSchedulerModule(workerPool));

        return new ExecutionSchedulerModule(strategies, taskSchedulers);
    }

    private static ExecutionModule prepareExecutionModule() {
        ExecutionModule executionModule = newExecutionModule(ExecutionFailurePolicy.CONTINUE_INDEPENDENT.ordinal());
        ModuleManager.setExecutionModule(executionModule);

        return executionModule;
    }

    private static ExecutionWorkerPoolModule newTrackedPool(
        ExecutionModule executionModule
    ) {
        ExecutionWorkerPoolModule pool = new ExecutionWorkerPoolModule(executionModule);
        CREATED_POOLS.add(pool);

        return pool;
    }

    private static ExecutionManagerModule newManager(
        WorkerPoolInt workerPool,
        ExecutionSchedulerInt scheduler
    ) {
        CycleControllerInt cycleController = new CycleControllerModule(new ArrayList<LxDataStrategyInt>());
        ConfigurationResolverInt resolver = new ExecutionProfileResolverModule();

        return new ExecutionManagerModule(workerPool, scheduler, cycleController, resolver);
    }

    @AfterEach
    public void restoreExecutionModule() {
        ModuleManager.setExecutionModule(new ExecutionModule());

        for (int i = 0; i < CREATED_POOLS.size(); i++)
            CREATED_POOLS.get(i).shutdown(1000L);

        CREATED_POOLS.clear();
    }

    // ZERO DISPATCH — scheduleWorkload fails after marking every slot
    // REJECTED (proven zero-acceptance), so the manager's narrow
    // failDispatchRejectedTaskRuns pass must failAllTaskRuns-equivalent
    // synchronously: every built slot gets a FAILED "schedule-failed"
    // outcome, exactly one onTaskRunFinished per slot, exactly one
    // onWorkloadFinished(FAILED), and runWorkload reports the error
    @Test
    public void testScheduleFailureWithZeroDispatchFailsAllSlots() {
        ExecutionModule executionModule = prepareExecutionModule();
        ExecutionWorkerPoolModule realPool = newTrackedPool(executionModule);
        ExecutionSchedulerInt scheduler = new FailingScheduler(newScheduler(realPool));
        ExecutionManagerModule manager = newManager(realPool, scheduler);

        FakeTask taskA = new FakeTask("zero-a");
        FakeTask taskB = new FakeTask("zero-b");
        FakeTask taskC = new FakeTask("zero-c");
        FakeWorkload workload = new FakeWorkload("wl-zero-dispatch", taskA, taskB, taskC);
        FakeListener listener = new FakeListener();

        assertTrue(manager.registerWorkload(workload).getSuccess());
        assertTrue(manager.addRunListener("wl-zero-dispatch", listener).getSuccess());

        ProcessingResult<String> runResult = manager.runWorkload("wl-zero-dispatch");

        assertFalse(runResult.getSuccess(), "a zero-dispatch schedule failure must surface as a runWorkload error");

        // failDispatchRejectedTaskRuns ran synchronously inside
        // runWorkload — every slot already notified FAILED exactly once,
        // no worker ever ran
        assertEquals(3, listener.taskFinishedCount.get(), "every built slot must emit exactly one onTaskRunFinished");

        for (int i = 0; i < listener.taskResults.size(); i++) {
            TaskRunResult taskResult = listener.taskResults.get(i);
            assertEquals(TaskRunOutcome.FAILED, taskResult.getOutcome());
            assertTrue(taskResult.getErrorMessage() != null && taskResult.getErrorMessage().contains("schedule-failed"),
                "synthesized failure must name the schedule-failed cause, got [" + taskResult.getErrorMessage() + "]");
        }

        assertEquals(1, listener.workloadFinishedCount.get(), "the failed run must emit exactly one onWorkloadFinished");
        assertNotNull(listener.workloadResult);
        assertEquals(WorkloadOutcome.FAILED, listener.workloadResult.getOutcome());
        assertEquals(3, listener.workloadResult.getTotalTasks());
        assertEquals(3, listener.workloadResult.getFailedTasks());
        assertEquals(0, listener.workloadResult.getCompletedTasks());

        assertEquals(0, taskA.processCalls.get());
        assertEquals(0, taskB.processCalls.get());
        assertEquals(0, taskC.processCalls.get());

        assertTrue(manager.awaitTermination(5000L).getData());
        assertEquals(0, manager.getActiveRunCount());
    }

    // PARTIAL DISPATCH — the scheduler accepts some slots and reports an
    // error after partial rejection: proven-accepted slots exist at
    // return, so the manager must take the WARNING path — runWorkload
    // still reports the run as dispatched and the run finalizes through
    // listener aggregation with mixed COMPLETED/FAILED outcomes exactly
    // once
    @Test
    public void testPartialDispatchAggregatesThroughListeners() throws Exception {
        ExecutionModule executionModule = prepareExecutionModule();
        ExecutionWorkerPoolModule realPool = newTrackedPool(executionModule);

        // reject exactly the second pool submission — the BATCH_DISTRIBUTION
        // strategy (maxParallelTasks=4) submits one ExecutionTask per task
        // run in declared order, so slot index 1 is deterministically the
        // rejected one while slots 0 and 2 reach real workers
        SelectiveRejectingWorkerPool pool = new SelectiveRejectingWorkerPool(realPool);
        pool.rejectSubmitOrdinals.add(1);

        ExecutionSchedulerInt scheduler = newScheduler(pool);
        ExecutionManagerModule manager = newManager(pool, scheduler);

        FakeTask taskA = new FakeTask("partial-a");
        FakeTask taskB = new FakeTask("partial-b");
        FakeTask taskC = new FakeTask("partial-c");
        FakeWorkload workload = new FakeWorkload("wl-partial-dispatch", new FakeWorkloadConfig(4), taskA, taskB, taskC);
        FakeListener listener = new FakeListener();

        assertTrue(manager.registerWorkload(workload).getSuccess());
        assertTrue(manager.addRunListener("wl-partial-dispatch", listener).getSuccess());

        ProcessingResult<String> runResult = manager.runWorkload("wl-partial-dispatch");

        assertTrue(runResult.getSuccess(), "partial dispatch must still report the run as dispatched (WARNING path)");
        assertNotNull(runResult.getData());

        assertTrue(manager.awaitTermination(15000L).getData(), "the partially dispatched run must finalize through listener events");

        assertEquals(3, listener.taskFinishedCount.get(), "every slot must emit exactly one onTaskRunFinished");
        assertEquals(1, listener.workloadFinishedCount.get(), "the run must emit exactly one onWorkloadFinished");
        assertNotNull(listener.workloadResult);
        assertEquals(WorkloadOutcome.FAILED, listener.workloadResult.getOutcome());
        assertEquals(3, listener.workloadResult.getTotalTasks());
        assertEquals(2, listener.workloadResult.getCompletedTasks());
        assertEquals(1, listener.workloadResult.getFailedTasks());

        int completedCount = 0;
        int failedCount = 0;

        for (int i = 0; i < listener.taskResults.size(); i++) {
            TaskRunResult taskResult = listener.taskResults.get(i);

            if (taskResult.getOutcome() == TaskRunOutcome.COMPLETED)
                completedCount++;
            else if (taskResult.getOutcome() == TaskRunOutcome.FAILED) {
                failedCount++;
                assertTrue(taskResult.getErrorMessage() != null && taskResult.getErrorMessage().contains("rejected"),
                    "the rejected slot must carry the dispatch-rejection reason, got [" + taskResult.getErrorMessage() + "]");
            }
        }

        assertEquals(2, completedCount);
        assertEquals(1, failedCount);

        // the rejected slot never reached a worker; the accepted slots ran once
        assertEquals(0, taskB.processCalls.get(), "the pool-rejected task must never execute");
        assertEquals(1, taskA.processCalls.get());
        assertEquals(1, taskC.processCalls.get());

        assertEquals(0, manager.getActiveRunCount());
    }

    // PER-SLOT REJECTION — the sequential scheduler submits one
    // ExecutionTask for the whole run; the pool rejects it, every slot
    // is marked REJECTED and synthesized FAILED inside scheduleWorkload,
    // and the manager sees proven zero-accepted slots — runWorkload
    // reports the dispatch error while every slot still reached a
    // terminal FAILED notification exactly once so the workload-finished
    // latch could complete
    @Test
    public void testSequentialDispatchRejectionFailsEverySlotExactlyOnce() throws Exception {
        ExecutionModule executionModule = prepareExecutionModule();
        ExecutionWorkerPoolModule realPool = newTrackedPool(executionModule);

        // sequential default profile -> exactly one pool submission for
        // the whole run; rejecting ordinal 0 rejects the entire dispatch
        SelectiveRejectingWorkerPool pool = new SelectiveRejectingWorkerPool(realPool);
        pool.rejectSubmitOrdinals.add(0);

        ExecutionSchedulerInt scheduler = newScheduler(pool);
        ExecutionManagerModule manager = newManager(pool, scheduler);

        FakeTask taskA = new FakeTask("reject-a");
        FakeTask taskB = new FakeTask("reject-b");
        FakeWorkload workload = new FakeWorkload("wl-reject-dispatch", taskA, taskB);
        FakeListener listener = new FakeListener();

        assertTrue(manager.registerWorkload(workload).getSuccess());
        assertTrue(manager.addRunListener("wl-reject-dispatch", listener).getSuccess());

        ProcessingResult<String> runResult = manager.runWorkload("wl-reject-dispatch");

        // the rejections are synthesized synchronously inside
        // scheduleWorkload and every slot carries the REJECTED mark, so
        // the manager counts proven zero-accepted slots — the run has
        // already finalized through the shared pending counter and
        // runWorkload reports the "could not be dispatched" error
        assertFalse(runResult.getSuccess(), "a fully rejected dispatch is proven zero-accepted and must surface as a runWorkload error");
        assertTrue(runResult.getMessage() != null && runResult.getMessage().contains("could not be dispatched"),
            "the failure must come from dispatch, got [" + runResult.getMessage() + "]");

        assertTrue(manager.awaitTermination(15000L).getData());

        assertEquals(2, listener.taskFinishedCount.get(), "every rejected slot must emit exactly one onTaskRunFinished");

        for (int i = 0; i < listener.taskResults.size(); i++) {
            TaskRunResult taskResult = listener.taskResults.get(i);
            assertEquals(TaskRunOutcome.FAILED, taskResult.getOutcome());
            assertTrue(taskResult.getErrorMessage() != null && taskResult.getErrorMessage().contains("rejected"),
                "the synthesized failure must name the pool rejection, got [" + taskResult.getErrorMessage() + "]");
        }

        assertEquals(1, listener.workloadFinishedCount.get(), "the rejected run must emit exactly one onWorkloadFinished");
        assertNotNull(listener.workloadResult);
        assertEquals(WorkloadOutcome.FAILED, listener.workloadResult.getOutcome());
        assertEquals(2, listener.workloadResult.getTotalTasks());
        assertEquals(2, listener.workloadResult.getFailedTasks());
        assertEquals(0, listener.workloadResult.getCompletedTasks());

        assertEquals(0, taskA.processCalls.get());
        assertEquals(0, taskB.processCalls.get());

        assertEquals(0, manager.getActiveRunCount());
    }

    // CONCURRENT FAILURE — N parallel runWorkload calls that all hit the
    // zero-dispatch schedule failure must EACH notify their own listeners
    // exactly once (per-slot FAILED + one FAILED workload-finished),
    // release their in-flight admission slot, and leave zero active runs;
    // the follow-up probe proves no slot leaked by reaching dispatch
    // again instead of dying on the admission ceiling
    @Test
    public void testConcurrentScheduleFailuresEachNotifyExactlyOnceAndReleaseSlots() throws Exception {
        int callers = 4;

        ExecutionModule executionModule = newExecutionModule(ExecutionFailurePolicy.CONTINUE_INDEPENDENT.ordinal(), callers);
        ExecutionWorkerPoolModule realPool = newTrackedPool(executionModule);
        ExecutionSchedulerInt scheduler = new FailingScheduler(newScheduler(realPool));
        ExecutionManagerModule manager = newManager(realPool, scheduler);

        List<FakeListener> listeners = new ArrayList<>();
        List<String> workloadIds = new ArrayList<>();

        for (int i = 0; i < callers; i++) {
            String workloadId = "wl-concurrent-fail-" + i;
            FakeTask taskA = new FakeTask("cf-a-" + i);
            FakeTask taskB = new FakeTask("cf-b-" + i);
            FakeWorkload workload = new FakeWorkload(workloadId, taskA, taskB);
            FakeListener listener = new FakeListener();

            assertTrue(manager.registerWorkload(workload).getSuccess());
            assertTrue(manager.addRunListener(workloadId, listener).getSuccess());

            listeners.add(listener);
            workloadIds.add(workloadId);
        }

        CountDownLatch start = new CountDownLatch(1);
        java.util.concurrent.ExecutorService callersPool = java.util.concurrent.Executors.newFixedThreadPool(callers);
        List<java.util.concurrent.Future<ProcessingResult<String>>> futures = new ArrayList<>();

        for (int i = 0; i < callers; i++) {
            final String workloadId = workloadIds.get(i);
            futures.add(callersPool.submit(new java.util.concurrent.Callable<ProcessingResult<String>>() {
                @Override
                public ProcessingResult<String> call() throws Exception {
                    start.await();
                    return manager.runWorkload(workloadId);
                }
            }));
        }

        start.countDown();

        for (int i = 0; i < futures.size(); i++) {
            ProcessingResult<String> result = futures.get(i).get(30L, TimeUnit.SECONDS);

            assertFalse(result.getSuccess(), "a zero-dispatch schedule failure must surface as a runWorkload error");
            assertTrue(result.getMessage() != null && result.getMessage().contains("could not be dispatched"),
                "the failure must come from dispatch, not admission, got [" + result.getMessage() + "]");
        }

        // every failed run notified its own listener exactly once — the
        // concurrent failures cannot double-fire or drop events
        for (int i = 0; i < listeners.size(); i++) {
            FakeListener listener = listeners.get(i);

            assertEquals(2, listener.taskFinishedCount.get(), "workload [" + i + "] must emit exactly one onTaskRunFinished per slot");
            assertEquals(1, listener.workloadFinishedCount.get(), "workload [" + i + "] must emit exactly one onWorkloadFinished");
            assertNotNull(listener.workloadResult);
            assertEquals(WorkloadOutcome.FAILED, listener.workloadResult.getOutcome());
            assertEquals(2, listener.workloadResult.getTotalTasks());
            assertEquals(2, listener.workloadResult.getFailedTasks());
        }

        assertTrue(manager.awaitTermination(15000L).getData(), "all failed runs must finalize");
        assertEquals(0, manager.getActiveRunCount());

        // slot-release probe wave: the ceiling equals the caller count,
        // so EVERY probe must pass admission and reach the (still failing)
        // dispatch — a single in-flight slot leaked by any concurrent
        // failure would shrink the admitted set below the caller count
        // and the rejected probes would report "ceiling" instead of
        // "could not be dispatched"
        List<String> probeIds = new ArrayList<>();
        for (int i = 0; i < callers; i++) {
            String workloadId = "wl-slot-probe-" + i;
            FakeWorkload probeWorkload = new FakeWorkload(workloadId, new FakeTask("probe-task-" + i));

            assertTrue(manager.registerWorkload(probeWorkload).getSuccess());
            probeIds.add(workloadId);
        }

        CountDownLatch probeStart = new CountDownLatch(1);
        List<java.util.concurrent.Future<ProcessingResult<String>>> probeFutures = new ArrayList<>();

        try {
            for (int i = 0; i < probeIds.size(); i++) {
                final String workloadId = probeIds.get(i);
                probeFutures.add(callersPool.submit(new java.util.concurrent.Callable<ProcessingResult<String>>() {
                    @Override
                    public ProcessingResult<String> call() throws Exception {
                        probeStart.await();
                        return manager.runWorkload(workloadId);
                    }
                }));
            }

            probeStart.countDown();

            for (int i = 0; i < probeFutures.size(); i++) {
                ProcessingResult<String> probeResult = probeFutures.get(i).get(30L, TimeUnit.SECONDS);

                assertFalse(probeResult.getSuccess());
                assertTrue(probeResult.getMessage() != null && probeResult.getMessage().contains("could not be dispatched"),
                    "every probe must reach dispatch — a leaked admission slot would report the ceiling instead, got [" + probeResult.getMessage() + "]");
            }
        }
        finally {
            callersPool.shutdownNow();
        }

        assertTrue(manager.awaitTermination(15000L).getData());
        assertEquals(0, manager.getActiveRunCount());
    }

    // FAKE WORKLOAD / TASK / LISTENER / CONFIGS
    private static class FakeWorkload implements LxWorkloadInt {

        private final String workloadId;
        private final LxWorkloadConfigurationInt configuration;
        private final List<LxTaskInt> tasks;

        public FakeWorkload(
            String workloadId,
            LxTaskInt... tasks
        ) {
            this(workloadId, null, tasks);
        }

        public FakeWorkload(
            String workloadId,
            LxWorkloadConfigurationInt configuration,
            LxTaskInt... tasks
        ) {
            this.workloadId = workloadId;
            this.configuration = configuration;
            this.tasks = new ArrayList<>();

            for (int i = 0; i < tasks.length; i++)
                this.tasks.add(tasks[i]);
        }

        @Override
        public String getWorkloadId() { return this.workloadId; }
        @Override
        public String getWorkloadName() { return "Fake Workload " + this.workloadId; }
        @Override
        public ProcessingResult<List<LxTaskInt>> fetchTasks() {
            return ProcessingResult.success(new ArrayList<>(this.tasks));
        }
        @Override
        public LxWorkloadConfigurationInt getConfiguration() { return this.configuration; }
        @Override
        public ProcessingResult<Boolean> validate() {
            return ProcessingResult.success(true);
        }
    }

    private static class FakeTask implements LxTaskInt, LxTaskProcessorInt {

        private final String taskId;
        private final AtomicInteger processCalls;

        public FakeTask(
            String taskId
        ) {
            this.taskId = taskId;
            this.processCalls = new AtomicInteger(0);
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
            this.processCalls.incrementAndGet();
            return ProcessingResult.success(true);
        }
    }

    private static class FakeListener implements LxExecutionListenerInt {

        private final AtomicInteger taskFinishedCount;
        private final AtomicInteger workloadFinishedCount;
        private final List<TaskRunResult> taskResults;
        private volatile WorkloadRunResult workloadResult;
        private final CountDownLatch workloadLatch;

        public FakeListener() {
            this.taskFinishedCount = new AtomicInteger(0);
            this.workloadFinishedCount = new AtomicInteger(0);
            this.taskResults = new CopyOnWriteArrayList<>();
            this.workloadLatch = new CountDownLatch(1);
        }

        @Override
        public void onTaskRunFinished(
            TaskRunResult result
        ) {
            this.taskFinishedCount.incrementAndGet();
            this.taskResults.add(result);
        }

        @Override
        public void onWorkloadFinished(
            WorkloadRunResult result
        ) {
            this.workloadFinishedCount.incrementAndGet();
            this.workloadResult = result;
            this.workloadLatch.countDown();
        }
    }

    // workload-level parallelism wish — maxParallelTasks resolves to
    // BATCH_DISTRIBUTION so each task run is its own pool submission
    private static class FakeWorkloadConfig implements LxWorkloadConfigurationInt {

        private final LxConcurrencyConfigurationInt concurrency;

        public FakeWorkloadConfig(
            int maxParallelTasks
        ) {
            this.concurrency = new FakeConcurrencyConfig(maxParallelTasks);
        }

        @Override
        public LxBatchConfigurationInt getBatch() { return null; }
        @Override
        public LxConcurrencyConfigurationInt getConcurrency() { return this.concurrency; }
        @Override
        public LxDataConfigurationInt getData() { return null; }
        @Override
        public LxCycleConfigurationInt getCycle() { return null; }
        @Override
        public LxResourceConfigurationInt getResource() { return null; }
        @Override
        public LxCancellationConfigurationInt getCancellation() { return null; }
        @Override
        public ProcessingResult<Boolean> validate() {
            return ProcessingResult.success(true);
        }
    }

    private static class FakeConcurrencyConfig implements LxConcurrencyConfigurationInt {

        private final int maxParallelTasks;

        public FakeConcurrencyConfig(
            int maxParallelTasks
        ) {
            this.maxParallelTasks = maxParallelTasks;
        }

        @Override
        public int getMaxParallelTasks() { return this.maxParallelTasks; }
        @Override
        public int getMaxParallelSubtasks() { return 0; }
        @Override
        public int getPreferredWorkerCount() { return 0; }
        @Override
        public ProcessingResult<Boolean> validate() {
            return ProcessingResult.success(true);
        }
    }

    // delegates every call to a real ExecutionSchedulerModule except
    // scheduleWorkload, which fails WITHOUT dispatching or notifying any
    // slot — the exact precondition of the manager's proven-zero-accepted
    // "could not be dispatched" branch. Per the AUD-001 marking contract
    // the fake MUST express its zero-acceptance intent by marking every
    // TaskRun REJECTED before returning the error; an unmarked error
    // return is ambiguous (a foreign scheduler may have accepted work
    // without marking) and would take the conservative tracked-run path
    // instead
    private static class FailingScheduler implements ExecutionSchedulerInt {

        private final ExecutionSchedulerInt delegate;

        public FailingScheduler(
            ExecutionSchedulerInt delegate
        ) {
            this.delegate = delegate;
        }

        @Override
        public ProcessingResult<Boolean> scheduleWorkload(
            WorkloadRun run,
            LxWorkloadContextInt workloadContext
        ) {
            // proven zero-acceptance intent (AUD-001, D-EXE-4): every
            // built slot is marked REJECTED before the error returns so
            // the manager's failDispatchRejectedTaskRuns pass synthesizes
            // the FAILED outcomes through the shared pending counter —
            // unmarked slots would be ambiguous and stay tracked
            List<TaskRun> taskRuns = run.getTaskRuns();

            for (int i = 0; i < taskRuns.size(); i++)
                taskRuns.get(i).tryMarkDispatchRejected();

            return ProcessingResult.error(LogStatus.ERROR, "schedule exploded before any dispatch on purpose.");
        }

        @Override
        public ProcessingResult<Boolean> markTaskRunRunning(
            String taskRunId
        ) {
            return this.delegate.markTaskRunRunning(taskRunId);
        }

        @Override
        public ProcessingResult<Boolean> markTaskRunFinished(
            String taskRunId,
            TaskRunOutcome outcome
        ) {
            return this.delegate.markTaskRunFinished(taskRunId, outcome);
        }

        @Override
        public ProcessingResult<TaskRunState> fetchTaskRunState(
            String taskRunId
        ) {
            return this.delegate.fetchTaskRunState(taskRunId);
        }

        @Override
        public ProcessingResult<Map<String, TaskRunState>> fetchWorkloadStates(
            String workloadRunId
        ) {
            return this.delegate.fetchWorkloadStates(workloadRunId);
        }

        @Override
        public ProcessingResult<Boolean> releaseWorkload(
            String workloadRunId
        ) {
            return this.delegate.releaseWorkload(workloadRunId);
        }
    }

    // WorkerPoolInt wrapper that rejects chosen submit ordinals (0-based,
    // in submission order) and delegates everything else to the real pool —
    // models a pool that refuses part of a dispatch while still accepting
    // the rest
    private static class SelectiveRejectingWorkerPool implements WorkerPoolInt {

        private final WorkerPoolInt delegate;
        private final Set<Integer> rejectSubmitOrdinals;
        private final AtomicInteger submitCount;

        public SelectiveRejectingWorkerPool(
            WorkerPoolInt delegate
        ) {
            this.delegate = delegate;
            this.rejectSubmitOrdinals = new HashSet<>();
            this.submitCount = new AtomicInteger(0);
        }

        @Override
        public ProcessingResult<Boolean> submit(
            ExecutionTask task
        ) {
            try {
                int ordinal = this.submitCount.getAndIncrement();

                if (this.rejectSubmitOrdinals.contains(ordinal))
                    return ProcessingResult.error(LogStatus.ERROR, "Pool rejected submission ordinal [" + ordinal + "] on purpose.");

                return this.delegate.submit(task);
            }
            catch (Exception e) {
                return ProcessingResult.error(LogStatus.EXCEPTION, "Submit failed.", e);
            }
        }

        @Override
        public ProcessingResult<ExecutionPermitInt> acquirePermit(
            String ownerId,
            int maxConcurrency
        ) {
            return this.delegate.acquirePermit(ownerId, maxConcurrency);
        }

        @Override
        public ProcessingResult<Boolean> releasePermit(
            ExecutionPermitInt permit
        ) {
            return this.delegate.releasePermit(permit);
        }

        @Override
        public ProcessingResult<Integer> getActiveWorkerCount() {
            return this.delegate.getActiveWorkerCount();
        }

        @Override
        public ProcessingResult<Integer> getQueuedCount() {
            return this.delegate.getQueuedCount();
        }

        @Override
        public ProcessingResult<Boolean> shutdown(
            long timeoutMillis
        ) {
            return this.delegate.shutdown(timeoutMillis);
        }

        @Override
        public ProcessingResult<Boolean> isShutdown() {
            return this.delegate.isShutdown();
        }
    }
}
