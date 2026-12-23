package io.github.dp3510.core.execution;
// java
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
// mvn
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// core
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.execution.models.ActiveWorkloadRun;
import io.github.dp3510.core.execution.models.ExecutionLifecycleState;
import io.github.dp3510.core.execution.models.ExecutionMetricsSnapshot;
import io.github.dp3510.core.execution.models.TaskRun;
import io.github.dp3510.core.execution.models.WorkloadRun;
import io.github.dp3510.core.interfaces.configuration.LxTaskConfigurationInt;
import io.github.dp3510.core.interfaces.configuration.LxWorkloadConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxCancellationTokenInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionMetricsInt;
import io.github.dp3510.core.interfaces.execution.LxTaskInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadInt;
import io.github.dp3510.core.modules.ExecutionModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

import static org.junit.jupiter.api.Assertions.*;

// b-06 — escalation safety: interrupt escalation
// (requestCancellation(..., interruptThreads=true)) can only reach
// threads tracked on ENGINE ExecutionCancellationToken instances.
// TaskRunExecutionSupport.resolveTrackableToken classifies task tokens
// by concrete type, so a foreign LxCancellationTokenInt silently
// degrades the run to cooperative-cancel-only. At abandon-escalation
// time the manager must emit ONE degraded WARNING per run and
// increment execution.cancellation.escalation.degraded exactly once —
// engine-token runs must stay silent
public class EscalationDegradationTest {

    private ExecutionModule originalExecutionModule;

    @BeforeEach
    public void setUp() {
        this.originalExecutionModule = ModuleManager.getExecutionModule();
        ModuleManager.setExecutionModule(new ExecutionModule());

        // the metrics registry is a shared ModuleManager singleton a
        // sibling test may have disabled or stopped — replace it with a
        // fresh enabled instance so the degraded counter is observable
        ModuleManager.removeModule(io.github.dp3510.core.interfaces.execution.LxExecutionMetricsInt.class);
        ModuleManager.removeModule(ExecutionMetricsRegistryModule.class);
        ModuleManager.initExecutionMetrics();

        io.github.dp3510.core.interfaces.execution.LxExecutionMetricsInt metrics = ModuleManager.getExecutionMetrics();

        if (metrics instanceof ExecutionMetricsRegistryModule)
            ((ExecutionMetricsRegistryModule) metrics).updateMetricsConfiguration(true, ExecutionMetricsRegistryModule.DEFAULT_METRICS_LOG_INTERVAL_MS);
    }

    @AfterEach
    public void tearDown() {
        ModuleManager.setExecutionModule(this.originalExecutionModule != null ? this.originalExecutionModule : new ExecutionModule());
    }

    // foreign task token: abandon escalation fires the cooperative+
    // interrupt cancel on the workload token, emits the degraded signal
    // exactly once per run, and the run still abandons on schedule —
    // the degradation is loud, never a hidden behavior change
    @Test
    public void testForeignTokenEmitsExactlyOneDegradedSignal() throws Exception {
        ExecutionManagerModule manager = new ExecutionManagerModule(null, null, null, null);

        WorkloadRun run = newWorkloadRun("run-degraded-foreign");
        LifecycleControllerModule lifecycle = lifecycleInState(ExecutionLifecycleState.STOP_REQUESTED, run.getRunId());
        run.bindLifecycle(lifecycle);

        ExecutionCancellationToken workloadToken = new ExecutionCancellationToken("wl-degraded-foreign", null);

        TaskRun foreignTask = newTaskRun(run, 0, "foreign-task");
        foreignTask.setCancellationToken(new StubForeignToken());
        TaskRun engineTask = newTaskRun(run, 1, "engine-task");
        engineTask.setCancellationToken(new ExecutionCancellationToken("task-degraded-engine", workloadToken));
        run.addTaskRun(foreignTask);
        run.addTaskRun(engineTask);

        ActiveWorkloadRun activeRun = new ActiveWorkloadRun("wl-degraded-foreign", run, lifecycle, workloadToken, null);
        activeRun.markCancellationRequested();

        long degradedBefore = readDegradedCounter();

        // past the abandon timeout -> interrupt escalation + degraded warning
        Thread.sleep(5L);
        invokeCheckAbandonDeadline(manager, activeRun, 0L, System.nanoTime());

        assertTrue(activeRun.getAbandonInterruptAtNanos() > 0L, "interrupt escalation must have fired");
        assertTrue(workloadToken.isCancellationRequested(), "the escalation cancel must reach the workload token");
        assertEquals(degradedBefore + 1, readDegradedCounter(),
            "exactly one escalation.degraded increment per warned run");

        // the once-only guard: a repeated evaluation must not re-warn or
        // re-count even though the foreign token is still there
        invokeWarnOnceOnDegradedEscalation(manager, activeRun);
        invokeWarnOnceOnDegradedEscalation(manager, activeRun);
        assertEquals(degradedBefore + 1, readDegradedCounter(),
            "the degraded signal is once-per-run — repeats are suppressed");

        // past the post-escalation grace -> ABANDONED; the ack stays 0
        // because the foreign task token never observed through the
        // engine (this run's workload token was never checkpointed either)
        invokeCheckAbandonDeadline(manager, activeRun, 0L,
            activeRun.getAbandonInterruptAtNanos() + TimeUnit.MILLISECONDS.toNanos(251L));

        assertEquals(ExecutionLifecycleState.ABANDONED, lifecycle.getState(),
            "the degraded run must still abandon on the unchanged watchdog schedule");
        assertEquals(0L, activeRun.getCancelAcknowledgedAtNanos());
    }

    // control: a run whose task tokens are ALL engine tokens escalates
    // silently — no degraded WARNING, no metric increment
    @Test
    public void testEngineTokensDoNotEmitDegradedSignal() throws Exception {
        ExecutionManagerModule manager = new ExecutionManagerModule(null, null, null, null);

        WorkloadRun run = newWorkloadRun("run-degraded-engine");
        LifecycleControllerModule lifecycle = lifecycleInState(ExecutionLifecycleState.STOP_REQUESTED, run.getRunId());
        run.bindLifecycle(lifecycle);

        ExecutionCancellationToken workloadToken = new ExecutionCancellationToken("wl-degraded-engine", null);

        for (int i = 0; i < 3; i++) {
            TaskRun taskRun = newTaskRun(run, i, "engine-task-" + i);
            taskRun.setCancellationToken(new ExecutionCancellationToken("task-degraded-" + i, workloadToken));
            run.addTaskRun(taskRun);
        }

        ActiveWorkloadRun activeRun = new ActiveWorkloadRun("wl-degraded-engine", run, lifecycle, workloadToken, null);
        activeRun.markCancellationRequested();

        long degradedBefore = readDegradedCounter();

        Thread.sleep(5L);
        invokeCheckAbandonDeadline(manager, activeRun, 0L, System.nanoTime());
        invokeWarnOnceOnDegradedEscalation(manager, activeRun);

        assertTrue(activeRun.getAbandonInterruptAtNanos() > 0L, "engine-token escalation must still fire");
        assertEquals(degradedBefore, readDegradedCounter(),
            "an all-engine-token run must not count as degraded");
    }

    // all-foreign run: every task token foreign -> still exactly one
    // signal, and the message accounts for the full foreign count
    @Test
    public void testAllForeignTokensStillWarnOnce() throws Exception {
        ExecutionManagerModule manager = new ExecutionManagerModule(null, null, null, null);

        WorkloadRun run = newWorkloadRun("run-degraded-all-foreign");
        LifecycleControllerModule lifecycle = lifecycleInState(ExecutionLifecycleState.STOP_REQUESTED, run.getRunId());
        run.bindLifecycle(lifecycle);

        ExecutionCancellationToken workloadToken = new ExecutionCancellationToken("wl-degraded-all-foreign", null);

        for (int i = 0; i < 2; i++) {
            TaskRun taskRun = newTaskRun(run, i, "foreign-" + i);
            taskRun.setCancellationToken(new StubForeignToken());
            run.addTaskRun(taskRun);
        }

        ActiveWorkloadRun activeRun = new ActiveWorkloadRun("wl-degraded-all-foreign", run, lifecycle, workloadToken, null);
        activeRun.markCancellationRequested();

        long degradedBefore = readDegradedCounter();

        Thread.sleep(5L);
        invokeCheckAbandonDeadline(manager, activeRun, 0L, System.nanoTime());
        invokeWarnOnceOnDegradedEscalation(manager, activeRun);

        assertEquals(degradedBefore + 1, readDegradedCounter(),
            "an all-foreign run warns exactly once, not once per token");
    }

    // HELPERS
    private static void invokeCheckAbandonDeadline(
        ExecutionManagerModule manager,
        ActiveWorkloadRun activeRun,
        long abandonTimeoutMillis,
        long nowNanos
    ) throws Exception {
        Method check = ExecutionManagerModule.class.getDeclaredMethod(
            "checkAbandonDeadline", ActiveWorkloadRun.class, long.class, long.class);
        check.setAccessible(true);
        check.invoke(manager, activeRun, abandonTimeoutMillis, nowNanos);
    }

    private static void invokeWarnOnceOnDegradedEscalation(
        ExecutionManagerModule manager,
        ActiveWorkloadRun activeRun
    ) throws Exception {
        Method warn = ExecutionManagerModule.class.getDeclaredMethod(
            "warnOnceOnDegradedEscalation", ActiveWorkloadRun.class);
        warn.setAccessible(true);
        warn.invoke(manager, activeRun);
    }

    // reads the GLOBAL-scope escalation.degraded counter; absent series
    // reads as 0 (the counter only exists after the first increment)
    private static long readDegradedCounter() {
        try {
            LxExecutionMetricsInt metrics = ModuleManager.getExecutionMetrics();

            if (!(metrics instanceof ExecutionMetricsRegistryModule))
                return 0L;

            ProcessingResult<ExecutionMetricsSnapshot> snapshotResult =
                ((ExecutionMetricsRegistryModule) metrics).fetchMetricsSnapshot(ExecutionMetricsRegistryModule.GLOBAL_SCOPE_KEY);

            if (snapshotResult == null || !snapshotResult.getSuccess() || snapshotResult.getData() == null)
                return 0L;

            Long value = snapshotResult.getData().getCounters()
                .get(ExecutionMetricsRegistryModule.METRIC_CANCELLATION_ESCALATION_DEGRADED);

            return value == null ? 0L : value;
        }
        catch (Exception e) {
            return 0L;
        }
    }

    private static LifecycleControllerModule lifecycleInState(
        ExecutionLifecycleState targetState,
        String runId
    ) {
        LifecycleControllerModule controller = new LifecycleControllerModule(runId);

        List<ExecutionLifecycleState> path = new ArrayList<>();
        path.add(ExecutionLifecycleState.READY);
        path.add(ExecutionLifecycleState.RUNNING);

        switch (targetState) {
            case STOP_REQUESTED -> path.add(ExecutionLifecycleState.STOP_REQUESTED);
            default -> { }
        }

        for (ExecutionLifecycleState next : path) {
            ProcessingResult<ExecutionLifecycleState> result = controller.transition(next, "setup");
            assertTrue(result.getSuccess(), "setup transition failed at " + next + ": " + result.getMessage());
        }

        return controller;
    }

    private static WorkloadRun newWorkloadRun(
        String runId
    ) {
        return new WorkloadRun(runId, new FakeWorkload());
    }

    private static TaskRun newTaskRun(
        WorkloadRun run,
        int index,
        String taskId
    ) {
        TaskRun taskRun = new TaskRun("task-run-" + index + "-" + taskId, index, new FakeTask(taskId), run);
        taskRun.setContext(null);
        taskRun.setCancellationToken(null);
        return taskRun;
    }

    // FAKES
    private static class FakeTask implements LxTaskInt {

        private final String taskId;

        private FakeTask(
            String taskId
        ) {
            this.taskId = taskId;
        }

        @Override
        public String getTaskId() { return this.taskId; }
        @Override
        public LxTaskConfigurationInt getConfiguration() { return null; }
        @Override
        public ProcessingResult<Boolean> validate() {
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

    private static class StubForeignToken implements LxCancellationTokenInt {

        private volatile boolean cancelled;
        private volatile String reason;

        @Override
        public boolean isCancellationRequested() { return this.cancelled; }

        @Override
        public String getCancellationReason() { return this.reason; }

        @Override
        public boolean checkpoint(
            String location
        ) {
            return !this.cancelled;
        }

        @Override
        public ProcessingResult<Boolean> requestCancellation(
            String reason
        ) {
            return this.requestCancellation(reason, true);
        }

        @Override
        public ProcessingResult<Boolean> requestCancellation(
            String reason,
            boolean interruptThreads
        ) {
            this.reason = reason;
            this.cancelled = true;
            return ProcessingResult.successWithoutOutput(ProcessingResult.LogStatus.INFO, "cancelled", true);
        }

        @Override
        public void registerCheckpoint(
            io.github.dp3510.core.interfaces.execution.LxCancellationCheckpointInt checkpoint
        ) {
        }

        @Override
        public ProcessingResult<Boolean> awaitCheckpoint(
            long timeoutMillis
        ) {
            return ProcessingResult.successWithoutOutput(ProcessingResult.LogStatus.INFO, "no wait", !this.cancelled);
        }

        @Override
        public LxCancellationTokenInt getParentToken() { return null; }
    }
}
