package io.github.dp3510.core.execution;

// java
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
// core
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.execution.models.ExecutionFailurePolicy;
import io.github.dp3510.core.execution.spi.CycleControllerInt;
import io.github.dp3510.core.execution.spi.ConfigurationResolverInt;
import io.github.dp3510.core.execution.spi.ExecutionSchedulerInt;
import io.github.dp3510.core.execution.spi.ExecutionStrategyInt;
import io.github.dp3510.core.execution.spi.TaskSchedulerInt;
import io.github.dp3510.core.execution.spi.WorkerPoolInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionContextInt;
import io.github.dp3510.core.interfaces.performance.LxPerfMetricsInt;
import io.github.dp3510.core.interfaces.configuration.LxTaskConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxTaskInt;
import io.github.dp3510.core.interfaces.execution.LxTaskProcessorInt;
import io.github.dp3510.core.interfaces.configuration.LxWorkloadConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadInt;
import io.github.dp3510.core.interfaces.performance.LxWorkloadPerformanceProfileInt;
import io.github.dp3510.core.modules.ExecutionModule;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.tools.debugging.FileLoggingControllerModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

import static org.junit.jupiter.api.Assertions.*;

// LOG-06 engine emission contract — runs REAL workload executions through
// ExecutionManagerModule with file logging + task logs enabled and asserts
// the per-task <slug>.log/<slug>.perf.log files, marker grammar, terminal
// statuses and the PerfMetricsFacade -> LxPerfMetricsInt hook surface
public class ExecutionTaskLogSupportTest {

    // HELPERS
    private static final List<WorkerPoolInt> CREATED_POOLS = new CopyOnWriteArrayList<>();

    @TempDir
    Path tempDir;

    private FileLoggingModule originalFileLoggingModule;
    private FileLoggingControllerModule originalFileLoggingController;
    private LxPerfMetricsInt originalPerfMetrics;
    private ExecutionModule originalExecutionModule;

    private FileLoggingControllerModule fileLoggingController;
    private FakePerfMetrics fakePerfMetrics;

    @AfterEach
    public void restoreModuleManager() {
        if (this.fileLoggingController != null) {
            try {
                this.fileLoggingController.close();
            }
            catch (Exception ignored) {
            }
        }

        ModuleManager.setFileLoggingModule(this.originalFileLoggingModule != null ? this.originalFileLoggingModule : new FileLoggingModule());
        ModuleManager.setFileLoggingControllerModule(this.originalFileLoggingController);
        ModuleManager.setExecutionModule(this.originalExecutionModule != null ? this.originalExecutionModule : new ExecutionModule());

        if (this.originalPerfMetrics != null)
            ModuleManager.addModule(LxPerfMetricsInt.class, this.originalPerfMetrics);
        else
            ModuleManager.removeModule(LxPerfMetricsInt.class);

        for (int i = 0; i < CREATED_POOLS.size(); i++)
            CREATED_POOLS.get(i).shutdown(1000L);

        CREATED_POOLS.clear();
    }

    // HAPPY PATH — two tasks produce two file pairs with paired markers,
    // perf records and facade lifecycle/element/scope-close hooks
    @Test
    public void testTaskRunsEmitTaskLogAndPerfFiles() throws Exception {
        startFileLogging(true);
        registerFakePerfMetrics();

        ExecutionManagerModule manager = newManager();
        FakeWorkload workload = new FakeWorkload("wl-tasklogs", new FakeTask("task-alpha"), new FakeTask("task-beta"));

        assertTrue(manager.registerWorkload(workload).getSuccess());

        ProcessingResult<String> runResult = manager.runWorkloadSync("wl-tasklogs");

        assertTrue(runResult.getSuccess());
        assertTrue(manager.awaitTermination(5000L).getData());
        assertTrue(this.fileLoggingController.stop().getSuccess());

        Path tasksDirectory = this.fileLoggingController.getRunDirectory().resolve("tasks");
        assertTrue(Files.isDirectory(tasksDirectory));

        for (int i = 0; i < 2; i++) {
            String slug = i == 0 ? "task-alpha" : "task-beta";
            Path logFile = tasksDirectory.resolve(slug + ".log");
            Path perfFile = tasksDirectory.resolve(slug + ".perf.log");

            assertTrue(Files.exists(logFile), "missing " + logFile);
            assertTrue(Files.exists(perfFile), "missing " + perfFile);

            String logContent = new String(Files.readAllBytes(logFile), StandardCharsets.UTF_8);
            assertTrue(logContent.contains("[task-run " + slug + " #1 started"), "missing start marker in " + slug);
            assertTrue(logContent.contains("[task-run " + slug + " #1 finished"), "missing finish marker in " + slug);
            assertTrue(logContent.contains("status=COMPLETED"), "missing COMPLETED status in " + slug);
            assertTrue(logContent.contains("finished with outcome [COMPLETED]"), "missing outcome record in " + slug);
            assertFalse(logContent.contains("\u001B["), "ANSI leak in " + logFile);

            String perfContent = new String(Files.readAllBytes(perfFile), StandardCharsets.UTF_8);
            assertTrue(perfContent.contains("event=task-started"), "missing task-started perf record in " + slug);
            assertTrue(perfContent.contains("event=task-finished outcome=COMPLETED"), "missing task-finished perf record in " + slug);
            assertTrue(perfContent.contains("taskId=" + slug), "missing task id field in " + slug);
        }

        // facade -> LxPerfMetricsInt surface: workload + 2 task scopes,
        // each task scope sees started/finished lifecycle, elements and
        // closeScope exactly once
        // scope keys are runId + "/" + taskRunId for tasks and the bare
        // runId for the workload; count phase/outcome pairs per scope
        int task0Lifecycle = 0;
        int task1Lifecycle = 0;
        int workloadLifecycle = 0;

        for (int i = 0; i < this.fakePerfMetrics.lifecycleScopes().size(); i++) {
            String scope = this.fakePerfMetrics.lifecycleScopes().get(i);
            if (scope.endsWith("-task-0"))
                task0Lifecycle++;
            else if (scope.endsWith("-task-1"))
                task1Lifecycle++;
            else if (scope.equals("wrun-wl-tasklogs-1"))
                workloadLifecycle++;
        }

        assertEquals(2, task0Lifecycle, "task-0 scope must see started+finished lifecycle events");
        assertEquals(2, task1Lifecycle, "task-1 scope must see started+finished lifecycle events");
        assertEquals(2, workloadLifecycle, "workload scope must see started+finished lifecycle events");

        // elements: one record per task finish + one per workload finish
        assertEquals(3, this.fakePerfMetrics.elementsCalls().size());

        List<String> closedScopes = this.fakePerfMetrics.closedScopes();
        boolean workloadScopeClosed = false;
        boolean task0ScopeClosed = false;
        boolean task1ScopeClosed = false;

        for (int i = 0; i < closedScopes.size(); i++) {
            String scope = closedScopes.get(i);
            if (scope.equals("wrun-wl-tasklogs-1"))
                workloadScopeClosed = true;
            else if (scope.endsWith("-task-0"))
                task0ScopeClosed = true;
            else if (scope.endsWith("-task-1"))
                task1ScopeClosed = true;
        }

        assertTrue(workloadScopeClosed, "missing workload scope close");
        assertTrue(task0ScopeClosed, "missing task-0 scope close");
        assertTrue(task1ScopeClosed, "missing task-1 scope close");
    }

    // FAILURE + CANCEL — FAIL_FAST run: failing task gets FAILED markers,
    // the never-started sibling gets CANCELLED markers; both bars/files
    // finalize exactly once through the single terminal funnel
    @Test
    public void testFailFastEmitsFailedAndCancelledMarkers() throws Exception {
        startFileLogging(true);

        ExecutionModule executionModule = newExecutionModule(ExecutionFailurePolicy.FAIL_FAST.ordinal());
        ExecutionManagerModule manager = newManager(executionModule);
        FakeTask failing = new FakeTask("task-fail", true);
        FakeTask sibling = new FakeTask("task-sibling", 400L);
        FakeWorkload workload = new FakeWorkload("wl-mixed", failing, sibling);

        assertTrue(manager.registerWorkload(workload).getSuccess());

        ProcessingResult<String> runResult = manager.runWorkloadSync("wl-mixed");

        assertTrue(runResult.getSuccess());
        assertTrue(manager.awaitTermination(5000L).getData());
        assertTrue(this.fileLoggingController.stop().getSuccess());

        Path tasksDirectory = this.fileLoggingController.getRunDirectory().resolve("tasks");
        String failLog = new String(Files.readAllBytes(tasksDirectory.resolve("task-fail.log")), StandardCharsets.UTF_8);
        String siblingLog = new String(Files.readAllBytes(tasksDirectory.resolve("task-sibling.log")), StandardCharsets.UTF_8);

        assertTrue(failLog.contains("status=FAILED"));
        assertTrue(failLog.contains("finished with outcome [FAILED]"));
        assertTrue(failLog.contains("[ERROR]"));

        assertTrue(siblingLog.contains("status=CANCELLED"));
        assertTrue(siblingLog.contains("finished with outcome [CANCELLED]"));

        String siblingPerf = new String(Files.readAllBytes(tasksDirectory.resolve("task-sibling.perf.log")), StandardCharsets.UTF_8);
        assertTrue(siblingPerf.contains("event=task-finished outcome=CANCELLED"));
    }

    // DISABLED — FILE_LOGGING_TASK_LOGS_ENABLED=false: engine emission is
    // a quiet no-op, the run completes and no tasks directory appears
    @Test
    public void testDisabledTaskLoggingLeavesNoTaskFiles() throws Exception {
        startFileLogging(false);

        ExecutionManagerModule manager = newManager();
        FakeWorkload workload = new FakeWorkload("wl-disabled", new FakeTask("task-off"));

        assertTrue(manager.registerWorkload(workload).getSuccess());

        ProcessingResult<String> runResult = manager.runWorkloadSync("wl-disabled");

        assertTrue(runResult.getSuccess());
        assertTrue(manager.awaitTermination(5000L).getData());
        assertTrue(this.fileLoggingController.stop().getSuccess());

        assertFalse(Files.exists(this.fileLoggingController.getRunDirectory().resolve("tasks")));
    }

    // HELPERS — private
    private void startFileLogging(
        boolean taskLogsEnabled
    ) {
        this.originalFileLoggingModule = ModuleManager.getFileLoggingModule();
        this.originalFileLoggingController = ModuleManager.getFileLoggingControllerModule();

        FileLoggingModule fileLoggingModule = new FileLoggingModule(
            true,
            this.tempDir.toString(),
            FileLoggingModule.MODE_ALL_IN_ONE,
            "core.log",
            false,
            true,
            true,
            true,
            true,
            true,
            true,
            "terminal-session.log",
            "tasks",
            taskLogsEnabled
        );
        ModuleManager.setFileLoggingModule(fileLoggingModule);

        this.fileLoggingController = new FileLoggingControllerModule(fileLoggingModule);
        assertTrue(this.fileLoggingController.start().getSuccess());
        ModuleManager.setFileLoggingControllerModule(this.fileLoggingController);
    }

    private void registerFakePerfMetrics() {
        this.originalPerfMetrics = ModuleManager.getModule(LxPerfMetricsInt.class);
        this.fakePerfMetrics = new FakePerfMetrics();
        ModuleManager.removeModule(LxPerfMetricsInt.class);
        ModuleManager.addModule(LxPerfMetricsInt.class, this.fakePerfMetrics);
    }

    private static ExecutionModule newExecutionModule(
        int failurePolicyOrdinal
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
            250L,
            true,
            60000L
        );
    }

    private static ExecutionManagerModule newManager() {
        return newManager(newExecutionModule(ExecutionFailurePolicy.FAIL_FAST.ordinal()));
    }

    private static ExecutionManagerModule newManager(
        ExecutionModule executionModule
    ) {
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
        CycleControllerInt cycleController = new CycleControllerModule(new ArrayList<>());
        ConfigurationResolverInt resolver = new ExecutionProfileResolverModule();

        return new ExecutionManagerModule(workerPool, scheduler, cycleController, resolver);
    }

    // FAKE WORKLOAD / TASK / PERF METRICS
    private static class FakeWorkload implements LxWorkloadInt {

        private final String workloadId;
        private final List<LxTaskInt> tasks;

        public FakeWorkload(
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
        public String getWorkloadName() { return "Fake Workload " + this.workloadId; }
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

    private static class FakeTask implements LxTaskInt, LxTaskProcessorInt {

        private final String taskId;
        private final boolean alwaysFails;
        private final long sleepMillis;
        private final AtomicInteger processCalls;

        public FakeTask(
            String taskId
        ) {
            this(taskId, false, 0L);
        }

        public FakeTask(
            String taskId,
            boolean alwaysFails
        ) {
            this(taskId, alwaysFails, 0L);
        }

        public FakeTask(
            String taskId,
            long sleepMillis
        ) {
            this(taskId, false, sleepMillis);
        }

        private FakeTask(
            String taskId,
            boolean alwaysFails,
            long sleepMillis
        ) {
            this.taskId = taskId;
            this.alwaysFails = alwaysFails;
            this.sleepMillis = sleepMillis;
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

            return ProcessingResult.success(true);
        }
    }

    private static class FakePerfMetrics implements LxPerfMetricsInt {

        private final List<String> lifecycleCalls;
        private final List<String> lifecycleScopes;
        private final List<String> elementsCalls;
        private final List<String> closedScopes;

        public FakePerfMetrics() {
            this.lifecycleCalls = new CopyOnWriteArrayList<>();
            this.lifecycleScopes = new CopyOnWriteArrayList<>();
            this.elementsCalls = new CopyOnWriteArrayList<>();
            this.closedScopes = new CopyOnWriteArrayList<>();
        }

        @Override
        public ProcessingResult<Boolean> registerWorkloadProfile(
            LxWorkloadPerformanceProfileInt profile
        ) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "fake profile registered.", true);
        }

        @Override
        public ProcessingResult<Boolean> unregisterWorkloadProfile(
            String workloadId
        ) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "fake profile unregistered.", true);
        }

        @Override
        public ProcessingResult<Boolean> recordTaskLifecycle(
            String scopeKey,
            String phase,
            String outcome
        ) {
            this.lifecycleScopes.add(scopeKey);
            this.lifecycleCalls.add(phase + ":" + outcome);
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "fake lifecycle recorded.", true);
        }

        @Override
        public ProcessingResult<Boolean> recordElements(
            String scopeKey,
            long count
        ) {
            this.elementsCalls.add(scopeKey + "=" + count);
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "fake elements recorded.", true);
        }

        @Override
        public ProcessingResult<Boolean> recordWorkerAllocation(
            String scopeKey,
            int allocatedWorkers,
            int activeWorkers
        ) {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "fake allocation recorded.", true);
        }

        @Override
        public ProcessingResult<Boolean> closeScope(
            String scopeKey
        ) {
            this.closedScopes.add(scopeKey);
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "fake scope closed.", true);
        }

        @Override
        public boolean isActive() { return true; }

        public List<String> lifecycleScopes() { return this.lifecycleScopes; }
        public List<String> elementsCalls() { return this.elementsCalls; }
        public List<String> closedScopes() { return this.closedScopes; }
    }
}
