package io.github.dp3510.core.execution;
// java
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
import org.junit.jupiter.api.Test;
// core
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
import io.github.dp3510.core.interfaces.execution.LxTaskInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

import static org.junit.jupiter.api.Assertions.*;

// b-04 — ABANDONED lifecycle/outcome vocabulary: forceFinalizeRun is the
// "declared terminal while the worker may still be executing" path
// (abandon watchdog, shutdown drain stragglers, runWorkload escape) and
// must record ABANDONED — never FAILED — on the workload lifecycle,
// every still-open task slot and the WorkloadRunResult, exactly once
public class ExecutionAbandonedStateTest {

    private static final String FORCE_REASON = "test-force-finalize";

    // PINNED b-04 transition table — every reachable pre-terminal state
    // force-finalize can meet must reach ABANDONED through a direct
    // allowed edge (no illegal-transition error, terminal afterwards)
    @Test
    public void testForceFinalizeFromEveryPreTerminalStateDeclaresAbandoned() throws Exception {
        ExecutionLifecycleState[] preTerminalStates = {
            ExecutionLifecycleState.REGISTERED,
            ExecutionLifecycleState.READY,
            ExecutionLifecycleState.RUNNING,
            ExecutionLifecycleState.STOP_REQUESTED,
            ExecutionLifecycleState.STOPPING
        };

        Method forceFinalize = ExecutionManagerModule.class.getDeclaredMethod(
            "forceFinalizeRun", ActiveWorkloadRun.class, String.class);
        forceFinalize.setAccessible(true);

        for (ExecutionLifecycleState preState : preTerminalStates) {
            String tag = preState.name().toLowerCase();
            WorkloadRun run = newWorkloadRun("run-abandon-" + tag);
            CountingListener listener = new CountingListener();
            run.addListener(listener);

            LifecycleControllerModule taskLifecycle = new LifecycleControllerModule("task-" + tag);
            taskLifecycle.transition(ExecutionLifecycleState.READY, "task-accepted");

            TaskRun taskRun = newTaskRun(run, 0, "task-" + tag);
            run.addTaskRun(taskRun);

            LifecycleControllerModule workloadLifecycle = lifecycleInState(preState, "wrun-" + tag);
            run.bindLifecycle(workloadLifecycle);

            ExecutionCancellationToken workloadToken = new ExecutionCancellationToken("wl-" + tag, null);
            ActiveWorkloadRun activeRun = new ActiveWorkloadRun(
                "wl-" + tag,
                run,
                workloadLifecycle,
                workloadToken,
                null
            );
            activeRun.registerTaskRun(taskRun, taskLifecycle, null);

            forceFinalize.invoke(new ExecutionManagerModule(null, null, null, null), activeRun, FORCE_REASON);

            assertEquals(ExecutionLifecycleState.ABANDONED, workloadLifecycle.getState(),
                "workload lifecycle must be ABANDONED from " + preState);
            assertTrue(workloadLifecycle.isTerminal(), "ABANDONED must be terminal");
            assertEquals(ExecutionLifecycleState.ABANDONED, run.getState(),
                "bound run state must report ABANDONED from " + preState);

            assertEquals(TaskRunOutcome.ABANDONED, taskRun.getOutcome(),
                "the still-open slot must record ABANDONED from " + preState);
            assertEquals(ExecutionLifecycleState.ABANDONED, taskLifecycle.getState(),
                "the bound task lifecycle must be driven to ABANDONED from " + preState);
            assertEquals(FORCE_REASON, taskRun.getErrorMessage());

            assertEquals(1, listener.workloadFinishedCount.get(),
                "exactly one onWorkloadFinished from " + preState);
            assertNotNull(listener.workloadResult);
            assertEquals(WorkloadOutcome.ABANDONED, listener.workloadResult.getOutcome(),
                "WorkloadRunResult must carry ABANDONED from " + preState);
            assertEquals(FORCE_REASON, listener.workloadResult.getErrorMessage());
            assertEquals(0, listener.taskFinishedCount.get(),
                "per-task notifications stay suppressed from " + preState);
            assertEquals(0L, activeRun.getCompletionLatch().getCount(),
                "the completion latch must be released from " + preState);

            // exactly-once: a second force-finalize invocation is a no-op
            forceFinalize.invoke(new ExecutionManagerModule(null, null, null, null), activeRun, FORCE_REASON);
            assertEquals(1, listener.workloadFinishedCount.get(),
                "a repeated force-finalize must not re-notify from " + preState);
        }
    }

    // ABANDONED is terminal: no outbound transition is legal and the
    // snapshot reports isTerminal()=true
    @Test
    public void testAbandonedStateIsTerminalAndRejectsOutboundTransitions() {
        LifecycleControllerModule controller = new LifecycleControllerModule("run-abandoned-terminal");
        controller.transition(ExecutionLifecycleState.READY, "r");
        controller.transition(ExecutionLifecycleState.RUNNING, "r");

        assertTrue(controller.transition(ExecutionLifecycleState.ABANDONED, "force").getSuccess());
        assertEquals(ExecutionLifecycleState.ABANDONED, controller.getState());
        assertTrue(controller.isTerminal());

        for (ExecutionLifecycleState target : ExecutionLifecycleState.values()) {
            ProcessingResult<ExecutionLifecycleState> result = controller.transition(target, "probe");
            assertFalse(result.getSuccess(), "ABANDONED -> " + target + " must be rejected");
            assertTrue(result.getMessage().contains("[ABANDONED] -> [" + target + "]"),
                "error must name from->to, got: " + result.getMessage());
        }

        ProcessingResult<WorkloadStateSnapshot> snapshotResult = controller.fetchSnapshot();
        assertTrue(snapshotResult.getSuccess());
        WorkloadStateSnapshot snapshot = snapshotResult.getData();
        assertEquals(ExecutionLifecycleState.ABANDONED, snapshot.getState());
        assertTrue(snapshot.isTerminal(), "an ABANDONED snapshot must report isTerminal()");
        assertTrue(snapshot.getFinishedAtNanos() > 0L, "a terminal transition must stamp finishedAtNanos");
    }

    // illegal edges into ABANDONED from already-terminal states stay
    // rejected — COMPLETED/STOPPED/FAILED runs can never become ABANDONED
    @Test
    public void testTerminalStatesCannotTransitionToAbandoned() {
        ExecutionLifecycleState[] terminals = {
            ExecutionLifecycleState.COMPLETED,
            ExecutionLifecycleState.STOPPED,
            ExecutionLifecycleState.FAILED
        };

        for (ExecutionLifecycleState terminal : terminals) {
            LifecycleControllerModule controller = lifecycleInState(terminal, "run-terminal-" + terminal.name().toLowerCase());

            ProcessingResult<ExecutionLifecycleState> result = controller.transition(ExecutionLifecycleState.ABANDONED, "probe");
            assertFalse(result.getSuccess(), terminal + " -> ABANDONED must be rejected");
            assertEquals(terminal, controller.getState());
        }
    }

    // unbound run models (tests, hand-built descriptors) fall back to the
    // recorded outcome: ABANDONED maps to ExecutionLifecycleState.ABANDONED
    @Test
    public void testUnboundRunStateFallsBackToAbandonedOutcome() {
        WorkloadRun run = newWorkloadRun("run-unbound-abandoned");
        TaskRun taskRun = newTaskRun(run, 0, "unbound-task");
        run.addTaskRun(taskRun);

        assertTrue(taskRun.trySetTerminalOutcome(TaskRunOutcome.ABANDONED, System.nanoTime(), "force"));
        assertEquals(ExecutionLifecycleState.ABANDONED, taskRun.getState());

        run.setOutcome(WorkloadOutcome.ABANDONED);
        assertEquals(ExecutionLifecycleState.ABANDONED, run.getState());
    }

    // b-04 review regression — forceFinalizeRun stamps
    // run.setOutcome(ABANDONED) BEFORE its slot-claim loop, so a
    // straggler drain that wins tryClaimFinishedNotification inside
    // that window reports the recorded ABANDONED declaration through
    // fireWorkloadFinished — never a recomputed FAILED/COMPLETED
    @Test
    public void testEarlyAbandonedStampSurvivesStragglerDrainNotification() {
        WorkloadRun run = newWorkloadRun("run-early-abandoned-stamp");
        CountingListener listener = new CountingListener();
        run.addListener(listener);

        // a slot that already reached a real terminal outcome — the
        // natural aggregation would otherwise see only COMPLETED and
        // could even report COMPLETED if the early stamp were missing
        TaskRun taskRun = newTaskRun(run, 0, "early-stamp-task");
        run.addTaskRun(taskRun);
        assertTrue(taskRun.trySetTerminalOutcome(TaskRunOutcome.COMPLETED, System.nanoTime(), null));

        // the early stamp forceFinalizeRun now performs right after its
        // finalized CAS — before aggregateWorkloadResult re-stamps it
        run.setOutcome(WorkloadOutcome.ABANDONED);

        // the straggler drain wins the finished-notification CAS —
        // completeTaskRunSlot drives the counter to zero and fires
        // fireWorkloadFinished on the listener fan-out
        TaskRunExecutionSupport.completeTaskRunSlot(run, new AtomicInteger(1));

        assertEquals(1, listener.workloadFinishedCount.get(),
            "the drain path must emit exactly one onWorkloadFinished");
        assertNotNull(listener.workloadResult);
        assertEquals(WorkloadOutcome.ABANDONED, listener.workloadResult.getOutcome(),
            "a counter drain inside the force-finalize window must report the recorded ABANDONED declaration, not a recomputed outcome");
        assertEquals(WorkloadOutcome.ABANDONED, run.getOutcome());
    }

    // b-04 regression — the no-live-worker paths must KEEP FAILED:
    // discardUnadmittedRun (never admitted) never had a worker, so it
    // must not be swept into the ABANDONED vocabulary
    @Test
    public void testDiscardUnadmittedRunStillRecordsFailed() throws Exception {
        WorkloadRun run = newWorkloadRun("run-discard-still-failed");
        CountingListener listener = new CountingListener();
        run.addListener(listener);

        LifecycleControllerModule lifecycle = new LifecycleControllerModule("wrun-discard-still-failed");
        lifecycle.transition(ExecutionLifecycleState.READY, "run-accepted");
        lifecycle.transition(ExecutionLifecycleState.RUNNING, "run-dispatching");

        ActiveWorkloadRun activeRun = new ActiveWorkloadRun(
            "wl-discard-still-failed",
            run,
            lifecycle,
            new ExecutionCancellationToken("wl-discard-still-failed", null),
            null
        );

        Method discard = ExecutionManagerModule.class.getDeclaredMethod(
            "discardUnadmittedRun", ActiveWorkloadRun.class, String.class);
        discard.setAccessible(true);

        assertEquals(Boolean.TRUE, discard.invoke(new ExecutionManagerModule(null, null, null, null), activeRun, "admission-ceiling"));

        assertEquals(1, listener.workloadFinishedCount.get());
        assertNotNull(listener.workloadResult);
        assertEquals(WorkloadOutcome.FAILED, listener.workloadResult.getOutcome(),
            "a never-dispatched run has no live worker — it must stay FAILED, not ABANDONED");
        assertEquals(ExecutionLifecycleState.FAILED, lifecycle.getState());
    }

    // HELPERS
    private static LifecycleControllerModule lifecycleInState(
        ExecutionLifecycleState targetState,
        String runId
    ) {
        LifecycleControllerModule controller = new LifecycleControllerModule(runId);

        List<ExecutionLifecycleState> path = new ArrayList<>();
        path.add(ExecutionLifecycleState.READY);
        path.add(ExecutionLifecycleState.RUNNING);

        switch (targetState) {
            case REGISTERED -> path.clear();
            case READY -> path.subList(1, path.size()).clear();
            case RUNNING -> { }
            case STOP_REQUESTED -> path.add(ExecutionLifecycleState.STOP_REQUESTED);
            case STOPPING -> {
                path.add(ExecutionLifecycleState.STOP_REQUESTED);
                path.add(ExecutionLifecycleState.STOPPING);
            }
            case COMPLETED -> path.add(ExecutionLifecycleState.COMPLETED);
            case FAILED -> path.add(ExecutionLifecycleState.FAILED);
            case STOPPED -> {
                path.add(ExecutionLifecycleState.STOP_REQUESTED);
                path.add(ExecutionLifecycleState.STOPPING);
                path.add(ExecutionLifecycleState.STOPPED);
            }
            case ABANDONED -> path.add(ExecutionLifecycleState.ABANDONED);
        }

        for (ExecutionLifecycleState next : path) {
            ProcessingResult<ExecutionLifecycleState> result = controller.transition(next, "setup");
            assertTrue(result.getSuccess(), "setup transition to " + targetState + " failed at " + next + ": " + result.getMessage());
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
