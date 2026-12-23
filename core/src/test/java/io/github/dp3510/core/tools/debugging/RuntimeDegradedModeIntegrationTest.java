package io.github.dp3510.core.tools.debugging;
// java
import java.io.InputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
// core
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.execution.BatchDistributionStrategyModule;
import io.github.dp3510.core.execution.CycleControllerModule;
import io.github.dp3510.core.execution.ExecutionManagerModule;
import io.github.dp3510.core.execution.ExecutionProfileResolverModule;
import io.github.dp3510.core.execution.ExecutionSchedulerModule;
import io.github.dp3510.core.execution.ExecutionWorkerPoolModule;
import io.github.dp3510.core.execution.ParallelTaskSchedulerModule;
import io.github.dp3510.core.execution.PartitioningStrategyModule;
import io.github.dp3510.core.execution.SequentialTaskSchedulerModule;
import io.github.dp3510.core.execution.TaskRunExecutionSupport;
import io.github.dp3510.core.execution.models.ExecutionFailurePolicy;
import io.github.dp3510.core.execution.models.ExecutionTask;
import io.github.dp3510.core.execution.models.TaskRun;
import io.github.dp3510.core.execution.models.TaskRunOutcome;
import io.github.dp3510.core.execution.models.TaskRunResult;
import io.github.dp3510.core.execution.models.WorkloadRun;
import io.github.dp3510.core.execution.models.WorkloadRunResult;
import io.github.dp3510.core.execution.spi.CycleControllerInt;
import io.github.dp3510.core.execution.spi.ConfigurationResolverInt;
import io.github.dp3510.core.execution.spi.ExecutionPermitInt;
import io.github.dp3510.core.execution.spi.ExecutionSchedulerInt;
import io.github.dp3510.core.execution.spi.ExecutionStrategyInt;
import io.github.dp3510.core.execution.spi.TaskSchedulerInt;
import io.github.dp3510.core.execution.spi.WorkerPoolInt;
import io.github.dp3510.core.fault.FaultPolicy;
import io.github.dp3510.core.fault.ModuleFaultSupport;
import io.github.dp3510.core.fault.modules.RecordingProgressController;
import io.github.dp3510.core.fault.modules.ThrowingTask;
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.interfaces.configuration.LxWorkloadConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxCancellationTokenInt;
import io.github.dp3510.core.interfaces.execution.LxDataStrategyInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionCheckpointInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionContextInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionCycleInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionListenerInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionMetricsInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionProfileInt;
import io.github.dp3510.core.interfaces.execution.LxTaskInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadInt;
import io.github.dp3510.core.interfaces.progress.LxProgressControllerInt;
import io.github.dp3510.core.interfaces.progress.LxProgressSessionInt;
import io.github.dp3510.core.modules.ExecutionModule;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.modules.RuntimeResilienceConfigurationsModule;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// mat-09e — integration-level OOM legs through the ki-10 degraded-mode
// design. This file lives in tools.debugging (same package as
// RuntimeDegradedModeModule) because the emergencyReporter counting
// seam is package-private BY DESIGN — the same reason
// RuntimeDegradedModeModuleTest lives here. It complements
// ExecutionOutOfMemoryHandlingTest (task-run/adapter/pool-body survival)
// and RuntimeDegradedModeModuleTest (reporter contract + shed guards)
// with cross-site, end-to-end assertions:
//   1. OutOfMemoryError escaping the permit GATE
//      (ExecutionWorkerPoolModule.runSubmittedTask acquirePermit catch —
//      a distinct hot site from the task.run() catch already covered)
//      still runs the task, holds no phantom permit and leaves the
//      worker alive
//   2. OOMs at DIFFERENT hot sites produce exactly ONE bounded emergency
//      report — the flag check-and-set bounds reporting globally, not
//      per site
//   3. the ki-10 shed guards skip progress-session creation on the
//      execution-manager path while the runtime is degraded
@Tag("integration")
public class RuntimeDegradedModeIntegrationTest {

    // SUPPORT
    private RuntimeDegradedModeModule.EmergencyReporterInt originalReporter;
    private final List<WorkerPoolInt> CREATED_POOLS = new CopyOnWriteArrayList<>();

    @BeforeEach
    public void backupDegradedState() {
        this.originalReporter = RuntimeDegradedModeModule.emergencyReporter;
        MemoryReserveModule.resetForTests();
        ModuleManager.resetOutOfMemoryDetectedForTests();
    }

    @AfterEach
    public void restoreDegradedState() {
        RuntimeDegradedModeModule.emergencyReporter = this.originalReporter;
        MemoryReserveModule.resetForTests();
        ModuleManager.resetOutOfMemoryDetectedForTests();

        for (int i = 0; i < this.CREATED_POOLS.size(); i++)
            this.CREATED_POOLS.get(i).shutdown(1000L);

        this.CREATED_POOLS.clear();
    }

    // TESTS
    // an OutOfMemoryError escaping acquirePermit is caught by the
    // dedicated OOM branch, reported once, and the submitted task STILL
    // runs with permitHeld=false (ki-16 convention) — the worker thread
    // survives and keeps accepting work
    @Test
    public void testPermitGateOutOfMemoryStillRunsTaskAndWorkerSurvives() throws Exception {
        CountingReporter reporter = new CountingReporter();
        RuntimeDegradedModeModule.emergencyReporter = reporter;

        OomOncePermitPool pool = new OomOncePermitPool(new ExecutionModule());
        this.CREATED_POOLS.add(pool);

        final CountDownLatch taskRan = new CountDownLatch(1);

        ProcessingResult<Boolean> submitResult = pool.submit(new ExecutionTask(
            "mat09e-oom-owner",
            "mat09e-permit-gate-oom-task",
            new Runnable() {
                @Override
                public void run() {
                    taskRan.countDown();
                }
            }
        ));

        assertTrue(submitResult.getSuccess(), "the submit itself must succeed");
        assertTrue(taskRan.await(10L, TimeUnit.SECONDS), "the task must still run after the permit-gate OOM");

        // bounded wait for the flag/report on the worker thread — the
        // latch above already proves the task ran past the gate catch
        long deadline = System.nanoTime() + 5_000_000_000L;
        while (reporter.fetchReportCount() == 0 && System.nanoTime() < deadline)
            Thread.sleep(5L);

        assertTrue(ModuleManager.isOutOfMemoryDetected(), "the permit-gate OOM must flip the degraded flag");
        assertEquals(1, reporter.fetchReportCount(), "the gate OOM must produce exactly one emergency report");

        // lifecycle-hardening c-03: while the gate OOM has the runtime in
        // EMERGENCY the admission gate rejects new workload submits —
        // the worker thread survived, but new work is shed until the
        // degraded state recovers
        final CountDownLatch secondRan = new CountDownLatch(1);

        assertFalse(pool.submit(new ExecutionTask(
            "mat09e-oom-owner-2",
            "mat09e-post-oom-task",
            new Runnable() {
                @Override
                public void run() {
                    secondRan.countDown();
                }
            }
        )).getSuccess(), "EMERGENCY admission must reject the post-OOM submit");

        // simulate recovery — the test-scoped reset restores the
        // degraded controller to NORMAL; the pool must then accept and
        // run work again, proving the worker survived the gate OOM
        ModuleManager.resetOutOfMemoryDetectedForTests();

        assertTrue(pool.submit(new ExecutionTask(
            "mat09e-oom-owner-3",
            "mat09e-post-recovery-task",
            new Runnable() {
                @Override
                public void run() {
                    secondRan.countDown();
                }
            }
        )).getSuccess());
        assertTrue(secondRan.await(10L, TimeUnit.SECONDS), "the worker pool must keep running after the gate OOM and recovery");
    }

    // OOMs at DIFFERENT hot sites share the one-shot report bound: a
    // task-run OOM, a second task-run OOM and a permit-gate OOM together
    // produce exactly ONE reporter call — the flag check-and-set inside
    // reportOutOfMemory bounds reporting globally; every later OOM
    // returns the preallocated fallback. Slot counters, terminal
    // outcomes and exactly-once listener notifications are unaffected
    @Test
    public void testOutOfMemoryAcrossHotSitesProducesSingleBoundedReport() throws Exception {
        CountingReporter reporter = new CountingReporter();
        RuntimeDegradedModeModule.emergencyReporter = reporter;

        // hot site 1+2: two OOM-throwing task runs (executeTaskRun catch)
        for (int i = 0; i < 2; i++) {
            WorkloadRun run = new WorkloadRun("run-oom-" + i, new ShedWorkload("wl-oom-" + i));
            CountingListener listener = new CountingListener();
            run.addListener(listener);

            ThrowingTask oomTask = new ThrowingTask("oom-task-" + i);
            oomTask.setFaultPolicy(FaultPolicy.always().asError(new Supplier<Error>() {
                @Override
                public Error get() {
                    return new OutOfMemoryError("injected-taskrun-oom");
                }
            }));

            TaskRun taskRun = new TaskRun("task-run-oom-" + i, 0, oomTask, run);
            taskRun.setContext(new ShedTaskContext("wl-oom-" + i, "oom-task-" + i));
            taskRun.setCancellationToken(null);
            run.addTaskRun(taskRun);

            AtomicInteger remainingTaskRuns = new AtomicInteger(1);
            TaskRunExecutionSupport.runTaskRunAndNotify(taskRun, remainingTaskRuns);

            assertEquals(0, remainingTaskRuns.get(), "the slot counter must be released exactly once");
            assertEquals(TaskRunOutcome.FAILED, taskRun.getOutcome());
            assertEquals(1, listener.taskFinishedCount.get());
            assertEquals(1, listener.workloadFinishedCount.get());
        }

        assertEquals(1, reporter.fetchReportCount(), "only the FIRST OOM may reach the reporter");

        // hot site 3: permit-gate OOM on a real worker pool — still no
        // second report while the task runs and the worker survives.
        // lifecycle-hardening c-03: the runtime is already EMERGENCY at
        // this point, so the admission gate would reject the submit
        // before it ever reaches the permit gate — the documented
        // RUNTIME_RESILIENCE_ADMISSION_ENABLED=false escape hatch keeps
        // this leg exercising the OOM hot site itself (the shed guards
        // and the single-report bound are unaffected by admission)
        OomOncePermitPool pool = new OomOncePermitPool(new ExecutionModule());
        this.CREATED_POOLS.add(pool);

        RuntimeResilienceConfigurationsModule previousConfigurations =
            ModuleManager.getModule(RuntimeResilienceConfigurationsModule.class);
        RuntimeResilienceConfigurationsModule admissionDisabled =
            new RuntimeResilienceConfigurationsModule(
                70, 3, 30000L, 85, 4194304L,
                0L, false, "",
                250L, 60000L, true, 1024
            );

        if (!ModuleManager.replaceModule(RuntimeResilienceConfigurationsModule.class, admissionDisabled))
            ModuleManager.addModule(RuntimeResilienceConfigurationsModule.class, admissionDisabled);

        try {
            final CountDownLatch gateTaskRan = new CountDownLatch(1);

            assertTrue(pool.submit(new ExecutionTask(
                "mat09e-cross-site-owner",
                "mat09e-cross-site-oom-task",
                new Runnable() {
                    @Override
                    public void run() {
                        gateTaskRan.countDown();
                    }
                }
            )).getSuccess());
            assertTrue(gateTaskRan.await(10L, TimeUnit.SECONDS));
        }
        finally {
            if (previousConfigurations != null)
                ModuleManager.replaceModule(RuntimeResilienceConfigurationsModule.class, previousConfigurations);
            else
                ModuleManager.removeModule(RuntimeResilienceConfigurationsModule.class);
        }

        // the gate OOM is reported BEFORE task.run() inside
        // runSubmittedTask, so the latch already orders the assertion —
        // and it must NOT have produced a second report
        assertTrue(ModuleManager.isOutOfMemoryDetected());
        assertEquals(1, reporter.fetchReportCount(),
            "OOMs at distinct hot sites must share the single bounded report — got [" + reporter.fetchReportCount() + "]");
    }

    // the ki-10 shed guards on the execution-manager progress path:
    // while OUT_OF_MEMORY_DETECTED is set, startWorkloadProgress and
    // startTaskProgress return null BEFORE touching the progress
    // controller — a real run still completes with zero sessions
    // created; clearing the flag restores normal session creation
    @Test
    public void testDegradedModeShedsProgressSessionsOnManagerPath() {
        ExecutionModule originalExecutionModule = ModuleManager.getExecutionModule();
        ExecutionModule executionModule = newExecutionModule();
        ModuleManager.setExecutionModule(executionModule);

        WorkerPoolInt workerPool = new ExecutionWorkerPoolModule(executionModule);
        this.CREATED_POOLS.add(workerPool);

        ExecutionSchedulerInt scheduler = newScheduler(workerPool);
        CycleControllerInt cycleController = new CycleControllerModule(new ArrayList<LxDataStrategyInt>());
        ConfigurationResolverInt resolver = new ExecutionProfileResolverModule();
        ExecutionManagerModule manager = new ExecutionManagerModule(workerPool, scheduler, cycleController, resolver);

        LxProgressControllerInt originalController = ModuleFaultSupport.captureProgressController();
        RecordingProgressController controller = new RecordingProgressController();
        ModuleFaultSupport.installProgressController(controller);

        // lifecycle-hardening c-03: EMERGENCY admission would reject the
        // run outright — this leg's subject is the shed guards, so the
        // documented ADMISSION_ENABLED=false escape hatch keeps the run
        // admissible while degraded (progress shedding is driven by the
        // degraded flag, not the admission policy)
        RuntimeResilienceConfigurationsModule previousConfigurations =
            ModuleManager.getModule(RuntimeResilienceConfigurationsModule.class);
        RuntimeResilienceConfigurationsModule admissionDisabled =
            new RuntimeResilienceConfigurationsModule(
                70, 3, 30000L, 85, 4194304L,
                0L, false, "",
                250L, 60000L, true, 1024
            );

        if (!ModuleManager.replaceModule(RuntimeResilienceConfigurationsModule.class, admissionDisabled))
            ModuleManager.addModule(RuntimeResilienceConfigurationsModule.class, admissionDisabled);

        try {
            ShedWorkload shedWorkload = new ShedWorkload("wl-shed-progress");
            shedWorkload.addTask(new ThrowingTask("shed-progress-task"));

            assertTrue(manager.registerWorkload(shedWorkload).getSuccess());

            // degraded: the run completes but NO progress session is created
            ModuleManager.setOutOfMemoryDetected(true);
            ProcessingResult<String> degradedRun = manager.runWorkloadSync("wl-shed-progress");
            assertTrue(degradedRun.getSuccess(), "the run must complete while degraded: " + degradedRun.getMessage());
            assertNull(controller.getStartedProgressName(), "no workload/task progress session may be created while degraded");
            assertEquals(0L, controller.getStartedTotalSteps());

            // recovered flag: the same path creates sessions again
            ModuleManager.resetOutOfMemoryDetectedForTests();
            ShedWorkload recoveredWorkload = new ShedWorkload("wl-recovered-progress");
            recoveredWorkload.addTask(new ThrowingTask("recovered-progress-task"));

            assertTrue(manager.registerWorkload(recoveredWorkload).getSuccess());
            ProcessingResult<String> recoveredRun = manager.runWorkloadSync("wl-recovered-progress");
            assertTrue(recoveredRun.getSuccess(), "the run must complete after the flag clears: " + recoveredRun.getMessage());
            assertNotNull(controller.getStartedProgressName(), "progress sessions must resume once the flag clears");
        }
        finally {
            ModuleManager.resetOutOfMemoryDetectedForTests();
            ModuleFaultSupport.restoreProgressController(originalController);

            if (previousConfigurations != null)
                ModuleManager.replaceModule(RuntimeResilienceConfigurationsModule.class, previousConfigurations);
            else
                ModuleManager.removeModule(RuntimeResilienceConfigurationsModule.class);

            if (originalExecutionModule == null)
                ModuleManager.setExecutionModule(new ExecutionModule());
            else
                ModuleManager.setExecutionModule(originalExecutionModule);
        }
    }

    // lifecycle-hardening c-02 — the preallocated emergency reserve is
    // released exactly once on the FIRST OOM across distinct hot sites:
    // a held reserve is dropped before the single bounded report runs,
    // and the second task-run OOM returns the fallback without touching
    // the release path again
    @Test
    public void testFirstOutOfMemoryAcrossHotSitesReleasesReserveExactlyOnce() {
        MemoryReserveModule.installReserveForTests(new byte[32 * 1024]);
        assertTrue(MemoryReserveModule.isReserveHeld(), "the test reserve must be held before the first OOM");

        CountingReporter reporter = new CountingReporter();
        RuntimeDegradedModeModule.emergencyReporter = reporter;

        // two OOM-throwing task runs — distinct hot sites sharing the
        // one-shot report bound, same shape as the cross-site test above
        for (int i = 0; i < 2; i++) {
            WorkloadRun run = new WorkloadRun("run-reserve-oom-" + i, new ShedWorkload("wl-reserve-oom-" + i));

            ThrowingTask oomTask = new ThrowingTask("reserve-oom-task-" + i);
            oomTask.setFaultPolicy(FaultPolicy.always().asError(new Supplier<Error>() {
                @Override
                public Error get() {
                    return new OutOfMemoryError("injected-reserve-oom");
                }
            }));

            TaskRun taskRun = new TaskRun("task-run-reserve-oom-" + i, 0, oomTask, run);
            taskRun.setContext(new ShedTaskContext("wl-reserve-oom-" + i, "reserve-oom-task-" + i));
            taskRun.setCancellationToken(null);
            run.addTaskRun(taskRun);

            AtomicInteger remainingTaskRuns = new AtomicInteger(1);
            TaskRunExecutionSupport.runTaskRunAndNotify(taskRun, remainingTaskRuns);

            assertEquals(0, remainingTaskRuns.get(), "the slot counter must be released exactly once");
            assertEquals(TaskRunOutcome.FAILED, taskRun.getOutcome());
        }

        assertFalse(MemoryReserveModule.isReserveHeld(), "the first OOM must release the reserve");
        assertEquals(1L, MemoryReserveModule.fetchSuccessfulReleaseCount(),
            "the reserve must be released exactly once across the OOM hot sites");
        assertEquals(1, reporter.fetchReportCount(), "only the first OOM may reach the reporter");
        assertTrue(ModuleManager.isOutOfMemoryDetected());
    }

    // the terminal input loop's OOM catch (TerminalModule ~L377):
    // recordTerminalSessionInput throwing OutOfMemoryError must be
    // caught by the loop, reported once via reportOutOfMemory and the
    // loop must keep processing commands — the user-visible degraded
    // mode survives the logging hot spot
    @Test
    public void testTerminalLoopSurvivesOutOfMemoryAndReportsOnce() throws Exception {
        CountingReporter reporter = new CountingReporter();
        RuntimeDegradedModeModule.emergencyReporter = reporter;

        PipedInputStream terminalInput = new PipedInputStream();
        PipedOutputStream terminalOutput = new PipedOutputStream(terminalInput);

        // the file-logging seam inside processTerminalInput throws
        // OutOfMemoryError once; the ki-10 OOM catch in the loop must
        // report it bounded and keep reading input
        final AtomicBoolean failOnce = new AtomicBoolean(true);
        FileLoggingControllerModule failingController = new FileLoggingControllerModule(new FileLoggingModule()) {
            @Override
            public ProcessingResult<Boolean> recordTerminalSessionInput(
                String input,
                String inputKind
            ) {
                if (failOnce.compareAndSet(true, false))
                    throw new OutOfMemoryError("injected-terminal-oom");

                return ProcessingResult.success(LogStatus.INFO, "Terminal session capture is not active.", false);
            }
        };
        ModuleManager.setFileLoggingControllerModule(failingController);

        InputStream originalInput = System.in;
        TerminalModule terminal = new TerminalModule(true);
        final CountDownLatch commandRan = new CountDownLatch(1);

        // lifecycle-hardening c-03: after the injected OOM the runtime is
        // EMERGENCY and non-control-plane commands are admission-rejected.
        // This leg's subject is loop survival, so the test command is
        // classified control-plane through the documented
        // RUNTIME_RESILIENCE_CONTROL_PLANE_EXTRA_COMMAND_IDS extension —
        // the input line AND the dispatch both stay admissible
        RuntimeResilienceConfigurationsModule previousConfigurations =
            ModuleManager.getModule(RuntimeResilienceConfigurationsModule.class);
        RuntimeResilienceConfigurationsModule controlPlaneExtended =
            new RuntimeResilienceConfigurationsModule(
                70, 3, 30000L, 85, 4194304L,
                0L, true, "mat09e-oom-survive",
                250L, 60000L, true, 1024
            );

        if (!ModuleManager.replaceModule(RuntimeResilienceConfigurationsModule.class, controlPlaneExtended))
            ModuleManager.addModule(RuntimeResilienceConfigurationsModule.class, controlPlaneExtended);

        try {
            terminal.placeCommand("$ mat09e-oom-survive", new LxCommandInt() {
                @Override
                public ProcessingResult<Boolean> processing(
                    TerminalCommandInvocation invocation
                ) {
                    commandRan.countDown();
                    return ProcessingResult.success(LogStatus.INFO,
                        "Test command finished.", true);
                }

                @Override
                public boolean fetchInteractiveInput() {
                    return false;
                }
            });

            System.setIn(terminalInput);
            terminal.start();

            // this line triggers the injected OOM before command dispatch
            terminalOutput.write("junk-oom-line\n".getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();

            // the loop must survive and still accept and dispatch the next command
            terminalOutput.write("$ mat09e-oom-survive\n".getBytes(StandardCharsets.UTF_8));
            terminalOutput.flush();

            assertTrue(commandRan.await(5L, TimeUnit.SECONDS), "the terminal loop must keep dispatching commands after the OOM");

            long reportDeadline = System.nanoTime() + 5_000_000_000L;
            while (reporter.fetchReportCount() == 0 && System.nanoTime() < reportDeadline)
                Thread.sleep(5L);

            assertTrue(ModuleManager.isOutOfMemoryDetected(), "the terminal OOM must flip the degraded flag");
            assertEquals(1, reporter.fetchReportCount(), "the terminal OOM must produce exactly one emergency report");

            terminal.stop();
            terminalOutput.close();
            assertTrue(terminal.stopAndWait(2000));
        }
        finally {
            System.setIn(originalInput);
            terminalOutput.close();
            terminal.stopAndWait(2000);
            ModuleManager.setFileLoggingControllerModule(null);

            if (previousConfigurations != null)
                ModuleManager.replaceModule(RuntimeResilienceConfigurationsModule.class, previousConfigurations);
            else
                ModuleManager.removeModule(RuntimeResilienceConfigurationsModule.class);
        }
    }

    // HELPERS
    private static ExecutionModule newExecutionModule(

    ) {
        return new ExecutionModule(
            true,
            4,
            8,
            4,
            -1L,
            64,
            5000L,
            ExecutionFailurePolicy.FAIL_FAST.ordinal(),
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

    // FAKES
    // real pool whose permit gate throws OutOfMemoryError on the FIRST
    // acquisition only — the ki-10 OOM catch at the gate, not the
    // task.run() catch ExecutionOutOfMemoryHandlingTest already covers
    private static class OomOncePermitPool extends ExecutionWorkerPoolModule {

        private final AtomicBoolean failNext;

        private OomOncePermitPool(
            ExecutionModule executionModule
        ) {
            super("mat09e-oom-permit-pool", executionModule);
            this.failNext = new AtomicBoolean(true);
        }

        @Override
        public ProcessingResult<ExecutionPermitInt> acquirePermit(
            String ownerId,
            int maxConcurrency
        ) {
            if (this.failNext.compareAndSet(true, false))
                throw new OutOfMemoryError("injected-permit-gate-oom");

            return super.acquirePermit(ownerId, maxConcurrency);
        }
    }

    private static final class CountingReporter implements RuntimeDegradedModeModule.EmergencyReporterInt {

        private final AtomicInteger reportCount;

        private CountingReporter(

        ) {
            this.reportCount = new AtomicInteger(0);
        }

        @Override
        public ProcessingResult<Boolean> report(
            String context,
            OutOfMemoryError error
        ) {
            this.reportCount.incrementAndGet();
            return ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION, "counted emergency report.", error);
        }

        public int fetchReportCount() {
            return this.reportCount.get();
        }
    }

    private static class ShedWorkload implements LxWorkloadInt {

        private final String workloadId;
        private final List<LxTaskInt> tasks;

        private ShedWorkload(
            String workloadId
        ) {
            this.workloadId = workloadId;
            this.tasks = new ArrayList<>();
        }

        public void addTask(
            LxTaskInt task
        ) {
            this.tasks.add(task);
        }

        @Override
        public String getWorkloadId() { return this.workloadId; }
        @Override
        public String getWorkloadName() { return "Shed Workload " + this.workloadId; }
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

    private static class ShedTaskContext implements LxExecutionContextInt {

        private final String workloadId;
        private final String taskId;

        private ShedTaskContext(
            String workloadId,
            String taskId
        ) {
            this.workloadId = workloadId;
            this.taskId = taskId;
        }

        @Override
        public String getWorkloadId() { return this.workloadId; }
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
        public String getTaskId() { return this.taskId; }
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

    private static class CountingListener implements LxExecutionListenerInt {

        private final AtomicInteger taskFinishedCount;
        private final AtomicInteger workloadFinishedCount;

        private CountingListener(

        ) {
            this.taskFinishedCount = new AtomicInteger(0);
            this.workloadFinishedCount = new AtomicInteger(0);
        }

        @Override
        public void onTaskRunFinished(
            TaskRunResult result
        ) {
            this.taskFinishedCount.incrementAndGet();
        }

        @Override
        public void onWorkloadFinished(
            WorkloadRunResult result
        ) {
            this.workloadFinishedCount.incrementAndGet();
        }
    }
}
