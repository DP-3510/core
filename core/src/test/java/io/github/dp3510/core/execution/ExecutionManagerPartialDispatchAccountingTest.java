package io.github.dp3510.core.execution;

// java
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// core
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.execution.models.ExecutionFailurePolicy;
import io.github.dp3510.core.execution.models.ExecutionTask;
import io.github.dp3510.core.execution.models.TaskDispatchState;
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

// AUD-001 acceptance tests (plan/core-2-0-stage-1 sections/01 §4 test
// matrix S1-S9 + S13 exactly-once): deterministic latch/barrier-driven
// coverage of the mark-based partial-dispatch accounting contract —
// proven-zero-accepted error, partial WARNING+success, and ambiguous
// slots never synthesized FAILED. No sleeping anywhere: every
// interleaving is pinned by CountDownLatch / CyclicBarrier /
// ExecutorService futures with timeouts.
//   S1 first ordinal rejection with later accepts;
//   S2 middle ordinal rejection;
//   S3 last ordinal rejection after all accepts;
//   S4 all submits rejected -> proven zero-accepted runWorkload error;
//   S5 accepted-blocked-then-failure (blocked slot never falsified);
//   S6 completion before failure handling (recorded COMPLETED kept);
//   S7 completion after failure handling (late COMPLETED exactly once);
//   S8 simultaneous completions (shared pendingTaskCount fires once);
//   S9 bounded-queue capacity rejection mid-dispatch through the REAL
//      ExecutionWorkerPoolModule (concurrency=1, queue=1);
//   S13 exactly-once accounting asserted in every scenario: one
//      onTaskRunFinished per slot, one onWorkloadFinished per run,
//      zero active runs afterwards.
public class ExecutionManagerPartialDispatchAccountingTest {

    // HELPERS
    // every real pool created by the wiring helpers is tracked here so
    // @AfterEach can drain it — leaked execution-worker-* threads would
    // trip ExecutionModuleWiringTest's global thread-name scan
    private static final List<WorkerPoolInt> CREATED_POOLS = new CopyOnWriteArrayList<>();

    private static ExecutionModule newExecutionModule(
        int failurePolicyOrdinal
    ) {
        return newExecutionModule(failurePolicyOrdinal, 8, 4, 64);
    }

    private static ExecutionModule newExecutionModule(
        int failurePolicyOrdinal,
        int maxWorkloads,
        int maxConcurrency,
        int queueCapacity
    ) {
        return new ExecutionModule(
            true,
            maxConcurrency,
            maxWorkloads,
            4,
            -1L,
            queueCapacity,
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

    private static ExecutionModule prepareExecutionModule(
        ExecutionModule executionModule
    ) {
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

    private static TaskRun findTaskRunByTaskId(
        WorkloadRun run,
        String taskId
    ) {
        List<TaskRun> taskRuns = run.getTaskRuns();

        for (int i = 0; i < taskRuns.size(); i++) {
            TaskRun taskRun = taskRuns.get(i);

            if (taskRun != null && taskRun.getTask() != null && taskId.equals(taskRun.getTask().getTaskId()))
                return taskRun;
        }

        return null;
    }

    private static TaskRunResult findTaskResultByTaskId(
        FakeListener listener,
        String taskId
    ) {
        for (int i = 0; i < listener.taskResults.size(); i++) {
            TaskRunResult taskResult = listener.taskResults.get(i);

            if (taskId.equals(taskResult.getTaskId()))
                return taskResult;
        }

        return null;
    }

    private static int countTaskResultsByTaskId(
        FakeListener listener,
        String taskId
    ) {
        int count = 0;

        for (int i = 0; i < listener.taskResults.size(); i++) {
            if (taskId.equals(listener.taskResults.get(i).getTaskId()))
                count++;
        }

        return count;
    }

    // S13 exactly-once contract: one onTaskRunFinished per built slot,
    // one onWorkloadFinished per run, and the aggregated
    // WorkloadRunResult carries the expected outcome split
    private static void assertExactlyOnceAccounting(
        FakeListener listener,
        int expectedTotalTasks,
        int expectedCompletedTasks,
        int expectedFailedTasks,
        WorkloadOutcome expectedWorkloadOutcome
    ) {
        assertEquals(expectedTotalTasks, listener.taskFinishedCount.get(), "every built slot must emit exactly one onTaskRunFinished");
        assertEquals(1, listener.workloadFinishedCount.get(), "the run must emit exactly one onWorkloadFinished");
        assertNotNull(listener.workloadResult);
        assertEquals(expectedWorkloadOutcome, listener.workloadResult.getOutcome());
        assertEquals(expectedTotalTasks, listener.workloadResult.getTotalTasks());
        assertEquals(expectedCompletedTasks, listener.workloadResult.getCompletedTasks());
        assertEquals(expectedFailedTasks, listener.workloadResult.getFailedTasks());
    }

    private static void assertEachTaskNotifiedExactlyOnce(
        FakeListener listener,
        String... taskIds
    ) {
        for (int i = 0; i < taskIds.length; i++)
            assertEquals(1, countTaskResultsByTaskId(listener, taskIds[i]), "task [" + taskIds[i] + "] must reach exactly one terminal notification");
    }

    @AfterEach
    public void restoreExecutionModule() {
        ModuleManager.setExecutionModule(new ExecutionModule());

        for (int i = 0; i < CREATED_POOLS.size(); i++)
            CREATED_POOLS.get(i).shutdown(1000L);

        CREATED_POOLS.clear();
    }

    // S1 — FIRST REJECTION (ordinal 0) WITH LATER ACCEPTS: the rejected
    // first slot is synthesized FAILED once, the two accepted slots
    // complete honestly, the manager takes the proven-accepted WARNING
    // path (runWorkload success) and the run finalizes exactly once
    @Test
    public void testFirstOrdinalRejectionKeepsLaterAcceptsHonest() throws Exception {
        ExecutionModule executionModule = prepareExecutionModule(newExecutionModule(ExecutionFailurePolicy.CONTINUE_INDEPENDENT.ordinal()));
        ExecutionWorkerPoolModule realPool = newTrackedPool(executionModule);

        SelectiveRejectingWorkerPool pool = new SelectiveRejectingWorkerPool(realPool);
        pool.rejectSubmitOrdinals.add(0);

        CapturingScheduler scheduler = new CapturingScheduler(newScheduler(pool));
        ExecutionManagerModule manager = newManager(pool, scheduler);

        FakeTask taskA = new FakeTask("s1-a");
        FakeTask taskB = new FakeTask("s1-b");
        FakeTask taskC = new FakeTask("s1-c");
        FakeWorkload workload = new FakeWorkload("wl-s1-first-reject", new FakeWorkloadConfig(4), taskA, taskB, taskC);
        FakeListener listener = new FakeListener();

        assertTrue(manager.registerWorkload(workload).getSuccess());
        assertTrue(manager.addRunListener("wl-s1-first-reject", listener).getSuccess());

        ProcessingResult<String> runResult = manager.runWorkload("wl-s1-first-reject");

        assertTrue(runResult.getSuccess(), "partial dispatch with proven accepts must report the run as dispatched (WARNING path)");
        assertNotNull(runResult.getData());

        assertTrue(manager.awaitTermination(15000L).getData(), "the partially dispatched run must finalize through listener events");

        assertExactlyOnceAccounting(listener, 3, 2, 1, WorkloadOutcome.FAILED);
        assertEachTaskNotifiedExactlyOnce(listener, "s1-a", "s1-b", "s1-c");

        TaskRunResult resultA = findTaskResultByTaskId(listener, "s1-a");
        TaskRunResult resultB = findTaskResultByTaskId(listener, "s1-b");
        TaskRunResult resultC = findTaskResultByTaskId(listener, "s1-c");

        assertNotNull(resultA);
        assertNotNull(resultB);
        assertNotNull(resultC);
        assertEquals(TaskRunOutcome.FAILED, resultA.getOutcome());
        assertTrue(resultA.getErrorMessage() != null && resultA.getErrorMessage().contains("rejected"),
            "the rejected slot must carry the dispatch-rejection reason, got [" + resultA.getErrorMessage() + "]");
        assertEquals(TaskRunOutcome.COMPLETED, resultB.getOutcome());
        assertNull(resultB.getErrorMessage(), "an accepted slot must never carry a dispatch-failure message");
        assertEquals(TaskRunOutcome.COMPLETED, resultC.getOutcome());
        assertNull(resultC.getErrorMessage(), "an accepted slot must never carry a dispatch-failure message");

        // dispatch-state pins: the rejected slot is REJECTED, the
        // accepted slots stayed ACCEPTED through their real completion
        WorkloadRun run = scheduler.getCapturedRun();
        assertNotNull(run, "the capturing scheduler must have seen the workload run");

        TaskRun runA = findTaskRunByTaskId(run, "s1-a");
        TaskRun runB = findTaskRunByTaskId(run, "s1-b");
        TaskRun runC = findTaskRunByTaskId(run, "s1-c");

        assertNotNull(runA);
        assertNotNull(runB);
        assertNotNull(runC);
        assertEquals(TaskDispatchState.REJECTED, runA.getDispatchState());
        assertEquals(TaskRunOutcome.FAILED, runA.getOutcome());
        assertEquals(TaskDispatchState.ACCEPTED, runB.getDispatchState());
        assertEquals(TaskRunOutcome.COMPLETED, runB.getOutcome());
        assertEquals(TaskDispatchState.ACCEPTED, runC.getDispatchState());
        assertEquals(TaskRunOutcome.COMPLETED, runC.getOutcome());

        assertEquals(0, taskA.processCalls.get(), "the rejected task must never execute");
        assertEquals(1, taskB.processCalls.get());
        assertEquals(1, taskC.processCalls.get());

        assertEquals(0, manager.getActiveRunCount());
    }

    // S2 — MIDDLE REJECTION: ordinal 1 of 4 is refused while ordinals
    // 0, 2 and 3 are accepted; the accepted slots complete with no
    // dispatch-failure residue and every slot is accounted exactly once
    @Test
    public void testMiddleOrdinalRejectionKeepsSiblingsHonest() throws Exception {
        ExecutionModule executionModule = prepareExecutionModule(newExecutionModule(ExecutionFailurePolicy.CONTINUE_INDEPENDENT.ordinal()));
        ExecutionWorkerPoolModule realPool = newTrackedPool(executionModule);

        SelectiveRejectingWorkerPool pool = new SelectiveRejectingWorkerPool(realPool);
        pool.rejectSubmitOrdinals.add(1);

        CapturingScheduler scheduler = new CapturingScheduler(newScheduler(pool));
        ExecutionManagerModule manager = newManager(pool, scheduler);

        FakeTask taskA = new FakeTask("s2-a");
        FakeTask taskB = new FakeTask("s2-b");
        FakeTask taskC = new FakeTask("s2-c");
        FakeTask taskD = new FakeTask("s2-d");
        FakeWorkload workload = new FakeWorkload("wl-s2-middle-reject", new FakeWorkloadConfig(4), taskA, taskB, taskC, taskD);
        FakeListener listener = new FakeListener();

        assertTrue(manager.registerWorkload(workload).getSuccess());
        assertTrue(manager.addRunListener("wl-s2-middle-reject", listener).getSuccess());

        ProcessingResult<String> runResult = manager.runWorkload("wl-s2-middle-reject");

        assertTrue(runResult.getSuccess(), "partial dispatch with proven accepts must report the run as dispatched (WARNING path)");

        assertTrue(manager.awaitTermination(15000L).getData(), "the partially dispatched run must finalize through listener events");

        assertExactlyOnceAccounting(listener, 4, 3, 1, WorkloadOutcome.FAILED);
        assertEachTaskNotifiedExactlyOnce(listener, "s2-a", "s2-b", "s2-c", "s2-d");

        TaskRunResult rejectedResult = findTaskResultByTaskId(listener, "s2-b");
        assertNotNull(rejectedResult);
        assertEquals(TaskRunOutcome.FAILED, rejectedResult.getOutcome());
        assertTrue(rejectedResult.getErrorMessage() != null && rejectedResult.getErrorMessage().contains("rejected"),
            "the rejected slot must carry the dispatch-rejection reason, got [" + rejectedResult.getErrorMessage() + "]");

        // no accepted slot may carry a schedule/dispatch failure marker
        String[] acceptedIds = {"s2-a", "s2-c", "s2-d"};

        for (int i = 0; i < acceptedIds.length; i++) {
            TaskRunResult acceptedResult = findTaskResultByTaskId(listener, acceptedIds[i]);

            assertNotNull(acceptedResult);
            assertEquals(TaskRunOutcome.COMPLETED, acceptedResult.getOutcome());
            assertNull(acceptedResult.getErrorMessage(), "accepted slot [" + acceptedIds[i] + "] must not carry a dispatch-failure message");
        }

        WorkloadRun run = scheduler.getCapturedRun();
        assertNotNull(run);

        TaskRun runB = findTaskRunByTaskId(run, "s2-b");
        assertNotNull(runB);
        assertEquals(TaskDispatchState.REJECTED, runB.getDispatchState());

        assertEquals(0, taskB.processCalls.get(), "the rejected task must never execute");
        assertEquals(1, taskA.processCalls.get());
        assertEquals(1, taskC.processCalls.get());
        assertEquals(1, taskD.processCalls.get());

        assertEquals(0, manager.getActiveRunCount());
    }

    // S3 — LAST REJECTION AFTER ALL ACCEPTS: ordinals 0 and 1 are
    // accepted and complete, ordinal 2 (the last slot) is refused; the
    // workload still finalizes FAILED exactly once with an honest
    // 2-completed/1-failed split — no accepted slot is falsified
    @Test
    public void testLastOrdinalRejectionAfterAllAccepts() throws Exception {
        ExecutionModule executionModule = prepareExecutionModule(newExecutionModule(ExecutionFailurePolicy.CONTINUE_INDEPENDENT.ordinal()));
        ExecutionWorkerPoolModule realPool = newTrackedPool(executionModule);

        SelectiveRejectingWorkerPool pool = new SelectiveRejectingWorkerPool(realPool);
        pool.rejectSubmitOrdinals.add(2);

        CapturingScheduler scheduler = new CapturingScheduler(newScheduler(pool));
        ExecutionManagerModule manager = newManager(pool, scheduler);

        FakeTask taskA = new FakeTask("s3-a");
        FakeTask taskB = new FakeTask("s3-b");
        FakeTask taskC = new FakeTask("s3-c");
        FakeWorkload workload = new FakeWorkload("wl-s3-last-reject", new FakeWorkloadConfig(4), taskA, taskB, taskC);
        FakeListener listener = new FakeListener();

        assertTrue(manager.registerWorkload(workload).getSuccess());
        assertTrue(manager.addRunListener("wl-s3-last-reject", listener).getSuccess());

        ProcessingResult<String> runResult = manager.runWorkload("wl-s3-last-reject");

        assertTrue(runResult.getSuccess(), "partial dispatch with proven accepts must report the run as dispatched (WARNING path)");

        assertTrue(manager.awaitTermination(15000L).getData(), "the partially dispatched run must finalize through listener events");

        assertExactlyOnceAccounting(listener, 3, 2, 1, WorkloadOutcome.FAILED);
        assertEachTaskNotifiedExactlyOnce(listener, "s3-a", "s3-b", "s3-c");

        TaskRunResult resultA = findTaskResultByTaskId(listener, "s3-a");
        TaskRunResult resultB = findTaskResultByTaskId(listener, "s3-b");
        TaskRunResult resultC = findTaskResultByTaskId(listener, "s3-c");

        assertNotNull(resultA);
        assertNotNull(resultB);
        assertNotNull(resultC);
        assertEquals(TaskRunOutcome.COMPLETED, resultA.getOutcome());
        assertEquals(TaskRunOutcome.COMPLETED, resultB.getOutcome());
        assertEquals(TaskRunOutcome.FAILED, resultC.getOutcome());
        assertTrue(resultC.getErrorMessage() != null && resultC.getErrorMessage().contains("rejected"),
            "the last rejected slot must carry the dispatch-rejection reason, got [" + resultC.getErrorMessage() + "]");

        WorkloadRun run = scheduler.getCapturedRun();
        assertNotNull(run);

        TaskRun runC = findTaskRunByTaskId(run, "s3-c");
        assertNotNull(runC);
        assertEquals(TaskDispatchState.REJECTED, runC.getDispatchState());
        assertEquals(TaskRunOutcome.FAILED, runC.getOutcome());

        assertEquals(1, taskA.processCalls.get());
        assertEquals(1, taskB.processCalls.get());
        assertEquals(0, taskC.processCalls.get(), "the rejected task must never execute");

        assertEquals(0, manager.getActiveRunCount());
    }

    // S4 — ALL SUBMITS REJECTED (capacity-exhaustion shape): every slot
    // is marked REJECTED and synthesized FAILED inside dispatch, so the
    // manager counts proven zero-accepted slots — runWorkload reports
    // the "could not be dispatched" error while every slot still
    // reached a terminal FAILED notification exactly once
    @Test
    public void testAllOrdinalsRejectedIsProvenZeroAccepted() throws Exception {
        ExecutionModule executionModule = prepareExecutionModule(newExecutionModule(ExecutionFailurePolicy.CONTINUE_INDEPENDENT.ordinal()));
        ExecutionWorkerPoolModule realPool = newTrackedPool(executionModule);

        SelectiveRejectingWorkerPool pool = new SelectiveRejectingWorkerPool(realPool);
        pool.rejectSubmitOrdinals.add(0);
        pool.rejectSubmitOrdinals.add(1);
        pool.rejectSubmitOrdinals.add(2);

        CapturingScheduler scheduler = new CapturingScheduler(newScheduler(pool));
        ExecutionManagerModule manager = newManager(pool, scheduler);

        FakeTask taskA = new FakeTask("s4-a");
        FakeTask taskB = new FakeTask("s4-b");
        FakeTask taskC = new FakeTask("s4-c");
        FakeWorkload workload = new FakeWorkload("wl-s4-all-rejected", new FakeWorkloadConfig(4), taskA, taskB, taskC);
        FakeListener listener = new FakeListener();

        assertTrue(manager.registerWorkload(workload).getSuccess());
        assertTrue(manager.addRunListener("wl-s4-all-rejected", listener).getSuccess());

        ProcessingResult<String> runResult = manager.runWorkload("wl-s4-all-rejected");

        assertFalse(runResult.getSuccess(), "a fully rejected dispatch is proven zero-accepted and must surface as a runWorkload error");
        assertTrue(runResult.getMessage() != null && runResult.getMessage().contains("could not be dispatched"),
            "the failure must come from dispatch, got [" + runResult.getMessage() + "]");

        assertTrue(manager.awaitTermination(15000L).getData());

        assertExactlyOnceAccounting(listener, 3, 0, 3, WorkloadOutcome.FAILED);
        assertEachTaskNotifiedExactlyOnce(listener, "s4-a", "s4-b", "s4-c");

        for (int i = 0; i < listener.taskResults.size(); i++) {
            TaskRunResult taskResult = listener.taskResults.get(i);
            assertEquals(TaskRunOutcome.FAILED, taskResult.getOutcome());
            assertTrue(taskResult.getErrorMessage() != null && taskResult.getErrorMessage().contains("rejected"),
                "the synthesized failure must name the pool rejection, got [" + taskResult.getErrorMessage() + "]");
        }

        WorkloadRun run = scheduler.getCapturedRun();
        assertNotNull(run);

        for (int i = 0; i < run.getTaskRuns().size(); i++) {
            TaskRun taskRun = run.getTaskRuns().get(i);
            assertNotNull(taskRun);
            assertEquals(TaskDispatchState.REJECTED, taskRun.getDispatchState());
            assertEquals(TaskRunOutcome.FAILED, taskRun.getOutcome());
        }

        assertEquals(0, taskA.processCalls.get());
        assertEquals(0, taskB.processCalls.get());
        assertEquals(0, taskC.processCalls.get());

        assertEquals(0, manager.getActiveRunCount());
    }

    // S9 — BOUNDED-QUEUE CAPACITY FAILURE THROUGH THE REAL POOL:
    // ExecutionWorkerPoolModule with ceiling=1 worker and queue=1 —
    // task 0 occupies the worker (blocked on a latch), task 1 fills
    // the single queue slot, task 2 hits a genuine
    // RejectedExecutionException. The accepted pair finishes honestly
    // after release; the capacity-rejected slot is FAILED exactly once
    @Test
    public void testBoundedQueueCapacityRejectsLaterSubmitsHonestly() throws Exception {
        ExecutionModule executionModule = prepareExecutionModule(
            newExecutionModule(ExecutionFailurePolicy.CONTINUE_INDEPENDENT.ordinal(), 8, 1, 1)
        );
        ExecutionWorkerPoolModule realPool = newTrackedPool(executionModule);

        assertEquals(1, realPool.getPoolCeiling(), "the capacity test needs a single-worker pool");
        assertEquals(1, realPool.getQueueCapacity(), "the capacity test needs a single-slot queue");

        CapturingScheduler scheduler = new CapturingScheduler(newScheduler(realPool));
        ExecutionManagerModule manager = newManager(realPool, scheduler);

        CountDownLatch releaseAll = new CountDownLatch(1);

        FakeTask blockedTask = new FakeTask("s9-blocked", null, releaseAll, null);
        FakeTask queuedTask = new FakeTask("s9-queued");
        FakeTask rejectedTask = new FakeTask("s9-rejected");
        FakeWorkload workload = new FakeWorkload("wl-s9-capacity", new FakeWorkloadConfig(4), blockedTask, queuedTask, rejectedTask);
        FakeListener listener = new FakeListener();

        assertTrue(manager.registerWorkload(workload).getSuccess());
        assertTrue(manager.addRunListener("wl-s9-capacity", listener).getSuccess());

        ProcessingResult<String> runResult = manager.runWorkload("wl-s9-capacity");

        assertTrue(runResult.getSuccess(), "capacity rejection after proven accepts must report the run as dispatched (WARNING path)");

        // the capacity rejection is synthesized synchronously inside
        // dispatch — exactly one FAILED notification exists while the
        // accepted pair is still blocked/queued and cannot have finished
        assertEquals(1, listener.taskFinishedCount.get(), "only the capacity-rejected slot may have notified so far");

        TaskRunResult capacityResult = findTaskResultByTaskId(listener, "s9-rejected");
        assertNotNull(capacityResult);
        assertEquals(TaskRunOutcome.FAILED, capacityResult.getOutcome());
        assertTrue(capacityResult.getErrorMessage() != null && capacityResult.getErrorMessage().contains("rejected"),
            "the capacity-rejected slot must carry the dispatch-rejection reason, got [" + capacityResult.getErrorMessage() + "]");

        WorkloadRun run = scheduler.getCapturedRun();
        assertNotNull(run);

        TaskRun runBlocked = findTaskRunByTaskId(run, "s9-blocked");
        TaskRun runQueued = findTaskRunByTaskId(run, "s9-queued");
        TaskRun runRejected = findTaskRunByTaskId(run, "s9-rejected");

        assertNotNull(runBlocked);
        assertNotNull(runQueued);
        assertNotNull(runRejected);
        assertEquals(TaskDispatchState.ACCEPTED, runBlocked.getDispatchState());
        assertNull(runBlocked.getOutcome(), "the accepted blocked slot must not be falsified by the capacity rejection");
        assertEquals(TaskDispatchState.ACCEPTED, runQueued.getDispatchState());
        assertNull(runQueued.getOutcome());
        assertEquals(TaskDispatchState.REJECTED, runRejected.getDispatchState());
        assertEquals(TaskRunOutcome.FAILED, runRejected.getOutcome());

        // release the blocked worker — the queued slot then runs on the
        // freed single worker and the shared pending counter fires the
        // workload-finished notification exactly once
        releaseAll.countDown();

        assertTrue(manager.awaitTermination(15000L).getData(), "the partially dispatched run must finalize after the blocked task is released");

        assertExactlyOnceAccounting(listener, 3, 2, 1, WorkloadOutcome.FAILED);
        assertEachTaskNotifiedExactlyOnce(listener, "s9-blocked", "s9-queued", "s9-rejected");

        TaskRunResult blockedResult = findTaskResultByTaskId(listener, "s9-blocked");
        TaskRunResult queuedResult = findTaskResultByTaskId(listener, "s9-queued");

        assertNotNull(blockedResult);
        assertNotNull(queuedResult);
        assertEquals(TaskRunOutcome.COMPLETED, blockedResult.getOutcome());
        assertEquals(TaskRunOutcome.COMPLETED, queuedResult.getOutcome());

        assertEquals(TaskRunOutcome.COMPLETED, runBlocked.getOutcome());
        assertEquals(TaskRunOutcome.COMPLETED, runQueued.getOutcome());

        assertEquals(1, blockedTask.processCalls.get());
        assertEquals(1, queuedTask.processCalls.get());
        assertEquals(0, rejectedTask.processCalls.get(), "the capacity-rejected task must never execute");

        assertEquals(0, manager.getActiveRunCount());
    }

    // S5 — ACCEPTED-BLOCKED-THEN-FAILURE: task 0 is accepted and parked
    // inside processTask on a release latch while the pool refuses the
    // later submit; the dispatch error must NOT synthesize FAILED for
    // the blocked accepted slot — after release it completes honestly
    // and the workload finishes exactly once behind it
    @Test
    public void testBlockedAcceptedTaskSurvivesLaterSubmitRejection() throws Exception {
        ExecutionModule executionModule = prepareExecutionModule(newExecutionModule(ExecutionFailurePolicy.CONTINUE_INDEPENDENT.ordinal()));
        ExecutionWorkerPoolModule realPool = newTrackedPool(executionModule);

        SelectiveRejectingWorkerPool pool = new SelectiveRejectingWorkerPool(realPool);
        pool.rejectSubmitOrdinals.add(1);

        CapturingScheduler scheduler = new CapturingScheduler(newScheduler(pool));
        ExecutionManagerModule manager = newManager(pool, scheduler);

        CountDownLatch startedLatch = new CountDownLatch(1);
        CountDownLatch releaseLatch = new CountDownLatch(1);

        FakeTask blockedTask = new FakeTask("s5-blocked", startedLatch, releaseLatch, null);
        FakeTask rejectedTask = new FakeTask("s5-rejected");
        FakeWorkload workload = new FakeWorkload("wl-s5-blocked-then-fail", new FakeWorkloadConfig(4), blockedTask, rejectedTask);
        FakeListener listener = new FakeListener();

        assertTrue(manager.registerWorkload(workload).getSuccess());
        assertTrue(manager.addRunListener("wl-s5-blocked-then-fail", listener).getSuccess());

        ProcessingResult<String> runResult = manager.runWorkload("wl-s5-blocked-then-fail");

        assertTrue(runResult.getSuccess(), "partial dispatch with a proven accept must report the run as dispatched (WARNING path)");

        // the accepted task is verifiably inside processTask, parked on
        // the release latch, while the dispatch error has already been
        // handled — its slot must still be live, not FAILED
        assertTrue(startedLatch.await(15000L, TimeUnit.SECONDS), "the accepted task must have started on a worker");

        WorkloadRun run = scheduler.getCapturedRun();
        assertNotNull(run);

        TaskRun runBlocked = findTaskRunByTaskId(run, "s5-blocked");
        assertNotNull(runBlocked);
        assertEquals(TaskDispatchState.ACCEPTED, runBlocked.getDispatchState());
        assertNull(runBlocked.getOutcome(), "the blocked accepted slot must not be synthesized FAILED by the dispatch error");

        assertEquals(1, listener.taskFinishedCount.get(), "only the rejected slot may have notified while the accepted task is blocked");

        TaskRunResult rejectedResult = findTaskResultByTaskId(listener, "s5-rejected");
        assertNotNull(rejectedResult);
        assertEquals(TaskRunOutcome.FAILED, rejectedResult.getOutcome());
        assertNull(findTaskResultByTaskId(listener, "s5-blocked"), "the blocked accepted slot must not have notified yet");

        releaseLatch.countDown();

        assertTrue(manager.awaitTermination(15000L).getData(), "the run must finalize only after the blocked accepted task completes");

        assertExactlyOnceAccounting(listener, 2, 1, 1, WorkloadOutcome.FAILED);
        assertEachTaskNotifiedExactlyOnce(listener, "s5-blocked", "s5-rejected");

        TaskRunResult blockedResult = findTaskResultByTaskId(listener, "s5-blocked");
        assertNotNull(blockedResult);
        assertEquals(TaskRunOutcome.COMPLETED, blockedResult.getOutcome(), "the released accepted task must record its honest COMPLETED outcome");
        assertEquals(TaskRunOutcome.COMPLETED, runBlocked.getOutcome());
        assertEquals(TaskDispatchState.ACCEPTED, runBlocked.getDispatchState());

        assertEquals(1, blockedTask.processCalls.get());
        assertEquals(0, rejectedTask.processCalls.get());

        assertEquals(0, manager.getActiveRunCount());
    }

    // S6 — COMPLETION BEFORE FAILURE HANDLING: the pool wrapper holds
    // the rejecting submit until the first accepted task's COMPLETED
    // notification has fired, so the recorded terminal outcome provably
    // precedes the dispatch error — the dispatch-error path must keep
    // the recorded COMPLETED and the ACCEPTED dispatch mark
    @Test
    public void testCompletedAcceptedTaskIsNotOverwrittenByDispatchError() throws Exception {
        ExecutionModule executionModule = prepareExecutionModule(newExecutionModule(ExecutionFailurePolicy.CONTINUE_INDEPENDENT.ordinal()));
        ExecutionWorkerPoolModule realPool = newTrackedPool(executionModule);

        // the listener counts this latch down on the first COMPLETED
        // task notification — i.e. after the terminal outcome claim
        CountDownLatch completedSignal = new CountDownLatch(1);
        FakeListener listener = new FakeListener(completedSignal);

        SelectiveRejectingWorkerPool pool = new SelectiveRejectingWorkerPool(realPool);
        pool.rejectSubmitOrdinals.add(1);
        pool.rejectGate = completedSignal;

        CapturingScheduler scheduler = new CapturingScheduler(newScheduler(pool));
        ExecutionManagerModule manager = newManager(pool, scheduler);

        FakeTask fastTask = new FakeTask("s6-fast");
        FakeTask rejectedTask = new FakeTask("s6-rejected");
        FakeWorkload workload = new FakeWorkload("wl-s6-complete-first", new FakeWorkloadConfig(4), fastTask, rejectedTask);

        assertTrue(manager.registerWorkload(workload).getSuccess());
        assertTrue(manager.addRunListener("wl-s6-complete-first", listener).getSuccess());

        ProcessingResult<String> runResult = manager.runWorkload("wl-s6-complete-first");

        assertTrue(runResult.getSuccess(), "partial dispatch with proven accepts must report the run as dispatched (WARNING path)");

        // the rejecting submit only returned after the fast task's
        // COMPLETED notification — both slot notifications are already
        // recorded and their ORDER is the proof that completion preceded
        // failure handling; the workload-finished event itself is
        // asserted after awaitTermination because the accepted slot's
        // pending-counter decrement lands in the worker's finally block
        assertEquals(2, listener.taskFinishedCount.get(), "both slots must have notified exactly once by the time runWorkload returns");

        TaskRunResult fastResult = listener.taskResults.get(0);
        TaskRunResult rejectedResult = listener.taskResults.get(1);

        assertEquals("s6-fast", fastResult.getTaskId(), "the completed task must notify before the dispatch-rejected slot");
        assertEquals(TaskRunOutcome.COMPLETED, fastResult.getOutcome());
        assertEquals("s6-rejected", rejectedResult.getTaskId());
        assertEquals(TaskRunOutcome.FAILED, rejectedResult.getOutcome());

        WorkloadRun run = scheduler.getCapturedRun();
        assertNotNull(run);

        TaskRun runFast = findTaskRunByTaskId(run, "s6-fast");
        TaskRun runRejected = findTaskRunByTaskId(run, "s6-rejected");

        assertNotNull(runFast);
        assertNotNull(runRejected);

        // the recorded COMPLETED outcome and the ACCEPTED dispatch mark
        // survive the dispatch-error reconciliation untouched
        assertEquals(TaskRunOutcome.COMPLETED, runFast.getOutcome(), "the recorded COMPLETED outcome must not be overwritten by the dispatch error");
        assertEquals(TaskDispatchState.ACCEPTED, runFast.getDispatchState());
        assertTrue(runFast.getStartedAtNanos() > 0L, "the completed task must carry worker-start evidence");
        assertTrue(runFast.getFinishedAtNanos() >= runFast.getStartedAtNanos());

        assertEquals(TaskRunOutcome.FAILED, runRejected.getOutcome());
        assertEquals(TaskDispatchState.REJECTED, runRejected.getDispatchState());

        assertTrue(manager.awaitTermination(15000L).getData(), "the run must finalize through listener events");

        assertExactlyOnceAccounting(listener, 2, 1, 1, WorkloadOutcome.FAILED);
        assertEachTaskNotifiedExactlyOnce(listener, "s6-fast", "s6-rejected");

        assertEquals(1, fastTask.processCalls.get());
        assertEquals(0, rejectedTask.processCalls.get());

        assertEquals(0, manager.getActiveRunCount());
    }

    // S7 — COMPLETION AFTER FAILURE HANDLING: the accepted tasks stay
    // parked on a release latch while the later submit is rejected and
    // the schedule error is fully handled; releasing them afterwards
    // produces honest late COMPLETED outcomes with no duplicate
    // notifications and exactly one workload-finished event
    @Test
    public void testLateCompletionAfterDispatchErrorIsCountedExactlyOnce() throws Exception {
        ExecutionModule executionModule = prepareExecutionModule(newExecutionModule(ExecutionFailurePolicy.CONTINUE_INDEPENDENT.ordinal()));
        ExecutionWorkerPoolModule realPool = newTrackedPool(executionModule);

        SelectiveRejectingWorkerPool pool = new SelectiveRejectingWorkerPool(realPool);
        pool.rejectSubmitOrdinals.add(2);

        CapturingScheduler scheduler = new CapturingScheduler(newScheduler(pool));
        ExecutionManagerModule manager = newManager(pool, scheduler);

        CountDownLatch releaseLatch = new CountDownLatch(1);

        FakeTask blockedTask = new FakeTask("s7-blocked", null, releaseLatch, null);
        FakeTask gatedTask = new FakeTask("s7-gated", null, releaseLatch, null);
        FakeTask rejectedTask = new FakeTask("s7-rejected");
        FakeWorkload workload = new FakeWorkload("wl-s7-late-complete", new FakeWorkloadConfig(4), blockedTask, gatedTask, rejectedTask);
        FakeListener listener = new FakeListener();

        assertTrue(manager.registerWorkload(workload).getSuccess());
        assertTrue(manager.addRunListener("wl-s7-late-complete", listener).getSuccess());

        ProcessingResult<String> runResult = manager.runWorkload("wl-s7-late-complete");

        assertTrue(runResult.getSuccess(), "partial dispatch with proven accepts must report the run as dispatched (WARNING path)");

        // failure handling is complete at this point: only the rejected
        // slot notified; both accepted slots are parked with no outcome
        assertEquals(1, listener.taskFinishedCount.get(), "only the rejected slot may have notified while the accepted tasks are parked");

        WorkloadRun run = scheduler.getCapturedRun();
        assertNotNull(run);

        TaskRun runBlocked = findTaskRunByTaskId(run, "s7-blocked");
        TaskRun runGated = findTaskRunByTaskId(run, "s7-gated");
        assertNotNull(runBlocked);
        assertNotNull(runGated);
        assertNull(runBlocked.getOutcome());
        assertNull(runGated.getOutcome());
        assertEquals(TaskDispatchState.ACCEPTED, runBlocked.getDispatchState());
        assertEquals(TaskDispatchState.ACCEPTED, runGated.getDispatchState());

        releaseLatch.countDown();

        assertTrue(manager.awaitTermination(15000L).getData(), "the run must finalize after the parked accepted tasks complete");

        // late COMPLETED wins honestly — exactly one notification per
        // slot, no FAILED was ever synthesized for the accepted slots
        assertExactlyOnceAccounting(listener, 3, 2, 1, WorkloadOutcome.FAILED);
        assertEachTaskNotifiedExactlyOnce(listener, "s7-blocked", "s7-gated", "s7-rejected");

        TaskRunResult blockedResult = findTaskResultByTaskId(listener, "s7-blocked");
        TaskRunResult gatedResult = findTaskResultByTaskId(listener, "s7-gated");
        TaskRunResult rejectedResult = findTaskResultByTaskId(listener, "s7-rejected");

        assertNotNull(blockedResult);
        assertNotNull(gatedResult);
        assertNotNull(rejectedResult);
        assertEquals(TaskRunOutcome.COMPLETED, blockedResult.getOutcome());
        assertEquals(TaskRunOutcome.COMPLETED, gatedResult.getOutcome());
        assertEquals(TaskRunOutcome.FAILED, rejectedResult.getOutcome());

        assertEquals(TaskRunOutcome.COMPLETED, runBlocked.getOutcome());
        assertEquals(TaskRunOutcome.COMPLETED, runGated.getOutcome());
        assertEquals(TaskDispatchState.ACCEPTED, runBlocked.getDispatchState());
        assertEquals(TaskDispatchState.ACCEPTED, runGated.getDispatchState());

        assertEquals(1, blockedTask.processCalls.get());
        assertEquals(1, gatedTask.processCalls.get());
        assertEquals(0, rejectedTask.processCalls.get());

        assertEquals(0, manager.getActiveRunCount());
    }

    // S8 — SIMULTANEOUS COMPLETIONS: N accepted tasks are released
    // together through a CyclicBarrier inside processTask so their
    // terminal accounting races on the shared pendingTaskCount — the
    // workload-finished notification must still fire exactly once with
    // an exact completed/failed split
    @Test
    public void testSimultaneousCompletionsFireWorkloadFinishedExactlyOnce() throws Exception {
        ExecutionModule executionModule = prepareExecutionModule(newExecutionModule(ExecutionFailurePolicy.CONTINUE_INDEPENDENT.ordinal()));
        ExecutionWorkerPoolModule realPool = newTrackedPool(executionModule);

        CapturingScheduler scheduler = new CapturingScheduler(newScheduler(realPool));
        ExecutionManagerModule manager = newManager(realPool, scheduler);

        // barrier parties never exceed the real pool ceiling so every
        // accepted task can be inside processTask at the same time
        int parties = Math.min(4, realPool.getPoolCeiling());
        CyclicBarrier completionBarrier = new CyclicBarrier(parties);

        List<FakeTask> tasks = new ArrayList<>();
        List<String> taskIds = new ArrayList<>();

        for (int i = 0; i < parties; i++) {
            String taskId = "s8-" + i;
            tasks.add(new FakeTask(taskId, null, null, completionBarrier));
            taskIds.add(taskId);
        }

        FakeWorkload workload = new FakeWorkload("wl-s8-simultaneous", new FakeWorkloadConfig(4), tasks.toArray(new FakeTask[0]));
        FakeListener listener = new FakeListener();

        assertTrue(manager.registerWorkload(workload).getSuccess());
        assertTrue(manager.addRunListener("wl-s8-simultaneous", listener).getSuccess());

        ProcessingResult<String> runResult = manager.runWorkload("wl-s8-simultaneous");

        assertTrue(runResult.getSuccess(), "a fully accepted dispatch must report the run as dispatched");

        assertTrue(manager.awaitTermination(15000L).getData(), "the simultaneously completing run must finalize");

        assertExactlyOnceAccounting(listener, parties, parties, 0, WorkloadOutcome.COMPLETED);
        assertEachTaskNotifiedExactlyOnce(listener, taskIds.toArray(new String[0]));

        WorkloadRun run = scheduler.getCapturedRun();
        assertNotNull(run);

        for (int i = 0; i < run.getTaskRuns().size(); i++) {
            TaskRun taskRun = run.getTaskRuns().get(i);
            assertNotNull(taskRun);
            assertEquals(TaskDispatchState.ACCEPTED, taskRun.getDispatchState());
            assertEquals(TaskRunOutcome.COMPLETED, taskRun.getOutcome());
        }

        for (int i = 0; i < tasks.size(); i++)
            assertEquals(1, tasks.get(i).processCalls.get(), "task [" + taskIds.get(i) + "] must execute exactly once");

        assertEquals(0, manager.getActiveRunCount());
    }

    // FAKE WORKLOAD / TASK / LISTENER / CONFIGS
    private static class FakeWorkload implements LxWorkloadInt {

        private final String workloadId;
        private final LxWorkloadConfigurationInt configuration;
        private final List<LxTaskInt> tasks;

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

    // latch/barrier-driven task: startedLatch fires at processTask
    // entry (worker-start proof), releaseLatch parks the task until the
    // test releases it, syncBarrier releases a cohort of tasks
    // simultaneously; every wait is timeout-bounded so a broken
    // interleaving fails the test instead of hanging the suite
    private static class FakeTask implements LxTaskInt, LxTaskProcessorInt {

        private final String taskId;
        private final AtomicInteger processCalls;
        private final CountDownLatch startedLatch;
        private final CountDownLatch releaseLatch;
        private final CyclicBarrier syncBarrier;

        public FakeTask(
            String taskId
        ) {
            this(taskId, null, null, null);
        }

        public FakeTask(
            String taskId,
            CountDownLatch startedLatch,
            CountDownLatch releaseLatch,
            CyclicBarrier syncBarrier
        ) {
            this.taskId = taskId;
            this.processCalls = new AtomicInteger(0);
            this.startedLatch = startedLatch;
            this.releaseLatch = releaseLatch;
            this.syncBarrier = syncBarrier;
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

            if (this.startedLatch != null)
                this.startedLatch.countDown();

            try {
                if (this.releaseLatch != null)
                    this.releaseLatch.await(30L, TimeUnit.SECONDS);

                if (this.syncBarrier != null)
                    this.syncBarrier.await(30L, TimeUnit.SECONDS);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return ProcessingResult.error(LogStatus.WARNING, "Task [" + this.taskId + "] gate wait was interrupted.", e);
            }
            catch (Exception e) {
                return ProcessingResult.error(LogStatus.ERROR, "Task [" + this.taskId + "] gate wait failed.", e);
            }

            return ProcessingResult.success(true);
        }
    }

    private static class FakeListener implements LxExecutionListenerInt {

        private final AtomicInteger taskFinishedCount;
        private final AtomicInteger workloadFinishedCount;
        private final List<TaskRunResult> taskResults;
        private volatile WorkloadRunResult workloadResult;
        private final CountDownLatch workloadLatch;
        private final CountDownLatch completedSignal;

        public FakeListener() {
            this(null);
        }

        public FakeListener(
            CountDownLatch completedSignal
        ) {
            this.taskFinishedCount = new AtomicInteger(0);
            this.workloadFinishedCount = new AtomicInteger(0);
            this.taskResults = new CopyOnWriteArrayList<>();
            this.workloadLatch = new CountDownLatch(1);
            this.completedSignal = completedSignal;
        }

        @Override
        public void onTaskRunFinished(
            TaskRunResult result
        ) {
            this.taskFinishedCount.incrementAndGet();
            this.taskResults.add(result);

            if (this.completedSignal != null && result.getOutcome() == TaskRunOutcome.COMPLETED)
                this.completedSignal.countDown();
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
    // capturing the WorkloadRun inside scheduleWorkload so tests can
    // inspect the authoritative TaskRun dispatch-state marks and
    // terminal outcomes after the run finishes
    private static class CapturingScheduler implements ExecutionSchedulerInt {

        private final ExecutionSchedulerInt delegate;
        private volatile WorkloadRun capturedRun;

        public CapturingScheduler(
            ExecutionSchedulerInt delegate
        ) {
            this.delegate = delegate;
        }

        @Override
        public ProcessingResult<Boolean> scheduleWorkload(
            WorkloadRun run,
            LxWorkloadContextInt workloadContext
        ) {
            this.capturedRun = run;
            return this.delegate.scheduleWorkload(run, workloadContext);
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

        public WorkloadRun getCapturedRun() { return this.capturedRun; }
    }

    // WorkerPoolInt wrapper that rejects chosen submit ordinals (0-based,
    // in submission order) and delegates everything else to the real
    // pool — models a pool that refuses part of a dispatch while still
    // accepting the rest. rejectGate (optional) is awaited inside the
    // rejecting submit call so a test can pin an accepted task's
    // terminal notification BEFORE the dispatch error is returned
    private static class SelectiveRejectingWorkerPool implements WorkerPoolInt {

        private final WorkerPoolInt delegate;
        private final Set<Integer> rejectSubmitOrdinals;
        private final AtomicInteger submitCount;
        private volatile CountDownLatch rejectGate;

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

                if (this.rejectSubmitOrdinals.contains(ordinal)) {
                    CountDownLatch gate = this.rejectGate;

                    if (gate != null) {
                        try {
                            gate.await(30L, TimeUnit.SECONDS);
                        }
                        catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                    }

                    return ProcessingResult.error(LogStatus.ERROR, "Pool rejected submission ordinal [" + ordinal + "] on purpose.");
                }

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
