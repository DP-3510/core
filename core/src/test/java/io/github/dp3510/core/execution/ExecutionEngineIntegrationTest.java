package io.github.dp3510.core.execution;

// java
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
// mvn
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
// core
import io.github.dp3510.core.TestSupport;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.ModuleManagerModule;
import io.github.dp3510.core.execution.models.AbandonedRunRecord;
import io.github.dp3510.core.execution.models.DataStrategyType;
import io.github.dp3510.core.execution.models.ExecutionFailurePolicy;
import io.github.dp3510.core.execution.models.ExecutionLifecycleState;
import io.github.dp3510.core.execution.models.ExecutionStrategyType;
import io.github.dp3510.core.execution.models.TaskRunOutcome;
import io.github.dp3510.core.execution.models.TaskRunResult;
import io.github.dp3510.core.execution.models.WorkloadOutcome;
import io.github.dp3510.core.execution.models.WorkloadRunResult;
import io.github.dp3510.core.execution.models.WorkloadStateSnapshot;
import io.github.dp3510.core.execution.spi.ConfigurationResolverInt;
import io.github.dp3510.core.execution.spi.CycleControllerInt;
import io.github.dp3510.core.execution.spi.ExecutionSchedulerInt;
import io.github.dp3510.core.execution.spi.WorkerPoolInt;
import io.github.dp3510.core.interfaces.configuration.LxBatchConfigurationInt;
import io.github.dp3510.core.interfaces.configuration.LxCancellationConfigurationInt;
import io.github.dp3510.core.interfaces.configuration.LxConcurrencyConfigurationInt;
import io.github.dp3510.core.interfaces.configuration.LxCycleConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxCycleProcessorInt;
import io.github.dp3510.core.interfaces.execution.LxCycleTerminationConditionInt;
import io.github.dp3510.core.interfaces.configuration.LxDataConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxDataHandleInt;
import io.github.dp3510.core.interfaces.execution.LxDataSourceInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionContextInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionCycleInt;
import io.github.dp3510.core.interfaces.execution.LxCancellationTokenInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionListenerInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionManagerInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionMetricsInt;
import io.github.dp3510.core.interfaces.progress.LxProgressControllerInt;
import io.github.dp3510.core.interfaces.progress.LxProgressSessionInt;
import io.github.dp3510.core.interfaces.configuration.LxResourceConfigurationInt;
import io.github.dp3510.core.interfaces.configuration.LxTaskConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxTaskInt;
import io.github.dp3510.core.interfaces.execution.LxTaskProcessorInt;
import io.github.dp3510.core.interfaces.configuration.LxWorkloadConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadInt;
import io.github.dp3510.core.modules.ExecutionModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.progress.TerminalProgressMode;
import io.github.dp3510.core.tools.progress.TerminalProgressState;
import io.github.dp3510.core.tools.progress.TerminalProgressStatus;
// own

import static org.junit.jupiter.api.Assertions.*;

// EXE-14 integration validation (sections/05 §5.10): in-test sample
// workloads driven through the REAL assembled engine — every test builds
// the production composition root via ModuleManager.getExecutionManager()
// (initExecutionManager wires the real worker pool, scheduler, cycle
// controller with all four data strategies, resolver, metrics registry and
// cancellation token), never a hand-assembled manager. Covered paths:
// ordered sequential run, bounded-parallel run with max-in-flight
// assertion, reload-per-task data freshness, cooperative cancel with
// INTERRUPTED progress finalization, listener aggregation, and the
// shutdown drain incl. the force-finalize straggler path (EXE-13 review).
@Tag("integration")
public class ExecutionEngineIntegrationTest {

    // VARIABLES
    private ExecutionModule originalExecutionModule;
    private LxProgressControllerInt originalProgressController;

    // CONSTRUCTORS
    public ExecutionEngineIntegrationTest(

    ) {
    }

    // OTHER
    @BeforeEach
    public void snapshotRuntimeState() {
        this.originalExecutionModule = ModuleManager.getExecutionModule();
        this.originalProgressController = ModuleManager.getTerminalProgressController();
    }

    @AfterEach
    public void restoreRuntimeState() {
        shutdownEngineQuietly();
        ModuleManager.setExecutionModule(this.originalExecutionModule);
        if (this.originalProgressController != null)
            ModuleManager.setTerminalProgressController(this.originalProgressController);
        else
            TestSupport.uninstallFixedRootModule(LxProgressControllerInt.class, ModuleManagerModule.TERMINAL_PROGRESS_CONTROLLER_KEY);
    }

    // TESTS
    // sequential default profile — declared-order execution + two run
    // listeners receive identical aggregated WorkloadRunResult snapshots
    @Test
    public void testSequentialRunPreservesOrderAndAggregatesListenerResults() {
        LxExecutionManagerInt manager = freshEngine(new ExecutionModule());

        List<String> executedOrder = new CopyOnWriteArrayList<>();
        RecordingTask taskA = new RecordingTask("seq-a", executedOrder);
        RecordingTask taskB = new RecordingTask("seq-b", executedOrder);
        RecordingTask taskC = new RecordingTask("seq-c", executedOrder);
        SampleWorkload workload = new SampleWorkload("wl-sequential", taskA, taskB, taskC);
        AggregatingListener listenerOne = new AggregatingListener();
        AggregatingListener listenerTwo = new AggregatingListener();

        assertTrue(manager.registerWorkload(workload).getSuccess());
        assertTrue(manager.addRunListener("wl-sequential", listenerOne).getSuccess());
        assertTrue(manager.addRunListener("wl-sequential", listenerTwo).getSuccess());

        ProcessingResult<String> runResult = manager.runWorkloadSync("wl-sequential");

        assertTrue(runResult.getSuccess());
        assertNotNull(runResult.getData());

        // declared order — the SEQUENTIAL_SINGLE strategy walks task runs
        // in order on a single worker submission
        assertEquals(3, executedOrder.size());
        assertEquals("seq-a", executedOrder.get(0));
        assertEquals("seq-b", executedOrder.get(1));
        assertEquals("seq-c", executedOrder.get(2));

        // listener aggregation — both listeners observe the same terminal
        // per-task events and the same aggregated workload snapshot
        assertEquals(3, listenerOne.taskFinishedCount.get());
        assertEquals(3, listenerTwo.taskFinishedCount.get());
        assertEquals(1, listenerOne.workloadFinishedCount.get());
        assertEquals(1, listenerTwo.workloadFinishedCount.get());

        for (int i = 0; i < 2; i++) {
            AggregatingListener listener = i == 0 ? listenerOne : listenerTwo;

            assertNotNull(listener.workloadResult);
            assertEquals(WorkloadOutcome.COMPLETED, listener.workloadResult.getOutcome());
            assertEquals(3, listener.workloadResult.getTotalTasks());
            assertEquals(3, listener.workloadResult.getCompletedTasks());
            assertEquals(0, listener.workloadResult.getFailedTasks());
            assertEquals(0, listener.workloadResult.getCancelledTasks());

            for (int j = 0; j < listener.taskResults.size(); j++) {
                TaskRunResult taskResult = listener.taskResults.get(j);
                assertEquals(TaskRunOutcome.COMPLETED, taskResult.getOutcome());
            }
        }

        assertTrue(manager.awaitTermination(5000L).getData());
        assertTrue(manager.fetchWorkloadStates().getData().isEmpty());
    }

    // bounded parallel — workload concurrency request resolves to
    // BATCH_DISTRIBUTION; the real pool ceiling (MAX_CONCURRENCY=2) bounds
    // in-flight task executions while still overlapping them
    @Test
    public void testBoundedParallelRunRespectsWorkerCeiling() {
        ExecutionModule executionModule = new ExecutionModule(
            true,
            2,
            8,
            4,
            -1L,
            64,
            5000L,
            ExecutionFailurePolicy.FAIL_FAST.ordinal(),

            true,
            250L,
            true,
            0L
        );

        LxExecutionManagerInt manager = freshEngine(executionModule);

        InFlightProbe probe = new InFlightProbe();
        probe.reset();

        ParallelProbeTask[] tasks = new ParallelProbeTask[4];
        LxTaskInt[] taskArray = new LxTaskInt[4];

        for (int i = 0; i < tasks.length; i++) {
            tasks[i] = new ParallelProbeTask("par-" + i, 250L, probe);
            taskArray[i] = tasks[i];
        }

        SampleWorkload workload = new SampleWorkload("wl-parallel", new ParallelWorkloadConfig(), taskArray);
        AggregatingListener listener = new AggregatingListener();

        assertTrue(manager.registerWorkload(workload).getSuccess());
        assertTrue(manager.addRunListener("wl-parallel", listener).getSuccess());

        ProcessingResult<String> runResult = manager.runWorkloadSync("wl-parallel");

        assertTrue(runResult.getSuccess());
        assertEquals(WorkloadOutcome.COMPLETED, listener.workloadResult.getOutcome());
        assertEquals(4, listener.workloadResult.getCompletedTasks());

        int maxInFlight = probe.getMaxInFlight();

        // pool ceiling = 2 workers -> at most 2 task bodies in flight, and
        // 4 x 250 ms tasks on 2 workers must actually overlap
        assertTrue(maxInFlight <= 2, "in-flight tasks must never exceed the worker ceiling [observed=" + maxInFlight + "]");
        assertTrue(maxInFlight >= 2, "parallel run must overlap at least 2 tasks [observed=" + maxInFlight + "]");

        assertTrue(manager.awaitTermination(5000L).getData());
        assertTrue(manager.fetchWorkloadStates().getData().isEmpty());
    }

    // reload-per-task — RELOAD_PER_TASK data strategy reloads the source
    // before EVERY task run; two cycle tasks must observe two distinct
    // payloads proving per-task freshness through the real cycle controller
    @Test
    public void testReloadPerTaskGivesEachTaskFreshData() {
        LxExecutionManagerInt manager = freshEngine(new ExecutionModule());

        CountingDataSource dataSource = new CountingDataSource();
        ReloadObservingCycleTask taskA = new ReloadObservingCycleTask("reload-a", dataSource);
        ReloadObservingCycleTask taskB = new ReloadObservingCycleTask("reload-b", dataSource);
        SampleWorkload workload = new SampleWorkload("wl-reload", taskA, taskB);
        AggregatingListener listener = new AggregatingListener();

        assertTrue(manager.registerWorkload(workload).getSuccess());
        assertTrue(manager.addRunListener("wl-reload", listener).getSuccess());

        ProcessingResult<String> runResult = manager.runWorkloadSync("wl-reload");

        assertTrue(runResult.getSuccess());
        assertEquals(WorkloadOutcome.COMPLETED, listener.workloadResult.getOutcome());
        assertEquals(2, listener.workloadResult.getCompletedTasks());

        // freshness — the source was reloaded once per task run and each
        // task observed a different payload instance/value
        assertEquals(2, dataSource.getReloadCount());
        assertEquals(1, taskA.getObservedPayloadIds().size());
        assertEquals(1, taskB.getObservedPayloadIds().size());

        long payloadA = taskA.getObservedPayloadIds().get(0);
        long payloadB = taskB.getObservedPayloadIds().get(0);

        assertNotEquals(payloadA, payloadB, "RELOAD_PER_TASK must hand each task a fresh payload.");

        assertTrue(manager.awaitTermination(5000L).getData());
    }

    // cooperative cancel — requestWorkloadCancellation flips the run to
    // STOP_REQUESTED/STOPPING (observable via fetchWorkloadStates), the
    // task observes the token checkpoint, and every progress session
    // finalizes INTERRUPTED while the workload outcome is CANCELLED
    // (terminal lifecycle STOPPED per the §5.5 mapping)
    @Test
    public void testCooperativeCancelStopsRunWithInterruptedProgress() throws Exception {
        FakeProgressController progressController = new FakeProgressController();
        ModuleManager.setTerminalProgressController(progressController);

        LxExecutionManagerInt manager = freshEngine(new ExecutionModule());

        CooperativeTask cancellable = new CooperativeTask("cancel-task", 10000L, 100L);
        SampleWorkload workload = new SampleWorkload("wl-cancel", cancellable);
        AggregatingListener listener = new AggregatingListener();

        assertTrue(manager.registerWorkload(workload).getSuccess());
        assertTrue(manager.addRunListener("wl-cancel", listener).getSuccess());

        ProcessingResult<String> runResult = manager.runWorkload("wl-cancel");
        assertTrue(runResult.getSuccess());
        String runId = runResult.getData();

        assertTrue(cancellable.getStartedLatch().await(10L, TimeUnit.SECONDS), "task never started");

        // live state tracking — the run is RUNNING before the cancel
        ProcessingResult<List<WorkloadStateSnapshot>> runningStates = manager.fetchWorkloadStates();
        assertTrue(runningStates.getSuccess());
        assertEquals(1, runningStates.getData().size());
        assertEquals(ExecutionLifecycleState.RUNNING, runningStates.getData().get(0).getState());

        assertTrue(manager.requestWorkloadCancellation(runId, "integration-cancel").getSuccess());

        // the synchronous STOP_REQUESTED transition inside
        // requestWorkloadCancellation is observable while the task's
        // 100 ms checkpoint poll has not yet noticed the token
        ProcessingResult<List<WorkloadStateSnapshot>> stoppingStates = manager.fetchWorkloadStates();
        assertTrue(stoppingStates.getSuccess());
        assertEquals(1, stoppingStates.getData().size());

        ExecutionLifecycleState observedState = stoppingStates.getData().get(0).getState();
        assertTrue(
            observedState == ExecutionLifecycleState.STOP_REQUESTED
                || observedState == ExecutionLifecycleState.STOPPING
                || observedState == ExecutionLifecycleState.STOPPED,
            "cancel must drive the lifecycle into a stop state, observed [" + observedState + "]."
        );

        assertTrue(manager.awaitTermination(15000L).getData());

        assertEquals(1, listener.workloadFinishedCount.get());
        assertEquals(WorkloadOutcome.CANCELLED, listener.workloadResult.getOutcome());
        assertEquals(1, listener.workloadResult.getCancelledTasks());

        assertEquals(1, listener.taskResults.size());
        assertEquals(TaskRunOutcome.CANCELLED, listener.taskResults.get(0).getOutcome());

        // INTERRUPTED progress — workload bar + task bar both finalize as
        // interrupted, never as plain complete/failed
        List<FakeProgressSession> sessions = progressController.getSessions();
        assertTrue(sessions.size() >= 2, "expected workload + task progress sessions, found [" + sessions.size() + "]");

        for (int i = 0; i < sessions.size(); i++) {
            FakeProgressSession session = sessions.get(i);
            assertEquals("completeInterrupted", session.getFinalMethod(), "session [" + session.getName() + "] must finalize interrupted.");
            assertEquals(TerminalProgressStatus.INTERRUPTED, session.getState().getStatus());
        }

        assertTrue(manager.fetchWorkloadStates().getData().isEmpty());
    }

    // progress opt-out (LxWorkloadInt.isProgressReportingEnabled) — a
    // workload that reports false (the perpetual-maintenance pattern,
    // e.g. gpu-sdk GpuMemoryDrainWorkload) opens NEITHER the workload
    // bar NOR per-task bars; a default workload still opens both
    @Test
    public void testProgressOptOutSuppressesWorkloadAndTaskSessions() {
        FakeProgressController progressController = new FakeProgressController();
        ModuleManager.setTerminalProgressController(progressController);

        LxExecutionManagerInt manager = freshEngine(new ExecutionModule());

        QuietWorkload quietWorkload = new QuietWorkload("wl-quiet",
            new RecordingTask("quiet-a", new CopyOnWriteArrayList<>()),
            new RecordingTask("quiet-b", new CopyOnWriteArrayList<>()));
        assertTrue(manager.registerWorkload(quietWorkload).getSuccess());

        ProcessingResult<String> quietResult = manager.runWorkloadSync("wl-quiet");
        assertTrue(quietResult.getSuccess());

        assertTrue(progressController.getSessions().isEmpty(),
            "isProgressReportingEnabled=false must open no workload/task progress sessions, found ["
                + progressController.getSessions().size() + "].");

        // control — a default (true) workload on the same engine still
        // opens one workload bar plus one bar per task
        SampleWorkload loudWorkload = new SampleWorkload("wl-loud",
            new RecordingTask("loud-a", new CopyOnWriteArrayList<>()),
            new RecordingTask("loud-b", new CopyOnWriteArrayList<>()));
        assertTrue(manager.registerWorkload(loudWorkload).getSuccess());

        ProcessingResult<String> loudResult = manager.runWorkloadSync("wl-loud");
        assertTrue(loudResult.getSuccess());

        List<FakeProgressSession> sessions = progressController.getSessions();
        assertEquals(3, sessions.size(),
            "the default workload must open 1 workload + 2 task progress sessions, found [" + sessions.size() + "].");

        boolean sawWorkloadBar = false;
        int taskBars = 0;

        for (int i = 0; i < sessions.size(); i++) {
            FakeProgressSession session = sessions.get(i);

            if (session.getName().startsWith("workload-"))
                sawWorkloadBar = true;
            else if (session.getName().startsWith("task-"))
                taskBars++;
        }

        assertTrue(sawWorkloadBar, "the workload progress bar must be present for the default workload.");
        assertEquals(2, taskBars, "each task must open its own nested progress bar.");

        assertTrue(manager.fetchWorkloadStates().getData().isEmpty());
    }

    // shutdown drain with straggler — a task that ignores BOTH the
    // cooperative token and the interrupt escalation survives the drain
    // budget; requestGlobalShutdown must still return inside the bounded
    // budget, force-finalize the run exactly once and emit exactly one
    // FAILED onWorkloadFinished (D3/ki-09 — the EXE-11 finding-2
    // suppression rationale is stale now that the finished-notification
    // CAS plus the per-task terminal claims make firing exactly-once),
    // finalize the orphaned task progress as interrupted, and a late
    // straggler completion must not emit a second workload notification
    @Test
    public void testShutdownDrainWithStragglerForceFinalizes() throws Exception {
        FakeProgressController progressController = new FakeProgressController();
        ModuleManager.setTerminalProgressController(progressController);

        ExecutionModule executionModule = new ExecutionModule(
            true,
            2,
            8,
            4,
            -1L,
            64,
            5000L,
            ExecutionFailurePolicy.FAIL_FAST.ordinal(),

            true,
            250L,
            true,
            0L
        );

        LxExecutionManagerInt manager = freshEngine(executionModule);

        StragglerTask straggler = new StragglerTask("straggler-task", 2500L);
        SampleWorkload workload = new SampleWorkload("wl-straggler", straggler);
        AggregatingListener listener = new AggregatingListener();

        assertTrue(manager.registerWorkload(workload).getSuccess());
        assertTrue(manager.addRunListener("wl-straggler", listener).getSuccess());

        ProcessingResult<String> runResult = manager.runWorkload("wl-straggler");
        assertTrue(runResult.getSuccess());

        assertTrue(straggler.getStartedLatch().await(10L, TimeUnit.SECONDS), "straggler task never started");

        long shutdownStartNanos = System.nanoTime();
        ProcessingResult<Boolean> shutdownResult = manager.requestGlobalShutdown(400L);
        long shutdownElapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - shutdownStartNanos);

        // bounded: cooperative drain (400) + interrupt grace (<=400) +
        // pool shutdown (400) + force-finalize — nowhere near the
        // straggler's 2500 ms runtime and far below any hang
        assertTrue(shutdownResult.getSuccess());
        assertTrue(shutdownElapsedMillis < 5000L, "shutdown drain must stay bounded, took [" + shutdownElapsedMillis + "] ms.");

        assertTrue(manager.awaitTermination(5000L).getData());

        // b-05 — force-finalize drops the run from activeRuns but the
        // bounded abandoned registry keeps it observable: the snapshot
        // list merges exactly one ABANDONED entry (declared terminal,
        // worker possibly still live — NOT a claim of physical
        // termination) and fetchAbandonedRuns exposes the audit record
        List<WorkloadStateSnapshot> abandonedStates = manager.fetchWorkloadStates().getData();
        assertEquals(1, abandonedStates.size());
        assertEquals(runResult.getData(), abandonedStates.get(0).getRunId());
        assertEquals(ExecutionLifecycleState.ABANDONED, abandonedStates.get(0).getState());
        assertTrue(abandonedStates.get(0).isTerminal());
        assertEquals("shutdown-drain-exceeded", abandonedStates.get(0).getReason());

        ProcessingResult<List<AbandonedRunRecord>> abandonedRunsResult = manager.fetchAbandonedRuns();
        assertTrue(abandonedRunsResult.getSuccess());
        assertEquals(1, abandonedRunsResult.getData().size());

        AbandonedRunRecord abandonedRecord = abandonedRunsResult.getData().get(0);
        assertEquals(runResult.getData(), abandonedRecord.getWorkloadRunId());
        assertEquals("shutdown-drain-exceeded", abandonedRecord.getAbandonReason());
        assertEquals(1, abandonedRecord.getDeclaredOpenTaskSlots(), "the live straggler slot must be declared open");

        // force-finalize contract (D3/ki-09 + b-04): the consumer listener
        // IS notified exactly once with the synthesized ABANDONED result —
        // declared terminal, worker possibly still live — and the run
        // slot is already released
        assertEquals(1, listener.workloadFinishedCount.get(), "force-finalize must emit exactly one onWorkloadFinished");
        assertNotNull(listener.workloadResult);
        assertEquals(WorkloadOutcome.ABANDONED, listener.workloadResult.getOutcome());
        assertEquals("shutdown-drain-exceeded", listener.workloadResult.getErrorMessage());

        // progress audit — workload bar finalized INTERRUPTED (ABANDONED
        // is not FAILED), the orphaned straggler task bar finalized
        // INTERRUPTED
        List<FakeProgressSession> sessions = progressController.getSessions();
        assertTrue(sessions.size() >= 2, "expected workload + task progress sessions, found [" + sessions.size() + "]");

        boolean sawInterruptedWorkloadBar = false;
        boolean sawInterruptedTaskBar = false;

        for (int i = 0; i < sessions.size(); i++) {
            FakeProgressSession session = sessions.get(i);

            if (session.getName().startsWith("workload-") && "completeInterrupted".equals(session.getFinalMethod()))
                sawInterruptedWorkloadBar = true;

            if (session.getName().startsWith("task-") && "completeInterrupted".equals(session.getFinalMethod()))
                sawInterruptedTaskBar = true;
        }

        assertTrue(sawInterruptedWorkloadBar, "workload progress must finalize interrupted on drain-exceeded (ABANDONED is not FAILED).");
        assertTrue(sawInterruptedTaskBar, "straggler task progress must finalize interrupted.");

        // let the straggler actually finish — its late completion must not
        // resurrect the run or emit a second onWorkloadFinished
        assertTrue(straggler.getFinishedLatch().await(6L, TimeUnit.SECONDS), "straggler task never finished");

        // b-05 — the zombie's late outcome lands on the abandoned record
        // as append-only audit (the worker thread records it after
        // processTask returns, so poll briefly); it must NEVER re-fire
        // onTaskRunFinished/onWorkloadFinished
        long auditDeadlineMillis = System.currentTimeMillis() + 5000L;
        while (abandonedRecord.getLateArrivalCount() < 1 && System.currentTimeMillis() < auditDeadlineMillis)
            Thread.sleep(25L);

        assertEquals(1, abandonedRecord.getLateArrivalCount(), "the straggler's late completion must be audited exactly once");
        assertTrue(abandonedRecord.isWorkerObservedComplete(), "declaredOpenTaskSlots=1 and one late arrival must complete the worker observation");
        assertEquals(1, abandonedRecord.getLateOutcomes().size());
        // the zombie worker's honest late observation is CANCELLED, not
        // COMPLETED: requestGlobalShutdown cancelled the run token within
        // the first drain window, so TaskRunExecutionSupport maps the
        // straggler's successful processTask return to CANCELLED
        // (isCancelled(token) after finish). The first-wins recorded
        // outcome stays ABANDONED — declared terminal, worker live
        assertEquals(TaskRunOutcome.CANCELLED, abandonedRecord.getLateOutcomes().get(0).getObservedOutcome());
        assertEquals(TaskRunOutcome.ABANDONED, abandonedRecord.getLateOutcomes().get(0).getRecordedOutcome());

        Thread.sleep(250L);

        assertEquals(1, listener.workloadFinishedCount.get(), "late straggler completion must not emit a duplicate workload notification.");

        // the ABANDONED snapshot stays observable until registry eviction —
        // the run is declared terminal, not erased
        List<WorkloadStateSnapshot> finalStates = manager.fetchWorkloadStates().getData();
        assertEquals(1, finalStates.size());
        assertEquals(ExecutionLifecycleState.ABANDONED, finalStates.get(0).getState());
    }

    // HELPERS — private
    // tears the engine down (pool first so worker threads stop, then every
    // ModuleManager slot the composition root populates) and rebuilds it
    // through the production lazy-init path with the given ExecutionModule
    private LxExecutionManagerInt freshEngine(
        ExecutionModule executionModule
    ) {
        shutdownEngineQuietly();
        ModuleManager.setExecutionModule(executionModule);

        LxExecutionManagerInt manager = ModuleManager.getExecutionManager();

        assertNotNull(manager, "ModuleManager.getExecutionManager() must assemble the real engine.");
        assertTrue(ModuleManager.existModule(ExecutionManagerModule.class), "the concrete manager must be registered.");
        assertTrue(ModuleManager.existModule(WorkerPoolInt.class), "the real worker pool must be registered.");
        assertTrue(ModuleManager.existModule(ExecutionSchedulerInt.class), "the real scheduler must be registered.");
        assertTrue(ModuleManager.existModule(CycleControllerInt.class), "the real cycle controller must be registered.");
        assertTrue(ModuleManager.existModule(ConfigurationResolverInt.class), "the real resolver must be registered.");

        return manager;
    }

    private void shutdownEngineQuietly() {
        WorkerPoolInt workerPool = ModuleManager.getModule(WorkerPoolInt.class);

        if (workerPool != null)
            workerPool.shutdown(1500L);

        ModuleManager.removeModule(LxExecutionManagerInt.class);
        ModuleManager.removeModule(ExecutionManagerModule.class);
        ModuleManager.removeModule(WorkerPoolInt.class);
        ModuleManager.removeModule(ExecutionWorkerPoolModule.class);
        ModuleManager.removeModule(ExecutionSchedulerInt.class);
        ModuleManager.removeModule(ExecutionSchedulerModule.class);
        ModuleManager.removeModule(CycleControllerInt.class);
        ModuleManager.removeModule(CycleControllerModule.class);
        ModuleManager.removeModule(ConfigurationResolverInt.class);
        ModuleManager.removeModule(ExecutionProfileResolverModule.class);
        ModuleManager.removeModule(LxExecutionMetricsInt.class);
        ModuleManager.removeModule(ExecutionMetricsRegistryModule.class);
        ModuleManager.removeModule(LxCancellationTokenInt.class);
        ModuleManager.removeModule(ExecutionCancellationTokenModule.class);
    }

    // FAKE WORKLOAD / TASKS / CONFIGS / SOURCE / LISTENER / PROGRESS
    private static class SampleWorkload implements LxWorkloadInt {

        private final String workloadId;
        private final LxWorkloadConfigurationInt configuration;
        private final List<LxTaskInt> tasks;

        public SampleWorkload(
            String workloadId,
            LxTaskInt... tasks
        ) {
            this(workloadId, null, tasks);
        }

        public SampleWorkload(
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
        public String getWorkloadName() { return "Sample Workload " + this.workloadId; }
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

    // perpetual-maintenance workload — pins the LxWorkloadInt
    // isProgressReportingEnabled opt-out to false (same contract
    // gpu-sdk's GpuMemoryDrainWorkload relies on)
    private static class QuietWorkload extends SampleWorkload {

        public QuietWorkload(
            String workloadId,
            LxTaskInt... tasks
        ) {
            super(workloadId, tasks);
        }

        @Override
        public boolean isProgressReportingEnabled() { return false; }
    }

    // processTask task that records its execution order into the shared
    // probe list — proves the SEQUENTIAL_SINGLE dispatch order end-to-end
    private static class RecordingTask implements LxTaskInt, LxTaskProcessorInt {

        private final String taskId;
        private final List<String> executedOrder;

        public RecordingTask(
            String taskId,
            List<String> executedOrder
        ) {
            this.taskId = taskId;
            this.executedOrder = executedOrder;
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
            this.executedOrder.add(this.taskId);
            return ProcessingResult.success(true);
        }
    }

    // parallel probe — counts in-flight executions through a shared probe
    // object so the max-in-flight assertion is engine-level, not per-task
    private static class ParallelProbeTask implements LxTaskInt, LxTaskProcessorInt {

        private final String taskId;
        private final long sleepMillis;
        private final InFlightProbe probe;

        public ParallelProbeTask(
            String taskId,
            long sleepMillis,
            InFlightProbe probe
        ) {
            this.taskId = taskId;
            this.sleepMillis = sleepMillis;
            this.probe = probe;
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
            this.probe.enter();

            try {
                long deadline = System.currentTimeMillis() + this.sleepMillis;

                while (System.currentTimeMillis() < deadline) {
                    try {
                        Thread.sleep(25L);
                    }
                    catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return ProcessingResult.error(LogStatus.WARNING, "interrupted during probe sleep.");
                    }
                }
            }
            finally {
                this.probe.exit();
            }

            return ProcessingResult.success(true);
        }
    }

    private static class InFlightProbe {

        private final AtomicInteger inFlight;
        private final AtomicInteger maxInFlight;

        public InFlightProbe() {
            this.inFlight = new AtomicInteger(0);
            this.maxInFlight = new AtomicInteger(0);
        }

        public void enter() {
            int now = this.inFlight.incrementAndGet();
            int observed;

            do {
                observed = this.maxInFlight.get();
            }
            while (now > observed && !this.maxInFlight.compareAndSet(observed, now));
        }

        public void exit() {
            this.inFlight.decrementAndGet();
        }

        public int getMaxInFlight() { return this.maxInFlight.get(); }
        public void reset() { this.inFlight.set(0); this.maxInFlight.set(0); }
    }

    // cooperative cancellable task — sleeps in slices and observes the
    // task cancellation token checkpoint, like a well-behaved consumer
    private static class CooperativeTask implements LxTaskInt, LxTaskProcessorInt {

        private final String taskId;
        private final long sleepMillis;
        private final long checkpointIntervalMillis;
        private final CountDownLatch startedLatch;

        public CooperativeTask(
            String taskId,
            long sleepMillis,
            long checkpointIntervalMillis
        ) {
            this.taskId = taskId;
            this.sleepMillis = sleepMillis;
            this.checkpointIntervalMillis = checkpointIntervalMillis;
            this.startedLatch = new CountDownLatch(1);
        }

        public CountDownLatch getStartedLatch() { return this.startedLatch; }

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
            this.startedLatch.countDown();

            long deadline = System.currentTimeMillis() + this.sleepMillis;
            long nextCheckpoint = System.currentTimeMillis() + this.checkpointIntervalMillis;

            while (System.currentTimeMillis() < deadline) {
                if (System.currentTimeMillis() >= nextCheckpoint) {
                    if (context.getTaskCancellationToken() != null
                        && !context.getTaskCancellationToken().checkpoint("cooperative-task-sleep"))
                        return ProcessingResult.error(LogStatus.WARNING, "cancelled during sleep.");

                    nextCheckpoint = System.currentTimeMillis() + this.checkpointIntervalMillis;
                }

                try {
                    Thread.sleep(10L);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return ProcessingResult.error(LogStatus.WARNING, "interrupted during sleep.");
                }
            }

            return ProcessingResult.success(true);
        }
    }

    // true straggler — ignores the cancellation token entirely and swallows
    // interrupts, so only the bounded drain + force-finalize path can end it
    private static class StragglerTask implements LxTaskInt, LxTaskProcessorInt {

        private final String taskId;
        private final long runMillis;
        private final CountDownLatch startedLatch;
        private final CountDownLatch finishedLatch;

        public StragglerTask(
            String taskId,
            long runMillis
        ) {
            this.taskId = taskId;
            this.runMillis = runMillis;
            this.startedLatch = new CountDownLatch(1);
            this.finishedLatch = new CountDownLatch(1);
        }

        public CountDownLatch getStartedLatch() { return this.startedLatch; }
        public CountDownLatch getFinishedLatch() { return this.finishedLatch; }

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
            this.startedLatch.countDown();

            long deadline = System.currentTimeMillis() + this.runMillis;

            while (System.currentTimeMillis() < deadline) {
                try {
                    Thread.sleep(50L);
                }
                catch (InterruptedException e) {
                    // swallowed on purpose — the escalation interrupt must
                    // not end this task; only the deadline does
                }
            }

            this.finishedLatch.countDown();
            return ProcessingResult.success(true);
        }
    }

    // cycle task that reads the strategy-produced data handle and records
    // the payload id it observed — proves RELOAD_PER_TASK freshness
    private static class ReloadObservingCycleTask implements LxTaskInt, LxCycleProcessorInt {

        private final String taskId;
        private final LxTaskConfigurationInt configuration;
        private final List<Long> observedPayloadIds;

        public ReloadObservingCycleTask(
            String taskId,
            LxDataSourceInt dataSource
        ) {
            this.taskId = taskId;
            this.configuration = new ReloadTaskConfig(dataSource);
            this.observedPayloadIds = new CopyOnWriteArrayList<>();
        }

        public List<Long> getObservedPayloadIds() { return this.observedPayloadIds; }

        @Override
        public String getTaskId() { return this.taskId; }
        @Override
        public LxTaskConfigurationInt getConfiguration() { return this.configuration; }
        @Override
        public ProcessingResult<Boolean> validate() {
            return ProcessingResult.success(true);
        }
        @Override
        public ProcessingResult<Boolean> processCycle(
            LxExecutionCycleInt cycle,
            LxExecutionContextInt context
        ) {
            LxDataHandleInt dataHandle = cycle.getData();

            if (dataHandle == null)
                return ProcessingResult.error(LogStatus.ERROR, "cycle data handle is null.");

            ProcessingResult<Object> partitionResult = dataHandle.fetchPartition(0);

            if (!partitionResult.getSuccess() || !(partitionResult.getData() instanceof DataPayload))
                return ProcessingResult.error(LogStatus.ERROR, "cycle data payload is missing.");

            this.observedPayloadIds.add(((DataPayload) partitionResult.getData()).getPayloadId());
            return ProcessingResult.success(true);
        }
    }

    private static class DataPayload {

        private final long payloadId;

        public DataPayload(
            long payloadId
        ) {
            this.payloadId = payloadId;
        }

        public long getPayloadId() { return this.payloadId; }
    }

    private static class CountingDataSource implements LxDataSourceInt {

        private final AtomicLong reloadCount;

        public CountingDataSource() {
            this.reloadCount = new AtomicLong(0L);
        }

        public long getReloadCount() { return this.reloadCount.get(); }

        @Override
        public String getSourceId() { return "counting-source"; }
        @Override
        public ProcessingResult<Object> load() {
            return ProcessingResult.success(new DataPayload(this.reloadCount.incrementAndGet()));
        }
        @Override
        public ProcessingResult<Object> copyData(
            Object source
        ) {
            return ProcessingResult.success(source);
        }
        @Override
        public ProcessingResult<Object> reload() {
            return ProcessingResult.success(new DataPayload(this.reloadCount.incrementAndGet()));
        }
        @Override
        public ProcessingResult<Boolean> validateSource(
            Object data
        ) {
            return ProcessingResult.success(data instanceof DataPayload);
        }
    }

    // workload-level parallelism wish — maxParallelTasks=4 resolves to
    // BATCH_DISTRIBUTION under the §4.6 selection rule
    private static class ParallelWorkloadConfig implements LxWorkloadConfigurationInt {

        @Override
        public LxBatchConfigurationInt getBatch() { return null; }
        @Override
        public LxConcurrencyConfigurationInt getConcurrency() { return new SampleConcurrencyConfig(4); }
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

    private static class SampleConcurrencyConfig implements LxConcurrencyConfigurationInt {

        private final int maxParallelTasks;

        public SampleConcurrencyConfig(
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

    private static class ReloadTaskConfig implements LxTaskConfigurationInt {

        private final LxDataConfigurationInt data;
        private final LxCycleConfigurationInt cycle;

        public ReloadTaskConfig(
            LxDataSourceInt dataSource
        ) {
            this.data = new ReloadDataConfig(dataSource);
            this.cycle = new SampleCycleConfig(1L);
        }

        @Override
        public ExecutionStrategyType getRequestedExecutionStrategy() { return null; }
        @Override
        public LxBatchConfigurationInt getBatch() { return null; }
        @Override
        public LxConcurrencyConfigurationInt getConcurrency() { return null; }
        @Override
        public LxDataConfigurationInt getData() { return this.data; }
        @Override
        public LxCycleConfigurationInt getCycle() { return this.cycle; }
        @Override
        public LxResourceConfigurationInt getResource() { return null; }
        @Override
        public LxCancellationConfigurationInt getCancellation() { return null; }
        @Override
        public ProcessingResult<Boolean> validate() {
            return ProcessingResult.success(true);
        }
    }

    private static class ReloadDataConfig implements LxDataConfigurationInt {

        private final LxDataSourceInt source;

        public ReloadDataConfig(
            LxDataSourceInt source
        ) {
            this.source = source;
        }

        @Override
        public DataStrategyType getDataStrategy() { return DataStrategyType.RELOAD_PER_TASK; }
        @Override
        public String getSourceId() { return "counting-source"; }
        @Override
        public LxDataSourceInt getSource() { return this.source; }
        @Override
        public boolean isReloadPerTask() { return true; }
        @Override
        public boolean isReloadPerCycle() { return false; }
        @Override
        public boolean isDataReusedAcrossTasks() { return false; }
        @Override
        public ProcessingResult<Boolean> validate() {
            return ProcessingResult.success(true);
        }
    }

    private static class SampleCycleConfig implements LxCycleConfigurationInt {

        private final long maxCycles;

        public SampleCycleConfig(
            long maxCycles
        ) {
            this.maxCycles = maxCycles;
        }

        @Override
        public long getMaxCycles() { return this.maxCycles; }
        @Override
        public long getCycleIntervalMillis() { return 0L; }
        @Override
        public long getMaxDurationMillis() { return 0L; }
        @Override
        public LxCycleTerminationConditionInt getTerminationCondition() { return null; }
        @Override
        public ProcessingResult<Boolean> validate() {
            return ProcessingResult.success(true);
        }
    }

    private static class AggregatingListener implements LxExecutionListenerInt {

        private final AtomicInteger taskFinishedCount;
        private final AtomicInteger workloadFinishedCount;
        private final List<TaskRunResult> taskResults;
        private volatile WorkloadRunResult workloadResult;

        public AggregatingListener() {
            this.taskFinishedCount = new AtomicInteger(0);
            this.workloadFinishedCount = new AtomicInteger(0);
            this.taskResults = new CopyOnWriteArrayList<>();
        }

        @Override
        public void onTaskRunFinished(
            TaskRunResult result
        ) {
            this.taskFinishedCount.incrementAndGet();

            if (result != null)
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

    // records every session the engine opens and which terminal
    // finalization method was invoked — the INTERRUPTED-progress oracle
    private static class FakeProgressController implements LxProgressControllerInt {

        private final List<FakeProgressSession> sessions;

        public FakeProgressController() {
            this.sessions = new CopyOnWriteArrayList<>();
        }

        public List<FakeProgressSession> getSessions() { return this.sessions; }

        @Override
        public ProcessingResult<LxProgressSessionInt> startProgress(
            String progressName
        ) {
            return startSession(progressName, null, null);
        }

        @Override
        public ProcessingResult<LxProgressSessionInt> startProgress(
            String progressName,
            String progressDescription
        ) {
            return startSession(progressName, progressDescription, null);
        }

        @Override
        public ProcessingResult<LxProgressSessionInt> startStepProgress(
            String progressName,
            long totalSteps
        ) {
            return startSession(progressName, null, null);
        }

        @Override
        public ProcessingResult<LxProgressSessionInt> startStepProgress(
            String progressName,
            long totalSteps,
            String progressDescription
        ) {
            return startSession(progressName, progressDescription, null);
        }

        @Override
        public ProcessingResult<LxProgressSessionInt> startProgress(
            String progressName,
            String progressDescription,
            LxProgressSessionInt parentProgress
        ) {
            return startSession(progressName, progressDescription, parentProgress);
        }

        @Override
        public ProcessingResult<LxProgressSessionInt> startStepProgress(
            String progressName,
            long totalSteps,
            String progressDescription,
            LxProgressSessionInt parentProgress
        ) {
            return startSession(progressName, progressDescription, parentProgress);
        }

        @Override
        public boolean hasActiveProgress() { return false; }

        @Override
        public TerminalProgressState fetchActiveState() { return null; }

        @Override
        public List<TerminalProgressState> fetchActiveStates() {
            return new ArrayList<>();
        }

        private ProcessingResult<LxProgressSessionInt> startSession(
            String progressName,
            String progressDescription,
            LxProgressSessionInt parentProgress
        ) {
            FakeProgressSession session = new FakeProgressSession(progressName, progressDescription);
            this.sessions.add(session);
            return ProcessingResult.success(session);
        }
    }

    private static class FakeProgressSession implements LxProgressSessionInt {

        private final String name;
        private final String description;
        private volatile String finalMethod;
        private volatile TerminalProgressState state;

        public FakeProgressSession(
            String name,
            String description
        ) {
            this.name = name;
            this.description = description;
            this.state = buildState(TerminalProgressStatus.RUNNING, false);
        }

        public String getName() { return this.name; }
        public String getFinalMethod() { return this.finalMethod; }
        public TerminalProgressState getState() { return this.state; }

        @Override
        public ProcessingResult<TerminalProgressState> updatePercent(
            int percent
        ) {
            return ProcessingResult.success(this.state);
        }

        @Override
        public ProcessingResult<TerminalProgressState> updateSteps(
            long completedSteps
        ) {
            return ProcessingResult.success(this.state);
        }

        @Override
        public ProcessingResult<TerminalProgressState> advanceStep() {
            return ProcessingResult.success(this.state);
        }

        @Override
        public ProcessingResult<TerminalProgressState> advanceSteps(
            long steps
        ) {
            return ProcessingResult.success(this.state);
        }

        @Override
        public ProcessingResult<TerminalProgressState> advanceSkippedSteps(
            long steps
        ) {
            return ProcessingResult.success(this.state);
        }

        @Override
        public ProcessingResult<TerminalProgressState> markInterrupted() {
            return ProcessingResult.success(this.state);
        }

        @Override
        public ProcessingResult<TerminalProgressState> complete() {
            return finalize("complete", TerminalProgressStatus.COMPLETED, false);
        }

        @Override
        public ProcessingResult<TerminalProgressState> completeInterrupted() {
            return finalize("completeInterrupted", TerminalProgressStatus.INTERRUPTED, true);
        }

        @Override
        public ProcessingResult<TerminalProgressState> completeFailed() {
            return finalize("completeFailed", TerminalProgressStatus.FAILED, false);
        }

        @Override
        public TerminalProgressState fetchState() { return this.state; }

        private ProcessingResult<TerminalProgressState> finalize(
            String method,
            TerminalProgressStatus status,
            boolean interrupted
        ) {
            this.finalMethod = method;
            this.state = buildState(status, interrupted);
            return ProcessingResult.success(this.state);
        }

        private TerminalProgressState buildState(
            TerminalProgressStatus status,
            boolean interrupted
        ) {
            return new TerminalProgressState(
                this.name,
                this.name,
                TerminalProgressMode.STEPS,
                0,
                0L,
                0L,
                1L,
                status,
                interrupted,
                0L,
                System.nanoTime(),
                this.description,
                0.0,
                0L,
                System.nanoTime()
            );
        }
    }
}
