package io.github.dp3510.core.execution;
// java
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// core
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.execution.models.ActiveWorkloadRun;
import io.github.dp3510.core.execution.models.ExecutionLifecycleState;
import io.github.dp3510.core.execution.models.TaskRun;
import io.github.dp3510.core.execution.models.WorkloadRun;
import io.github.dp3510.core.execution.models.WorkloadStateSnapshot;
import io.github.dp3510.core.interfaces.configuration.LxTaskConfigurationInt;
import io.github.dp3510.core.interfaces.configuration.LxWorkloadConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxCancellationTokenInt;
import io.github.dp3510.core.interfaces.execution.LxTaskInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadInt;
import io.github.dp3510.core.modules.ExecutionModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

import static org.junit.jupiter.api.Assertions.*;

// b-06 — cancellation acknowledgement semantics: the REQUEST stamp
// (cancelRequestedAtNanos / STOP_REQUESTED) is split from the OBSERVED
// stamp (cancelAcknowledgedAtNanos / STOPPING "cancel-acknowledged"),
// driven by the workload engine token's once-only observation callback.
// Engine tokens acknowledge through checkpoint/awaitCheckpoint/
// isCancellationRequested observation points (propagated up the parent
// chain); foreign LxCancellationTokenInt implementations never fire the
// hook so their runs stay unacknowledged — and the abandon watchdog
// stays keyed on the REQUEST age, never on the ack
public class CancellationAcknowledgementTest {

    private ExecutionModule originalExecutionModule;

    @BeforeEach
    public void captureExecutionModule() {
        this.originalExecutionModule = ModuleManager.getExecutionModule();
        ModuleManager.setExecutionModule(new ExecutionModule());
    }

    @AfterEach
    public void restoreExecutionModule() {
        ModuleManager.setExecutionModule(this.originalExecutionModule != null ? this.originalExecutionModule : new ExecutionModule());
    }

    // engine token happy path: cancel requested -> a TASK-token
    // checkpoint observes -> the observation propagates up to the
    // workload token, fires the once-only callback, stamps the
    // acknowledgement, hops STOP_REQUESTED -> STOPPING and records the
    // observation on the lifecycle snapshot
    @Test
    public void testEngineTokenCheckpointAcknowledgesCancellation() throws Exception {
        ExecutionManagerModule manager = new ExecutionManagerModule(null, null, null, null);
        WorkloadRun run = newWorkloadRun("run-ack-engine");
        LifecycleControllerModule lifecycle = lifecycleInState(ExecutionLifecycleState.STOP_REQUESTED, run.getRunId());
        run.bindLifecycle(lifecycle);

        ExecutionCancellationToken workloadToken = new ExecutionCancellationToken("wl-ack-engine", null);
        ExecutionCancellationToken taskToken = new ExecutionCancellationToken("task-ack-engine", workloadToken);

        TaskRun taskRun = newTaskRun(run, 0, "ack-task");
        taskRun.setCancellationToken(taskToken);
        run.addTaskRun(taskRun);

        ActiveWorkloadRun activeRun = newActiveWorkloadRun(run, "wl-ack-engine", lifecycle, workloadToken);

        wireCancelObservation(manager, activeRun);

        // mirrors requestWorkloadCancellation: cooperative token cancel
        // first, then the request-side stamps + watchdog arm
        workloadToken.requestCancellation("test-cancel", false);
        markCancellationRequested(manager, activeRun);

        assertEquals(0L, activeRun.getCancelAcknowledgedAtNanos(), "ack must be 0 before any observation");
        assertEquals(ExecutionLifecycleState.STOP_REQUESTED, lifecycle.getState());

        // the worker's first checkpoint sees the cancel — observation
        // propagates task -> workload token and fires the callback
        assertFalse(taskToken.checkpoint("task-loop"), "checkpoint must report cancellation");

        assertTrue(activeRun.getCancelAcknowledgedAtNanos() > 0L, "the engine observation must stamp the acknowledgement");
        assertTrue(workloadToken.getCancelObservedAtNanos() > 0L, "the workload token itself must be stamped through ancestor propagation");
        assertEquals(ExecutionLifecycleState.STOPPING, lifecycle.getState(),
            "the acknowledgement must drive STOP_REQUESTED -> STOPPING");
        assertEquals("cancel-acknowledged", lifecycle.getStateReason());

        // snapshot fields: requested + acknowledged + the propagated
        // checkpoint location (the observing token was the TASK token —
        // the location must still surface on the run snapshot)
        ProcessingResult<WorkloadStateSnapshot> snapshotResult = lifecycle.fetchSnapshot();
        assertTrue(snapshotResult.getSuccess());
        WorkloadStateSnapshot snapshot = snapshotResult.getData();
        assertTrue(snapshot.getCancelRequestedAtNanos() > 0L, "the request stamp must be recorded");
        assertTrue(snapshot.getCancelAcknowledgedAtNanos() > 0L, "the ack stamp must be recorded");
        assertEquals("task-loop", snapshot.getLastCheckpointLocation(),
            "the observing checkpoint location must propagate to the run snapshot");
        assertFalse(snapshot.isTerminal(), "STOPPING is not terminal");
    }

    // awaitCheckpoint path: the cancel is observed while parked — the
    // WARNING result is returned AND the observation stamp + callback
    // fire AFTER the awaitLock monitor is released (T-0002). The
    // callback drives a lifecycle transition + controller record, so
    // firing it under the monitor would be a lock-ordering violation;
    // this test proves the post-lock path still acknowledges correctly
    // and does not deadlock
    @Test
    public void testAwaitCheckpointObservesAndAcknowledges() throws Exception {
        ExecutionManagerModule manager = new ExecutionManagerModule(null, null, null, null);
        WorkloadRun run = newWorkloadRun("run-ack-await");
        LifecycleControllerModule lifecycle = lifecycleInState(ExecutionLifecycleState.STOP_REQUESTED, run.getRunId());
        run.bindLifecycle(lifecycle);

        ExecutionCancellationToken workloadToken = new ExecutionCancellationToken("wl-ack-await", null);

        ActiveWorkloadRun activeRun = newActiveWorkloadRun(run, "wl-ack-await", lifecycle, workloadToken);
        wireCancelObservation(manager, activeRun);
        markCancellationRequested(manager, activeRun);

        workloadToken.requestCancellation("test-cancel", false);

        // non-parking await — must return the pinned WARNING result and
        // still record the observation
        ProcessingResult<Boolean> awaitResult = workloadToken.awaitCheckpoint(0L);
        assertFalse(awaitResult.getSuccess(), "awaitCheckpoint must report the WARNING cancel outcome");
        assertEquals(ProcessingResult.LogStatus.WARNING, awaitResult.getLogStatus());

        assertTrue(activeRun.getCancelAcknowledgedAtNanos() > 0L, "awaitCheckpoint observation must stamp the ack");
        assertEquals(ExecutionLifecycleState.STOPPING, lifecycle.getState());

        ProcessingResult<WorkloadStateSnapshot> snapshotResult = lifecycle.fetchSnapshot();
        assertTrue(snapshotResult.getSuccess());
        assertTrue(snapshotResult.getData().getCancelAcknowledgedAtNanos() > 0L);
    }

    // isCancellationRequested() poll path — a bare poll (no checkpoint)
    // also acknowledges; the location stays null which is honest
    @Test
    public void testIsCancellationRequestedPollAcknowledges() throws Exception {
        ExecutionManagerModule manager = new ExecutionManagerModule(null, null, null, null);
        WorkloadRun run = newWorkloadRun("run-ack-poll");
        LifecycleControllerModule lifecycle = lifecycleInState(ExecutionLifecycleState.STOP_REQUESTED, run.getRunId());
        run.bindLifecycle(lifecycle);

        ExecutionCancellationToken workloadToken = new ExecutionCancellationToken("wl-ack-poll", null);
        ActiveWorkloadRun activeRun = newActiveWorkloadRun(run, "wl-ack-poll", lifecycle, workloadToken);
        wireCancelObservation(manager, activeRun);
        markCancellationRequested(manager, activeRun);

        workloadToken.requestCancellation("test-cancel", false);

        assertTrue(workloadToken.isCancellationRequested());
        assertTrue(activeRun.getCancelAcknowledgedAtNanos() > 0L);
        assertEquals(ExecutionLifecycleState.STOPPING, lifecycle.getState());

        ProcessingResult<WorkloadStateSnapshot> snapshotResult = lifecycle.fetchSnapshot();
        assertTrue(snapshotResult.getSuccess());
        assertNull(snapshotResult.getData().getLastCheckpointLocation(),
            "a bare poll observes without a checkpoint location — null is honest");
    }

    // foreign token: the workload token stays engine (so the run can be
    // cancelled) but the task token is a foreign LxCancellationTokenInt —
    // its cancellation is invisible to the engine, so the ack stays 0
    // forever and the lifecycle stays STOP_REQUESTED (never STOPPING)
    @Test
    public void testForeignTaskTokenNeverAcknowledges() throws Exception {
        ExecutionManagerModule manager = new ExecutionManagerModule(null, null, null, null);
        WorkloadRun run = newWorkloadRun("run-ack-foreign");
        LifecycleControllerModule lifecycle = lifecycleInState(ExecutionLifecycleState.STOP_REQUESTED, run.getRunId());
        run.bindLifecycle(lifecycle);

        ExecutionCancellationToken workloadToken = new ExecutionCancellationToken("wl-ack-foreign", null);
        StubForeignToken foreignToken = new StubForeignToken();

        TaskRun taskRun = newTaskRun(run, 0, "foreign-task");
        taskRun.setCancellationToken(foreignToken);
        run.addTaskRun(taskRun);

        ActiveWorkloadRun activeRun = newActiveWorkloadRun(run, "wl-ack-foreign", lifecycle, workloadToken);
        wireCancelObservation(manager, activeRun);
        markCancellationRequested(manager, activeRun);

        // the cooperative cancel reaches the foreign token — its worker
        // sees it — but the ENGINE token hierarchy never observes
        workloadToken.requestCancellation("test-cancel", false);
        foreignToken.requestCancellation("test-cancel", false);

        // even polling the foreign token cannot stamp the engine ack
        assertTrue(foreignToken.isCancellationRequested());
        assertFalse(foreignToken.checkpoint("foreign-loop"));

        assertEquals(0L, activeRun.getCancelAcknowledgedAtNanos(),
            "a foreign token must never produce an engine acknowledgement");
        assertEquals(ExecutionLifecycleState.STOP_REQUESTED, lifecycle.getState(),
            "without an engine observation the run must stay STOP_REQUESTED");

        ProcessingResult<WorkloadStateSnapshot> snapshotResult = lifecycle.fetchSnapshot();
        assertTrue(snapshotResult.getSuccess());
        assertTrue(snapshotResult.getData().getCancelRequestedAtNanos() > 0L);
        assertEquals(0L, snapshotResult.getData().getCancelAcknowledgedAtNanos(),
            "the snapshot must report requested-but-never-observed");
    }

    // no checkpoint ever hit: the run is cancelled but parked before its
    // first observation point — ack stays 0 and the abandon watchdog must
    // STILL fire on the REQUEST age (ack is observability, not a gate).
    // Driven end-to-end through checkAbandonDeadline -> forceFinalizeRun
    // -> ABANDONED with the ack still 0
    @Test
    public void testUnobservedCancelStillAbandonsOnRequestAge() throws Exception {
        ExecutionManagerModule manager = new ExecutionManagerModule(null, null, null, null);
        WorkloadRun run = newWorkloadRun("run-ack-unobserved");
        LifecycleControllerModule lifecycle = lifecycleInState(ExecutionLifecycleState.STOP_REQUESTED, run.getRunId());
        run.bindLifecycle(lifecycle);

        ExecutionCancellationToken workloadToken = new ExecutionCancellationToken("wl-ack-unobserved", null);
        ActiveWorkloadRun activeRun = newActiveWorkloadRun(run, "wl-ack-unobserved", lifecycle, workloadToken);
        wireCancelObservation(manager, activeRun);
        markCancellationRequested(manager, activeRun);
        workloadToken.requestCancellation("test-cancel", false);

        // never checkpoint — the worker is parked before its first
        // observation point
        assertEquals(0L, workloadToken.getCancelObservedAtNanos());

        // abandon deadline: any positive request age exceeds a 0ms
        // timeout — sleep so the nanoTime->millis conversion is > 0
        Thread.sleep(5L);
        invokeCheckAbandonDeadline(manager, activeRun, 0L, System.nanoTime());
        assertTrue(activeRun.getAbandonInterruptAtNanos() > 0L, "escalation must fire on REQUEST age alone");

        // past the post-escalation grace -> force-finalize ABANDONED
        invokeCheckAbandonDeadline(manager, activeRun, 0L, activeRun.getAbandonInterruptAtNanos() + TimeUnit.MILLISECONDS.toNanos(abandonGraceMillis() + 1));

        assertEquals(ExecutionLifecycleState.ABANDONED, lifecycle.getState(),
            "the unobserved-cancel run must still abandon on the request-age deadline");
        assertEquals(0L, activeRun.getCancelAcknowledgedAtNanos(),
            "ack must remain 0 — the worker never observed the cancel");
    }

    // concurrency: cancel racing the first checkpoint — the ack stamp is
    // first-write-wins, the once-only guard admits exactly one
    // acknowledgement side-effect pass, and the lifecycle ends STOPPING
    // (never double-transitioned, never stuck STOP_REQUESTED)
    @Test
    public void testCancelRacingFirstCheckpointAcknowledgesExactlyOnce() throws Exception {
        for (int iteration = 0; iteration < 25; iteration++) {
            ExecutionManagerModule manager = new ExecutionManagerModule(null, null, null, null);
            WorkloadRun run = newWorkloadRun("run-ack-race-" + iteration);
            LifecycleControllerModule lifecycle = lifecycleInState(ExecutionLifecycleState.STOP_REQUESTED, run.getRunId());
            run.bindLifecycle(lifecycle);

            ExecutionCancellationToken workloadToken = new ExecutionCancellationToken("wl-ack-race-" + iteration, null);
            ExecutionCancellationToken taskToken = new ExecutionCancellationToken("task-ack-race-" + iteration, workloadToken);

            TaskRun taskRun = newTaskRun(run, 0, "race-task");
            taskRun.setCancellationToken(taskToken);
            run.addTaskRun(taskRun);

            ActiveWorkloadRun activeRun = newActiveWorkloadRun(run, "wl-ack-race-" + iteration, lifecycle, workloadToken);
            wireCancelObservation(manager, activeRun);
            markCancellationRequested(manager, activeRun);

            int racers = 4;
            CountDownLatch ready = new CountDownLatch(racers);
            CountDownLatch go = new CountDownLatch(1);
            AtomicInteger observations = new AtomicInteger(0);

            List<Thread> threads = new ArrayList<>();
            for (int t = 0; t < racers; t++) {
                final boolean cancelSide = t % 2 == 0;
                Thread thread = new Thread(new Runnable() {
                    @Override
                    public void run() {
                        ready.countDown();
                        try {
                            go.await(5L, TimeUnit.SECONDS);
                        }
                        catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            return;
                        }

                        if (cancelSide) {
                            workloadToken.requestCancellation("race-cancel", false);
                        }
                        else {
                            // checkpoints until the cancel is actually
                            // observed — checkpoint() itself returns false
                            // on the first observation, which propagates
                            // task -> workload token and fires the ack.
                            // A fixed iteration cap made this test flaky:
                            // 200 fast checkpoints can all complete before
                            // the racing cancel-side threads are even
                            // scheduled, leaving the run
                            // requested-but-never-observed; the deadline
                            // only bounds a pathological scheduler (the
                            // join timeout still applies)
                            long observeDeadlineNanos = System.nanoTime() + TimeUnit.SECONDS.toNanos(5L);
                            int checkpointIndex = 0;
                            boolean keepCheckingpoints = true;

                            while (keepCheckingpoints && System.nanoTime() < observeDeadlineNanos) {
                                keepCheckingpoints = taskToken.checkpoint("race-" + (checkpointIndex++));

                                if (keepCheckingpoints) {
                                    try {
                                        Thread.sleep(1L);
                                    }
                                    catch (InterruptedException e) {
                                        Thread.currentThread().interrupt();
                                        return;
                                    }
                                }
                            }
                            observations.incrementAndGet();
                        }
                    }
                });
                thread.setDaemon(true);
                threads.add(thread);
                thread.start();
            }

            assertTrue(ready.await(5L, TimeUnit.SECONDS));
            go.countDown();
            for (int i = 0; i < threads.size(); i++)
                threads.get(i).join(10000L);

            assertTrue(activeRun.getCancelAcknowledgedAtNanos() > 0L,
                "iteration " + iteration + ": the racing observation must stamp the ack");
            assertEquals(ExecutionLifecycleState.STOPPING, lifecycle.getState(),
                "iteration " + iteration + ": exactly one ack side-effect pass -> STOPPING");
            assertEquals("cancel-acknowledged", lifecycle.getStateReason());

            // idempotent: further observations never move the stamps or
            // re-drive the lifecycle
            long ackStamp = activeRun.getCancelAcknowledgedAtNanos();
            taskToken.checkpoint("post-race");
            assertEquals(ackStamp, activeRun.getCancelAcknowledgedAtNanos());
            assertEquals(ExecutionLifecycleState.STOPPING, lifecycle.getState());
        }
    }

    // snapshot contract: the new fields ride the immutable snapshot —
    // isTerminal() is unchanged by them and a terminal ABANDONED snapshot
    // still reports terminal
    @Test
    public void testSnapshotFieldsDoNotAffectTerminalSemantics() {
        WorkloadStateSnapshot live = new WorkloadStateSnapshot(
            "run-x", ExecutionLifecycleState.STOPPING, "cancel-acknowledged",
            1L, 2L, 0L, 10L, 20L, "loc");
        assertFalse(live.isTerminal());
        assertEquals(10L, live.getCancelRequestedAtNanos());
        assertEquals(20L, live.getCancelAcknowledgedAtNanos());
        assertEquals("loc", live.getLastCheckpointLocation());

        WorkloadStateSnapshot terminal = new WorkloadStateSnapshot(
            "run-y", ExecutionLifecycleState.ABANDONED, "force",
            1L, 2L, 3L, 10L, 0L, null);
        assertTrue(terminal.isTerminal());
        assertEquals(0L, terminal.getCancelAcknowledgedAtNanos());
        assertNull(terminal.getLastCheckpointLocation());
    }

    // HELPERS — mirror the private wiring the runWorkload path performs
    private static void wireCancelObservation(
        ExecutionManagerModule manager,
        ActiveWorkloadRun activeRun
    ) throws Exception {
        Method wire = ExecutionManagerModule.class.getDeclaredMethod("wireCancelObservation", ActiveWorkloadRun.class);
        wire.setAccessible(true);
        wire.invoke(manager, activeRun);
    }

    private static void markCancellationRequested(
        ExecutionManagerModule manager,
        ActiveWorkloadRun activeRun
    ) throws Exception {
        Method mark = ExecutionManagerModule.class.getDeclaredMethod(
            "markRunCancellationRequested", ActiveWorkloadRun.class, ExecutionModule.class);
        mark.setAccessible(true);
        mark.invoke(manager, activeRun, new ExecutionModule());
    }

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

    private static long abandonGraceMillis() {
        // mirrors ExecutionManagerModule.ABANDON_INTERRUPT_GRACE_MILLIS —
        // private constant; the test only needs to exceed it
        return 250L;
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
            assertTrue(result.getSuccess(), "setup transition failed at " + next + ": " + result.getMessage());
        }

        return controller;
    }

    private static ActiveWorkloadRun newActiveWorkloadRun(
        WorkloadRun run,
        String workloadId,
        LifecycleControllerModule lifecycle,
        ExecutionCancellationToken workloadToken
    ) {
        return new ActiveWorkloadRun(workloadId, run, lifecycle, workloadToken, null);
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

    // foreign LxCancellationTokenInt — cooperative cancel only, no
    // engine observation hook, no thread tracking: exactly the consumer
    // implementation the b-06 degradation path exists for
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
