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
    // active-run slot back: counters stay clean, no consumer notification
    // fires, and with MAX_WORKLOADS=1 a subsequent legitimate run succeeds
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
        assertEquals(0, listener.workloadFinishedCount.get(), "the rollback must not fire consumer notifications");
        assertTrue(manager.awaitTermination(5000L).getData());

        // the leaked-slot regression: with MAX_WORKLOADS=1 the slot must
        // have been released, so a legitimate run is still admitted
        assertTrue(manager.runWorkloadSync("wl-escape").getSuccess(), "a subsequent run must be admitted after the rollback");
        assertTrue(manager.awaitTermination(5000L).getData());
        assertEquals(1, listener.workloadFinishedCount.get(), "only the legitimate run notifies consumers");
        assertEquals(0, manager.getActiveRunCount());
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
        private final List<LxTaskInt> tasks;
        private final boolean fetchFails;

        public FakeWorkload(
            String workloadId,
            LxTaskInt... tasks
        ) {
            this(workloadId, false, tasks);
        }

        public FakeWorkload(
            String workloadId,
            boolean fetchFails,
            LxTaskInt... tasks
        ) {
            this.workloadId = workloadId;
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
        public LxWorkloadConfigurationInt getConfiguration() { return null; }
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
