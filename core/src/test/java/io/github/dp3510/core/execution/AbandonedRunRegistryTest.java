package io.github.dp3510.core.execution;
// java
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// core
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.execution.models.AbandonedRunRecord;
import io.github.dp3510.core.execution.models.ActiveWorkloadRun;
import io.github.dp3510.core.execution.models.ExecutionLifecycleState;
import io.github.dp3510.core.execution.models.TaskRun;
import io.github.dp3510.core.execution.models.TaskRunOutcome;
import io.github.dp3510.core.execution.models.TaskRunResult;
import io.github.dp3510.core.execution.models.WorkloadOutcome;
import io.github.dp3510.core.execution.models.WorkloadRun;
import io.github.dp3510.core.execution.models.WorkloadRunResult;
import io.github.dp3510.core.execution.models.WorkloadStateSnapshot;
import io.github.dp3510.core.interfaces.configuration.LxTaskConfigurationInt;
import io.github.dp3510.core.interfaces.configuration.LxWorkloadConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxCancellationTokenInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionCheckpointInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionContextInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionCycleInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionMetricsInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionProfileInt;
import io.github.dp3510.core.interfaces.execution.LxTaskInt;
import io.github.dp3510.core.interfaces.execution.LxTaskProcessorInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadInt;
import io.github.dp3510.core.interfaces.progress.LxProgressSessionInt;
import io.github.dp3510.core.modules.ExecutionModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

import static org.junit.jupiter.api.Assertions.*;

// b-05 — abandoned-run observability: forceFinalizeRun registers a
// bounded AbandonedRunRecord BEFORE its first terminal claim (C-8),
// zombie workers' late outcomes are audited through the run's
// AbandonedRunAuditInt sink without re-firing listener events, the
// forensic lateOutcomes list is capped while lateArrivalCount stays
// uncapped (C-12), and the registry honors
// EXECUTION_MODULE_ABANDONED_RUNS_MAX (-1 unlimited / 0 disabled / cap)
public class AbandonedRunRegistryTest {

    private static final String FORCE_REASON = "test-force-finalize";

    private ExecutionModule originalExecutionModule;

    @BeforeEach
    public void captureExecutionModule() {
        this.originalExecutionModule = ModuleManager.getExecutionModule();
        ModuleManager.setExecutionModule(new ExecutionModule());
    }

    @AfterEach
    public void restoreExecutionModule() {
        ModuleManager.setExecutionModule(this.originalExecutionModule != null ? this.originalExecutionModule : new ExecutionModule());
    }

    // record registration: timestamps/reason/open-slot count land on the
    // record and fetchWorkloadStates keeps reporting the ABANDONED run
    // after it left activeRuns
    @Test
    public void testForceFinalizeRegistersAbandonedRunRecord() throws Exception {
        ExecutionManagerModule manager = new ExecutionManagerModule(null, null, null, null);

        WorkloadRun run = newWorkloadRun("run-abandoned-record");
        CountingListener listener = new CountingListener();
        run.addListener(listener);

        // the lifecycle controller id IS the run id — fetchSnapshot
        // reports it as the snapshot runId
        LifecycleControllerModule workloadLifecycle = new LifecycleControllerModule(run.getRunId());
        workloadLifecycle.transition(ExecutionLifecycleState.READY, "r");
        workloadLifecycle.transition(ExecutionLifecycleState.RUNNING, "r");
        run.bindLifecycle(workloadLifecycle);

        // one worker-bound slot (accepted) + one never-dispatched slot —
        // only the worker-bound one may count toward declaredOpenTaskSlots
        TaskRun boundSlot = newTaskRun(run, 0, "bound-task", new InstantProcessorTask());
        boundSlot.tryMarkDispatchAccepted();
        TaskRun idleSlot = newTaskRun(run, 1, "idle-task", new InstantProcessorTask());
        run.addTaskRun(boundSlot);
        run.addTaskRun(idleSlot);

        ActiveWorkloadRun activeRun = new ActiveWorkloadRun(
            "wl-abandoned-record",
            run,
            workloadLifecycle,
            new ExecutionCancellationToken("wl-abandoned-record", null),
            null
        );
        activeRun.markCancellationRequested();
        activeRun.markAbandonInterruptSent();

        forceFinalize(manager, activeRun);

        ProcessingResult<List<AbandonedRunRecord>> abandonedResult = manager.fetchAbandonedRuns();
        assertTrue(abandonedResult.getSuccess());
        assertEquals(1, abandonedResult.getData().size());

        AbandonedRunRecord record = abandonedResult.getData().get(0);
        assertEquals("run-abandoned-record", record.getWorkloadRunId());
        assertEquals("wl-abandoned-record", record.getWorkloadId());
        assertEquals(FORCE_REASON, record.getAbandonReason());
        assertTrue(record.getAbandonedAtNanos() > 0L);
        assertTrue(record.getRunStartedAtNanos() > 0L);
        assertTrue(record.getCancelRequestedAtNanos() > 0L, "the cooperative-cancel stamp must be captured");
        assertTrue(record.getInterruptEscalationAtNanos() > 0L, "the interrupt-escalation stamp must be captured");
        assertEquals(1, record.getDeclaredOpenTaskSlots(),
            "only the worker-bound slot may count — the never-dispatched slot can never produce a late outcome");
        assertEquals(0, record.getLateArrivalCount());
        assertFalse(record.isWorkerObservedComplete());

        // fetchWorkloadStates merge — the run is gone from activeRuns but
        // its ABANDONED snapshot stays observable
        ProcessingResult<List<WorkloadStateSnapshot>> statesResult = manager.fetchWorkloadStates();
        assertTrue(statesResult.getSuccess());
        assertEquals(1, statesResult.getData().size());
        assertEquals("run-abandoned-record", statesResult.getData().get(0).getRunId());
        assertEquals(ExecutionLifecycleState.ABANDONED, statesResult.getData().get(0).getState());

        // the state map carries the same abandoned entry
        ProcessingResult<java.util.Map<String, WorkloadStateSnapshot>> mapResult = manager.fetchWorkloadStateMap();
        assertTrue(mapResult.getSuccess());
        assertTrue(mapResult.getData().containsKey("run-abandoned-record"));

        assertEquals(1, listener.workloadFinishedCount.get(), "exactly one onWorkloadFinished");
    }

    // zombie late completion: a worker genuinely in-flight inside
    // processTask when force-finalize stamps ABANDONED loses the
    // first-wins outcome claim on completion, lands in the record
    // through the audit sink, and fires NO listener events —
    // exactly-once is preserved. This is also the C-8 ordering proof:
    // the record is put before the finalize claims, so the zombie's
    // post-finalize observation always finds it
    @Test
    public void testZombieLateOutcomeIsAuditedWithoutEventRefire() throws Exception {
        ExecutionManagerModule manager = new ExecutionManagerModule(null, null, null, null);

        WorkloadRun run = newWorkloadRun("run-zombie-late");
        CountingListener listener = new CountingListener();
        run.addListener(listener);

        BlockingProcessorTask zombieTask = new BlockingProcessorTask();
        TaskRun taskRun = newTaskRun(run, 0, "zombie-task", zombieTask);
        taskRun.tryMarkDispatchAccepted();
        taskRun.setItemsProcessed(42L);
        run.addTaskRun(taskRun);

        ActiveWorkloadRun activeRun = newActiveRun(run, "wl-zombie-late");

        // the zombie worker enters processTask and parks — it is
        // genuinely mid-execution when force-finalize runs
        Thread zombieWorker = new Thread(new Runnable() {
            @Override
            public void run() {
                TaskRunExecutionSupport.runTaskRunAndNotify(taskRun, new AtomicInteger(1));
            }
        });
        zombieWorker.setDaemon(true);
        zombieWorker.start();

        assertTrue(zombieTask.awaitEntered(10L, java.util.concurrent.TimeUnit.SECONDS), "zombie never entered processTask");

        forceFinalize(manager, activeRun);

        AbandonedRunRecord record = manager.fetchAbandonedRuns().getData().get(0);
        assertEquals(1, record.getDeclaredOpenTaskSlots());

        // release the zombie — it produces COMPLETED, loses the outcome
        // claim to the ABANDONED stamp and must deliver the observation
        // to the audit sink only
        zombieTask.release();
        zombieWorker.join(10000L);
        assertFalse(zombieWorker.isAlive(), "the zombie worker never finished");

        assertEquals(TaskRunOutcome.ABANDONED, taskRun.getOutcome(), "the recorded outcome must stay the ABANDONED stamp");
        assertEquals(1, record.getLateArrivalCount());
        assertEquals(1, record.getLateOutcomes().size());

        AbandonedRunRecord.LateTaskOutcome late = record.getLateOutcomes().get(0);
        assertEquals("zombie-task", late.getTaskId());
        assertEquals("task-run-0-zombie-task", late.getTaskRunId());
        assertEquals(TaskRunOutcome.ABANDONED, late.getRecordedOutcome());
        assertEquals(TaskRunOutcome.COMPLETED, late.getObservedOutcome(),
            "the zombie actually produced COMPLETED — that is what must be audited");
        assertEquals(42L, late.getItemsProcessed());
        assertTrue(late.getObservedAtNanos() > 0L);
        assertTrue(record.isWorkerObservedComplete(), "one declared open slot + one late arrival = complete");

        // exactly-once: no listener re-fire from the audit path or the
        // suppressed counter drain
        assertEquals(1, listener.workloadFinishedCount.get(), "the zombie must not re-fire onWorkloadFinished");
        assertEquals(0, listener.taskFinishedCount.get(), "the zombie must not re-fire onTaskRunFinished");
    }

    // C-12 — more open slots than MAX_LATE_OUTCOMES_PER_RUN: the capped
    // forensic list keeps the first 16 while the UNCAPPED arrival count
    // still flips workerObservedComplete
    @Test
    public void testLateArrivalCountUncappedBeyondForensicSample() throws Exception {
        int openSlots = AbandonedRunRecord.MAX_LATE_OUTCOMES_PER_RUN + 4;
        ExecutionManagerModule manager = new ExecutionManagerModule(null, null, null, null);

        WorkloadRun run = newWorkloadRun("run-many-zombies");
        run.addListener(new CountingListener());

        for (int i = 0; i < openSlots; i++) {
            TaskRun taskRun = newTaskRun(run, i, "zombie-" + i, new InstantProcessorTask());
            taskRun.tryMarkDispatchAccepted();
            run.addTaskRun(taskRun);
        }

        ActiveWorkloadRun activeRun = newActiveRun(run, "wl-many-zombies");

        forceFinalize(manager, activeRun);

        AbandonedRunRecord record = manager.fetchAbandonedRuns().getData().get(0);
        assertEquals(openSlots, record.getDeclaredOpenTaskSlots());

        // every zombie completes late — driven through the same audit
        // sink the worker path uses
        for (int i = 0; i < openSlots; i++) {
            record.recordLateOutcome(new AbandonedRunRecord.LateTaskOutcome(
                "task-run-" + i + "-zombie-" + i,
                "zombie-" + i,
                TaskRunOutcome.ABANDONED,
                TaskRunOutcome.COMPLETED,
                System.nanoTime(),
                i
            ));
        }

        assertEquals(openSlots, record.getLateArrivalCount(),
            "lateArrivalCount must count EVERY observed late outcome, uncapped");
        assertEquals(AbandonedRunRecord.MAX_LATE_OUTCOMES_PER_RUN, record.getLateOutcomes().size(),
            "the forensic sample stays capped at MAX_LATE_OUTCOMES_PER_RUN");
        assertTrue(record.isWorkerObservedComplete(),
            "workerObservedComplete must derive from the uncapped count, not the capped list");
    }

    // registry bound: cap evicts oldest-by-abandonedAtNanos, -1 keeps
    // everything, 0 disables retention
    @Test
    public void testAbandonedRunsMaxCapUnlimitedAndDisabled() throws Exception {
        ExecutionManagerModule manager = new ExecutionManagerModule(null, null, null, null);

        // cap = 2 — the third force-finalize evicts the oldest record
        ModuleManager.setExecutionModule(moduleWithAbandonedRunsMax(2));

        forceFinalize(manager, newActiveRun(newWorkloadRun("run-cap-1"), "wl-cap-1"));
        forceFinalize(manager, newActiveRun(newWorkloadRun("run-cap-2"), "wl-cap-2"));
        forceFinalize(manager, newActiveRun(newWorkloadRun("run-cap-3"), "wl-cap-3"));

        List<AbandonedRunRecord> capped = manager.fetchAbandonedRuns().getData();
        assertEquals(2, capped.size(), "the registry must never exceed the cap");

        // CHM iteration order is unspecified — assert membership, not order
        java.util.Set<String> cappedIds = new java.util.HashSet<>();
        for (int i = 0; i < capped.size(); i++)
            cappedIds.add(capped.get(i).getWorkloadRunId());

        assertTrue(cappedIds.contains("run-cap-2"), "the middle record must survive");
        assertTrue(cappedIds.contains("run-cap-3"), "the newest record must survive");
        assertFalse(cappedIds.contains("run-cap-1"), "the oldest record must be evicted first");

        // -1 = unlimited — operator-accepted unbounded residency
        ModuleManager.setExecutionModule(moduleWithAbandonedRunsMax(-1));

        forceFinalize(manager, newActiveRun(newWorkloadRun("run-unlim-1"), "wl-unlim-1"));
        forceFinalize(manager, newActiveRun(newWorkloadRun("run-unlim-2"), "wl-unlim-2"));
        forceFinalize(manager, newActiveRun(newWorkloadRun("run-unlim-3"), "wl-unlim-3"));

        List<AbandonedRunRecord> unlimited = manager.fetchAbandonedRuns().getData();
        assertEquals(5, unlimited.size(), "-1 must retain every abandoned run");

        // 0 = disabled — no records retained (late outcomes would surface
        // as lookup-miss WARNINGs instead)
        ModuleManager.setExecutionModule(moduleWithAbandonedRunsMax(0));

        ExecutionManagerModule freshManager = new ExecutionManagerModule(null, null, null, null);
        forceFinalize(freshManager, newActiveRun(newWorkloadRun("run-disabled"), "wl-disabled"));

        assertTrue(freshManager.fetchAbandonedRuns().getData().isEmpty(),
            "max == 0 must retain no records");
        assertTrue(freshManager.fetchWorkloadStates().getData().isEmpty(),
            "a disabled registry contributes no abandoned snapshots");
    }

    // C-8 residual — a late outcome for a cap-evicted record hits the
    // lookup-miss path: WARNING logged (never asserted here — log
    // capture is out of scope), no exception, no phantom record
    @Test
    public void testLateOutcomeForEvictedRecordIsLookupMissNotSilent() throws Exception {
        ExecutionManagerModule manager = new ExecutionManagerModule(null, null, null, null);
        ModuleManager.setExecutionModule(moduleWithAbandonedRunsMax(1));

        WorkloadRun evictedRun = newWorkloadRun("run-evicted");
        ActiveWorkloadRun evictedActive = newActiveRun(evictedRun, "wl-evicted");
        forceFinalize(manager, evictedActive);

        // second abandon evicts the first record
        forceFinalize(manager, newActiveRun(newWorkloadRun("run-keeper"), "wl-keeper"));

        assertEquals(1, manager.fetchAbandonedRuns().getData().size());
        assertEquals("run-keeper", manager.fetchAbandonedRuns().getData().get(0).getWorkloadRunId());

        // the evicted run's audit sink is still bound — a zombie outcome
        // must hit the WARNING lookup-miss path without throwing
        assertNotNull(evictedRun.getAbandonedRunAudit());
        evictedRun.getAbandonedRunAudit().recordLateOutcome(new AbandonedRunRecord.LateTaskOutcome(
            "task-run-0-evicted", "evicted", TaskRunOutcome.ABANDONED, TaskRunOutcome.COMPLETED, System.nanoTime(), 1L));

        assertEquals(1, manager.fetchAbandonedRuns().getData().size(),
            "a lookup miss must not resurrect or corrupt the registry");
    }

    // HELPERS
    private static void forceFinalize(
        ExecutionManagerModule manager,
        ActiveWorkloadRun activeRun
    ) throws Exception {
        Method forceFinalize = ExecutionManagerModule.class.getDeclaredMethod(
            "forceFinalizeRun", ActiveWorkloadRun.class, String.class);
        forceFinalize.setAccessible(true);
        forceFinalize.invoke(manager, activeRun, FORCE_REASON);
    }

    private static ExecutionModule moduleWithAbandonedRunsMax(
        int max
    ) {
        // fullest ctor — every field explicit so the knob under test is
        // the only variable
        return new ExecutionModule(
            true,
            4,
            8,
            4,
            -1L,
            64,
            5000L,
            0,
            true,
            0L,
            250L,
            true,
            60000L,
            false,
            30000L,
            1024,
            30000L,
            max
        );
    }

    private static ActiveWorkloadRun newActiveRun(
        WorkloadRun run,
        String workloadId
    ) {
        LifecycleControllerModule workloadLifecycle = new LifecycleControllerModule(run.getRunId());
        workloadLifecycle.transition(ExecutionLifecycleState.READY, "r");
        workloadLifecycle.transition(ExecutionLifecycleState.RUNNING, "r");
        run.bindLifecycle(workloadLifecycle);

        ActiveWorkloadRun activeRun = new ActiveWorkloadRun(
            workloadId,
            run,
            workloadLifecycle,
            new ExecutionCancellationToken(workloadId, null),
            null
        );

        for (int i = 0; i < run.getTaskRuns().size(); i++) {
            TaskRun taskRun = run.getTaskRuns().get(i);
            LifecycleControllerModule taskLifecycle = new LifecycleControllerModule("tlc-" + taskRun.getTaskRunId());
            taskLifecycle.transition(ExecutionLifecycleState.READY, "t");
            activeRun.registerTaskRun(taskRun, taskLifecycle, null);
        }

        return activeRun;
    }

    private static WorkloadRun newWorkloadRun(
        String runId
    ) {
        return new WorkloadRun(runId, new FakeWorkload());
    }

    private static TaskRun newTaskRun(
        WorkloadRun run,
        int index,
        String taskId,
        LxTaskInt task
    ) {
        TaskRun taskRun = new TaskRun("task-run-" + index + "-" + taskId, index, task, run);
        taskRun.setContext(new FakeTaskContext());
        taskRun.setCancellationToken(null);
        return taskRun;
    }

    // FAKES
    private static class InstantProcessorTask implements LxTaskInt, LxTaskProcessorInt {

        @Override
        public String getTaskId() { return "instant-task"; }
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
            return ProcessingResult.success(true);
        }
    }

    // parks inside processTask until released — models a genuinely
    // in-flight zombie worker racing force-finalize (the real b-05
    // scenario: the worker is already inside executeTaskRun when the
    // ABANDONED stamp lands)
    private static class BlockingProcessorTask implements LxTaskInt, LxTaskProcessorInt {

        private final java.util.concurrent.CountDownLatch enteredLatch;
        private final java.util.concurrent.CountDownLatch releaseLatch;

        private BlockingProcessorTask(

        ) {
            this.enteredLatch = new java.util.concurrent.CountDownLatch(1);
            this.releaseLatch = new java.util.concurrent.CountDownLatch(1);
        }

        public boolean awaitEntered(
            long timeout,
            java.util.concurrent.TimeUnit unit
        ) throws InterruptedException {
            return this.enteredLatch.await(timeout, unit);
        }

        public void release() {
            this.releaseLatch.countDown();
        }

        @Override
        public String getTaskId() { return "zombie-task"; }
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
            this.enteredLatch.countDown();

            try {
                this.releaseLatch.await(30L, java.util.concurrent.TimeUnit.SECONDS);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return ProcessingResult.error(ProcessingResult.LogStatus.WARNING, "zombie task interrupted.", e);
            }

            return ProcessingResult.success(true);
        }
    }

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

    private static class FakeTaskContext implements LxExecutionContextInt {

        @Override
        public String getWorkloadId() { return "fake-workload"; }
        @Override
        public LxCancellationTokenInt getCancellationToken() { return null; }
        @Override
        public LxCancellationTokenInt getWorkloadCancellationToken() { return null; }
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
        @Override
        public String getTaskId() { return "instant-task"; }
        @Override
        public LxExecutionProfileInt getProfile() { return null; }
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
        public LxCancellationTokenInt getTaskCancellationToken() { return null; }
    }

    private static class CountingListener implements io.github.dp3510.core.interfaces.execution.LxExecutionListenerInt {

        private final AtomicInteger taskFinishedCount;
        private final AtomicInteger workloadFinishedCount;
        private final List<TaskRunResult> taskResults;
        private volatile WorkloadRunResult workloadResult;

        private CountingListener(

        ) {
            this.taskFinishedCount = new AtomicInteger(0);
            this.workloadFinishedCount = new AtomicInteger(0);
            this.taskResults = new CopyOnWriteArrayList<>();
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
        }
    }
}
