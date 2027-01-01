package io.github.dp3510.core.execution;

// java
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
// core
import io.github.dp3510.core.builders.variables.modules.PerformanceTuningModuleBuilder;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.execution.models.AbandonedRunRecord;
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
import io.github.dp3510.core.interfaces.execution.LxTaskInt;
import io.github.dp3510.core.interfaces.execution.LxTaskProcessorInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadInt;
import io.github.dp3510.core.interfaces.performance.LxPerfMetricsInt;
import io.github.dp3510.core.modules.ExecutionModule;
import io.github.dp3510.core.modules.PerformanceTuningModule;
import io.github.dp3510.core.modules.perf.PerfMetricsRegistryModule;
import io.github.dp3510.core.tools.VariablesModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
// own

// mat-09f leg 9f-3 — bounded soak, FIRST real @Tag usage of the mat-06
// test-tier profiles. Deterministic ITERATION count, never a wall-clock
// loop: -Dsoak.iterations=N overrides the default 200; the default
// `mvn clean verify` skips this class via surefire excludedGroups
// (slow,concurrency,integration) and it runs under -Pslow-tests /
// -Pall-tests. Each iteration drives schedule->run->complete of a small
// two-task workload through the real engine path (worker pool +
// scheduler + cycle controller + resolver + manager + a real
// PerfMetricsRegistryModule on the typed store, so the engine's own
// PerfMetricsFacade emit/close path is exercised). Invariants are
// asserted every INVARIANT_INTERVAL runs and at the end: activeRuns and
// workload states empty, listener exactly-once counters balanced,
// perf-metric series count back to the post-warm-up baseline (the
// fix-07/D18 evict-on-close leak guard), no non-daemon thread growth,
// and ModuleManager typed/keyed store sizes stable. Baselines are
// captured after the first warm-up run because the engine lazily wires
// per-run handles on first dispatch — the steady-state contract is what
// the soak pins. No CoreStarter boot cycle: the hand-assembled engine
// is the same composition the EXE-14 integration suite validates, and a
// starter boot per iteration would dominate the runtime budget.
@Tag("slow")
public class ExecutionEngineSoakTest {

    // VARIABLES
    private static final int DEFAULT_ITERATIONS = 200;
    private static final int INVARIANT_INTERVAL = 25;
    private static final int TASKS_PER_WORKLOAD = 2;

    private final List<WorkerPoolInt> createdPools = new CopyOnWriteArrayList<>();
    private final ExecutionModule originalExecutionModule = ModuleManager.getExecutionModule();
    private final LxPerfMetricsInt originalPerfMetrics = ModuleManager.getModule(LxPerfMetricsInt.class);
    private LxProgressControllerInt originalProgressController;

    // CONSTRUCTORS
    public ExecutionEngineSoakTest(

    ) {
    }

    // LIFECYCLE
    @BeforeEach
    public void installRecordingProgressController() {
        this.originalProgressController = ModuleFaultSupport.captureProgressController();
        ModuleFaultSupport.installProgressController(new RecordingProgressController());
    }

    @AfterEach
    public void restoreRuntimeState() {
        ModuleFaultSupport.restoreProgressController(this.originalProgressController);

        for (int i = 0; i < this.createdPools.size(); i++)
            this.createdPools.get(i).shutdown(1000L);

        this.createdPools.clear();

        ModuleManager.setExecutionModule(this.originalExecutionModule != null ? this.originalExecutionModule : new ExecutionModule());

        if (this.originalPerfMetrics == null)
            ModuleManager.removeModule(LxPerfMetricsInt.class);
        else
            ModuleManager.getModuleRegistry().storeModule(LxPerfMetricsInt.class, this.originalPerfMetrics);
    }

    // TESTS
    @Test
    public void testBoundedSoakScheduleRunCompletePreservesInvariants() throws Exception {
        int iterations = resolveIterationCount();

        // engine + real perf-metrics registry on the typed store so the
        // engine-facing PerfMetricsFacade record/close path runs for real
        ExecutionModule executionModule = new ExecutionModule();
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

        PerformanceTuningModule tuningModule = new PerformanceTuningModuleBuilder(VariablesModule.of(new HashMap<>())).build().getData();
        PerfMetricsRegistryModule registry = new PerfMetricsRegistryModule(tuningModule);
        ModuleManager.getModuleRegistry().storeModule(LxPerfMetricsInt.class, registry);

        SoakWorkload workload = new SoakWorkload("wl-soak", new SoakTask("soak-task-a"), new SoakTask("soak-task-b"));
        FakeExecutionListener listener = new FakeExecutionListener();

        assertTrue(manager.registerWorkload(workload).getSuccess());
        assertTrue(manager.addRunListener("wl-soak", listener).getSuccess());

        long startNanos = System.nanoTime();

        // warm-up run — lazy per-run wiring (cancellation token, metrics
        // handles, shutdown hook, worker threads) settles here; the
        // steady-state baselines below are captured AFTER it
        ProcessingResult<String> warmUpResult = manager.runWorkloadSync("wl-soak");
        assertTrue(warmUpResult.getSuccess(), warmUpResult.getMessage());

        int baselineSeries = registry.fetchAllSeriesSnapshots().getData().size();
        int baselineTypedModules = ModuleManager.getModuleRegistry().getTypedModuleTypes().size();
        int baselineKeyedModules = ModuleManager.getAdditionalModulesKeySet().size();
        int baselineNonDaemonThreads = countNonDaemonThreads();

        int completedRuns = 1;

        for (int i = 1; i < iterations; i++) {
            ProcessingResult<String> runResult = manager.runWorkloadSync("wl-soak");

            assertTrue(runResult.getSuccess(), "soak iteration [" + i + "] failed to dispatch: " + runResult.getMessage());
            completedRuns++;

            if (completedRuns % INVARIANT_INTERVAL == 0 || completedRuns == iterations)
                assertSoakInvariants(manager, registry, listener, completedRuns,
                baselineSeries, baselineTypedModules, baselineKeyedModules, baselineNonDaemonThreads, i);
        }

        long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);

        assertEquals(WorkloadOutcome.COMPLETED, listener.getWorkloadResult().getOutcome());
        assertEquals(0, manager.getActiveRunCount());
        assertTrue(manager.awaitTermination(5000L).getData());

        ProcessingResult.success(LogStatus.MESSAGE, "Soak completed [" + completedRuns + "] schedule-run-complete iterations in [" + elapsedMillis + "] ms.");
    }

    // lifecycle-hardening b-07 — abandoned-mode soak variant: N runs
    // each cancelled against a permanently-blocked (interrupt-
    // swallowing) fake task with a SHORT abandon timeout, so every run
    // is force-finalized ABANDONED by the watchdog while its zombie
    // worker stays in flight. Iterations are capped BELOW the
    // abandoned-run registry bound on purpose: the FIFO eviction must
    // keep fetchAbandonedRuns bounded, the leaked-permit gauge must
    // self-heal to 0 once every zombie is released, late outcomes must
    // be audited without re-notifying, and no thread may leak beyond
    // the bounded zombie/worker count. Deterministic iteration count,
    // never a wall-clock loop; runs under the same -Pslow-tests /
    // -Pall-tests profiles as the base soak (soak.abandoned.iterations
    // overrides the default).
    @Test
    public void testAbandonedModeSoakKeepsRegistryGaugesAndThreadsBounded() throws Exception {
        int iterations = resolveAbandonedIterationCount();
        int abandonedRunsMax = 8;

        // small pool ceiling + short abandon timeout: every blocked
        // zombie holds at most `ceiling` worker threads and permits —
        // the residency bound the soak asserts
        ExecutionModule executionModule = new ExecutionModule(
            true,
            2,
            16,
            1,
            -1L,
            64,
            5000L,
            0,
            true,
            150L,
            250L,
            true,
            60000L,
            false,
            30000L,
            1024,
            30000L,
            abandonedRunsMax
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

        int baselineNonDaemonThreads = countNonDaemonThreads();
        List<BlockingSoakTask> zombies = new ArrayList<>();
        List<FakeExecutionListener> listeners = new ArrayList<>();
        List<String> runIds = new ArrayList<>();

        for (int i = 0; i < iterations; i++) {
            String workloadId = "wl-abandon-" + i;
            BlockingSoakTask task = new BlockingSoakTask("abandon-task-" + i);
            AbandonWorkload workload = new AbandonWorkload(workloadId, task);
            FakeExecutionListener listener = new FakeExecutionListener();

            assertTrue(manager.registerWorkload(workload).getSuccess());
            assertTrue(manager.addRunListener(workloadId, listener).getSuccess());

            ProcessingResult<String> runResult = manager.runWorkload(workloadId);
            assertTrue(runResult.getSuccess(), "abandoned-soak run [" + i + "] must dispatch: " + runResult.getMessage());
            String runId = runResult.getData();
            runIds.add(runId);
            listeners.add(listener);
            zombies.add(task);

            assertTrue(task.awaitEntered(10L, TimeUnit.SECONDS), "abandoned-soak task [" + i + "] never started.");

            assertTrue(manager.requestWorkloadCancellation(runId, "soak-abandon").getSuccess(),
                "cancel request for abandoned-soak run [" + i + "] must be accepted.");

            // the watchdog (150 ms timeout + 250 ms interrupt grace +
            // <=100 ms poll) must force-finalize well inside this bound
            assertTrue(manager.awaitTermination(15000L).getData(),
                "abandoned-soak run [" + i + "] was not force-finalized within the bound.");

            WorkloadRunResult workloadResult = listener.getWorkloadResult();
            assertNotNull(workloadResult, "abandoned-soak run [" + i + "] produced no workload result.");
            assertEquals(WorkloadOutcome.ABANDONED, workloadResult.getOutcome(),
                "abandoned-soak run [" + i + "] must finalize ABANDONED.");
            assertEquals("cancellation-abandoned", workloadResult.getErrorMessage());
            assertEquals(1, listener.getWorkloadFinishedCount(),
                "abandoned-soak run [" + i + "] must notify onWorkloadFinished exactly once.");
            // awaitTermination's latch contract is authoritative for
            // "terminated", but the activeRuns map entry is removed
            // inside the same finalize critical section ahead of the
            // latch count-down — a released zombie's worker-side
            // bookkeeping is asynchronous, so allow a short bounded
            // settle before declaring a leak. A permanently stuck
            // entry still fails here.
            long activeSettleDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5L);

            while (manager.getActiveRunCount() != 0 && System.nanoTime() < activeSettleDeadline)
                Thread.sleep(25L);

            assertEquals(0, manager.getActiveRunCount(),
                "no run may stay active after the abandon [" + i + "]; states " + manager.fetchWorkloadStates().getData() + ".");

            // release the zombie — its late completion must be audited
            // through the abandoned-run record, never re-notified
            task.release();
            assertTrue(task.awaitFinished(10L, TimeUnit.SECONDS), "abandoned-soak zombie [" + i + "] never released.");
        }

        // bounded residency: the abandoned-run registry honours
        // EXECUTION_MODULE_ABANDONED_RUNS_MAX — iterations > cap means
        // the oldest records were FIFO-evicted
        ProcessingResult<List<AbandonedRunRecord>> abandonedResult = manager.fetchAbandonedRuns();
        assertTrue(abandonedResult.getSuccess());
        assertEquals(Math.min(iterations, abandonedRunsMax), abandonedResult.getData().size(),
            "the abandoned-run registry must stay bounded by EXECUTION_MODULE_ABANDONED_RUNS_MAX.");

        // every surviving record audited its zombie's late outcome —
        // poll briefly because the zombie drain is asynchronous
        long auditDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10L);
        boolean allAudited = false;

        while (System.nanoTime() < auditDeadline) {
            allAudited = true;

            for (AbandonedRunRecord record : abandonedResult.getData()) {
                if (record.getLateArrivalCount() < 1) {
                    allAudited = false;
                    break;
                }
            }

            if (allAudited)
                break;

            Thread.sleep(50L);
        }

        assertTrue(allAudited, "every surviving abandoned-run record must audit its zombie's late outcome.");

        // gauges tell the truth at the end: every zombie released its
        // permit, so the leaked gauge self-healed to 0; abandoned-owner
        // marks stay bounded by the tracked-owner cap. The release is
        // asynchronous — awaitFinished counts down inside processTask
        // while the permit release runs after it returns on the worker
        // — so poll the gauge to its healed value inside a bound
        long gaugeDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10L);

        while (((ExecutionWorkerPoolModule) workerPool).getLeakedPermitUnits() != 0L
            && System.nanoTime() < gaugeDeadline) {
            Thread.sleep(50L);
        }

        assertEquals(0, ((ExecutionWorkerPoolModule) workerPool).getLeakedPermitUnits(),
            "the leaked-permit gauge must self-heal to 0 after every zombie released.");
        assertTrue(((ExecutionWorkerPoolModule) workerPool).getTrackedAbandonedOwnerCount() <= iterations,
            "abandoned-owner marks must stay bounded by the tracked-owner cap.");

        // exactly-once across the whole soak: one workload-finished
        // notification per run, zero task-finished notifications (the
        // force-finalize suppresses them and zombies lose the claim)
        for (int i = 0; i < listeners.size(); i++) {
            assertEquals(1, listeners.get(i).getWorkloadFinishedCount(),
                "abandoned-soak listener [" + i + "] must see exactly one onWorkloadFinished.");
            assertEquals(0, listeners.get(i).getTaskFinishedCount(),
                "abandoned-soak listener [" + i + "] must see zero onTaskRunFinished.");
        }

        assertEquals(0, manager.getActiveRunCount());
        assertTrue(manager.awaitTermination(5000L).getData());

        // abandoned snapshots stay observable through fetchWorkloadStates
        // bounded by the same registry cap
        assertEquals(Math.min(iterations, abandonedRunsMax), manager.fetchWorkloadStates().getData().size(),
            "fetchWorkloadStates must report only the bounded abandoned-run entries.");

        int nonDaemonThreads = countNonDaemonThreads();
        assertTrue(nonDaemonThreads <= baselineNonDaemonThreads + 2,
            "non-daemon thread count grew from [" + baselineNonDaemonThreads + "] to [" + nonDaemonThreads + "] — zombies are daemon workers and must not leak non-daemon threads.");

        ProcessingResult.success(LogStatus.MESSAGE, "Abandoned-mode soak completed [" + iterations + "] force-finalized runs.");
    }

    private int resolveAbandonedIterationCount(

    ) {
        String override = System.getProperty("soak.abandoned.iterations");

        if (override == null || override.trim().isEmpty())
            return 16;

        try {
            int parsed = Integer.parseInt(override.trim());

            if (parsed < 1)
                return 1;

            return parsed;
        }
        catch (NumberFormatException e) {
            ProcessingResult.error(LogStatus.WARNING, "Ignoring unparsable soak.abandoned.iterations [" + override + "], using the default [16].");
            return 16;
        }
    }

    // HELPERS — private
    private int resolveIterationCount(

    ) {
        String override = System.getProperty("soak.iterations");

        if (override == null || override.trim().isEmpty())
            return DEFAULT_ITERATIONS;

        try {
            int parsed = Integer.parseInt(override.trim());

            if (parsed < 1)
                return 1;

            return parsed;
        }
        catch (NumberFormatException e) {
            ProcessingResult.error(LogStatus.WARNING, "Ignoring unparsable soak.iterations [" + override + "], using the default [" + DEFAULT_ITERATIONS + "].");
            return DEFAULT_ITERATIONS;
        }
    }

    private void assertSoakInvariants(
        ExecutionManagerModule manager,
        PerfMetricsRegistryModule registry,
        FakeExecutionListener listener,
        int completedRuns,
        int baselineSeries,
        int baselineTypedModules,
        int baselineKeyedModules,
        int baselineNonDaemonThreads,
        int iteration
    ) {
        assertEquals(0, manager.getActiveRunCount(), "activeRuns must be empty at soak iteration [" + iteration + "].");
        assertTrue(manager.fetchWorkloadStates().getData().isEmpty(), "no workload states may stay registered at soak iteration [" + iteration + "].");

        assertEquals(completedRuns, listener.getWorkloadFinishedCount(),
        "onWorkloadFinished must fire exactly once per completed run at iteration [" + iteration + "].");
        assertEquals(completedRuns * TASKS_PER_WORKLOAD, listener.getTaskFinishedCount(),
        "onTaskRunFinished must fire exactly once per task run at iteration [" + iteration + "].");

        int seriesCount = registry.fetchAllSeriesSnapshots().getData().size();
        assertEquals(baselineSeries, seriesCount,
        "perf-metric series must return to the post-warm-up baseline at iteration [" + iteration + "] (evict-on-close leak guard).");

        int nonDaemonThreads = countNonDaemonThreads();
        assertTrue(nonDaemonThreads <= baselineNonDaemonThreads,
        "non-daemon thread count grew from [" + baselineNonDaemonThreads + "] to [" + nonDaemonThreads + "] at iteration [" + iteration + "].");

        assertEquals(baselineTypedModules, ModuleManager.getModuleRegistry().getTypedModuleTypes().size(),
        "ModuleManager typed store size must stay stable at iteration [" + iteration + "].");
        assertEquals(baselineKeyedModules, ModuleManager.getAdditionalModulesKeySet().size(),
        "ModuleManager keyed store size must stay stable at iteration [" + iteration + "].");
    }

    private static int countNonDaemonThreads(

    ) {
        int count = 0;

        for (Thread thread : Thread.getAllStackTraces().keySet()) {
            if (thread.isAlive() && !thread.isDaemon())
                count++;
        }

        return count;
    }

    // SUPPORT — two quick no-op tasks per run keep each iteration cheap
    // while still exercising the full dispatch/notify/metrics path
    private static class SoakTask implements LxTaskInt, LxTaskProcessorInt {

        private final String taskId;
        private final AtomicInteger processCalls;

        public SoakTask(
            String taskId
        ) {
            this.taskId = taskId;
            this.processCalls = new AtomicInteger(0);
        }

        public int getProcessCalls() { return this.processCalls.get(); }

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

    private static class SoakWorkload implements LxWorkloadInt {

        private final String workloadId;
        private final List<LxTaskInt> tasks;

        public SoakWorkload(
            String workloadId,
            LxTaskInt... tasks
        ) {
            this.workloadId = workloadId;
            this.tasks = new ArrayList<>();

            for (int i = 0; i < tasks.length; i++)
                this.tasks.add(tasks[i]);
        }

        @Override
        public String getWorkloadId() { return this.workloadId; }
        @Override
        public String getWorkloadName() { return "Soak Workload " + this.workloadId; }
        @Override
        public ProcessingResult<List<LxTaskInt>> fetchTasks() {
            return ProcessingResult.success(new ArrayList<>(this.tasks));
        }
        @Override
        public LxWorkloadConfigurationInt getConfiguration() { return null; }
        @Override
        public ProcessingResult<Boolean> validate() {
            return ProcessingResult.success(true);
        }
    }

    // SUPPORT — b-07 abandoned-mode task: parks until released and
    // SWALLOWS interrupts with a bounded deadline, so the abandon
    // watchdog's interrupt escalation cannot free it — the run is
    // force-finalized ABANDONED while this zombie keeps running
    private static class BlockingSoakTask implements LxTaskInt, LxTaskProcessorInt {

        private final String taskId;
        private final CountDownLatch enteredLatch;
        private final CountDownLatch releaseLatch;
        private final CountDownLatch finishedLatch;

        public BlockingSoakTask(
            String taskId
        ) {
            this.taskId = taskId;
            this.enteredLatch = new CountDownLatch(1);
            this.releaseLatch = new CountDownLatch(1);
            this.finishedLatch = new CountDownLatch(1);
        }

        public boolean awaitEntered(
            long timeout,
            TimeUnit unit
        ) throws InterruptedException {
            return this.enteredLatch.await(timeout, unit);
        }

        public void release() { this.releaseLatch.countDown(); }

        public boolean awaitFinished(
            long timeout,
            TimeUnit unit
        ) throws InterruptedException {
            return this.finishedLatch.await(timeout, unit);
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
            this.enteredLatch.countDown();

            long deadline = System.currentTimeMillis() + 60000L;

            while (System.currentTimeMillis() < deadline) {
                try {
                    if (this.releaseLatch.await(50L, TimeUnit.MILLISECONDS))
                        break;
                }
                catch (InterruptedException e) {
                    // swallow — the watchdog's interrupt escalation must
                    // not free this zombie before force-finalize
                }
            }

            this.finishedLatch.countDown();
            return ProcessingResult.success(true);
        }
    }

    // SUPPORT — single-task workload for the abandoned-mode soak
    private static class AbandonWorkload implements LxWorkloadInt {

        private final String workloadId;
        private final LxTaskInt task;

        public AbandonWorkload(
            String workloadId,
            LxTaskInt task
        ) {
            this.workloadId = workloadId;
            this.task = task;
        }

        @Override
        public String getWorkloadId() { return this.workloadId; }
        @Override
        public String getWorkloadName() { return "Abandon Soak Workload " + this.workloadId; }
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
