package io.github.dp3510.core.execution;

// java
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
// core
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.RegistryBootstrapModule;
import io.github.dp3510.core.execution.models.ExecutionFailurePolicy;
import io.github.dp3510.core.execution.models.WorkloadOutcome;
import io.github.dp3510.core.execution.models.WorkloadRunResult;
import io.github.dp3510.core.execution.spi.ConfigurationResolverInt;
import io.github.dp3510.core.execution.spi.CycleControllerInt;
import io.github.dp3510.core.execution.spi.ExecutionSchedulerInt;
import io.github.dp3510.core.execution.spi.ExecutionStrategyInt;
import io.github.dp3510.core.execution.spi.TaskSchedulerInt;
import io.github.dp3510.core.execution.spi.WorkerPoolInt;
import io.github.dp3510.core.fault.ModuleFaultSupport;
import io.github.dp3510.core.fault.modules.FakeExecutionListener;
import io.github.dp3510.core.fault.modules.RecordingProgressController;
import io.github.dp3510.core.interfaces.progress.LxProgressControllerInt;
import io.github.dp3510.core.interfaces.configuration.LxTaskConfigurationInt;
import io.github.dp3510.core.interfaces.configuration.LxWorkloadConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxDataStrategyInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionContextInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionManagerInt;
import io.github.dp3510.core.interfaces.execution.LxTaskInt;
import io.github.dp3510.core.interfaces.execution.LxTaskProcessorInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadInt;
import io.github.dp3510.core.interfaces.performance.LxPerformanceMonitorInt;
import io.github.dp3510.core.interfaces.lifecycle.LxTeardownInt;
import io.github.dp3510.core.interfaces.lifecycle.TeardownOwnership;
import io.github.dp3510.core.interfaces.registry.LxRegistryManagerInt;
import io.github.dp3510.core.interfaces.registry.RegistryBootstrapPhase;
import io.github.dp3510.core.lifecycle.CoreLifecycleState;
import io.github.dp3510.core.lifecycle.CoreLifecycleStatus;
import io.github.dp3510.core.lifecycle.ShutdownControllerModule;
import io.github.dp3510.core.lifecycle.ShutdownHandler;
import io.github.dp3510.core.modules.ExecutionModule;
import io.github.dp3510.core.registry.RegistryModule;
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.tools.debugging.FileLoggingControllerModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
// own

// mat-09f leg 9f-2 — shutdown-under-load. N concurrent real-engine
// workloads (latch-gated cooperative + interrupt-swallowing stragglers)
// are in flight when ShutdownControllerModule.shutdown runs: the drain
// must run FIRST (activeRuns already empty when the performance monitor
// stops), every workload+task notification must fire exactly once
// (ki-02/ki-09 CAS), stragglers must be force-finalized inside the drain
// budget, the worker pool must stop with no surviving execution-worker-*
// threads, repeated shutdown must stay idempotent under load (ki-07),
// and concurrent shutdown callers must see exactly one claimed sequence.
// Scale is bounded by the hardware: the worker-pool ceiling is
// min(MAX_CONCURRENCY, availableProcessors), so the workload count is
// clamped to what the pool can actually run concurrently — the test
// stays deterministic on small CI boxes.
@Tag("concurrency")
public class ShutdownUnderLoadTest {

    // VARIABLES
    private static final int MAX_LOAD_WORKLOADS = 12;
    private static final long DRAIN_BUDGET_MS = 800L;
    private static final long AWAIT_BOUND_SECONDS = 20L;

    private final List<WorkerPoolInt> createdPools = new CopyOnWriteArrayList<>();
    private final ExecutionModule originalExecutionModule = ModuleManager.getExecutionModule();
    private final LxExecutionManagerInt originalExecutionManager = ModuleManager.getModule(LxExecutionManagerInt.class);
    private final LxPerformanceMonitorInt originalPerformanceMonitor = ModuleManager.getPerformanceMonitor();
    private final FileLoggingControllerModule originalFileLoggingControllerModule = ModuleManager.getFileLoggingControllerModule();
    private final CoreLifecycleStatus originalLifecycleStatus = ModuleManager.getCoreLifecycleStatus();
    private LxProgressControllerInt originalProgressController;

    // CONSTRUCTORS
    public ShutdownUnderLoadTest(

    ) {
    }

    // LIFECYCLE
    @BeforeEach
    public void isolateShutdownState() {
        ShutdownControllerModule.resetToDefault();
        ModuleManager.removeModule(LxExecutionManagerInt.class);

        this.originalProgressController = ModuleFaultSupport.captureProgressController();
        ModuleFaultSupport.installProgressController(new RecordingProgressController());
    }

    @AfterEach
    public void restoreRuntimeState() {
        ShutdownControllerModule.resetToDefault();

        // the real shutdown sequence's teardown walk stops EVERY
        // registered LxTeardownInt/LxStoppableInt module — including the
        // seeded shared SecretManagerModule/TokenManagerModule whose
        // stop() is irreversible (STOPPED latches forever). Tests 1-2 do
        // not reset inside the test body, so without this reseed a later
        // class (e.g. ColdStartBootstrapTest) would observe a dead
        // secret store; resetForTests restores the post-seed baseline
        // before the per-slot restores below re-apply the originals
        ModuleManager.resetForTests();

        for (int i = 0; i < this.createdPools.size(); i++)
            this.createdPools.get(i).shutdown(1000L);

        this.createdPools.clear();

        ModuleManager.removeModule(LxExecutionManagerInt.class);

        if (this.originalExecutionManager != null)
            ModuleManager.addModule(LxExecutionManagerInt.class, this.originalExecutionManager);

        ModuleManager.setExecutionModule(this.originalExecutionModule != null ? this.originalExecutionModule : new ExecutionModule());
        ModuleManager.setPerformanceMonitor(this.originalPerformanceMonitor);
        ModuleManager.setFileLoggingControllerModule(this.originalFileLoggingControllerModule);

        if (this.originalLifecycleStatus != null)
            ModuleManager.setCoreLifecycleStatusForTests(this.originalLifecycleStatus.getState(), this.originalLifecycleStatus.getMessage());
        else
            ModuleManager.setCoreLifecycleStatusForTests(CoreLifecycleState.NOT_STARTED, "Core was not started.");

        ModuleFaultSupport.restoreProgressController(this.originalProgressController);
    }

    // TESTS
    // N workloads mid-flight -> ShutdownControllerModule.shutdown: drain
    // first, exactly-once terminal notifications, stragglers
    // force-finalized, pool fully stopped, ki-07 idempotent re-entry
    @Test
    public void testShutdownUnderLoadDrainsExactlyOnceAndStopsPool() throws Exception {
        LoadedEngine engine = startLoadedEngine();

        long startNanos = System.nanoTime();
        ProcessingResult<Boolean> shutdownResult = ShutdownControllerModule.shutdown(0);
        long shutdownElapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);

        assertTrue(shutdownResult.getSuccess(), shutdownResult.getMessage());
        assertTrue(shutdownElapsedMillis < 30000L, "shutdown under load must stay bounded, took [" + shutdownElapsedMillis + "] ms.");

        // drain-first ordering: the monitor stop step runs AFTER the
        // execution drain — activeRuns must already be empty inside it
        assertEquals(1, engine.monitor.stopCount.get(), "the monitor stop step must run exactly once.");
        assertEquals(0, engine.monitor.activeRunsAtStop, "the execution drain must complete before the performance monitor stops.");
        assertEquals(1, engine.handlerExitCount.get(), "the exit handler must run exactly once.");

        // exactly-once terminal notifications per workload run
        int cooperativeFinished = 0;
        int stragglerFinished = 0;

        for (int i = 0; i < engine.listeners.length; i++) {
            FakeExecutionListener listener = engine.listeners[i];
            WorkloadRunResult workloadResult = listener.getWorkloadResult();

            assertEquals(1, listener.getWorkloadFinishedCount(), "workload [" + i + "] must notify onWorkloadFinished exactly once.");
            assertNotNull(workloadResult);

            if (i < engine.cooperativeCount) {
                cooperativeFinished++;
                assertEquals(WorkloadOutcome.CANCELLED, workloadResult.getOutcome(), "cooperative workload [" + i + "] must finalize CANCELLED.");
                assertEquals(1, listener.getTaskFinishedCount(), "the cooperatively cancelled task [" + i + "] still notifies its task run once.");
            }
            else {
                stragglerFinished++;
                assertEquals(WorkloadOutcome.ABANDONED, workloadResult.getOutcome(), "straggler workload [" + i + "] must finalize ABANDONED (b-04 — declared terminal, worker possibly live).");
                assertEquals("shutdown-drain-exceeded", workloadResult.getErrorMessage());
                assertEquals(0, listener.getTaskFinishedCount(), "the force-finalized straggler task [" + i + "] notification is suppressed.");
            }
        }

        assertEquals(engine.cooperativeCount, cooperativeFinished);
        assertEquals(engine.stragglerCount, stragglerFinished);

        assertEquals(0, engine.manager.getActiveRunCount(), "no run may stay tracked after the drain.");
        // b-05 — force-finalized stragglers stay observable as ABANDONED
        // snapshots through the bounded abandoned-run registry (active
        // runs are empty; only the abandoned audit entries remain)
        List<io.github.dp3510.core.execution.models.WorkloadStateSnapshot> postShutdownStates = engine.manager.fetchWorkloadStates().getData();
        assertEquals(engine.stragglerCount, postShutdownStates.size(), "only the abandoned stragglers may remain observable after the drain.");

        for (int i = 0; i < postShutdownStates.size(); i++)
            assertEquals(io.github.dp3510.core.execution.models.ExecutionLifecycleState.ABANDONED, postShutdownStates.get(i).getState());
        assertTrue(engine.manager.awaitTermination(5000L).getData());
        assertFalse(ModuleManager.isOutOfMemoryDetected(), "shutdown under load must not trip the degraded-mode flag.");

        // release the stragglers — their late completions must not emit
        // a second notification (shared CAS claims), then the pool must
        // drain to zero surviving execution-worker-* threads
        engine.releaseAll();
        assertTrue(engine.awaitStragglersFinished(AWAIT_BOUND_SECONDS), "straggler tasks never released.");
        assertTrue(awaitNoWorkerThreads(10000L), "execution-worker-* threads survived the pool shutdown.");

        for (int i = 0; i < engine.listeners.length; i++)
            assertEquals(1, engine.listeners[i].getWorkloadFinishedCount(), "late straggler drain must not re-notify workload [" + i + "].");

        // ki-07 idempotency under load: manager-level re-shutdown and the
        // controller-level second call both return without re-running
        assertTrue(engine.manager.requestGlobalShutdown(100L).getSuccess());

        ProcessingResult<Boolean> secondShutdown = ShutdownControllerModule.shutdown(9);
        assertSame(shutdownResult, secondShutdown, "a completed shutdown must return the stored result verbatim.");
        assertEquals(1, engine.handlerExitCount.get(), "the exit handler must not run twice.");
        assertEquals(1, engine.monitor.stopCount.get(), "the monitor stop step must not run twice.");
    }

    // N workloads mid-flight + M concurrent shutdown() callers: exactly
    // one claims and runs the sequence, the others get the in-progress
    // result — the load does not weaken the D9 re-entry guard (ki-07)
    @Test
    public void testConcurrentShutdownCallersUnderLoadExecuteSequenceOnce() throws Exception {
        LoadedEngine engine = startLoadedEngine();

        // park the claiming shutdown inside the monitor stop step so the
        // racing callers deterministically hit the in-progress guard —
        // same rendezvous seam ShutdownControllerModuleTest uses
        engine.monitor.stopEnteredLatch = new CountDownLatch(1);
        engine.monitor.stopReleaseLatch = new CountDownLatch(1);

        final int callerCount = 4;
        final CountDownLatch callersReady = new CountDownLatch(callerCount);
        final CountDownLatch callersDone = new CountDownLatch(callerCount - 1);
        final List<ProcessingResult<Boolean>> results = new CopyOnWriteArrayList<>();

        Thread[] callers = new Thread[callerCount];

        for (int i = 0; i < callerCount; i++) {
            callers[i] = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        callersReady.countDown();
                        results.add(ShutdownControllerModule.shutdown(0));
                    }
                    finally {
                        callersDone.countDown();
                    }
                }
            });
            callers[i].start();
        }

        try {
            assertTrue(callersReady.await(AWAIT_BOUND_SECONDS, TimeUnit.SECONDS), "shutdown callers never started.");
            assertTrue(engine.monitor.stopEnteredLatch.await(AWAIT_BOUND_SECONDS, TimeUnit.SECONDS), "the claiming shutdown never reached the monitor stop step.");
            assertTrue(callersDone.await(AWAIT_BOUND_SECONDS, TimeUnit.SECONDS), "the non-claiming shutdown callers did not return the in-progress result.");
        }
        finally {
            engine.monitor.stopReleaseLatch.countDown();
        }

        for (int i = 0; i < callerCount; i++)
            callers[i].join(15000L);

        int completedCount = 0;
        int inProgressCount = 0;

        for (int i = 0; i < results.size(); i++) {
            assertNotNull(results.get(i));
            assertTrue(results.get(i).getSuccess());

            if (results.get(i).getLogStatus() == LogStatus.WARNING)
                inProgressCount++;
            else
                completedCount++;
        }

        assertEquals(callerCount, results.size());
        assertEquals(1, completedCount, "exactly one shutdown caller must complete the sequence.");
        assertEquals(callerCount - 1, inProgressCount, "every other caller must get the in-progress result.");

        // the shutdown body executed exactly once under load
        assertEquals(1, engine.monitor.stopCount.get());
        assertEquals(0, engine.monitor.activeRunsAtStop);
        assertEquals(1, engine.handlerExitCount.get());

        for (int i = 0; i < engine.listeners.length; i++)
            assertEquals(1, engine.listeners[i].getWorkloadFinishedCount(), "workload [" + i + "] must notify exactly once under concurrent shutdown.");

        assertEquals(0, engine.manager.getActiveRunCount());

        engine.releaseAll();
        engine.awaitStragglersFinished(AWAIT_BOUND_SECONDS);
        assertTrue(awaitNoWorkerThreads(10000L), "execution-worker-* threads survived the pool shutdown.");
    }

    // lifecycle-hardening a-05 — drain-window registry writes under
    // load: with a real registry manager + consumer store installed,
    // every cooperatively-cancelled task performs a consumer-store
    // write DURING the drain (before the slot-3 freeze) and the write
    // MUST succeed; after the sequence the store is frozen, the manager
    // is TERMINATED and reads stay live
    @Test
    public void testShutdownUnderLoadDrainWindowRegistryWritesLandBeforeFreeze() throws Exception {
        // hermetic registry state: drop any manager/store a previous
        // class may have left, then re-install the progress controller
        // the @BeforeEach probe registered (resetForTests reseeds a
        // fresh MODULE_STORE)
        ModuleManager.resetForTests();
        ModuleFaultSupport.installProgressController(new RecordingProgressController());

        RegistryBootstrapModule registryBootstrap = new RegistryBootstrapModule();
        assertTrue(registryBootstrap.processing().getSuccess(), "registry bootstrap must open the manager.");

        LxRegistryManagerInt registryManager = ModuleManager.getRegistryManager();
        assertNotNull(registryManager);

        RegistryModule drainStore = new RegistryModule("load-drain-store", false);
        assertTrue(registryManager.registerRegistry(drainStore).getSuccess());
        assertTrue(drainStore.register("load-drain", "pre-drain", "v").getSuccess());

        try {
            LoadedEngine engine = startLoadedEngine(drainStore);

            ProcessingResult<Boolean> shutdownResult = ShutdownControllerModule.shutdown(0);

            assertTrue(shutdownResult.getSuccess(), shutdownResult.getMessage());
            assertEquals(1, engine.monitor.stopCount.get(), "the monitor stop step must run exactly once.");
            assertEquals(0, engine.monitor.activeRunsAtStop, "the execution drain must complete before the performance monitor stops.");
            assertEquals(1, engine.handlerExitCount.get(), "the exit handler must run exactly once.");

            // every cooperatively-cancelled task wrote to the consumer
            // store DURING the drain — the slot-3 freeze had not run
            // yet, so all writes landed
            assertEquals(engine.cooperativeCount, engine.drainWriteResults.size(),
            "every cooperative task must attempt its drain-window registry write exactly once.");
            for (int i = 0; i < engine.drainWriteResults.size(); i++)
                assertEquals("true", engine.drainWriteResults.get(i), "drain-window consumer-store write [" + i + "] must succeed.");

            // post-slot-3 freeze: entry mutations denied, reads live,
            // manager TERMINATED — the drain itself was unaffected
            assertEquals(RegistryBootstrapPhase.TERMINATED, registryManager.getBootstrapPhase());
            assertTrue(drainStore.areMutationsTerminated());
            assertFalse(drainStore.register("load-drain", "post-freeze", "v").getSuccess());
            assertFalse(drainStore.remove("pre-drain").getSuccess());
            assertEquals("v", drainStore.get("pre-drain"));
            assertFalse(registryManager.registerRegistry(new RegistryModule("load-late-store", false)).getSuccess());
            assertNotNull(registryManager.getRegistry("load-drain-store"));

            engine.releaseAll();
            assertTrue(engine.awaitStragglersFinished(AWAIT_BOUND_SECONDS), "straggler tasks never released.");
            assertTrue(awaitNoWorkerThreads(10000L), "execution-worker-* threads survived the pool shutdown.");
        }
        finally {
            ModuleManager.resetForTests();
        }
    }

    // lifecycle-hardening b-07 — the full post-b-02 sequence under
    // load: drain -> teardown walk -> registry freeze -> logging.
    // Two LxTeardownInt probes are registered as keyed modules so the
    // walk discovers and stops them while workloads are in flight;
    // each probe records whether consumer-store mutations were already
    // terminated at stop() time — they must observe FALSE (the walk
    // runs BEFORE the slot-3 freeze) while the post-shutdown store is
    // frozen. Also asserts the walk's APP-before-CORE_INFRA ordering,
    // exactly-once probe stops, drain-first monitor ordering and the
    // exit handler — the no-deadlock/all-stops-invoked contract.
    @Test
    public void testShutdownUnderLoadTeardownWalkStopsCandidatesBeforeFreeze() throws Exception {
        ModuleManager.resetForTests();
        ModuleFaultSupport.installProgressController(new RecordingProgressController());

        RegistryBootstrapModule registryBootstrap = new RegistryBootstrapModule();
        assertTrue(registryBootstrap.processing().getSuccess(), "registry bootstrap must open the manager.");

        LxRegistryManagerInt registryManager = ModuleManager.getRegistryManager();
        assertNotNull(registryManager);

        RegistryModule drainStore = new RegistryModule("walk-drain-store", false);
        assertTrue(registryManager.registerRegistry(drainStore).getSuccess());
        assertTrue(drainStore.register("walk-drain", "pre-drain", "v").getSuccess());

        List<String> walkEvents = new CopyOnWriteArrayList<>();
        FreezeProbeModule appProbe = new FreezeProbeModule("app-probe", TeardownOwnership.APP, 0, drainStore, walkEvents);
        FreezeProbeModule infraProbe = new FreezeProbeModule("infra-probe", TeardownOwnership.CORE_INFRA, 5, drainStore, walkEvents);

        assertTrue(ModuleManager.addAdditionalModule("walk-probe-app", appProbe));
        assertTrue(ModuleManager.addAdditionalModule("walk-probe-infra", infraProbe));

        try {
            LoadedEngine engine = startLoadedEngine(drainStore);

            ProcessingResult<Boolean> shutdownResult = ShutdownControllerModule.shutdown(0);

            assertTrue(shutdownResult.getSuccess(), shutdownResult.getMessage());

            // drain -> walk -> freeze -> logging ordering evidence:
            // the monitor stop step still runs strictly after the
            // execution drain and the exit handler fires exactly once
            assertEquals(1, engine.monitor.stopCount.get(), "the monitor stop step must run exactly once.");
            assertEquals(0, engine.monitor.activeRunsAtStop, "the execution drain must complete before the performance monitor stops.");
            assertEquals(1, engine.handlerExitCount.get(), "the exit handler must run exactly once.");

            // the walk invoked BOTH candidates exactly once — no
            // deadlock, no skipped stop under load
            assertEquals(1, appProbe.stopCount.get(), "the APP teardown probe must be stopped exactly once.");
            assertEquals(1, infraProbe.stopCount.get(), "the CORE_INFRA teardown probe must be stopped exactly once.");

            // walk BEFORE freeze: at stop() time the consumer store was
            // still mutable — the slot-3 freeze had not run yet
            assertFalse(appProbe.mutationsTerminatedAtStop.get(),
                "the APP probe must observe the registry unfrozen — the teardown walk precedes the freeze slot.");
            assertFalse(infraProbe.mutationsTerminatedAtStop.get(),
                "the CORE_INFRA probe must observe the registry unfrozen — the teardown walk precedes the freeze slot.");

            // APP candidates stop before CORE_INFRA candidates
            int appIndex = walkEvents.indexOf("app-probe");
            int infraIndex = walkEvents.indexOf("infra-probe");
            assertTrue(appIndex >= 0 && infraIndex >= 0 && appIndex < infraIndex,
                "APP teardown candidates must stop before CORE_INFRA candidates; events [" + walkEvents + "]");

            // post-freeze truth: the consumer store is frozen and the
            // manager TERMINATED — identical to the a-05 contract
            assertEquals(RegistryBootstrapPhase.TERMINATED, registryManager.getBootstrapPhase());
            assertTrue(drainStore.areMutationsTerminated());
            assertFalse(drainStore.register("walk-drain", "post-freeze", "v").getSuccess());
            assertEquals("v", drainStore.get("pre-drain"));

            // every cooperative task's drain-window write still landed
            // — the freeze did not retroactively deny drain traffic
            assertEquals(engine.cooperativeCount, engine.drainWriteResults.size(),
                "every cooperative task must attempt its drain-window registry write exactly once.");
            for (int i = 0; i < engine.drainWriteResults.size(); i++)
                assertEquals("true", engine.drainWriteResults.get(i), "drain-window consumer-store write [" + i + "] must succeed.");

            engine.releaseAll();
            assertTrue(engine.awaitStragglersFinished(AWAIT_BOUND_SECONDS), "straggler tasks never released.");
            assertTrue(awaitNoWorkerThreads(10000L), "execution-worker-* threads survived the pool shutdown.");
        }
        finally {
            ModuleManager.removeAdditionalModule("walk-probe-app");
            ModuleManager.removeAdditionalModule("walk-probe-infra");
            ModuleManager.resetForTests();
        }
    }

    // HELPERS — private
    // builds the real engine composition (worker pool + scheduler + cycle
    // controller + resolver + manager) with N latch-gated workloads
    // already dispatched and in flight; returns the fixture for the test.
    // drainProbeStore (a-05, nullable) arms the cooperative tasks'
    // drain-window registry-write probe
    private LoadedEngine startLoadedEngine(

    ) throws Exception {
        return startLoadedEngine(null);
    }

    private LoadedEngine startLoadedEngine(
        RegistryModule drainProbeStore
    ) throws Exception {
        int processors = Runtime.getRuntime().availableProcessors();
        int workloadCount = Math.min(MAX_LOAD_WORKLOADS, Math.max(2, processors));
        int stragglerCount = Math.max(1, workloadCount / 4);
        int cooperativeCount = workloadCount - stragglerCount;

        ExecutionModule executionModule = new ExecutionModule(
            true,
            16,
            16,
            4,
            -1L,
            256,
            DRAIN_BUDGET_MS,
            ExecutionFailurePolicy.FAIL_FAST.ordinal(),
            true,
            250L,
            true,
            60000L
        );
        ModuleManager.setExecutionModule(executionModule);

        WorkerPoolInt workerPool = new ExecutionWorkerPoolModule(executionModule);
        this.createdPools.add(workerPool);

        List<ExecutionStrategyInt> strategies = new ArrayList<>();
        strategies.add(new BatchDistributionStrategyModule(workerPool));
        strategies.add(new PartitioningStrategyModule(workerPool));

        List<TaskSchedulerInt> taskSchedulers = new ArrayList<>();
        taskSchedulers.add(new SequentialTaskSchedulerModule(workerPool));
        taskSchedulers.add(new ParallelTaskSchedulerModule(workerPool));

        ExecutionSchedulerInt scheduler = new ExecutionSchedulerModule(strategies, taskSchedulers);
        CycleControllerInt cycleController = new CycleControllerModule(new ArrayList<LxDataStrategyInt>());
        ConfigurationResolverInt resolver = new ExecutionProfileResolverModule();

        ExecutionManagerModule manager = new ExecutionManagerModule(workerPool, scheduler, cycleController, resolver);

        // expose the manager on the typed slot the static shutdown path
        // reads; isolate the monitor/file-logging steps and save
        // everything for restore
        ModuleManager.addModule(LxExecutionManagerInt.class, manager);
        ModuleManager.setPerformanceMonitor(null);
        ModuleManager.setFileLoggingControllerModule(null);

        LoadedEngine engine = new LoadedEngine();
        engine.manager = manager;
        engine.workerPool = workerPool;
        engine.workloadCount = workloadCount;
        engine.cooperativeCount = cooperativeCount;
        engine.stragglerCount = stragglerCount;
        engine.allEntered = new CountDownLatch(workloadCount);
        engine.releaseAll = new CountDownLatch(1);
        engine.monitor = new RecordingLoadMonitor(engine.manager, engine.events);
        engine.handlerExitCount = new AtomicInteger(0);

        ModuleManager.setPerformanceMonitor(engine.monitor);
        ModuleManager.setFileLoggingControllerModule(null);

        final AtomicInteger exitCounter = engine.handlerExitCount;
        ShutdownControllerModule.setShutdownHandler(new ShutdownHandler() {
            @Override
            public void shutdown(
                int status
            ) {
                exitCounter.incrementAndGet();
                engine.events.add("handler-exit");
            }
        });

        engine.listeners = new FakeExecutionListener[workloadCount];
        engine.cooperativeTasks = new ArrayList<>();
        engine.stragglerTasks = new ArrayList<>();

        for (int i = 0; i < workloadCount; i++) {
            String workloadId = "wl-load-" + i;
            LxTaskInt task;

            if (i < cooperativeCount) {
                CooperativeLoadTask cooperative = new CooperativeLoadTask(workloadId + "-task", engine.allEntered, engine.releaseAll, drainProbeStore, engine.drainWriteResults);
                engine.cooperativeTasks.add(cooperative);
                task = cooperative;
            }
            else {
                StubbornLoadTask stubborn = new StubbornLoadTask(workloadId + "-task", engine.allEntered, engine.releaseAll);
                engine.stragglerTasks.add(stubborn);
                task = stubborn;
            }

            LoadWorkload workload = new LoadWorkload(workloadId, task);
            FakeExecutionListener listener = new FakeExecutionListener();

            assertTrue(manager.registerWorkload(workload).getSuccess());
            assertTrue(manager.addRunListener(workloadId, listener).getSuccess());

            engine.listeners[i] = listener;
        }

        for (int i = 0; i < workloadCount; i++) {
            ProcessingResult<String> runResult = manager.runWorkload("wl-load-" + i);
            assertTrue(runResult.getSuccess(), "workload [" + i + "] must dispatch: " + runResult.getMessage());
        }

        assertTrue(engine.allEntered.await(AWAIT_BOUND_SECONDS, TimeUnit.SECONDS),
        "not all [" + workloadCount + "] latch-gated tasks reached processTask — the pool ceiling must cover the load.");

        return engine;
    }

    private boolean awaitNoWorkerThreads(
        long timeoutMillis
    ) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis);

        while (System.nanoTime() < deadline) {
            boolean found = false;

            for (Thread thread : Thread.getAllStackTraces().keySet()) {
                if (thread.isAlive() && thread.getName() != null && thread.getName().startsWith("execution-worker-")) {
                    found = true;
                    break;
                }
            }

            if (!found)
                return true;

            Thread.sleep(50L);
        }

        return false;
    }

    // SUPPORT — engine fixture shared by both tests
    private static class LoadedEngine {

        public ExecutionManagerModule manager;
        public WorkerPoolInt workerPool;
        public RecordingLoadMonitor monitor;
        public FakeExecutionListener[] listeners;
        public List<CooperativeLoadTask> cooperativeTasks;
        public List<StubbornLoadTask> stragglerTasks;
        public List<String> events = new CopyOnWriteArrayList<>();
        public AtomicInteger handlerExitCount;
        public CountDownLatch allEntered;
        public CountDownLatch releaseAll;
        public int workloadCount;
        public int cooperativeCount;
        public int stragglerCount;
        // a-05 drain-window probe: one "true"/"false" entry per
        // cooperative task recording whether its consumer-store write
        // during the drain succeeded (slot-3 freeze must not have run)
        public final List<String> drainWriteResults = new CopyOnWriteArrayList<>();

        public void releaseAll(

        ) {
            this.releaseAll.countDown();
        }

        public boolean awaitStragglersFinished(
            long timeoutSeconds
        ) throws InterruptedException {
            for (int i = 0; i < this.stragglerTasks.size(); i++) {
                if (!this.stragglerTasks.get(i).awaitFinished(timeoutSeconds, TimeUnit.SECONDS))
                    return false;
            }

            return true;
        }
    }

    // SUPPORT — performance monitor that records the drain-first
    // ordering evidence (activeRuns inside stop()) and can park the
    // claiming shutdown for the concurrent-caller rendezvous
    private static class RecordingLoadMonitor implements LxPerformanceMonitorInt {

        private final ExecutionManagerModule manager;
        private final List<String> events;
        public volatile CountDownLatch stopEnteredLatch;
        public volatile CountDownLatch stopReleaseLatch;
        public volatile int activeRunsAtStop = -1;
        public AtomicInteger stopCount;
        public boolean active = true;

        public RecordingLoadMonitor(
            ExecutionManagerModule manager,
            List<String> events
        ) {
            this.manager = manager;
            this.events = events;
            this.stopCount = new AtomicInteger(0);
        }

        @Override
        public ProcessingResult<Boolean> start() {
            this.active = true;
            return ProcessingResult.success(LogStatus.INFO, "The test performance monitor was started.", true);
        }

        @Override
        public ProcessingResult<TerminalFooterLine> fetchMetricsRow(
            int terminalWidth
        ) {
            return ProcessingResult.error(LogStatus.ERROR, "The test performance monitor does not provide metrics rows.");
        }

        @Override
        public ProcessingResult<Boolean> stop() {
            this.stopCount.incrementAndGet();
            this.events.add("monitor-stop");
            this.activeRunsAtStop = this.manager.getActiveRunCount();

            CountDownLatch entered = this.stopEnteredLatch;
            CountDownLatch release = this.stopReleaseLatch;

            if (entered != null && release != null) {
                entered.countDown();

                try {
                    release.await();
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new RuntimeException("The test performance monitor stop was interrupted.", e);
                }
            }

            this.active = false;
            return ProcessingResult.success(LogStatus.INFO, "The test performance monitor was stopped.", true);
        }

        @Override
        public boolean isActive() { return this.active; }
    }

    // SUPPORT — cooperative task: parks on the shared release latch but
    // checkpoints the task cancellation token every slice, so the
    // global-shutdown cooperative cancel finalizes it as CANCELLED
    private static class CooperativeLoadTask implements LxTaskInt, LxTaskProcessorInt {

        private final String taskId;
        private final CountDownLatch allEntered;
        private final CountDownLatch releaseAll;
        private final RegistryModule drainProbeStore;
        private final List<String> drainWriteResults;

        public CooperativeLoadTask(
            String taskId,
            CountDownLatch allEntered,
            CountDownLatch releaseAll
        ) {
            this(taskId, allEntered, releaseAll, null, null);
        }

        public CooperativeLoadTask(
            String taskId,
            CountDownLatch allEntered,
            CountDownLatch releaseAll,
            RegistryModule drainProbeStore,
            List<String> drainWriteResults
        ) {
            this.taskId = taskId;
            this.allEntered = allEntered;
            this.releaseAll = releaseAll;
            this.drainProbeStore = drainProbeStore;
            this.drainWriteResults = drainWriteResults;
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
            this.allEntered.countDown();

            try {
                while (true) {
                    if (context.getTaskCancellationToken() != null
                    && !context.getTaskCancellationToken().checkpoint("cooperative-load-task")) {
                        // a-05 drain-window probe: the cooperative
                        // cancel runs INSIDE the drain, before the
                        // slot-3 registry freeze — a consumer-store
                        // write here must succeed; the result is
                        // recorded for the post-shutdown assertion
                        if (this.drainProbeStore != null && this.drainWriteResults != null) {
                            ProcessingResult<Boolean> writeResult = this.drainProbeStore.replace("load-drain", "write-" + this.taskId, this.taskId);
                            this.drainWriteResults.add(String.valueOf(writeResult != null && Boolean.TRUE.equals(writeResult.getSuccess())));
                        }

                        return ProcessingResult.error(LogStatus.WARNING, "cancelled during load wait.");
                    }

                    if (this.releaseAll.await(50L, TimeUnit.MILLISECONDS))
                        return ProcessingResult.success(true);
                }
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return ProcessingResult.error(LogStatus.WARNING, "interrupted during load wait.");
            }
        }
    }

    // SUPPORT — straggler task: swallows interrupts and ignores the
    // cancellation token until released, so the drain + interrupt
    // escalation cannot finish it and force-finalize owns the terminal
    // decision inside the drain budget
    private static class StubbornLoadTask implements LxTaskInt, LxTaskProcessorInt {

        private final String taskId;
        private final CountDownLatch allEntered;
        private final CountDownLatch releaseAll;
        private final CountDownLatch finishedLatch;
        private final AtomicInteger interruptCount;

        public StubbornLoadTask(
            String taskId,
            CountDownLatch allEntered,
            CountDownLatch releaseAll
        ) {
            this.taskId = taskId;
            this.allEntered = allEntered;
            this.releaseAll = releaseAll;
            this.finishedLatch = new CountDownLatch(1);
            this.interruptCount = new AtomicInteger(0);
        }

        public boolean awaitFinished(
            long timeout,
            TimeUnit unit
        ) throws InterruptedException {
            return this.finishedLatch.await(timeout, unit);
        }

        public int getInterruptCount() { return this.interruptCount.get(); }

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
            this.allEntered.countDown();

            long deadline = System.currentTimeMillis() + 30000L;

            while (System.currentTimeMillis() < deadline) {
                try {
                    if (this.releaseAll.await(50L, TimeUnit.MILLISECONDS))
                        break;
                }
                catch (InterruptedException e) {
                    // swallow — interrupt escalation must not release
                    // this straggler before force-finalize
                    this.interruptCount.incrementAndGet();
                }
            }

            this.finishedLatch.countDown();
            return ProcessingResult.success(true);
        }
    }

    // SUPPORT — b-07 teardown-walk probe: an LxTeardownInt keyed-module
    // candidate that records its stop() invocation and whether the
    // consumer store's mutations were already terminated at that
    // moment (must be FALSE — the walk precedes the freeze slot)
    private static class FreezeProbeModule implements LxTeardownInt {

        private final String name;
        private final TeardownOwnership ownership;
        private final int order;
        private final RegistryModule probeStore;
        private final List<String> events;
        public final AtomicInteger stopCount = new AtomicInteger(0);
        public final AtomicBoolean mutationsTerminatedAtStop = new AtomicBoolean(true);

        public FreezeProbeModule(
            String name,
            TeardownOwnership ownership,
            int order,
            RegistryModule probeStore,
            List<String> events
        ) {
            this.name = name;
            this.ownership = ownership;
            this.order = order;
            this.probeStore = probeStore;
            this.events = events;
        }

        @Override
        public ProcessingResult<Boolean> stop() {
            this.stopCount.incrementAndGet();
            this.mutationsTerminatedAtStop.set(this.probeStore.areMutationsTerminated());
            this.events.add(this.name);
            return ProcessingResult.success(LogStatus.INFO, "Freeze probe [" + this.name + "] stopped.", true);
        }

        @Override
        public TeardownOwnership teardownOwnership() { return this.ownership; }

        @Override
        public int teardownOrder() { return this.order; }
    }

    // SUPPORT — single-task workload
    private static class LoadWorkload implements LxWorkloadInt {

        private final String workloadId;
        private final LxTaskInt task;

        public LoadWorkload(
            String workloadId,
            LxTaskInt task
        ) {
            this.workloadId = workloadId;
            this.task = task;
        }

        @Override
        public String getWorkloadId() { return this.workloadId; }
        @Override
        public String getWorkloadName() { return "Load Workload " + this.workloadId; }
        @Override
        public ProcessingResult<List<LxTaskInt>> fetchTasks() {
            List<LxTaskInt> tasks = new ArrayList<>();
            tasks.add(this.task);
            return ProcessingResult.success(tasks);
        }
        @Override
        public LxWorkloadConfigurationInt getConfiguration() { return null; }
        @Override
        public ProcessingResult<Boolean> validate() {
            return ProcessingResult.success(true);
        }
    }
}
