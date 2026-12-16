package io.github.dp3510.core.execution;
// java
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
import org.junit.jupiter.api.Test;
// core
import io.github.dp3510.core.execution.models.ActiveWorkloadRun;
import io.github.dp3510.core.execution.models.ExecutionLifecycleState;
import io.github.dp3510.core.execution.models.TaskRun;
import io.github.dp3510.core.execution.models.TaskRunOutcome;
import io.github.dp3510.core.execution.models.WorkloadOutcome;
import io.github.dp3510.core.execution.models.WorkloadRun;
import io.github.dp3510.core.fault.FaultPolicy;
import io.github.dp3510.core.fault.modules.FakeExecutionListener;
import io.github.dp3510.core.fault.modules.ThrowingTask;
import io.github.dp3510.core.interfaces.execution.LxTaskInt;

import static org.junit.jupiter.api.Assertions.*;

// mat-09d leg 1 — workload/task listener faults at the module boundary.
// Exception-throwing listeners are isolated per-listener (the sibling
// still receives the callback); Error-throwing listeners are NOT — the
// per-listener catch is catch (Exception), so an Error aborts the
// remaining listener loop for that notification. The Error still cannot
// kill the worker: runTaskRunAndNotify's catch (Throwable) + the
// finally-decrement keep the slot/notification CAS exactly-once, and
// the workload-finished event still fires. The Error legs are named
// Characterization — they pin CURRENT behavior for the hardening
// backlog (B-* Error-isolation gap), they do not assert a fix.
public class ExecutionListenerFaultInjectionTest {

    // EXCEPTION — a listener throwing Exception on onTaskRunFinished is
    // logged and skipped; the NEXT listener still receives the same
    // callback and the run finalizes normally
    @Test
    public void testTaskFinishedListenerExceptionIsolatedSiblingsStillNotified() {
        WorkloadRun run = newWorkloadRun("run-listener-ex-task");
        FakeExecutionListener faulting = new FakeExecutionListener();
        faulting.setTaskFaultPolicy(FaultPolicy.once().asException("listener-boom"));
        FakeExecutionListener healthy = new FakeExecutionListener();
        run.addListener(faulting);
        run.addListener(healthy);

        TaskRun taskRun = newTaskRun(run, new ThrowingTask("task-1"));
        run.addTaskRun(taskRun);

        AtomicInteger remainingTaskRuns = new AtomicInteger(1);
        TaskRunExecutionSupport.runTaskRunAndNotify(taskRun, remainingTaskRuns);

        assertEquals(0, remainingTaskRuns.get(), "the slot counter must be consumed exactly once");
        assertEquals(0, faulting.getTaskFinishedCount(), "the faulting listener throws before recording");
        assertEquals(1, healthy.getTaskFinishedCount(), "the sibling listener must still receive onTaskRunFinished");
        assertEquals(1, healthy.getWorkloadFinishedCount(), "the run must still finalize with exactly one onWorkloadFinished");
        assertEquals(WorkloadOutcome.COMPLETED, healthy.getWorkloadResult().getOutcome());
    }

    // ERROR (characterization) — a listener throwing Error on
    // onTaskRunFinished escapes the per-listener catch (Exception): the
    // remaining listeners are SKIPPED for that callback, the Error is
    // caught by runTaskRunAndNotify's catch (Throwable), the slot is
    // still consumed and onWorkloadFinished still fires exactly once.
    // Current contract: Error = sibling starvation for that event.
    @Test
    public void testTaskFinishedListenerErrorSkipsSiblingsButWorkerSurvivesCharacterization() {
        WorkloadRun run = newWorkloadRun("run-listener-err-task");
        FakeExecutionListener faulting = new FakeExecutionListener();
        faulting.setTaskFaultPolicy(FaultPolicy.once().asError("listener-error"));
        FakeExecutionListener healthy = new FakeExecutionListener();
        run.addListener(faulting);
        run.addListener(healthy);

        TaskRun taskRun = newTaskRun(run, new ThrowingTask("task-1"));
        run.addTaskRun(taskRun);

        AtomicInteger remainingTaskRuns = new AtomicInteger(1);
        TaskRunExecutionSupport.runTaskRunAndNotify(taskRun, remainingTaskRuns);

        assertEquals(0, remainingTaskRuns.get(), "the slot counter must be consumed exactly once even on the Error path");
        assertEquals(TaskRunOutcome.COMPLETED, run.getTaskRuns().get(0).getOutcome(), "the task outcome claim is unaffected by the listener Error");
        // CHARACTERIZATION: the Error aborted the listener loop — the
        // sibling never saw onTaskRunFinished for this run
        assertEquals(0, healthy.getTaskFinishedCount(), "CURRENT CONTRACT: an Error in one listener starves later listeners of that callback");
        // but the workload-level notification is a separate fan-out and
        // still reaches every listener exactly once
        assertEquals(1, healthy.getWorkloadFinishedCount(), "onWorkloadFinished must still fire exactly once");
        assertEquals(WorkloadOutcome.COMPLETED, healthy.getWorkloadResult().getOutcome());
    }

    // EXCEPTION — same isolation on the workload-finished callback:
    // the faulting listener is skipped, the sibling still receives the
    // single onWorkloadFinished
    @Test
    public void testWorkloadFinishedListenerExceptionIsolatedSiblingsStillNotified() {
        WorkloadRun run = newWorkloadRun("run-listener-ex-wl");
        FakeExecutionListener faulting = new FakeExecutionListener();
        faulting.setWorkloadFaultPolicy(FaultPolicy.once().asException("listener-boom"));
        FakeExecutionListener healthy = new FakeExecutionListener();
        run.addListener(faulting);
        run.addListener(healthy);

        TaskRun taskRun = newTaskRun(run, new ThrowingTask("task-1"));
        run.addTaskRun(taskRun);

        AtomicInteger remainingTaskRuns = new AtomicInteger(1);
        TaskRunExecutionSupport.runTaskRunAndNotify(taskRun, remainingTaskRuns);

        assertEquals(0, remainingTaskRuns.get());
        assertEquals(1, healthy.getTaskFinishedCount());
        assertEquals(1, healthy.getWorkloadFinishedCount(), "the sibling must still receive the single onWorkloadFinished");
        assertEquals(WorkloadOutcome.COMPLETED, healthy.getWorkloadResult().getOutcome());
    }

    // ERROR (characterization) — an Error on onWorkloadFinished aborts
    // the fan-out loop inside TaskRunExecutionSupport.fireWorkloadFinished;
    // completeTaskRunSlot's catch (Throwable) swallows it, the finished
    // claim stays consumed (no re-fire possible) and later listeners are
    // starved for this event
    @Test
    public void testWorkloadFinishedListenerErrorSkipsSiblingsClaimConsumedCharacterization() {
        WorkloadRun run = newWorkloadRun("run-listener-err-wl");
        FakeExecutionListener faulting = new FakeExecutionListener();
        faulting.setWorkloadFaultPolicy(FaultPolicy.once().asError("listener-error"));
        FakeExecutionListener healthy = new FakeExecutionListener();
        run.addListener(faulting);
        run.addListener(healthy);

        TaskRun taskRun = newTaskRun(run, new ThrowingTask("task-1"));
        run.addTaskRun(taskRun);

        AtomicInteger remainingTaskRuns = new AtomicInteger(1);
        TaskRunExecutionSupport.runTaskRunAndNotify(taskRun, remainingTaskRuns);

        assertEquals(0, remainingTaskRuns.get(), "the slot counter must be consumed exactly once");
        assertEquals(1, healthy.getTaskFinishedCount(), "the per-task notification completed before the workload fan-out");
        // CHARACTERIZATION: the finished-notification CAS was claimed
        // BEFORE the listener loop, so the Error-starved sibling can
        // never be re-notified — exactly-once is preserved at the cost
        // of sibling starvation
        assertEquals(0, healthy.getWorkloadFinishedCount(), "CURRENT CONTRACT: an Error in one workload listener starves later listeners permanently for this run");
        assertEquals(WorkloadOutcome.COMPLETED, run.getOutcome(), "the run outcome is recorded before the listener fan-out");
    }

    // ERROR (characterization) — the MANAGER-side synthesized notify
    // path (discardUnadmittedRun -> notifyWorkloadFinishedListeners)
    // has the same catch (Exception) per-listener isolation: an Error
    // propagates out of the whole discard unwind (its catch is also
    // Exception-only) AFTER the finalized CAS was claimed — the run is
    // left half-unwound with no retry possible. Real callers are saved
    // only by runWorkload's outer catch (Throwable).
    @Test
    public void testManagerSideWorkloadNotifyErrorEscapesDiscardUnwindCharacterization() throws Exception {
        WorkloadRun run = newWorkloadRun("run-manager-listener-err");
        FakeExecutionListener faulting = new FakeExecutionListener();
        faulting.setWorkloadFaultPolicy(FaultPolicy.once().asError("listener-error"));
        FakeExecutionListener healthy = new FakeExecutionListener();
        run.addListener(faulting);
        run.addListener(healthy);

        TaskRun taskRun = newTaskRun(run, new ThrowingTask("task-1"));
        run.addTaskRun(taskRun);

        io.github.dp3510.core.execution.ExecutionCancellationToken workloadToken =
            new io.github.dp3510.core.execution.ExecutionCancellationToken("wl-manager-listener-err", null);
        LifecycleControllerModule lifecycle = new LifecycleControllerModule("wrun-manager-listener-err");
        lifecycle.transition(ExecutionLifecycleState.READY, "run-accepted");
        lifecycle.transition(ExecutionLifecycleState.RUNNING, "run-dispatching");

        ActiveWorkloadRun activeRun = new ActiveWorkloadRun(
            "wl-manager-listener-err",
            run,
            lifecycle,
            workloadToken,
            null
        );

        ExecutionManagerModule manager = new ExecutionManagerModule(null, null, null, null);

        Method discard = ExecutionManagerModule.class.getDeclaredMethod("discardUnadmittedRun", ActiveWorkloadRun.class, String.class);
        discard.setAccessible(true);

        InvocationTargetException thrown = assertThrows(InvocationTargetException.class, new org.junit.jupiter.api.function.Executable() {
            @Override
            public void execute() throws Throwable {
                discard.invoke(manager, activeRun, "admission-ceiling");
            }
        });
        assertTrue(thrown.getCause() instanceof Error, "the listener Error must propagate out of the manager notify path, got [" + thrown.getCause() + "]");

        // CHARACTERIZATION: the finalized CAS was claimed before the
        // notify, so a retry cannot re-run the unwind; the healthy
        // sibling was starved by the aborted fan-out
        assertEquals(0, healthy.getWorkloadFinishedCount());
        Object second = discard.invoke(manager, activeRun, "admission-ceiling");
        assertEquals(Boolean.FALSE, second, "the finalized claim must stay consumed — no retry of the aborted unwind");
        assertEquals(0, healthy.getWorkloadFinishedCount());
    }

    // HELPERS
    private static WorkloadRun newWorkloadRun(
        String runId
    ) {
        return new WorkloadRun(runId, new FakeWorkload());
    }

    private static TaskRun newTaskRun(
        WorkloadRun run,
        LxTaskInt task
    ) {
        TaskRun taskRun = new TaskRun("task-run-0", 0, task, run);
        taskRun.setContext(new FakeTaskContext(null));
        taskRun.setCancellationToken(null);
        return taskRun;
    }

    // FAKES — minimal workload/context; tasks come from the fault harness
    private static class FakeWorkload implements io.github.dp3510.core.interfaces.execution.LxWorkloadInt {

        @Override
        public String getWorkloadId() { return "fake-workload"; }
        @Override
        public String getWorkloadName() { return "Fake Workload"; }
        @Override
        public io.github.dp3510.core.tools.debugging.ProcessingResult<List<LxTaskInt>> fetchTasks() {
            return io.github.dp3510.core.tools.debugging.ProcessingResult.success(new java.util.ArrayList<>());
        }
        @Override
        public io.github.dp3510.core.interfaces.configuration.LxWorkloadConfigurationInt getConfiguration() { return null; }
        @Override
        public io.github.dp3510.core.tools.debugging.ProcessingResult<Boolean> validate() {
            return io.github.dp3510.core.tools.debugging.ProcessingResult.success(true);
        }
    }

    private static class FakeTaskContext implements io.github.dp3510.core.interfaces.execution.LxExecutionContextInt {

        private final io.github.dp3510.core.interfaces.execution.LxCancellationTokenInt taskToken;

        private FakeTaskContext(
            io.github.dp3510.core.interfaces.execution.LxCancellationTokenInt taskToken
        ) {
            this.taskToken = taskToken;
        }

        @Override
        public String getWorkloadId() { return "fake-workload"; }
        @Override
        public io.github.dp3510.core.interfaces.execution.LxCancellationTokenInt getCancellationToken() { return this.taskToken; }
        @Override
        public io.github.dp3510.core.interfaces.execution.LxCancellationTokenInt getWorkloadCancellationToken() { return this.taskToken; }
        @Override
        public io.github.dp3510.core.interfaces.execution.LxExecutionMetricsInt getMetrics() { return null; }
        @Override
        public io.github.dp3510.core.interfaces.progress.LxProgressSessionInt getWorkloadProgress() { return null; }
        @Override
        public io.github.dp3510.core.interfaces.configuration.LxWorkloadConfigurationInt getConfiguration() { return null; }
        @Override
        public io.github.dp3510.core.tools.debugging.ProcessingResult<Boolean> requestWorkloadTermination(
            String reason
        ) {
            return io.github.dp3510.core.tools.debugging.ProcessingResult.success(true);
        }
        @Override
        public String getTaskId() { return "task-1"; }
        @Override
        public io.github.dp3510.core.interfaces.execution.LxExecutionProfileInt getProfile() { return null; }
        @Override
        public io.github.dp3510.core.interfaces.progress.LxProgressSessionInt getTaskProgress() { return null; }
        @Override
        public io.github.dp3510.core.interfaces.execution.LxExecutionCycleInt getCurrentCycle() { return null; }
        @Override
        public io.github.dp3510.core.tools.debugging.ProcessingResult<io.github.dp3510.core.interfaces.execution.LxExecutionCheckpointInt> fetchCheckpoint() {
            return io.github.dp3510.core.tools.debugging.ProcessingResult.success((io.github.dp3510.core.interfaces.execution.LxExecutionCheckpointInt) null);
        }
        @Override
        public io.github.dp3510.core.tools.debugging.ProcessingResult<Boolean> saveCheckpoint(
            io.github.dp3510.core.interfaces.execution.LxExecutionCheckpointInt checkpoint
        ) {
            return io.github.dp3510.core.tools.debugging.ProcessingResult.success(true);
        }
        @Override
        public io.github.dp3510.core.interfaces.execution.LxCancellationTokenInt getTaskCancellationToken() { return this.taskToken; }
    }
}
