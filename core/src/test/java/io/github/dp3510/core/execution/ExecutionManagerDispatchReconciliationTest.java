package io.github.dp3510.core.execution;

// java
import java.util.ArrayList;
import java.util.HashMap;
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
import org.junit.jupiter.api.Tag;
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

// AUD-001 dispatch-reconciliation tests (plan/core-2-0-stage-1
// sections/01 §4 test matrix S10-S12 + S11b): lifecycle/fallback
// interleavings on top of the EXE-06 accounting matrix —
//   S10 cancellation during partial dispatch: a cooperative
//      requestWorkloadCancellation while an accepted task is blocked
//      produces honest CANCELLED outcomes; dispatch-error paths never
//      finalize accepted slots;
//   S11 shutdown during partial dispatch: requestGlobalShutdown drain ->
//      interrupt escalation -> forceFinalizeRun is the only escape for
//      an interrupt-immune straggler; one onWorkloadFinished, straggler
//      emits nothing post-finalize;
//   S11b mid-dispatch exception escape: a WorkerPoolInt that throws
//      RuntimeException after an accepted submit drives the built-in
//      dispatcher catch -> reconcileUndispatchedTaskRuns path — the
//      accepted slot is skipped, provably undispatched slots are FAILED
//      once, and the manager takes the proven-accepted WARNING branch
//      instead of the old terminalTaskCount==0 fail-all;
//   S12 non-conforming foreign scheduler fallback (D-EXE-6): ambiguous
//      NOT_SUBMITTED/SUBMISSION_IN_PROGRESS slots are NEVER synthesized
//      FAILED by the manager — a foreign scheduler that submits without
//      marking and returns error leaves the run tracked until real
//      terminal events or explicit force-finalization.
// Every interleaving is pinned by CountDownLatch / ExecutorService-free
// deterministic gates with bounded waits — no sleeping anywhere. Real
// races (worker threads vs dispatch thread vs shutdown thread) are
// exercised, so the class is tagged "concurrency".
@Tag("concurrency")
public class ExecutionManagerDispatchReconciliationTest {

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

    // exactly-once contract extended with the cancelled bucket — one
    // onTaskRunFinished per built slot, one onWorkloadFinished per run,
    // and the aggregated WorkloadRunResult carries the expected split
    private static void assertExactlyOnceAccounting(
        FakeListener listener,
        int expectedTotalTasks,
        int expectedCompletedTasks,
        int expectedFailedTasks,
        int expectedCancelledTasks,
        WorkloadOutcome expectedWorkloadOutcome
    ) {
        assertEquals(expectedTotalTasks, listener.taskFinishedCount.get(), "every notified slot must emit exactly one onTaskRunFinished");
        assertEquals(1, listener.workloadFinishedCount.get(), "the run must emit exactly one onWorkloadFinished");
        assertNotNull(listener.workloadResult);
        assertEquals(expectedWorkloadOutcome, listener.workloadResult.getOutcome());
        assertEquals(expectedTotalTasks, listener.workloadResult.getTotalTasks());
        assertEquals(expectedCompletedTasks, listener.workloadResult.getCompletedTasks());
        assertEquals(expectedFailedTasks, listener.workloadResult.getFailedTasks());
        assertEquals(expectedCancelledTasks, listener.workloadResult.getCancelledTasks());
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

    // S10 — CANCELLATION DURING PARTIAL DISPATCH: ordinal 1 is refused
    // while ordinal 0 is accepted and parked inside processTask; the
    // cooperative requestWorkloadCancellation must produce an honest
    // CANCELLED outcome for the accepted slot — never a dispatch-error
    // FAILED — and the run still finalizes exactly once
    @Test
    public void testCancellationDuringPartialDispatchKeepsAcceptedTaskHonest() throws Exception {
        ExecutionModule executionModule = prepareExecutionModule(newExecutionModule(ExecutionFailurePolicy.CONTINUE_INDEPENDENT.ordinal()));
        ExecutionWorkerPoolModule realPool = newTrackedPool(executionModule);

        SelectiveRejectingWorkerPool pool = new SelectiveRejectingWorkerPool(realPool);
        pool.rejectSubmitOrdinals.add(1);

        CapturingScheduler scheduler = new CapturingScheduler(newScheduler(pool));
        ExecutionManagerModule manager = newManager(pool, scheduler);

        CountDownLatch startedLatch = new CountDownLatch(1);
        CountDownLatch releaseLatch = new CountDownLatch(1);

        FakeTask blockedTask = new FakeTask("s10-blocked", startedLatch, releaseLatch, null);
        FakeTask rejectedTask = new FakeTask("s10-rejected");
        FakeWorkload workload = new FakeWorkload("wl-s10-cancel", new FakeWorkloadConfig(4), blockedTask, rejectedTask);
        FakeListener listener = new FakeListener();

        assertTrue(manager.registerWorkload(workload).getSuccess());
        assertTrue(manager.addRunListener("wl-s10-cancel", listener).getSuccess());

        ProcessingResult<String> runResult = manager.runWorkload("wl-s10-cancel");

        assertTrue(runResult.getSuccess(), "partial dispatch with a proven accept must report the run as dispatched (WARNING path)");
        assertNotNull(runResult.getData());

        String runId = runResult.getData();

        // the accepted task is verifiably inside processTask, parked on
        // the release latch, while only the rejected slot has notified
        assertTrue(startedLatch.await(15000L, TimeUnit.SECONDS), "the accepted task must have started on a worker");
        assertEquals(1, listener.taskFinishedCount.get(), "only the rejected slot may have notified while the accepted task is blocked");

        WorkloadRun run = scheduler.getCapturedRun();
        assertNotNull(run);

        TaskRun runBlocked = findTaskRunByTaskId(run, "s10-blocked");
        TaskRun runRejected = findTaskRunByTaskId(run, "s10-rejected");

        assertNotNull(runBlocked);
        assertNotNull(runRejected);
        assertEquals(TaskDispatchState.ACCEPTED, runBlocked.getDispatchState());
        assertNull(runBlocked.getOutcome(), "the blocked accepted slot must still be live before cancellation");
        assertEquals(TaskDispatchState.REJECTED, runRejected.getDispatchState());
        assertEquals(TaskRunOutcome.FAILED, runRejected.getOutcome());

        // cooperative cancellation while the accepted task is in flight
        assertTrue(manager.requestWorkloadCancellation(runId, "s10-test-cancel").getSuccess(), "the cancellation request must be accepted for the tracked run");

        // cancellation is cooperative — the dispatch-error path must not
        // have finalized the accepted slot; releasing the task lets it
        // observe the cancelled token and record an honest CANCELLED
        releaseLatch.countDown();

        assertTrue(manager.awaitTermination(15000L).getData(), "the run must finalize after the cancelled accepted task reports its outcome");

        assertExactlyOnceAccounting(listener, 2, 0, 1, 1, WorkloadOutcome.FAILED);
        assertEachTaskNotifiedExactlyOnce(listener, "s10-blocked", "s10-rejected");

        TaskRunResult blockedResult = findTaskResultByTaskId(listener, "s10-blocked");
        TaskRunResult rejectedResult = findTaskResultByTaskId(listener, "s10-rejected");

        assertNotNull(blockedResult);
        assertNotNull(rejectedResult);
        assertEquals(TaskRunOutcome.CANCELLED, blockedResult.getOutcome(), "the accepted slot must record its honest cooperative CANCELLED outcome");
        assertTrue(blockedResult.getErrorMessage() != null && blockedResult.getErrorMessage().contains("cancelled"),
            "the cancelled slot must carry the cancellation reason, got [" + blockedResult.getErrorMessage() + "]");
        assertEquals(TaskRunOutcome.FAILED, rejectedResult.getOutcome());
        assertTrue(rejectedResult.getErrorMessage() != null && rejectedResult.getErrorMessage().contains("rejected"),
            "the rejected slot must carry the dispatch-rejection reason, got [" + rejectedResult.getErrorMessage() + "]");

        // the accepted slot kept its ACCEPTED dispatch mark and was never
        // falsified by any dispatch-error path
        assertEquals(TaskDispatchState.ACCEPTED, runBlocked.getDispatchState());
        assertEquals(TaskRunOutcome.CANCELLED, runBlocked.getOutcome());
        assertEquals(TaskDispatchState.REJECTED, runRejected.getDispatchState());

        assertEquals(1, blockedTask.processCalls.get());
        assertEquals(0, rejectedTask.processCalls.get(), "the rejected task must never execute");

        assertEquals(0, manager.getActiveRunCount());
    }

    // S11 — SHUTDOWN DURING PARTIAL DISPATCH: an interrupt-immune
    // straggler parks inside processTask while a sibling completed and a
    // third slot was dispatch-rejected; requestGlobalShutdown drains,
    // escalates interrupts (swallowed by the straggler), shuts the pool
    // and force-finalizes the run — exactly one onWorkloadFinished, the
    // straggler's per-task notification is suppressed, and its late
    // worker exit emits nothing post-finalize
    @Test
    public void testShutdownDuringPartialDispatchForceFinalizesStragglerExactlyOnce() throws Exception {
        ExecutionModule executionModule = prepareExecutionModule(newExecutionModule(ExecutionFailurePolicy.CONTINUE_INDEPENDENT.ordinal()));
        ExecutionWorkerPoolModule realPool = newTrackedPool(executionModule);

        SelectiveRejectingWorkerPool pool = new SelectiveRejectingWorkerPool(realPool);
        pool.rejectSubmitOrdinals.add(2);

        // the listener counts this latch down on the first COMPLETED
        // task notification — only the fast accepted task can complete
        // before shutdown, so this pins "fast slot notified" before
        // force-finalize runs
        CountDownLatch fastCompletedSignal = new CountDownLatch(1);
        FakeListener listener = new FakeListener(fastCompletedSignal);

        CapturingScheduler scheduler = new CapturingScheduler(newScheduler(pool));
        ExecutionManagerModule manager = newManager(pool, scheduler);

        CountDownLatch stragglerStarted = new CountDownLatch(1);
        CountDownLatch releaseStraggler = new CountDownLatch(1);
        CountDownLatch stragglerDone = new CountDownLatch(1);

        InterruptProofTask stragglerTask = new InterruptProofTask("s11-straggler", stragglerStarted, releaseStraggler, stragglerDone);
        FakeTask fastTask = new FakeTask("s11-fast");
        FakeTask rejectedTask = new FakeTask("s11-rejected");
        FakeWorkload workload = new FakeWorkload("wl-s11-shutdown", new FakeWorkloadConfig(4), stragglerTask, fastTask, rejectedTask);

        assertTrue(manager.registerWorkload(workload).getSuccess());
        assertTrue(manager.addRunListener("wl-s11-shutdown", listener).getSuccess());

        ProcessingResult<String> runResult = manager.runWorkload("wl-s11-shutdown");

        assertTrue(runResult.getSuccess(), "partial dispatch with proven accepts must report the run as dispatched (WARNING path)");

        // deterministic pre-shutdown state: the straggler is inside
        // processTask and live, the fast task's COMPLETED notification
        // already fired, and only the rejected + fast slots notified
        assertTrue(stragglerStarted.await(15000L, TimeUnit.SECONDS), "the straggler task must have started on a worker");
        assertTrue(fastCompletedSignal.await(15000L, TimeUnit.SECONDS), "the fast accepted task must have completed before shutdown");
        assertEquals(2, listener.taskFinishedCount.get(), "only the rejected and fast slots may have notified before shutdown");

        WorkloadRun run = scheduler.getCapturedRun();
        assertNotNull(run);

        TaskRun runStraggler = findTaskRunByTaskId(run, "s11-straggler");
        TaskRun runFast = findTaskRunByTaskId(run, "s11-fast");
        TaskRun runRejected = findTaskRunByTaskId(run, "s11-rejected");

        assertNotNull(runStraggler);
        assertNotNull(runFast);
        assertNotNull(runRejected);
        assertEquals(TaskDispatchState.ACCEPTED, runStraggler.getDispatchState());
        assertNull(runStraggler.getOutcome(), "the straggler slot must still be live before shutdown");
        assertEquals(TaskRunOutcome.COMPLETED, runFast.getOutcome());
        assertEquals(TaskRunOutcome.FAILED, runRejected.getOutcome());

        // small drain budget: the straggler cannot finish cooperatively,
        // so shutdown escalates to interrupt (swallowed) and finally
        // force-finalizes the still-tracked run
        assertTrue(manager.requestGlobalShutdown(200L).getSuccess(), "global shutdown must complete within its drain budget");

        assertEquals(0, manager.getActiveRunCount(), "force-finalize must remove the run from active tracking");

        // exactly one workload-finished notification; the straggler's
        // per-task notification was claimed-suppressed by forceFinalizeRun
        // so only 2 of the 3 built slots ever notified — the helper's
        // totalTasks==notifiedSlots contract does not apply here
        assertEquals(2, listener.taskFinishedCount.get(), "only the rejected and fast slots may have notified — the straggler notification is suppressed");
        assertEquals(1, listener.workloadFinishedCount.get(), "the run must emit exactly one onWorkloadFinished");
        assertNotNull(listener.workloadResult);
        assertEquals(WorkloadOutcome.ABANDONED, listener.workloadResult.getOutcome());
        assertEquals(3, listener.workloadResult.getTotalTasks());
        assertEquals(1, listener.workloadResult.getCompletedTasks());
        assertEquals(2, listener.workloadResult.getFailedTasks());
        assertEquals(0, listener.workloadResult.getCancelledTasks());
        assertEachTaskNotifiedExactlyOnce(listener, "s11-fast", "s11-rejected");
        assertEquals(0, countTaskResultsByTaskId(listener, "s11-straggler"), "the force-finalized straggler must never emit a post-finalize onTaskRunFinished");

        TaskRunResult fastResult = findTaskResultByTaskId(listener, "s11-fast");
        TaskRunResult rejectedResult = findTaskResultByTaskId(listener, "s11-rejected");

        assertNotNull(fastResult);
        assertNotNull(rejectedResult);
        assertEquals(TaskRunOutcome.COMPLETED, fastResult.getOutcome());
        assertEquals(TaskRunOutcome.FAILED, rejectedResult.getOutcome());

        // the straggler slot carries the forced ABANDONED outcome — the
        // explicit force-finalization escape allowed by the audit;
        // b-04: declared terminal, the worker may still be live
        assertEquals(TaskRunOutcome.ABANDONED, runStraggler.getOutcome());
        assertTrue(runStraggler.getErrorMessage() != null && runStraggler.getErrorMessage().contains("shutdown"),
            "the force-finalized slot must carry the shutdown reason, got [" + runStraggler.getErrorMessage() + "]");

        // release the straggler — its worker now exits processTask, but
        // every terminal claim was already taken: the recorded ABANDONED
        // outcome stands, no notification escapes, no second
        // workload-finished fires
        releaseStraggler.countDown();
        assertTrue(stragglerDone.await(20000L, TimeUnit.SECONDS), "the released straggler must exit processTask");

        assertEquals(2, listener.taskFinishedCount.get(), "the late straggler completion must not emit a post-finalize notification");
        assertEquals(1, listener.workloadFinishedCount.get(), "the late straggler completion must not emit a second onWorkloadFinished");
        assertEquals(TaskRunOutcome.ABANDONED, runStraggler.getOutcome(), "the recorded forced ABANDONED outcome must not be overwritten by the late worker exit");

        assertEquals(1, stragglerTask.processCalls.get());
        assertEquals(1, fastTask.processCalls.get());
        assertEquals(0, rejectedTask.processCalls.get(), "the rejected task must never execute");
    }

    // S11b — MID-DISPATCH EXCEPTION ESCAPE (AUD-001 original scenario):
    // the pool accepts ordinal 0 then throws RuntimeException on ordinal
    // 1; the built-in strategy catch must reconcile through the shared
    // pending counter — the ACCEPTED slot is skipped, the two
    // provably undispatched slots are synthesized FAILED exactly once,
    // and the manager takes the proven-accepted WARNING branch instead
    // of the removed terminalTaskCount==0 fail-all
    @Test
    public void testMidDispatchExceptionEscapeReconcilesAcceptedAndUndispatched() throws Exception {
        ExecutionModule executionModule = prepareExecutionModule(newExecutionModule(ExecutionFailurePolicy.CONTINUE_INDEPENDENT.ordinal()));
        ExecutionWorkerPoolModule realPool = newTrackedPool(executionModule);

        ThrowingAfterAcceptWorkerPool pool = new ThrowingAfterAcceptWorkerPool(realPool);
        pool.throwOnSubmitOrdinals.add(1);

        CapturingScheduler scheduler = new CapturingScheduler(newScheduler(pool));
        ExecutionManagerModule manager = newManager(pool, scheduler);

        FakeTask acceptedTask = new FakeTask("s11b-accepted");
        FakeTask escapedTask = new FakeTask("s11b-escaped");
        FakeTask undispatchedTask = new FakeTask("s11b-undispatched");
        FakeWorkload workload = new FakeWorkload("wl-s11b-escape", new FakeWorkloadConfig(4), acceptedTask, escapedTask, undispatchedTask);
        FakeListener listener = new FakeListener();

        assertTrue(manager.registerWorkload(workload).getSuccess());
        assertTrue(manager.addRunListener("wl-s11b-escape", listener).getSuccess());

        ProcessingResult<String> runResult = manager.runWorkload("wl-s11b-escape");

        assertTrue(runResult.getSuccess(), "a dispatch exception after a proven accept must report the run as dispatched (WARNING path), not fail-all");

        assertTrue(manager.awaitTermination(15000L).getData(), "the partially dispatched run must finalize through listener events");

        assertExactlyOnceAccounting(listener, 3, 1, 2, 0, WorkloadOutcome.FAILED);
        assertEachTaskNotifiedExactlyOnce(listener, "s11b-accepted", "s11b-escaped", "s11b-undispatched");

        TaskRunResult acceptedResult = findTaskResultByTaskId(listener, "s11b-accepted");
        TaskRunResult escapedResult = findTaskResultByTaskId(listener, "s11b-escaped");
        TaskRunResult undispatchedResult = findTaskResultByTaskId(listener, "s11b-undispatched");

        assertNotNull(acceptedResult);
        assertNotNull(escapedResult);
        assertNotNull(undispatchedResult);
        assertEquals(TaskRunOutcome.COMPLETED, acceptedResult.getOutcome());
        assertNull(acceptedResult.getErrorMessage(), "the accepted slot must never carry a dispatch-failure message");
        assertEquals(TaskRunOutcome.FAILED, escapedResult.getOutcome());
        assertEquals(TaskRunOutcome.FAILED, undispatchedResult.getOutcome());
        assertTrue(escapedResult.getErrorMessage() != null && escapedResult.getErrorMessage().contains("dispatch"),
            "the escaped slot must carry the reconcile reason, got [" + escapedResult.getErrorMessage() + "]");
        assertTrue(undispatchedResult.getErrorMessage() != null && undispatchedResult.getErrorMessage().contains("dispatch"),
            "the undispatched slot must carry the reconcile reason, got [" + undispatchedResult.getErrorMessage() + "]");

        WorkloadRun run = scheduler.getCapturedRun();
        assertNotNull(run);

        TaskRun runAccepted = findTaskRunByTaskId(run, "s11b-accepted");
        TaskRun runEscaped = findTaskRunByTaskId(run, "s11b-escaped");
        TaskRun runUndispatched = findTaskRunByTaskId(run, "s11b-undispatched");

        assertNotNull(runAccepted);
        assertNotNull(runEscaped);
        assertNotNull(runUndispatched);
        assertEquals(TaskDispatchState.ACCEPTED, runAccepted.getDispatchState());
        assertEquals(TaskRunOutcome.COMPLETED, runAccepted.getOutcome());
        assertEquals(TaskDispatchState.REJECTED, runEscaped.getDispatchState());
        assertEquals(TaskRunOutcome.FAILED, runEscaped.getOutcome());
        assertEquals(TaskDispatchState.REJECTED, runUndispatched.getDispatchState());
        assertEquals(TaskRunOutcome.FAILED, runUndispatched.getOutcome());

        assertEquals(1, acceptedTask.processCalls.get());
        assertEquals(0, escapedTask.processCalls.get(), "the escaped slot must never reach a worker");
        assertEquals(0, undispatchedTask.processCalls.get(), "the undispatched slot must never reach a worker");

        assertEquals(0, manager.getActiveRunCount());
    }

    // S12a — NON-CONFORMING FOREIGN SCHEDULER, AMBIGUOUS SLOTS: a
    // foreign ExecutionSchedulerInt returns an error without submitting
    // anything and without marking any TaskRun — every slot stays
    // NOT_SUBMITTED, which is ambiguous (acceptance unknown). The
    // manager must NOT synthesize FAILED for them: the run stays
    // tracked with zero task notifications until explicit
    // force-finalization through requestGlobalShutdown — the audit's
    // only allowed escape for ambiguous foreign submissions
    @Test
    public void testAmbiguousForeignSchedulerKeepsRunTrackedUntilForceFinalize() throws Exception {
        ExecutionModule executionModule = prepareExecutionModule(newExecutionModule(ExecutionFailurePolicy.CONTINUE_INDEPENDENT.ordinal()));
        ExecutionWorkerPoolModule realPool = newTrackedPool(executionModule);

        // foreign scheduler: submits nothing, marks nothing, returns an
        // error — doubly non-conforming per D-EXE-6
        UnmarkedForeignScheduler foreignScheduler = new UnmarkedForeignScheduler(realPool, false, null);
        ExecutionManagerModule manager = newManager(realPool, foreignScheduler);

        FakeTask taskA = new FakeTask("s12a-a");
        FakeTask taskB = new FakeTask("s12a-b");
        FakeTask taskC = new FakeTask("s12a-c");
        FakeWorkload workload = new FakeWorkload("wl-s12a-ambiguous", new FakeWorkloadConfig(4), taskA, taskB, taskC);
        FakeListener listener = new FakeListener();

        assertTrue(manager.registerWorkload(workload).getSuccess());
        assertTrue(manager.addRunListener("wl-s12a-ambiguous", listener).getSuccess());

        ProcessingResult<String> runResult = manager.runWorkload("wl-s12a-ambiguous");

        // OQ-2 contract: ambiguous acceptance returns success with the
        // runId so the still-tracked run is not orphaned from the caller
        assertTrue(runResult.getSuccess(), "ambiguous foreign dispatch must keep the run tracked and report success (WARNING path)");
        assertNotNull(runResult.getData());

        // the conservative fallback proof: no slot was synthesized
        // FAILED, no task notification fired, and the run is still
        // tracked in activeRuns
        assertEquals(1, manager.getActiveRunCount(), "the ambiguous run must stay tracked until real terminal events or force-finalization");
        assertEquals(0, listener.taskFinishedCount.get(), "ambiguous slots must never be synthesized FAILED by the dispatch-error path");
        assertEquals(0, listener.workloadFinishedCount.get(), "the run must not finalize while its slots are ambiguous");

        WorkloadRun run = foreignScheduler.getCapturedRun();
        assertNotNull(run, "the foreign scheduler must have seen the workload run");

        for (int i = 0; i < run.getTaskRuns().size(); i++) {
            TaskRun taskRun = run.getTaskRuns().get(i);
            assertNotNull(taskRun);
            assertEquals(TaskDispatchState.NOT_SUBMITTED, taskRun.getDispatchState(), "an untouched foreign slot must stay NOT_SUBMITTED");
            assertNull(taskRun.getOutcome(), "an ambiguous slot must never carry a synthesized outcome");
        }

        assertEquals(0, taskA.processCalls.get());
        assertEquals(0, taskB.processCalls.get());
        assertEquals(0, taskC.processCalls.get());

        // explicit force-finalization is the only escape: global
        // shutdown drains (nothing can finish — nothing was submitted),
        // then force-finalizes every still-tracked run exactly once
        assertTrue(manager.requestGlobalShutdown(200L).getSuccess(), "global shutdown must complete within its drain budget");

        assertEquals(0, manager.getActiveRunCount(), "force-finalize must remove the run from active tracking");

        // forceFinalizeRun stamps ABANDONED on every open slot but
        // suppresses per-task consumer notifications — the listener sees
        // exactly one onWorkloadFinished and zero onTaskRunFinished
        assertEquals(1, listener.workloadFinishedCount.get(), "the force-finalized run must emit exactly one onWorkloadFinished");
        assertEquals(0, listener.taskFinishedCount.get(), "force-finalize suppresses per-task notifications");
        assertNotNull(listener.workloadResult);
        assertEquals(WorkloadOutcome.ABANDONED, listener.workloadResult.getOutcome());
        assertEquals(3, listener.workloadResult.getTotalTasks());
        assertEquals(3, listener.workloadResult.getFailedTasks());
        assertEquals(0, listener.workloadResult.getCompletedTasks());
        assertEquals(0, listener.workloadResult.getCancelledTasks());

        for (int i = 0; i < run.getTaskRuns().size(); i++) {
            TaskRun taskRun = run.getTaskRuns().get(i);
            assertNotNull(taskRun);
            assertEquals(TaskRunOutcome.ABANDONED, taskRun.getOutcome(), "force-finalize stamps ABANDONED on every still-open slot");
        }
    }

    // S12b — NON-CONFORMING FOREIGN SCHEDULER, UNMARKED SUBMITS: the
    // foreign scheduler submits every slot to the real pool but never
    // marks TaskRun dispatch state and returns an error; a worker gate
    // keeps every submitted runnable parked BEFORE
    // runTaskRunAndNotify so the slots are provably still NOT_SUBMITTED
    // (ambiguous) when the manager reconciles. The run stays tracked;
    // releasing the gate lets the real workers retro-mark ACCEPTED on
    // start and complete honestly — no FAILED is ever synthesized for
    // the ambiguous slots
    @Test
    public void testUnmarkedForeignSubmitsCompleteHonestlyWithoutSynthesizedFailures() throws Exception {
        ExecutionModule executionModule = prepareExecutionModule(newExecutionModule(ExecutionFailurePolicy.CONTINUE_INDEPENDENT.ordinal()));
        ExecutionWorkerPoolModule realPool = newTrackedPool(executionModule);

        CountDownLatch workerGate = new CountDownLatch(1);

        UnmarkedForeignScheduler foreignScheduler = new UnmarkedForeignScheduler(realPool, true, workerGate);
        ExecutionManagerModule manager = newManager(realPool, foreignScheduler);

        FakeTask taskA = new FakeTask("s12b-a");
        FakeTask taskB = new FakeTask("s12b-b");
        FakeTask taskC = new FakeTask("s12b-c");
        FakeWorkload workload = new FakeWorkload("wl-s12b-unmarked", new FakeWorkloadConfig(4), taskA, taskB, taskC);
        FakeListener listener = new FakeListener();

        assertTrue(manager.registerWorkload(workload).getSuccess());
        assertTrue(manager.addRunListener("wl-s12b-unmarked", listener).getSuccess());

        ProcessingResult<String> runResult = manager.runWorkload("wl-s12b-unmarked");

        assertTrue(runResult.getSuccess(), "ambiguous foreign dispatch must keep the run tracked and report success (WARNING path)");
        assertNotNull(runResult.getData());

        // the workers are parked on the gate before
        // runTaskRunAndNotify, so no slot could have been retro-marked
        // ACCEPTED yet — every slot is provably ambiguous at this point
        assertEquals(1, manager.getActiveRunCount(), "the ambiguous run must stay tracked");
        assertEquals(0, listener.taskFinishedCount.get(), "ambiguous slots must never be synthesized FAILED by the dispatch-error path");

        WorkloadRun run = foreignScheduler.getCapturedRun();
        assertNotNull(run, "the foreign scheduler must have seen the workload run");

        for (int i = 0; i < run.getTaskRuns().size(); i++) {
            TaskRun taskRun = run.getTaskRuns().get(i);
            assertNotNull(taskRun);
            assertEquals(TaskDispatchState.NOT_SUBMITTED, taskRun.getDispatchState(), "a gated unmarked slot must still be NOT_SUBMITTED");
            assertNull(taskRun.getOutcome(), "an ambiguous slot must never carry a synthesized outcome");
        }

        // release the gate — the real workers now enter
        // runTaskRunAndNotify, retro-mark ACCEPTED as worker-start proof
        // and complete honestly through the normal listener path
        workerGate.countDown();

        assertTrue(manager.awaitTermination(15000L).getData(), "the unmarked-but-accepted run must finalize through real terminal events");

        assertExactlyOnceAccounting(listener, 3, 3, 0, 0, WorkloadOutcome.COMPLETED);
        assertEachTaskNotifiedExactlyOnce(listener, "s12b-a", "s12b-b", "s12b-c");

        TaskRunResult resultA = findTaskResultByTaskId(listener, "s12b-a");
        TaskRunResult resultB = findTaskResultByTaskId(listener, "s12b-b");
        TaskRunResult resultC = findTaskResultByTaskId(listener, "s12b-c");

        assertNotNull(resultA);
        assertNotNull(resultB);
        assertNotNull(resultC);

        for (int i = 0; i < listener.taskResults.size(); i++) {
            TaskRunResult taskResult = listener.taskResults.get(i);
            assertEquals(TaskRunOutcome.COMPLETED, taskResult.getOutcome(), "task [" + taskResult.getTaskId() + "] must complete honestly");
            assertNull(taskResult.getErrorMessage(), "task [" + taskResult.getTaskId() + "] must never carry a synthesized dispatch failure");
        }

        // worker start retro-marked every slot ACCEPTED — proof of
        // acceptance, never a synthesized FAILED
        for (int i = 0; i < run.getTaskRuns().size(); i++) {
            TaskRun taskRun = run.getTaskRuns().get(i);
            assertNotNull(taskRun);
            assertEquals(TaskDispatchState.ACCEPTED, taskRun.getDispatchState());
            assertEquals(TaskRunOutcome.COMPLETED, taskRun.getOutcome());
        }

        assertEquals(1, taskA.processCalls.get());
        assertEquals(1, taskB.processCalls.get());
        assertEquals(1, taskC.processCalls.get());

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
    // test releases it; every wait is timeout-bounded so a broken
    // interleaving fails the test instead of hanging the suite
    private static class FakeTask implements LxTaskInt, LxTaskProcessorInt {

        private final String taskId;
        private final AtomicInteger processCalls;
        private final CountDownLatch startedLatch;
        private final CountDownLatch releaseLatch;
        private final CountDownLatch doneLatch;

        public FakeTask(
            String taskId
        ) {
            this(taskId, null, null, null);
        }

        public FakeTask(
            String taskId,
            CountDownLatch startedLatch,
            CountDownLatch releaseLatch,
            CountDownLatch doneLatch
        ) {
            this.taskId = taskId;
            this.processCalls = new AtomicInteger(0);
            this.startedLatch = startedLatch;
            this.releaseLatch = releaseLatch;
            this.doneLatch = doneLatch;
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
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return ProcessingResult.error(LogStatus.WARNING, "Task [" + this.taskId + "] gate wait was interrupted.", e);
            }
            catch (Exception e) {
                return ProcessingResult.error(LogStatus.ERROR, "Task [" + this.taskId + "] gate wait failed.", e);
            }
            finally {
                if (this.doneLatch != null)
                    this.doneLatch.countDown();
            }

            return ProcessingResult.success(true);
        }
    }

    // interrupt-immune straggler for the shutdown scenario: swallows
    // InterruptedException and keeps waiting on the release latch so the
    // shutdown escalation interrupt cannot free it — only explicit
    // force-finalization can terminate the run. A bounded deadline
    // guarantees the worker thread always exits so a broken test can
    // never leak an execution-worker-* thread
    private static class InterruptProofTask implements LxTaskInt, LxTaskProcessorInt {

        private static final long STRAGGLER_DEADLINE_NANOS = TimeUnit.SECONDS.toNanos(20L);

        private final String taskId;
        private final AtomicInteger processCalls;
        private final CountDownLatch startedLatch;
        private final CountDownLatch releaseLatch;
        private final CountDownLatch doneLatch;

        public InterruptProofTask(
            String taskId,
            CountDownLatch startedLatch,
            CountDownLatch releaseLatch,
            CountDownLatch doneLatch
        ) {
            this.taskId = taskId;
            this.processCalls = new AtomicInteger(0);
            this.startedLatch = startedLatch;
            this.releaseLatch = releaseLatch;
            this.doneLatch = doneLatch;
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
                long deadlineNanos = System.nanoTime() + STRAGGLER_DEADLINE_NANOS;

                while (System.nanoTime() < deadlineNanos) {
                    try {
                        if (this.releaseLatch.await(200L, TimeUnit.MILLISECONDS))
                            break;
                    }
                    catch (InterruptedException e) {
                        // swallow — the shutdown escalation interrupt must
                        // not free this straggler; the deadline bound
                        // above still guarantees eventual exit
                    }
                }
            }
            catch (Exception e) {
                return ProcessingResult.error(LogStatus.ERROR, "Task [" + this.taskId + "] gate wait failed.", e);
            }
            finally {
                if (this.doneLatch != null)
                    this.doneLatch.countDown();
            }

            return ProcessingResult.success(true);
        }
    }

    private static class FakeListener implements LxExecutionListenerInt {

        private final AtomicInteger taskFinishedCount;
        private final AtomicInteger workloadFinishedCount;
        private final List<TaskRunResult> taskResults;
        private volatile WorkloadRunResult workloadResult;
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
    // accepting the rest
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

    // WorkerPoolInt wrapper that THROWS RuntimeException on chosen submit
    // ordinals instead of returning an error result — models the
    // mid-dispatch exception escape: the built-in strategy catch must
    // reconcile undispatched slots through the shared pending counter
    // while skipping the already-ACCEPTED slot
    private static class ThrowingAfterAcceptWorkerPool implements WorkerPoolInt {

        private final WorkerPoolInt delegate;
        private final Set<Integer> throwOnSubmitOrdinals;
        private final AtomicInteger submitCount;

        public ThrowingAfterAcceptWorkerPool(
            WorkerPoolInt delegate
        ) {
            this.delegate = delegate;
            this.throwOnSubmitOrdinals = new HashSet<>();
            this.submitCount = new AtomicInteger(0);
        }

        @Override
        public ProcessingResult<Boolean> submit(
            ExecutionTask task
        ) {
            int ordinal = this.submitCount.getAndIncrement();

            if (this.throwOnSubmitOrdinals.contains(ordinal))
                throw new RuntimeException("Pool submit ordinal [" + ordinal + "] escaped mid-dispatch on purpose.");

            return this.delegate.submit(task);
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

    // NON-CONFORMING foreign ExecutionSchedulerInt (D-EXE-6): never
    // calls any TaskRun dispatch-state mark and always returns an error
    // from scheduleWorkload. Two modes:
    // - submitTasks=false: submits nothing — every slot stays
    //   NOT_SUBMITTED (fully ambiguous);
    // - submitTasks=true + workerGate: submits every slot to the real
    //   pool but each runnable parks on the gate BEFORE
    //   runTaskRunAndNotify, so slots are provably still unmarked when
    //   the manager reconciles; after release the workers retro-mark
    //   ACCEPTED on start and complete honestly.
    // The bookkeeping methods are diagnostic stubs — the marking and
    // reconcile contract is deliberately ignored.
    private static class UnmarkedForeignScheduler implements ExecutionSchedulerInt {

        private final WorkerPoolInt workerPool;
        private final boolean submitTasks;
        private final CountDownLatch workerGate;
        private volatile WorkloadRun capturedRun;

        public UnmarkedForeignScheduler(
            WorkerPoolInt workerPool,
            boolean submitTasks,
            CountDownLatch workerGate
        ) {
            this.workerPool = workerPool;
            this.submitTasks = submitTasks;
            this.workerGate = workerGate;
        }

        @Override
        public ProcessingResult<Boolean> scheduleWorkload(
            WorkloadRun run,
            LxWorkloadContextInt workloadContext
        ) {
            this.capturedRun = run;

            if (!this.submitTasks)
                return ProcessingResult.error(LogStatus.ERROR, "Foreign scheduler refused dispatch without marking any task run.");

            List<TaskRun> taskRuns = run.getTaskRuns();
            final AtomicInteger pendingTaskCount = run.getPendingTaskCount();
            final CountDownLatch gate = this.workerGate;

            for (int i = 0; i < taskRuns.size(); i++) {
                final TaskRun taskRun = taskRuns.get(i);

                if (taskRun == null)
                    continue;

                ExecutionTask executionTask = new ExecutionTask(
                    run.getRunId(),
                    "foreign-task-" + taskRun.getTaskRunId(),
                    new Runnable() {
                        @Override
                        public void run() {
                            // park BEFORE the engine entry point so the
                            // slot cannot be retro-marked ACCEPTED while
                            // the test asserts the ambiguous state; the
                            // bounded wait guarantees eventual progress
                            // even if a broken test never releases
                            if (gate != null) {
                                try {
                                    gate.await(30L, TimeUnit.SECONDS);
                                }
                                catch (InterruptedException e) {
                                    Thread.currentThread().interrupt();
                                }
                            }

                            TaskRunExecutionSupport.runTaskRunAndNotify(taskRun, pendingTaskCount);
                        }
                    }
                );

                // non-conforming: submit result ignored, no
                // tryMarkSubmissionStarted / tryMarkDispatchAccepted /
                // tryMarkDispatchRejected anywhere
                this.workerPool.submit(executionTask);
            }

            return ProcessingResult.error(LogStatus.ERROR, "Foreign scheduler dispatched without marking and reports an error.");
        }

        @Override
        public ProcessingResult<Boolean> markTaskRunRunning(
            String taskRunId
        ) {
            return ProcessingResult.success(true);
        }

        @Override
        public ProcessingResult<Boolean> markTaskRunFinished(
            String taskRunId,
            TaskRunOutcome outcome
        ) {
            return ProcessingResult.success(true);
        }

        @Override
        public ProcessingResult<TaskRunState> fetchTaskRunState(
            String taskRunId
        ) {
            return ProcessingResult.error(LogStatus.WARNING, "Foreign scheduler has no bookkeeping for task run [" + taskRunId + "].");
        }

        @Override
        public ProcessingResult<Map<String, TaskRunState>> fetchWorkloadStates(
            String workloadRunId
        ) {
            return ProcessingResult.success(new HashMap<String, TaskRunState>());
        }

        @Override
        public ProcessingResult<Boolean> releaseWorkload(
            String workloadRunId
        ) {
            return ProcessingResult.success(true);
        }

        public WorkloadRun getCapturedRun() { return this.capturedRun; }
    }
}
