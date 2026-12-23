package io.github.dp3510.core.execution;

// java
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// core
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.execution.models.DataStrategyType;
import io.github.dp3510.core.execution.models.ExecutionFailurePolicy;
import io.github.dp3510.core.execution.models.ExecutionLifecycleState;
import io.github.dp3510.core.execution.models.ExecutionStrategyType;
import io.github.dp3510.core.execution.models.TaskRunOutcome;
import io.github.dp3510.core.execution.models.TaskRunState;
import io.github.dp3510.core.execution.models.WorkloadOutcome;
import io.github.dp3510.core.execution.models.WorkloadRun;
import io.github.dp3510.core.execution.models.WorkloadRunResult;
import io.github.dp3510.core.execution.models.WorkloadStateSnapshot;
import io.github.dp3510.core.execution.spi.CycleControllerInt;
import io.github.dp3510.core.execution.spi.ConfigurationResolverInt;
import io.github.dp3510.core.execution.spi.ExecutionSchedulerInt;
import io.github.dp3510.core.execution.spi.ExecutionStrategyInt;
import io.github.dp3510.core.execution.spi.TaskSchedulerInt;
import io.github.dp3510.core.execution.spi.WorkerPoolInt;
import io.github.dp3510.core.interfaces.configuration.LxBatchConfigurationInt;
import io.github.dp3510.core.interfaces.configuration.LxCancellationConfigurationInt;
import io.github.dp3510.core.interfaces.configuration.LxConcurrencyConfigurationInt;
import io.github.dp3510.core.interfaces.configuration.LxCycleConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxCycleProcessorInt;
import io.github.dp3510.core.interfaces.execution.LxCycleTerminationConditionInt;
import io.github.dp3510.core.interfaces.configuration.LxDataConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxDataSourceInt;
import io.github.dp3510.core.interfaces.execution.LxDataStrategyInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionContextInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionCycleInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionListenerInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionManagerInt;
import io.github.dp3510.core.interfaces.performance.LxPerformanceMonitorInt;
import io.github.dp3510.core.interfaces.configuration.LxResourceConfigurationInt;
import io.github.dp3510.core.interfaces.configuration.LxTaskConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxTaskInt;
import io.github.dp3510.core.interfaces.execution.LxTaskProcessorInt;
import io.github.dp3510.core.interfaces.configuration.LxWorkloadConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadContextInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadInt;
import io.github.dp3510.core.lifecycle.CoreLifecycleStatus;
import io.github.dp3510.core.lifecycle.ShutdownControllerModule;
import io.github.dp3510.core.lifecycle.ShutdownHandler;
import io.github.dp3510.core.modules.ExecutionModule;
import io.github.dp3510.core.tools.debugging.FileLoggingControllerModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.execution.models.TaskRunResult;
// own

import static org.junit.jupiter.api.Assertions.*;

public class ExecutionManagerModuleTest {

    // HELPERS
    // every pool created by the factory helpers is tracked here so
    // @AfterEach can drain it — leaked execution-worker-* threads would
    // trip ExecutionModuleWiringTest's global thread-name scan
    private static final List<WorkerPoolInt> CREATED_POOLS = new CopyOnWriteArrayList<>();

    // the shutdown test drives the real ShutdownControllerModule sequence,
    // which writes SHUTTING_DOWN/TERMINATED into the shared lifecycle
    // status — capture and restore it so later classes see the state
    // they found (audit F45 transition validation makes dirty lifecycle
    // state observable)
    private final CoreLifecycleStatus originalLifecycleStatus = ModuleManager.getCoreLifecycleStatus();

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

    private static ExecutionModule newAbandonExecutionModule(
        int failurePolicyOrdinal,
        long abandonTimeoutMillis
    ) {
        return new ExecutionModule(
            true,
            4,
            8,
            4,
            -1L,
            64,
            5000L,
            failurePolicyOrdinal,
            true,
            abandonTimeoutMillis,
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

    private static ExecutionManagerModule newManager(
        ExecutionModule executionModule
    ) {
        ModuleManager.setExecutionModule(executionModule);

        WorkerPoolInt workerPool = new ExecutionWorkerPoolModule(executionModule);
        CREATED_POOLS.add(workerPool);

        ExecutionSchedulerInt scheduler = newScheduler(workerPool);
        CycleControllerInt cycleController = new CycleControllerModule(new ArrayList<LxDataStrategyInt>());
        ConfigurationResolverInt resolver = new ExecutionProfileResolverModule();

        return new ExecutionManagerModule(workerPool, scheduler, cycleController, resolver);
    }

    private static void await(
        CountDownLatch latch
    ) throws InterruptedException {
        assertTrue(latch.await(15L, TimeUnit.SECONDS), "timed out waiting for latch");
    }

    @AfterEach
    public void restoreExecutionModule() {
        ModuleManager.setExecutionModule(new ExecutionModule());

        for (int i = 0; i < CREATED_POOLS.size(); i++)
            CREATED_POOLS.get(i).shutdown(1000L);

        CREATED_POOLS.clear();

        if (this.originalLifecycleStatus != null)
            ModuleManager.setCoreLifecycleStatusForTests(this.originalLifecycleStatus.getState(), this.originalLifecycleStatus.getMessage());
        else
            ModuleManager.removeModule(CoreLifecycleStatus.class);
    }

    // REGISTRATION
    @Test
    public void testRegisterUnregisterWorkloadLifecycle() {
        ExecutionManagerModule manager = newManager(newExecutionModule(ExecutionFailurePolicy.FAIL_FAST.ordinal()));
        FakeWorkload workload = new FakeWorkload("wl-reg", new FakeTask("t1"));

        assertFalse(manager.registerWorkload(null).getSuccess());
        assertTrue(manager.registerWorkload(workload).getSuccess());
        assertFalse(manager.registerWorkload(workload).getSuccess(), "duplicate registration must fail");
        assertFalse(manager.runWorkload("unknown-id").getSuccess());

        assertTrue(manager.unregisterWorkload("wl-reg").getSuccess());
        assertFalse(manager.unregisterWorkload("wl-reg").getSuccess(), "second unregister must fail");
    }

    // HAPPY PATH — sequential default profile, two tasks, exactly-once events
    @Test
    public void testRunWorkloadSyncCompletesWithExactlyOnceNotifications() {
        ExecutionManagerModule manager = newManager(newExecutionModule(ExecutionFailurePolicy.FAIL_FAST.ordinal()));
        FakeTask taskA = new FakeTask("task-a");
        FakeTask taskB = new FakeTask("task-b");
        FakeWorkload workload = new FakeWorkload("wl-sync", taskA, taskB);
        FakeListener listener = new FakeListener();

        assertTrue(manager.registerWorkload(workload).getSuccess());
        assertTrue(manager.addRunListener("wl-sync", listener).getSuccess());

        ProcessingResult<String> runResult = manager.runWorkloadSync("wl-sync");

        assertTrue(runResult.getSuccess());
        String runId = runResult.getData();
        assertNotNull(runId);

        assertEquals(2, listener.taskFinishedCount.get());
        assertEquals(1, listener.workloadFinishedCount.get());
        assertNotNull(listener.workloadResult);
        assertEquals(WorkloadOutcome.COMPLETED, listener.workloadResult.getOutcome());
        assertEquals(2, listener.workloadResult.getTotalTasks());
        assertEquals(2, listener.workloadResult.getCompletedTasks());
        assertEquals(0, listener.workloadResult.getFailedTasks());

        assertEquals(1, taskA.processCalls.get());
        assertEquals(1, taskB.processCalls.get());
        assertTrue(manager.awaitTermination(0L).getData());
        assertEquals(0, manager.getActiveRunCount());
    }

    // ASYNC — runWorkload returns after dispatch; awaitTermination drains
    @Test
    public void testRunWorkloadAsyncAndAwaitTermination() throws Exception {
        ExecutionManagerModule manager = newManager(newExecutionModule(ExecutionFailurePolicy.FAIL_FAST.ordinal()));
        FakeTask slowTask = new FakeTask("slow", 300L);
        FakeWorkload workload = new FakeWorkload("wl-async", slowTask);

        assertTrue(manager.registerWorkload(workload).getSuccess());

        long startNanos = System.nanoTime();
        ProcessingResult<String> runResult = manager.runWorkload("wl-async");
        long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);

        assertTrue(runResult.getSuccess());
        assertTrue(elapsedMillis < 5000L, "runWorkload must return after dispatch, not after completion");

        assertTrue(manager.awaitTermination(15000L).getData());
        assertEquals(1, slowTask.processCalls.get());
        assertEquals(0, manager.getActiveRunCount());
    }

    // FAILURE POLICY — FAIL_FAST cancels siblings through the workload token
    @Test
    public void testFailFastCancelsSiblingTasks() {
        ExecutionManagerModule manager = newManager(newExecutionModule(ExecutionFailurePolicy.FAIL_FAST.ordinal()));
        FakeTask failing = new FakeTask("failing", true);
        FakeTask sibling = new FakeTask("sibling", 400L);
        FakeWorkload workload = new FakeWorkload("wl-failfast", failing, sibling);
        FakeListener listener = new FakeListener();

        assertTrue(manager.registerWorkload(workload).getSuccess());
        assertTrue(manager.addRunListener("wl-failfast", listener).getSuccess());

        ProcessingResult<String> runResult = manager.runWorkloadSync("wl-failfast");

        assertTrue(runResult.getSuccess());
        assertEquals(1, listener.workloadFinishedCount.get());
        assertEquals(WorkloadOutcome.FAILED, listener.workloadResult.getOutcome());
        assertEquals(1, listener.workloadResult.getFailedTasks());
        assertEquals(1, listener.workloadResult.getCancelledTasks());
        // sequential dispatch: the sibling was cancelled before it started
        assertEquals(0, sibling.processCalls.get());
    }

    // FAILURE POLICY — CONTINUE_INDEPENDENT lets siblings finish
    @Test
    public void testContinueIndependentCompletesPartialRun() {
        ExecutionManagerModule manager = newManager(newExecutionModule(ExecutionFailurePolicy.CONTINUE_INDEPENDENT.ordinal()));
        FakeTask failing = new FakeTask("failing", true);
        FakeTask healthy = new FakeTask("healthy");
        FakeWorkload workload = new FakeWorkload("wl-continue", failing, healthy);
        FakeListener listener = new FakeListener();

        assertTrue(manager.registerWorkload(workload).getSuccess());
        assertTrue(manager.addRunListener("wl-continue", listener).getSuccess());

        ProcessingResult<String> runResult = manager.runWorkloadSync("wl-continue");

        assertTrue(runResult.getSuccess());
        assertEquals(WorkloadOutcome.FAILED, listener.workloadResult.getOutcome());
        assertEquals(1, listener.workloadResult.getFailedTasks());
        assertEquals(1, listener.workloadResult.getCompletedTasks());
        assertEquals(1, healthy.processCalls.get());
    }

    // FAILURE POLICY — RETRY_ONCE retries a flaky task exactly once
    @Test
    public void testRetryOnceRetriesFailedTaskOnce() {
        ExecutionManagerModule manager = newManager(newExecutionModule(ExecutionFailurePolicy.RETRY_ONCE.ordinal()));
        FakeTask flaky = new FakeTask("flaky", 2); // succeeds on attempt 2
        FakeWorkload workload = new FakeWorkload("wl-retry", flaky);
        FakeListener listener = new FakeListener();

        assertTrue(manager.registerWorkload(workload).getSuccess());
        assertTrue(manager.addRunListener("wl-retry", listener).getSuccess());

        ProcessingResult<String> runResult = manager.runWorkloadSync("wl-retry");

        assertTrue(runResult.getSuccess());
        assertEquals(2, flaky.processCalls.get(), "RETRY_ONCE must retry exactly once");
        assertEquals(WorkloadOutcome.COMPLETED, listener.workloadResult.getOutcome());
    }

    // CANCELLATION — requestWorkloadCancellation stops an in-flight run
    @Test
    public void testRequestWorkloadCancellationStopsRun() throws Exception {
        ExecutionManagerModule manager = newManager(newExecutionModule(ExecutionFailurePolicy.FAIL_FAST.ordinal()));
        FakeTask cancellable = new FakeTask("cancellable", 10000L);
        FakeWorkload workload = new FakeWorkload("wl-cancel", cancellable);
        FakeListener listener = new FakeListener();

        assertTrue(manager.registerWorkload(workload).getSuccess());
        assertTrue(manager.addRunListener("wl-cancel", listener).getSuccess());

        ProcessingResult<String> runResult = manager.runWorkload("wl-cancel");
        assertTrue(runResult.getSuccess());
        String runId = runResult.getData();

        assertTrue(cancellable.startedLatch.await(10L, TimeUnit.SECONDS), "task never started");
        assertTrue(manager.requestWorkloadCancellation(runId, "test-cancel").getSuccess());
        assertTrue(manager.awaitTermination(15000L).getData());

        assertEquals(1, listener.workloadFinishedCount.get());
        assertEquals(WorkloadOutcome.CANCELLED, listener.workloadResult.getOutcome());
        assertEquals(0, manager.getActiveRunCount());
    }

    // GLOBAL SHUTDOWN — drains active runs, idempotent, blocks new runs
    @Test
    public void testRequestGlobalShutdownDrainsAndIsIdempotent() throws Exception {
        ExecutionManagerModule manager = newManager(newExecutionModule(ExecutionFailurePolicy.FAIL_FAST.ordinal()));
        FakeTask cancellable = new FakeTask("drain-task", 10000L);
        FakeWorkload workload = new FakeWorkload("wl-shutdown", cancellable);

        assertTrue(manager.registerWorkload(workload).getSuccess());

        ProcessingResult<String> runResult = manager.runWorkload("wl-shutdown");
        assertTrue(runResult.getSuccess());

        assertTrue(cancellable.startedLatch.await(10L, TimeUnit.SECONDS), "task never started");

        ProcessingResult<Boolean> shutdownResult = manager.requestGlobalShutdown(3000L);
        assertTrue(shutdownResult.getSuccess());
        assertTrue(manager.awaitTermination(5000L).getData());

        // idempotent — second call is still a success
        assertTrue(manager.requestGlobalShutdown(100L).getSuccess());

        // new runs are rejected once shutdown was initiated
        assertFalse(manager.runWorkload("wl-shutdown").getSuccess());
        assertEquals(0, manager.getActiveRunCount());
    }

    // EMPTY WORKLOAD — completes synchronously with zero tasks
    @Test
    public void testEmptyWorkloadCompletes() {
        ExecutionManagerModule manager = newManager(newExecutionModule(ExecutionFailurePolicy.FAIL_FAST.ordinal()));
        FakeWorkload workload = new FakeWorkload("wl-empty");
        FakeListener listener = new FakeListener();

        assertTrue(manager.registerWorkload(workload).getSuccess());
        assertTrue(manager.addRunListener("wl-empty", listener).getSuccess());

        ProcessingResult<String> runResult = manager.runWorkloadSync("wl-empty");

        assertTrue(runResult.getSuccess());
        assertEquals(1, listener.workloadFinishedCount.get());
        assertEquals(WorkloadOutcome.COMPLETED, listener.workloadResult.getOutcome());
        assertEquals(0, listener.workloadResult.getTotalTasks());
    }

    // FETCH FAILURE — run fails before dispatch, listener still sees one result
    @Test
    public void testFetchTasksFailureFailsRun() {
        ExecutionManagerModule manager = newManager(newExecutionModule(ExecutionFailurePolicy.FAIL_FAST.ordinal()));
        FakeWorkload workload = new FakeWorkload("wl-fetchfail", true);
        FakeListener listener = new FakeListener();

        assertTrue(manager.registerWorkload(workload).getSuccess());
        assertTrue(manager.addRunListener("wl-fetchfail", listener).getSuccess());

        ProcessingResult<String> runResult = manager.runWorkloadSync("wl-fetchfail");

        assertFalse(runResult.getSuccess());
        assertEquals(1, listener.workloadFinishedCount.get());
        assertEquals(WorkloadOutcome.FAILED, listener.workloadResult.getOutcome());
        assertEquals(0, manager.getActiveRunCount());
    }

    // STATE SNAPSHOTS — fetchWorkloadStates reflects the live run
    @Test
    public void testFetchWorkloadStatesDuringRun() throws Exception {
        ExecutionManagerModule manager = newManager(newExecutionModule(ExecutionFailurePolicy.FAIL_FAST.ordinal()));
        FakeTask cancellable = new FakeTask("state-task", 10000L);
        FakeWorkload workload = new FakeWorkload("wl-states", cancellable);

        assertTrue(manager.registerWorkload(workload).getSuccess());

        ProcessingResult<String> runResult = manager.runWorkload("wl-states");
        assertTrue(runResult.getSuccess());

        assertTrue(cancellable.startedLatch.await(10L, TimeUnit.SECONDS), "task never started");

        ProcessingResult<List<WorkloadStateSnapshot>> statesResult = manager.fetchWorkloadStates();
        assertTrue(statesResult.getSuccess());
        assertEquals(1, statesResult.getData().size());
        assertEquals(runResult.getData(), statesResult.getData().get(0).getRunId());

        assertTrue(manager.requestWorkloadCancellation(runResult.getData(), "cleanup").getSuccess());
        assertTrue(manager.awaitTermination(15000L).getData());
        assertTrue(manager.fetchWorkloadStates().getData().isEmpty());
    }

    // STATE MAP — fetchWorkloadStateMap (F19): run-id keyed snapshots of
    // every tracked run, unmodifiable, same retention as fetchWorkloadStates
    @Test
    public void testFetchWorkloadStateMapReflectsConcurrentRuns() throws Exception {
        ExecutionManagerModule manager = newManager(newExecutionModule(ExecutionFailurePolicy.FAIL_FAST.ordinal()));
        FakeTask taskA = new FakeTask("map-task-a", 10000L);
        FakeTask taskB = new FakeTask("map-task-b", 10000L);
        FakeWorkload workloadA = new FakeWorkload("wl-map-a", taskA);
        FakeWorkload workloadB = new FakeWorkload("wl-map-b", taskB);

        assertTrue(manager.registerWorkload(workloadA).getSuccess());
        assertTrue(manager.registerWorkload(workloadB).getSuccess());

        ProcessingResult<String> runResultA = manager.runWorkload("wl-map-a");
        ProcessingResult<String> runResultB = manager.runWorkload("wl-map-b");
        assertTrue(runResultA.getSuccess());
        assertTrue(runResultB.getSuccess());

        assertTrue(taskA.startedLatch.await(10L, TimeUnit.SECONDS), "task A never started");
        assertTrue(taskB.startedLatch.await(10L, TimeUnit.SECONDS), "task B never started");

        ProcessingResult<Map<String, WorkloadStateSnapshot>> mapResult = manager.fetchWorkloadStateMap();
        assertTrue(mapResult.getSuccess());

        Map<String, WorkloadStateSnapshot> stateMap = mapResult.getData();
        assertNotNull(stateMap);
        assertEquals(2, stateMap.size(), "both in-flight runs must appear in the state map");

        WorkloadStateSnapshot snapshotA = stateMap.get(runResultA.getData());
        WorkloadStateSnapshot snapshotB = stateMap.get(runResultB.getData());
        assertNotNull(snapshotA, "map must be keyed by workload run id [" + runResultA.getData() + "]");
        assertNotNull(snapshotB, "map must be keyed by workload run id [" + runResultB.getData() + "]");
        assertEquals(ExecutionLifecycleState.RUNNING, snapshotA.getState());
        assertEquals(ExecutionLifecycleState.RUNNING, snapshotB.getState());
        assertEquals(runResultA.getData(), snapshotA.getRunId());

        // the map is an unmodifiable snapshot copy — mutation must fail
        try {
            stateMap.put("injected", snapshotA);
            fail("the workload state map must be unmodifiable");
        }
        catch (UnsupportedOperationException expected) {
            // expected — Collections.unmodifiableMap rejects mutation
        }

        // retention matches fetchWorkloadStates: finalized runs drop out
        assertTrue(manager.requestWorkloadCancellation(runResultA.getData(), "cleanup-a").getSuccess());
        assertTrue(manager.requestWorkloadCancellation(runResultB.getData(), "cleanup-b").getSuccess());
        assertTrue(manager.awaitTermination(15000L).getData());
        assertTrue(manager.fetchWorkloadStateMap().getData().isEmpty());
    }

    // SHUTDOWN INTEGRATION — §5.8: ShutdownControllerModule.shutdown
    // reaches the ModuleManager-registered manager and drains the
    // active run before the exit handler fires
    @Test
    public void testShutdownControllerDrainsRegisteredManagerRun() throws Exception {
        ExecutionManagerModule manager = newManager(newExecutionModule(ExecutionFailurePolicy.FAIL_FAST.ordinal()));
        FakeTask cancellable = new FakeTask("shutdown-drain-task", 10000L);
        FakeWorkload workload = new FakeWorkload("wl-shutdown-controller", cancellable);
        FakeListener listener = new FakeListener();

        assertTrue(manager.registerWorkload(workload).getSuccess());
        assertTrue(manager.addRunListener("wl-shutdown-controller", listener).getSuccess());

        // expose the manager on the typed slot the static shutdown
        // path reads; isolate the monitor/file-logging steps and save
        // everything for restore
        LxExecutionManagerInt originalManager = ModuleManager.getModule(LxExecutionManagerInt.class);
        LxPerformanceMonitorInt originalMonitor = ModuleManager.getPerformanceMonitor();
        FileLoggingControllerModule originalFileLogging = ModuleManager.getFileLoggingControllerModule();

        ModuleManager.removeModule(LxExecutionManagerInt.class);
        ModuleManager.addModule(LxExecutionManagerInt.class, manager);
        ModuleManager.setPerformanceMonitor(null);
        ModuleManager.setFileLoggingControllerModule(null);

        final List<String> shutdownEvents = new ArrayList<>();
        final int[] receivedStatus = new int[] { -1 };

        ShutdownControllerModule.setShutdownHandler(new ShutdownHandler() {
            @Override
            public void shutdown(
                int status
            ) {
                shutdownEvents.add("handler-exit");
                receivedStatus[0] = status;
            }
        });

        try {
            ProcessingResult<String> runResult = manager.runWorkload("wl-shutdown-controller");
            assertTrue(runResult.getSuccess());
            assertTrue(manager.isShutdownHookRegistered(), "first runWorkload must register the execution shutdown hook");
            assertTrue(cancellable.startedLatch.await(10L, TimeUnit.SECONDS), "task never started");

            ProcessingResult<Boolean> shutdownResult = ShutdownControllerModule.shutdown(0);

            assertTrue(shutdownResult.getSuccess());
            assertEquals(1, shutdownEvents.size());
            assertEquals("handler-exit", shutdownEvents.get(0));
            assertEquals(0, receivedStatus[0]);

            // the drain cancelled the cooperative task and finalized the
            // run before the handler fired — no stragglers remain
            assertTrue(manager.awaitTermination(5000L).getData());
            assertEquals(0, manager.getActiveRunCount());
            assertEquals(1, listener.workloadFinishedCount.get());
            assertEquals(WorkloadOutcome.CANCELLED, listener.workloadResult.getOutcome());
        }
        finally {
            ShutdownControllerModule.resetToDefault();
            manager.requestGlobalShutdown(500L);

            // the real shutdown sequence's teardown walk stops EVERY
            // registered LxTeardownInt/LxStoppableInt module — including
            // the seeded shared SecretManagerModule/TokenManagerModule
            // whose stop() is irreversible (STOPPED latches forever).
            // Reseed the post-seed baseline BEFORE re-applying the
            // captured originals below so later classes (e.g.
            // ColdStartBootstrapTest) see a live secret store
            ModuleManager.resetForTests();

            ModuleManager.removeModule(LxExecutionManagerInt.class);

            if (originalManager != null)
                ModuleManager.addModule(LxExecutionManagerInt.class, originalManager);

            ModuleManager.setPerformanceMonitor(originalMonitor);
            ModuleManager.setFileLoggingControllerModule(originalFileLogging);
        }
    }

    // CYCLE PATH — LxCycleProcessorInt task runs through CycleControllerModule
    @Test
    public void testCycleProcessorTaskRunsCycleLoop() {
        ExecutionManagerModule manager = newCycleCapableManager();
        FakeCycleTask cycleTask = new FakeCycleTask("cycle-task", 2);
        FakeWorkload workload = new FakeWorkload("wl-cycle", cycleTask);
        FakeListener listener = new FakeListener();

        assertTrue(manager.registerWorkload(workload).getSuccess());
        assertTrue(manager.addRunListener("wl-cycle", listener).getSuccess());

        ProcessingResult<String> runResult = manager.runWorkloadSync("wl-cycle");

        assertTrue(runResult.getSuccess());
        assertEquals(2, cycleTask.cycleCalls.get(), "maxCycles=2 must drive exactly two processCycle calls");
        assertEquals(WorkloadOutcome.COMPLETED, listener.workloadResult.getOutcome());
    }

    // ADMISSION — positive EXECUTION_MODULE_MAX_WORKLOADS is a hard
    // atomic ceiling: N concurrent runWorkload calls can never push the
    // admitted count (or the observed active-run count) above it
    @Test
    public void testConcurrentRunWorkloadNeverExceedsMaxWorkloadsCeiling() throws Exception {
        int maxWorkloads = 2;
        int callers = 6;

        ExecutionManagerModule manager = newManager(newExecutionModule(ExecutionFailurePolicy.FAIL_FAST.ordinal(), maxWorkloads));

        // tasks block until released so every admitted run holds its
        // slot while all callers race through admission — the outcome
        // is deterministic: exactly maxWorkloads admitted, the rest rejected
        CountDownLatch releaseLatch = new CountDownLatch(1);
        FakeWorkload workload = new FakeWorkload("wl-ceiling", new BlockingTask("ceiling-blocker", releaseLatch));

        assertTrue(manager.registerWorkload(workload).getSuccess());

        AtomicInteger maxActive = new AtomicInteger(0);
        AtomicBoolean monitoring = new AtomicBoolean(true);

        Thread monitor = new Thread(new Runnable() {
            @Override
            public void run() {
                while (monitoring.get()) {
                    int active = manager.getActiveRunCount();

                    if (active > maxActive.get())
                        maxActive.set(active);

                    try {
                        Thread.sleep(2L);
                    }
                    catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                }
            }
        });
        monitor.setDaemon(true);
        monitor.start();

        ExecutorService callersPool = Executors.newFixedThreadPool(callers);
        List<Future<ProcessingResult<String>>> futures = new ArrayList<>();

        try {
            for (int i = 0; i < callers; i++) {
                futures.add(callersPool.submit(new Callable<ProcessingResult<String>>() {
                    @Override
                    public ProcessingResult<String> call() {
                        return manager.runWorkload("wl-ceiling");
                    }
                }));
            }

            int admitted = 0;
            int rejected = 0;

            for (int i = 0; i < futures.size(); i++) {
                ProcessingResult<String> result = futures.get(i).get(30L, TimeUnit.SECONDS);

                if (result.getSuccess())
                    admitted++;
                else
                    rejected++;
            }

            assertEquals(maxWorkloads, admitted, "exactly the ceiling number of concurrent runs must be admitted");
            assertEquals(callers - maxWorkloads, rejected, "every overshooting run must be rejected");
        }
        finally {
            releaseLatch.countDown();
            callersPool.shutdownNow();
            monitoring.set(false);
            monitor.join(5000L);
        }

        assertTrue(manager.awaitTermination(15000L).getData());
        assertEquals(0, manager.getActiveRunCount());
        assertTrue(maxActive.get() <= maxWorkloads, "observed active runs [" + maxActive.get() + "] exceeded the ceiling [" + maxWorkloads + "]");
    }

    // ADMISSION — EXECUTION_MODULE_MAX_WORKLOADS <= 0 means unlimited
    // (D20): zero and negative values admit every run instead of
    // rejecting everything
    @Test
    public void testNonPositiveMaxWorkloadsMeansUnlimited() throws Exception {
        ExecutionManagerModule manager = newManager(newExecutionModule(ExecutionFailurePolicy.FAIL_FAST.ordinal(), 0));

        CountDownLatch releaseLatch = new CountDownLatch(1);
        FakeWorkload workload = new FakeWorkload("wl-unlimited", new BlockingTask("unlimited-blocker", releaseLatch));

        assertTrue(manager.registerWorkload(workload).getSuccess());

        ExecutorService callersPool = Executors.newFixedThreadPool(3);
        List<Future<ProcessingResult<String>>> futures = new ArrayList<>();

        try {
            for (int i = 0; i < 3; i++) {
                futures.add(callersPool.submit(new Callable<ProcessingResult<String>>() {
                    @Override
                    public ProcessingResult<String> call() {
                        return manager.runWorkload("wl-unlimited");
                    }
                }));
            }

            for (int i = 0; i < futures.size(); i++)
                assertTrue(futures.get(i).get(30L, TimeUnit.SECONDS).getSuccess(), "MAX_WORKLOADS=0 must admit every run");

            assertEquals(3, manager.getActiveRunCount());
        }
        finally {
            releaseLatch.countDown();
            callersPool.shutdownNow();
        }

        assertTrue(manager.awaitTermination(15000L).getData());
        assertEquals(0, manager.getActiveRunCount());

        // negative ceiling is unlimited too
        ExecutionManagerModule negativeManager = newManager(newExecutionModule(ExecutionFailurePolicy.FAIL_FAST.ordinal(), -1));
        FakeWorkload negativeWorkload = new FakeWorkload("wl-negative", new FakeTask("negative-task"));

        assertTrue(negativeManager.registerWorkload(negativeWorkload).getSuccess());
        assertTrue(negativeManager.runWorkloadSync("wl-negative").getSuccess());
        assertTrue(negativeManager.awaitTermination(5000L).getData());
    }

    // ADMISSION — an escape between registration and dispatch rolls the
    // active-run slot back: counters stay clean and the run still emits
    // exactly one ABANDONED onWorkloadFinished (D3/ki-09 — the escaped
    // run went through forceFinalizeRun, whose contract is "worker may
    // still be live" so it declares ABANDONED, never FAILED; b-04); with
    // MAX_WORKLOADS=1 a subsequent legitimate run succeeds
    @Test
    public void testScheduleEscapeRollsBackActiveRunSlot() throws Exception {
        ExecutionModule executionModule = newExecutionModule(ExecutionFailurePolicy.FAIL_FAST.ordinal(), 1);
        ModuleManager.setExecutionModule(executionModule);

        WorkerPoolInt workerPool = new ExecutionWorkerPoolModule(executionModule);
        CREATED_POOLS.add(workerPool);

        ExecutionSchedulerInt realScheduler = newScheduler(workerPool);
        ExecutionSchedulerInt scheduler = new EscapingScheduler(realScheduler);
        CycleControllerInt cycleController = new CycleControllerModule(new ArrayList<LxDataStrategyInt>());
        ConfigurationResolverInt resolver = new ExecutionProfileResolverModule();

        ExecutionManagerModule manager = new ExecutionManagerModule(workerPool, scheduler, cycleController, resolver);
        FakeWorkload workload = new FakeWorkload("wl-escape", new FakeTask("escape-task"));
        FakeListener listener = new FakeListener();

        assertTrue(manager.registerWorkload(workload).getSuccess());
        assertTrue(manager.addRunListener("wl-escape", listener).getSuccess());

        long startNanos = System.nanoTime();
        ProcessingResult<String> escaped = manager.runWorkloadSync("wl-escape");
        long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);

        assertFalse(escaped.getSuccess(), "the escaping scheduler must surface an error, not a dispatched run");
        assertTrue(elapsedMillis < 15000L, "runWorkloadSync must return within its bounded wait, not hang [" + elapsedMillis + " ms]");
        assertEquals(0, manager.getActiveRunCount(), "the escaped run must be rolled out of activeRuns");
        assertEquals(1, listener.workloadFinishedCount.get(), "the escaped run must notify consumers exactly once (D3/ki-09)");
        assertNotNull(listener.workloadResult);
        assertEquals(WorkloadOutcome.ABANDONED, listener.workloadResult.getOutcome());
        assertEquals("shutdown-drain-exceeded", listener.workloadResult.getErrorMessage());
        assertTrue(manager.awaitTermination(5000L).getData());

        // the leaked-slot regression: with MAX_WORKLOADS=1 the slot must
        // have been released, so a legitimate run is still admitted
        assertTrue(manager.runWorkloadSync("wl-escape").getSuccess(), "a subsequent run must be admitted after the rollback");
        assertTrue(manager.awaitTermination(5000L).getData());
        assertEquals(2, listener.workloadFinishedCount.get(), "the escaped run plus the legitimate run each notify once");
        assertEquals(WorkloadOutcome.COMPLETED, listener.workloadResult.getOutcome());
        assertEquals(0, manager.getActiveRunCount());
    }

    // ADMISSION — a run rejected by the atomic in-flight reservation was
    // fully built with consumer listeners attached, so discardUnadmittedRun
    // must still emit exactly one FAILED onWorkloadFinished (D3/ki-09);
    // MAX_WORKLOADS=1 + two racing callers makes exactly one loser
    // deterministic while the winner's task stays blocked
    @Test
    public void testAdmissionCeilingRejectionNotifiesListenersOnce() throws Exception {
        ExecutionModule executionModule = newExecutionModule(ExecutionFailurePolicy.FAIL_FAST.ordinal(), 1);
        ModuleManager.setExecutionModule(executionModule);

        WorkerPoolInt workerPool = new ExecutionWorkerPoolModule(executionModule);
        CREATED_POOLS.add(workerPool);

        ExecutionSchedulerInt scheduler = newScheduler(workerPool);
        CycleControllerInt cycleController = new CycleControllerModule(new ArrayList<LxDataStrategyInt>());
        ConfigurationResolverInt resolver = new ExecutionProfileResolverModule();

        ExecutionManagerModule manager = new ExecutionManagerModule(workerPool, scheduler, cycleController, resolver);

        CountDownLatch releaseLatch = new CountDownLatch(1);
        // both callers must pass the advisory ceiling fast-path BEFORE
        // either can reserve the in-flight slot: fetchTasks runs ahead of
        // the atomic reservation, so parking both callers inside it makes
        // the loser deterministically rejected by the reservation CAS —
        // the only path that emits the FAILED onWorkloadFinished this
        // test asserts (the advisory fast-path returns before the run is
        // built and never notifies, which made this test flaky under load)
        CountDownLatch fetchEntered = new CountDownLatch(2);
        CountDownLatch fetchRelease = new CountDownLatch(1);
        BlockingFetchWorkload workload = new BlockingFetchWorkload("wl-admission-notify", fetchEntered, fetchRelease, new BlockingTask("admission-blocker", releaseLatch));
        FakeListener listener = new FakeListener();

        assertTrue(manager.registerWorkload(workload).getSuccess());
        assertTrue(manager.addRunListener("wl-admission-notify", listener).getSuccess());

        ExecutorService callersPool = Executors.newFixedThreadPool(2);
        List<Future<ProcessingResult<String>>> futures = new ArrayList<>();

        try {
            for (int i = 0; i < 2; i++) {
                futures.add(callersPool.submit(new Callable<ProcessingResult<String>>() {
                    @Override
                    public ProcessingResult<String> call() {
                        return manager.runWorkload("wl-admission-notify");
                    }
                }));
            }

            assertTrue(fetchEntered.await(15L, TimeUnit.SECONDS), "both runs must reach fetchTasks before the admission race");
            fetchRelease.countDown();

            int admitted = 0;
            int rejected = 0;

            for (int i = 0; i < futures.size(); i++) {
                if (futures.get(i).get(30L, TimeUnit.SECONDS).getSuccess())
                    admitted++;
                else
                    rejected++;
            }

            assertEquals(1, admitted, "exactly one run must win the in-flight slot");
            assertEquals(1, rejected, "the loser must be rejected by the atomic reservation");
        }
        finally {
            fetchRelease.countDown();
            callersPool.shutdownNow();
        }

        // the rejected run's notification fired synchronously inside its
        // runWorkload call — exactly one FAILED result naming the cause
        assertEquals(1, listener.workloadFinishedCount.get(), "the ceiling-rejected run must notify consumers exactly once");
        assertNotNull(listener.workloadResult);
        assertEquals(WorkloadOutcome.FAILED, listener.workloadResult.getOutcome());
        assertEquals("admission-ceiling", listener.workloadResult.getErrorMessage());

        // release the admitted run — it completes through the normal
        // listener path and notifies a second, distinct time
        releaseLatch.countDown();
        assertTrue(manager.awaitTermination(15000L).getData());
        assertEquals(2, listener.workloadFinishedCount.get(), "admitted run notifies once on top of the rejection");
        assertEquals(WorkloadOutcome.COMPLETED, listener.workloadResult.getOutcome());
        assertEquals(0, manager.getActiveRunCount());
    }

    // UNREGISTER TOCTOU (hard-A/B-UNREGISTER-TOCTOU) — a workload
    // unregistered while its runWorkload is still inside fetchTasks
    // (invisible to the activeRuns scan) must NOT dispatch: the
    // admission gate re-validates the registry entry by identity at
    // activeRuns.put time and discards the built run exactly once,
    // releasing the reserved in-flight slot (MAX_WORKLOADS=1 proves it)
    @Test
    public void testUnregisterDuringRunPreparationDiscardsRun() throws Exception {
        ExecutionManagerModule manager = newManager(newExecutionModule(ExecutionFailurePolicy.FAIL_FAST.ordinal(), 1));
        CountDownLatch fetchEntered = new CountDownLatch(1);
        CountDownLatch fetchRelease = new CountDownLatch(1);
        BlockingFetchWorkload workload = new BlockingFetchWorkload("wl-unreg-race", fetchEntered, fetchRelease, new FakeTask("unreg-task"));
        FakeListener listener = new FakeListener();

        assertTrue(manager.registerWorkload(workload).getSuccess());
        assertTrue(manager.addRunListener("wl-unreg-race", listener).getSuccess());

        ExecutorService callersPool = Executors.newSingleThreadExecutor();
        Future<ProcessingResult<String>> future = callersPool.submit(new Callable<ProcessingResult<String>>() {
            @Override
            public ProcessingResult<String> call() {
                return manager.runWorkload("wl-unreg-race");
            }
        });

        try {
            assertTrue(fetchEntered.await(10L, TimeUnit.SECONDS), "runWorkload never reached fetchTasks");
            assertTrue(manager.unregisterWorkload("wl-unreg-race").getSuccess(), "unregister must succeed while the run is still invisible to activeRuns");

            fetchRelease.countDown();
            ProcessingResult<String> runResult = future.get(30L, TimeUnit.SECONDS);

            assertFalse(runResult.getSuccess(), "the run must be rejected at admission after the unregister");
            assertEquals(0, manager.getActiveRunCount());
            assertEquals(1, listener.workloadFinishedCount.get(), "the discarded run must notify consumers exactly once");
            assertNotNull(listener.workloadResult);
            assertEquals(WorkloadOutcome.FAILED, listener.workloadResult.getOutcome());
            assertEquals("workload-unregistered", listener.workloadResult.getErrorMessage());
            assertEquals(0, listener.taskFinishedCount.get(), "no task was ever dispatched");

            // the in-flight slot reserved for the discarded run was
            // released — with MAX_WORKLOADS=1 a fresh run still admits
            FakeWorkload followUp = new FakeWorkload("wl-follow-up", new FakeTask("follow-up-task"));
            assertTrue(manager.registerWorkload(followUp).getSuccess());
            assertTrue(manager.runWorkloadSync("wl-follow-up").getSuccess());
            assertTrue(manager.awaitTermination(5000L).getData());
            assertEquals(0, manager.getActiveRunCount());
        }
        finally {
            fetchRelease.countDown();
            callersPool.shutdownNow();
        }
    }

    // SHUTDOWN ADMISSION TOCTOU (F38) — a runWorkload parked inside
    // fetchTasks when requestGlobalShutdown lands must be rejected at
    // the admission gate: never published into activeRuns, never
    // dispatched to the scheduler; consumers see exactly one FAILED
    // onWorkloadFinished carrying the "global-shutdown" reason and the
    // reserved in-flight slot is released
    @Test
    public void testGlobalShutdownRejectsRunAdmittedDuringPreparation() throws Exception {
        ExecutionManagerModule manager = newManager(newExecutionModule(ExecutionFailurePolicy.FAIL_FAST.ordinal(), 1));
        CountDownLatch fetchEntered = new CountDownLatch(1);
        CountDownLatch fetchRelease = new CountDownLatch(1);
        BlockingFetchWorkload workload = new BlockingFetchWorkload("wl-shutdown-race", fetchEntered, fetchRelease, new FakeTask("shutdown-race-task"));
        FakeListener listener = new FakeListener();

        assertTrue(manager.registerWorkload(workload).getSuccess());
        assertTrue(manager.addRunListener("wl-shutdown-race", listener).getSuccess());

        ExecutorService callersPool = Executors.newSingleThreadExecutor();
        Future<ProcessingResult<String>> future = callersPool.submit(new Callable<ProcessingResult<String>>() {
            @Override
            public ProcessingResult<String> call() {
                return manager.runWorkload("wl-shutdown-race");
            }
        });

        try {
            assertTrue(fetchEntered.await(10L, TimeUnit.SECONDS), "runWorkload never reached fetchTasks");

            // shutdown lands while the run is still invisible to
            // activeRuns — the pre-fix code published it anyway and
            // returned "dispatched" for a run that could never execute
            assertTrue(manager.requestGlobalShutdown(500L).getSuccess());

            fetchRelease.countDown();
            ProcessingResult<String> runResult = future.get(30L, TimeUnit.SECONDS);

            assertFalse(runResult.getSuccess(), "the run must be rejected at admission after shutdown was requested");
            assertEquals(0, manager.getActiveRunCount(), "the rejected run must never reach activeRuns");
            assertEquals(1, listener.workloadFinishedCount.get(), "the discarded run must notify consumers exactly once");
            assertNotNull(listener.workloadResult);
            assertEquals(WorkloadOutcome.FAILED, listener.workloadResult.getOutcome());
            assertEquals("global-shutdown", listener.workloadResult.getErrorMessage());
            assertEquals(0, listener.taskFinishedCount.get(), "no task was ever dispatched");
        }
        finally {
            fetchRelease.countDown();
            callersPool.shutdownNow();
        }
    }

    // SHUTDOWN — a straggler that survives the drain + interrupt
    // escalation is force-finalized and still emits exactly one
    // ABANDONED onWorkloadFinished (D3/ki-09; b-04 — force-finalize
    // declares ABANDONED because the worker may still be running, it
    // never claims physical termination); its late completion emits
    // nothing
    @Test
    public void testGlobalShutdownForceFinalizeNotifiesWorkloadFinished() throws Exception {
        ExecutionManagerModule manager = newManager(newExecutionModule(ExecutionFailurePolicy.FAIL_FAST.ordinal()));
        CountDownLatch releaseLatch = new CountDownLatch(1);
        StubbornTask stubborn = new StubbornTask("stubborn-task", releaseLatch);
        FakeWorkload workload = new FakeWorkload("wl-force-notify", stubborn);
        FakeListener listener = new FakeListener();

        assertTrue(manager.registerWorkload(workload).getSuccess());
        assertTrue(manager.addRunListener("wl-force-notify", listener).getSuccess());

        ProcessingResult<String> runResult = manager.runWorkload("wl-force-notify");
        assertTrue(runResult.getSuccess());

        assertTrue(stubborn.awaitEntered(10L, TimeUnit.SECONDS), "task never started");

        // tiny drain + escalation budgets — the stubborn task ignores
        // interrupts, so force-finalize owns the terminal decision
        ProcessingResult<Boolean> shutdownResult = manager.requestGlobalShutdown(50L);
        assertTrue(shutdownResult.getSuccess());

        assertEquals(0, manager.getActiveRunCount(), "the straggler run must be rolled out of activeRuns");
        assertEquals(1, listener.workloadFinishedCount.get(), "force-finalize must emit exactly one onWorkloadFinished");
        assertNotNull(listener.workloadResult);
        assertEquals(WorkloadOutcome.ABANDONED, listener.workloadResult.getOutcome());
        assertEquals("shutdown-drain-exceeded", listener.workloadResult.getErrorMessage());
        assertEquals(0, listener.taskFinishedCount.get(), "the suppressed per-task notification must not fire");

        // release the straggler — its late completion loses every
        // exactly-once claim and must not emit a second event
        releaseLatch.countDown();
        assertTrue(stubborn.awaitFinished(10L, TimeUnit.SECONDS), "straggler task never released");
        Thread.sleep(200L);

        assertEquals(1, listener.workloadFinishedCount.get(), "the late-draining straggler must not re-notify");
        assertEquals(0, listener.taskFinishedCount.get());
        assertTrue(manager.awaitTermination(5000L).getData());
    }

    // ABANDON WATCHDOG (ki-11/D5) — default off: a cancelled run whose
    // task ignores interrupts still finishes through the normal
    // cooperative path and NO watchdog thread is ever created
    @Test
    public void testAbandonWatchdogDisabledByDefault() throws Exception {
        ExecutionManagerModule manager = newManager(newExecutionModule(ExecutionFailurePolicy.FAIL_FAST.ordinal()));
        CountDownLatch releaseLatch = new CountDownLatch(1);
        StubbornTask stubborn = new StubbornTask("default-off-stubborn", releaseLatch);
        FakeWorkload workload = new FakeWorkload("wl-abandon-off", stubborn);
        FakeListener listener = new FakeListener();

        assertTrue(manager.registerWorkload(workload).getSuccess());
        assertTrue(manager.addRunListener("wl-abandon-off", listener).getSuccess());

        ProcessingResult<String> runResult = manager.runWorkload("wl-abandon-off");
        assertTrue(runResult.getSuccess());

        assertTrue(stubborn.awaitEntered(10L, TimeUnit.SECONDS), "task never started");
        assertTrue(manager.requestWorkloadCancellation(runResult.getData(), "test-cancel").getSuccess());

        // well past any plausible abandon window — the default config
        // must never start the watchdog nor force-finalize the run
        try {
            Thread.sleep(600L);

            assertFalse(manager.isAbandonWatchdogRunning(), "default config must not run the abandon watchdog");
            assertEquals(1, manager.getActiveRunCount(), "the cooperative cancel must leave the run tracked, not abandoned");
        }
        finally {
            releaseLatch.countDown();
        }

        assertTrue(manager.awaitTermination(15000L).getData());

        assertEquals(1, listener.workloadFinishedCount.get());
        assertEquals(WorkloadOutcome.CANCELLED, listener.workloadResult.getOutcome());
        assertNotEquals("cancellation-abandoned", listener.workloadResult.getErrorMessage());
        assertEquals(0, manager.getActiveRunCount());
    }

    // ABANDON WATCHDOG (ki-11/D5) — enabled: a task that ignores the
    // cooperative cancel AND the interrupt escalation is force-finalized
    // within the timeout+grace bound; the zombie's late completion emits
    // nothing (exactly-once via the shared CAS claims)
    @Test
    public void testAbandonWatchdogForceFinalizesUnresponsiveRun() throws Exception {
        ExecutionManagerModule manager = newManager(newAbandonExecutionModule(ExecutionFailurePolicy.FAIL_FAST.ordinal(), 200L));
        CountDownLatch releaseLatch = new CountDownLatch(1);
        StubbornTask stubborn = new StubbornTask("abandon-stubborn", releaseLatch);
        FakeWorkload workload = new FakeWorkload("wl-abandon", stubborn);
        FakeListener listener = new FakeListener();

        assertTrue(manager.registerWorkload(workload).getSuccess());
        assertTrue(manager.addRunListener("wl-abandon", listener).getSuccess());

        ProcessingResult<String> runResult = manager.runWorkload("wl-abandon");
        assertTrue(runResult.getSuccess());

        assertTrue(stubborn.awaitEntered(10L, TimeUnit.SECONDS), "task never started");
        assertTrue(manager.requestWorkloadCancellation(runResult.getData(), "test-abandon").getSuccess());

        // bounded wait — cancel + 200 ms timeout + 250 ms interrupt grace
        // + <=100 ms poll slack must finalize far inside this budget
        assertTrue(manager.awaitTermination(15000L).getData());

        try {
            assertEquals(0, manager.getActiveRunCount(), "the abandoned run must be rolled out of activeRuns");
            assertEquals(1, listener.workloadFinishedCount.get(), "abandon must emit exactly one onWorkloadFinished");
            assertNotNull(listener.workloadResult);
            assertEquals(WorkloadOutcome.ABANDONED, listener.workloadResult.getOutcome());
            assertEquals("cancellation-abandoned", listener.workloadResult.getErrorMessage());
            assertEquals(0, listener.taskFinishedCount.get(), "the suppressed per-task notification must not fire");

            // escalation sequence — the interrupt escalation ran BEFORE the
            // force-finalize and the zombie swallowed it
            assertTrue(stubborn.getInterruptCount() >= 1, "the watchdog must escalate interruptThreads=true before abandoning");
            assertTrue(stubborn.getLastInterruptNanos() > 0L && stubborn.getLastInterruptNanos() < listener.getWorkloadFinishedNanos(),
                "interrupt escalation must precede the workload-finished notification");
        }
        finally {
            // release the zombie — its late completion loses every
            // exactly-once claim and must not emit a second event
            releaseLatch.countDown();
        }

        assertTrue(stubborn.awaitFinished(10L, TimeUnit.SECONDS), "straggler task never released");
        Thread.sleep(200L);

        assertEquals(1, listener.workloadFinishedCount.get(), "the late-draining zombie must not re-notify");
        assertEquals(0, listener.taskFinishedCount.get());
        assertTrue(manager.awaitTermination(5000L).getData());
    }

    // ABANDON WATCHDOG (ki-11/D5) — a cooperative cancel answered inside
    // the timeout window finalizes normally (CANCELLED) and the watchdog
    // never escalates
    @Test
    public void testAbandonWatchdogDoesNotFireBeforeTimeout() throws Exception {
        ExecutionManagerModule manager = newManager(newAbandonExecutionModule(ExecutionFailurePolicy.FAIL_FAST.ordinal(), 5000L));
        FakeTask cancellable = new FakeTask("cooperative-cancel", 10000L);
        FakeWorkload workload = new FakeWorkload("wl-abandon-coop", cancellable);
        FakeListener listener = new FakeListener();

        assertTrue(manager.registerWorkload(workload).getSuccess());
        assertTrue(manager.addRunListener("wl-abandon-coop", listener).getSuccess());

        ProcessingResult<String> runResult = manager.runWorkload("wl-abandon-coop");
        assertTrue(runResult.getSuccess());

        assertTrue(cancellable.startedLatch.await(10L, TimeUnit.SECONDS), "task never started");
        assertTrue(manager.requestWorkloadCancellation(runResult.getData(), "test-coop").getSuccess());
        assertTrue(manager.awaitTermination(15000L).getData());

        assertEquals(1, listener.workloadFinishedCount.get());
        assertEquals(WorkloadOutcome.CANCELLED, listener.workloadResult.getOutcome());
        assertNotEquals("cancellation-abandoned", listener.workloadResult.getErrorMessage());
        assertEquals(1, listener.taskFinishedCount.get(), "the cooperative path still notifies the task run");
        assertEquals(0, manager.getActiveRunCount());
    }

    // ABANDON WATCHDOG (ki-11/D5) — FAIL_FAST sibling cancels are covered
    // by the same mechanism: a parallel sibling stuck inside processTask
    // after a sibling failure is abandoned through the workload token
    @Test
    public void testAbandonWatchdogCoversFailFastSiblingCancel() throws Exception {
        ExecutionManagerModule manager = newManager(newAbandonExecutionModule(ExecutionFailurePolicy.FAIL_FAST.ordinal(), 200L));

        CountDownLatch failGate = new CountDownLatch(1);
        CountDownLatch stubbornRelease = new CountDownLatch(1);
        StubbornTask stubborn = new StubbornTask("failfast-stubborn", stubbornRelease);
        GateThenFailTask failing = new GateThenFailTask("failfast-failing", failGate);
        FakeWorkload workload = new FakeWorkload("wl-abandon-failfast", new FakeWorkloadConfig(4), stubborn, failing);
        FakeListener listener = new FakeListener();

        assertTrue(manager.registerWorkload(workload).getSuccess());
        assertTrue(manager.addRunListener("wl-abandon-failfast", listener).getSuccess());

        ProcessingResult<String> runResult = manager.runWorkload("wl-abandon-failfast");
        assertTrue(runResult.getSuccess());

        // deterministic overlap — the stubborn sibling is inside
        // processTask before the failing sibling is released to fail
        assertTrue(stubborn.awaitEntered(10L, TimeUnit.SECONDS), "stubborn sibling never started");
        failGate.countDown();

        // the run can only finalize while the stubborn sibling is still
        // blocked through the abandon watchdog — a normal FAIL_FAST
        // completion is impossible until it exits
        assertTrue(manager.awaitTermination(20000L).getData());

        try {
            assertEquals(0, manager.getActiveRunCount(), "the abandoned run must be rolled out of activeRuns");
            assertEquals(1, listener.workloadFinishedCount.get(), "FAIL_FAST abandon must emit exactly one onWorkloadFinished");
            assertNotNull(listener.workloadResult);
            assertEquals(WorkloadOutcome.ABANDONED, listener.workloadResult.getOutcome());
            // the aggregated errorMessage names the first recorded task
            // error — the forced "cancellation-abandoned" reason lands on
            // the still-open slots (same masking rule as shutdown)
            assertEquals("gated failure on purpose.", listener.workloadResult.getErrorMessage());
            assertEquals(1, listener.taskFinishedCount.get(), "only the failing sibling may notify; the abandoned sibling's event is suppressed");
            assertTrue(stubborn.getInterruptCount() >= 1, "the FAIL_FAST abandon must escalate interruptThreads=true");
        }
        finally {
            stubbornRelease.countDown();
        }

        assertTrue(stubborn.awaitFinished(10L, TimeUnit.SECONDS), "straggler task never released");
        Thread.sleep(200L);

        assertEquals(1, listener.workloadFinishedCount.get(), "the late-draining zombie must not re-notify");
        assertEquals(1, listener.taskFinishedCount.get());
        assertTrue(manager.awaitTermination(5000L).getData());
    }

    // HELPERS — private
    private static ExecutionManagerModule newCycleCapableManager() {
        ExecutionModule executionModule = newExecutionModule(ExecutionFailurePolicy.FAIL_FAST.ordinal());
        ModuleManager.setExecutionModule(executionModule);

        WorkerPoolInt workerPool = new ExecutionWorkerPoolModule(executionModule);
        CREATED_POOLS.add(workerPool);

        List<ExecutionStrategyInt> strategies = new ArrayList<>();
        strategies.add(new BatchDistributionStrategyModule(workerPool));
        strategies.add(new PartitioningStrategyModule(workerPool));

        List<TaskSchedulerInt> taskSchedulers = new ArrayList<>();
        taskSchedulers.add(new SequentialTaskSchedulerModule(workerPool));
        taskSchedulers.add(new ParallelTaskSchedulerModule(workerPool));

        ExecutionSchedulerInt scheduler = new ExecutionSchedulerModule(strategies, taskSchedulers);

        List<LxDataStrategyInt> dataStrategies = new ArrayList<>();
        dataStrategies.add(new CopyPerTaskDataStrategyModule());
        dataStrategies.add(new SharedReadOnlyDataStrategyModule());
        dataStrategies.add(new SharedMutableDataStrategyModule());
        dataStrategies.add(new ReloadPerTaskDataStrategyModule());

        CycleControllerInt cycleController = new CycleControllerModule(dataStrategies);
        ConfigurationResolverInt resolver = new ExecutionProfileResolverModule();

        return new ExecutionManagerModule(workerPool, scheduler, cycleController, resolver);
    }

    // FAKE WORKLOAD / TASK / LISTENER / CONFIGS / SOURCE
    private static class FakeWorkload implements LxWorkloadInt {

        private final String workloadId;
        private final LxWorkloadConfigurationInt configuration;
        private final List<LxTaskInt> tasks;
        private final boolean fetchFails;

        public FakeWorkload(
            String workloadId,
            LxTaskInt... tasks
        ) {
            this(workloadId, null, false, tasks);
        }

        public FakeWorkload(
            String workloadId,
            boolean fetchFails,
            LxTaskInt... tasks
        ) {
            this(workloadId, null, fetchFails, tasks);
        }

        public FakeWorkload(
            String workloadId,
            LxWorkloadConfigurationInt configuration,
            LxTaskInt... tasks
        ) {
            this(workloadId, configuration, false, tasks);
        }

        private FakeWorkload(
            String workloadId,
            LxWorkloadConfigurationInt configuration,
            boolean fetchFails,
            LxTaskInt... tasks
        ) {
            this.workloadId = workloadId;
            this.configuration = configuration;
            this.fetchFails = fetchFails;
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
            if (this.fetchFails)
                return ProcessingResult.error(LogStatus.ERROR, "fetchTasks failed on purpose.");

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
        private final boolean alwaysFails;
        private final long sleepMillis;
        private final int succeedOnAttempt;
        private final AtomicInteger processCalls;
        private final CountDownLatch startedLatch;

        public FakeTask(
            String taskId
        ) {
            this(taskId, false, 0L, 1);
        }

        public FakeTask(
            String taskId,
            long sleepMillis
        ) {
            this(taskId, false, sleepMillis, 1);
        }

        public FakeTask(
            String taskId,
            boolean alwaysFails
        ) {
            this(taskId, alwaysFails, 0L, 1);
        }

        public FakeTask(
            String taskId,
            int succeedOnAttempt
        ) {
            this(taskId, false, 0L, succeedOnAttempt);
        }

        private FakeTask(
            String taskId,
            boolean alwaysFails,
            long sleepMillis,
            int succeedOnAttempt
        ) {
            this.taskId = taskId;
            this.alwaysFails = alwaysFails;
            this.sleepMillis = sleepMillis;
            this.succeedOnAttempt = succeedOnAttempt;
            this.processCalls = new AtomicInteger(0);
            this.startedLatch = new CountDownLatch(1);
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
            int attempt = this.processCalls.incrementAndGet();
            this.startedLatch.countDown();

            if (this.sleepMillis > 0L) {
                long deadline = System.currentTimeMillis() + this.sleepMillis;

                while (System.currentTimeMillis() < deadline) {
                    if (context.getTaskCancellationToken() != null
                        && !context.getTaskCancellationToken().checkpoint("fake-task-sleep"))
                        return ProcessingResult.error(LogStatus.WARNING, "cancelled during sleep.");

                    try {
                        Thread.sleep(25L);
                    }
                    catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return ProcessingResult.error(LogStatus.WARNING, "interrupted during sleep.");
                    }
                }
            }

            if (this.alwaysFails)
                return ProcessingResult.error(LogStatus.ERROR, "task failed on purpose.");

            if (attempt < this.succeedOnAttempt)
                return ProcessingResult.error(LogStatus.ERROR, "flaky failure on attempt [" + attempt + "].");

            return ProcessingResult.success(true);
        }
    }

    private static class FakeCycleTask implements LxTaskInt, LxCycleProcessorInt {

        private final String taskId;
        private final LxTaskConfigurationInt configuration;
        private final AtomicInteger cycleCalls;

        public FakeCycleTask(
            String taskId,
            int maxCycles
        ) {
            this.taskId = taskId;
            this.configuration = new FakeTaskConfig(maxCycles);
            this.cycleCalls = new AtomicInteger(0);
        }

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
            this.cycleCalls.incrementAndGet();
            return ProcessingResult.success(true);
        }
    }

    private static class FakeListener implements LxExecutionListenerInt {

        private final AtomicInteger taskFinishedCount;
        private final AtomicInteger workloadFinishedCount;
        private final List<TaskRunResult> taskResults;
        private volatile WorkloadRunResult workloadResult;
        private volatile long workloadFinishedNanos;
        private final CountDownLatch workloadLatch;

        public FakeListener() {
            this.taskFinishedCount = new AtomicInteger(0);
            this.workloadFinishedCount = new AtomicInteger(0);
            this.taskResults = new CopyOnWriteArrayList<>();
            this.workloadFinishedNanos = 0L;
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
            this.workloadFinishedNanos = System.nanoTime();
            this.workloadLatch.countDown();
        }

        public long getWorkloadFinishedNanos() { return this.workloadFinishedNanos; }
    }

    private static class FakeTaskConfig implements LxTaskConfigurationInt {

        private final LxDataConfigurationInt data;
        private final LxCycleConfigurationInt cycle;

        public FakeTaskConfig(
            int maxCycles
        ) {
            this.data = new FakeDataConfig();
            this.cycle = new FakeCycleConfig(maxCycles);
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

    private static class FakeDataConfig implements LxDataConfigurationInt {

        @Override
        public DataStrategyType getDataStrategy() { return DataStrategyType.COPY_PER_TASK; }
        @Override
        public String getSourceId() { return "fake-source"; }
        @Override
        public LxDataSourceInt getSource() { return new FakeDataSource(); }
        @Override
        public boolean isReloadPerTask() { return false; }
        @Override
        public boolean isReloadPerCycle() { return false; }
        @Override
        public boolean isDataReusedAcrossTasks() { return false; }
        @Override
        public ProcessingResult<Boolean> validate() {
            return ProcessingResult.success(true);
        }
    }

    private static class FakeCycleConfig implements LxCycleConfigurationInt {

        private final long maxCycles;

        public FakeCycleConfig(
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

    private static class FakeDataSource implements LxDataSourceInt {

        @Override
        public String getSourceId() { return "fake-source"; }
        @Override
        public ProcessingResult<Object> load() {
            return ProcessingResult.success(new Object());
        }
        @Override
        public ProcessingResult<Object> copyData(
            Object source
        ) {
            return ProcessingResult.success(source == null ? new Object() : source);
        }
        @Override
        public ProcessingResult<Object> reload() {
            return ProcessingResult.success(new Object());
        }
        @Override
        public ProcessingResult<Boolean> validateSource(
            Object data
        ) {
            return ProcessingResult.success(data != null);
        }
    }

    // blocks inside fetchTasks until the test releases the latch so
    // unregisterWorkload can interleave between the registry lookup
    // and run admission deterministically (hard-A TOCTOU probe)
    private static class BlockingFetchWorkload implements LxWorkloadInt {

        private final String workloadId;
        private final CountDownLatch fetchEntered;
        private final CountDownLatch fetchRelease;
        private final List<LxTaskInt> tasks;

        public BlockingFetchWorkload(
            String workloadId,
            CountDownLatch fetchEntered,
            CountDownLatch fetchRelease,
            LxTaskInt... tasks
        ) {
            this.workloadId = workloadId;
            this.fetchEntered = fetchEntered;
            this.fetchRelease = fetchRelease;
            this.tasks = new ArrayList<>();

            for (int i = 0; i < tasks.length; i++)
                this.tasks.add(tasks[i]);
        }

        @Override
        public String getWorkloadId() { return this.workloadId; }
        @Override
        public String getWorkloadName() { return "Blocking Fetch Workload " + this.workloadId; }
        @Override
        public ProcessingResult<List<LxTaskInt>> fetchTasks() {
            this.fetchEntered.countDown();

            try {
                if (!this.fetchRelease.await(20L, TimeUnit.SECONDS))
                    return ProcessingResult.error(LogStatus.WARNING, "fetch release latch timed out.");
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return ProcessingResult.error(LogStatus.WARNING, "interrupted while blocked in fetchTasks.");
            }

            return ProcessingResult.success(new ArrayList<>(this.tasks));
        }
        @Override
        public LxWorkloadConfigurationInt getConfiguration() { return null; }
        @Override
        public ProcessingResult<Boolean> validate() {
            return ProcessingResult.success(true);
        }
    }

    // blocks inside processTask until the test releases the latch so
    // concurrent admissions overlap deterministically
    private static class BlockingTask implements LxTaskInt, LxTaskProcessorInt {

        private final String taskId;
        private final CountDownLatch releaseLatch;
        private final AtomicInteger processCalls;

        public BlockingTask(
            String taskId,
            CountDownLatch releaseLatch
        ) {
            this.taskId = taskId;
            this.releaseLatch = releaseLatch;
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

            try {
                if (!this.releaseLatch.await(20L, TimeUnit.SECONDS))
                    return ProcessingResult.error(LogStatus.WARNING, "release latch timed out.");
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return ProcessingResult.error(LogStatus.WARNING, "interrupted while blocked.");
            }

            return ProcessingResult.success(true);
        }
    }

    // parks inside processTask until the test releases the latch and
    // SWALLOWS interrupts — models a shutdown straggler that survives
    // the escalation phase so requestGlobalShutdown reaches
    // forceFinalizeRun while the worker is still in flight
    private static class StubbornTask implements LxTaskInt, LxTaskProcessorInt {

        private final String taskId;
        private final CountDownLatch releaseLatch;
        private final CountDownLatch enteredLatch;
        private final CountDownLatch finishedLatch;
        private final AtomicInteger processCalls;
        private final AtomicInteger interruptCount;
        private volatile long lastInterruptNanos;

        public StubbornTask(
            String taskId,
            CountDownLatch releaseLatch
        ) {
            this.taskId = taskId;
            this.releaseLatch = releaseLatch;
            this.enteredLatch = new CountDownLatch(1);
            this.finishedLatch = new CountDownLatch(1);
            this.processCalls = new AtomicInteger(0);
            this.interruptCount = new AtomicInteger(0);
            this.lastInterruptNanos = 0L;
        }

        public boolean awaitEntered(
            long timeout,
            TimeUnit unit
        ) throws InterruptedException {
            return this.enteredLatch.await(timeout, unit);
        }

        public boolean awaitFinished(
            long timeout,
            TimeUnit unit
        ) throws InterruptedException {
            return this.finishedLatch.await(timeout, unit);
        }

        public int getInterruptCount() { return this.interruptCount.get(); }
        public long getLastInterruptNanos() { return this.lastInterruptNanos; }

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
            this.enteredLatch.countDown();

            long deadline = System.currentTimeMillis() + 30000L;

            while (System.currentTimeMillis() < deadline) {
                try {
                    if (this.releaseLatch.await(50L, TimeUnit.MILLISECONDS))
                        break;
                }
                catch (InterruptedException e) {
                    // swallow and keep waiting on the latch — interrupt
                    // escalation must not release this straggler; the
                    // counter/timestamp let the abandon-watchdog tests
                    // prove the escalation ran BEFORE force-finalize
                    this.interruptCount.incrementAndGet();
                    this.lastInterruptNanos = System.nanoTime();
                }
            }

            this.finishedLatch.countDown();
            return ProcessingResult.success(true);
        }
    }

    // parks inside processTask until the test opens the gate, then
    // fails — gives the FAIL_FAST abandon test a deterministic sibling
    // failure AFTER the stubborn task is already in flight
    private static class GateThenFailTask implements LxTaskInt, LxTaskProcessorInt {

        private final String taskId;
        private final CountDownLatch gate;

        public GateThenFailTask(
            String taskId,
            CountDownLatch gate
        ) {
            this.taskId = taskId;
            this.gate = gate;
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
                if (!this.gate.await(20L, TimeUnit.SECONDS))
                    return ProcessingResult.error(LogStatus.WARNING, "gate timed out.");
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return ProcessingResult.error(LogStatus.WARNING, "interrupted while gated.");
            }

            return ProcessingResult.error(LogStatus.ERROR, "gated failure on purpose.");
        }
    }

    // workload-level parallelism wish — maxParallelTasks resolves to
    // BATCH_DISTRIBUTION so the FAIL_FAST sibling is genuinely in flight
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

    // delegates to a real scheduler but throws once from
    // scheduleWorkload to force the post-registration escape the
    // admission rollback must absorb
    private static class EscapingScheduler implements ExecutionSchedulerInt {

        private final ExecutionSchedulerInt delegate;
        private final AtomicBoolean escapeArmed;

        public EscapingScheduler(
            ExecutionSchedulerInt delegate
        ) {
            this.delegate = delegate;
            this.escapeArmed = new AtomicBoolean(true);
        }

        @Override
        public ProcessingResult<Boolean> scheduleWorkload(
            WorkloadRun run,
            LxWorkloadContextInt workloadContext
        ) {
            if (this.escapeArmed.compareAndSet(true, false))
                throw new RuntimeException("schedule escape on purpose.");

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
    }
}
