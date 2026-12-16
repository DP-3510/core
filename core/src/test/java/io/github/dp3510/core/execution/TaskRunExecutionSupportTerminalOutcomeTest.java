package io.github.dp3510.core.execution;
// java
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
import org.junit.jupiter.api.Test;
// core
import io.github.dp3510.core.execution.models.ActiveWorkloadRun;
import io.github.dp3510.core.execution.models.ExecutionLifecycleState;
import io.github.dp3510.core.execution.models.TaskRun;
import io.github.dp3510.core.execution.models.TaskRunOutcome;
import io.github.dp3510.core.execution.models.TaskRunResult;
import io.github.dp3510.core.execution.models.WorkloadRun;
import io.github.dp3510.core.execution.models.WorkloadRunResult;
import io.github.dp3510.core.interfaces.configuration.LxTaskConfigurationInt;
import io.github.dp3510.core.interfaces.configuration.LxWorkloadConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxCancellationTokenInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionCheckpointInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionContextInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionCycleInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionMetricsInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionProfileInt;
import io.github.dp3510.core.interfaces.execution.LxTaskInt;
import io.github.dp3510.core.interfaces.execution.LxTaskProcessorInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadInt;
import io.github.dp3510.core.interfaces.progress.LxProgressSessionInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

import static org.junit.jupiter.api.Assertions.*;

// ki-02 regression (D1+D2): the TaskRun terminal outcome is claimed
// atomically first-wins — a racing manager-side failure path or shutdown
// force-finalize can never be overwritten by a late worker completion,
// and a straggler worker can never emit a post-finalize
// onTaskRunFinished
public class TaskRunExecutionSupportTerminalOutcomeTest {

    // D1 — two racing terminal writers on the same slot: exactly one
    // wins the atomic claim and the recorded outcome/state/timestamp
    // belong to the winner
    @Test
    public void testConcurrentTerminalOutcomeClaimsExactlyOneWins() throws Exception {
        for (int iteration = 0; iteration < 25; iteration++) {
            WorkloadRun run = newWorkloadRun("run-cas-" + iteration);
            TaskRun taskRun = newTaskRun(run, 0, new InstantTask());
            run.addTaskRun(taskRun);

            CountDownLatch startLatch = new CountDownLatch(1);
            AtomicInteger completedClaims = new AtomicInteger(0);
            AtomicInteger failedClaims = new AtomicInteger(0);

            ExecutorService executor = Executors.newFixedThreadPool(2);

            try {
                Future<?> completedFuture = executor.submit(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            startLatch.await();
                        }
                        catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            return;
                        }

                        if (taskRun.trySetTerminalOutcome(
                            TaskRunOutcome.COMPLETED,
                            ExecutionLifecycleState.COMPLETED,
                            System.nanoTime(),
                            null
                        ))
                            completedClaims.incrementAndGet();
                    }
                });

                Future<?> failedFuture = executor.submit(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            startLatch.await();
                        }
                        catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            return;
                        }

                        if (taskRun.trySetTerminalOutcome(
                            TaskRunOutcome.FAILED,
                            ExecutionLifecycleState.FAILED,
                            System.nanoTime(),
                            "racing-failure"
                        ))
                            failedClaims.incrementAndGet();
                    }
                });

                startLatch.countDown();
                completedFuture.get(10L, TimeUnit.SECONDS);
                failedFuture.get(10L, TimeUnit.SECONDS);
            }
            finally {
                executor.shutdownNow();
            }

            assertEquals(1, completedClaims.get() + failedClaims.get(), "exactly one terminal claim must win, iteration [" + iteration + "]");
            assertNotNull(taskRun.getOutcome());
            assertNotEquals(ExecutionLifecycleState.REGISTERED, taskRun.getState());
            assertTrue(taskRun.getFinishedAtNanos() > 0L);
        }
    }

    // D1 — deterministic interleaving: the worker is inside processTask
    // when failTaskRunDispatch claims the slot FAILED; after release the
    // worker's COMPLETED computation loses the claim, the recorded
    // outcome stays FAILED and exactly one onTaskRunFinished fires
    @Test
    public void testDispatchFailureWinsOverInFlightWorkerExactlyOnce() throws Exception {
        WorkloadRun run = newWorkloadRun("run-dispatch-race");
        TestListener listener = new TestListener();
        run.addListener(listener);

        LatchTask task = new LatchTask();
        TaskRun taskRun = newTaskRun(run, 0, task);
        run.addTaskRun(taskRun);

        AtomicInteger remainingTaskRuns = new AtomicInteger(1);
        ExecutorService executor = Executors.newSingleThreadExecutor();

        try {
            executor.submit(new Runnable() {
                @Override
                public void run() {
                    TaskRunExecutionSupport.runTaskRunAndNotify(taskRun, remainingTaskRuns);
                }
            });

            assertTrue(task.awaitEntered(10L, TimeUnit.SECONDS), "worker never entered processTask");

            // manager-side failure path claims the slot while the task
            // is still in flight — it notifies FAILED exactly once
            TaskRunExecutionSupport.failTaskRunDispatch(taskRun, remainingTaskRuns, "dispatch-rejected-on-purpose");

            assertEquals(TaskRunOutcome.FAILED, taskRun.getOutcome());
            assertEquals(1, listener.taskFinishedCount.get());
            assertEquals(TaskRunOutcome.FAILED, listener.taskResults.get(0).getOutcome());

            // release the worker — its locally computed COMPLETED must
            // lose the atomic claim and must not notify a second time
            task.release();

            assertTrue(awaitCounter(remainingTaskRuns, -1, 10L, TimeUnit.SECONDS), "worker slot was not consumed");
            assertEquals(TaskRunOutcome.FAILED, taskRun.getOutcome(), "recorded outcome must not be overwritten by the late worker");
            assertEquals("dispatch-rejected-on-purpose", taskRun.getErrorMessage());
            assertEquals(1, listener.taskFinishedCount.get(), "exactly one onTaskRunFinished must fire");
        }
        finally {
            task.release();
            executor.shutdownNow();
        }
    }

    // D2 — force-finalize claims every open slot's outcome FAILED and
    // suppresses its notification; a worker released afterwards exits
    // early / loses both claims — no post-finalize onTaskRunFinished and
    // still no onWorkloadFinished (D3 semantics preserved)
    @Test
    public void testForceFinalizeThenStragglerEmitsNoTaskNotification() throws Exception {
        WorkloadRun run = newWorkloadRun("run-force-finalize");
        TestListener listener = new TestListener();
        run.addListener(listener);

        LatchTask task = new LatchTask();
        TaskRun taskRun = newTaskRun(run, 0, task);
        run.addTaskRun(taskRun);

        ExecutionCancellationToken workloadToken = new ExecutionCancellationToken("wl-force-finalize", null);
        LifecycleControllerModule lifecycle = new LifecycleControllerModule("wrun-force-finalize");
        lifecycle.transition(ExecutionLifecycleState.READY, "run-accepted");
        lifecycle.transition(ExecutionLifecycleState.RUNNING, "run-dispatching");

        ActiveWorkloadRun activeRun = new ActiveWorkloadRun(
            "wl-force-finalize",
            run,
            lifecycle,
            workloadToken,
            null
        );

        ExecutionManagerModule manager = new ExecutionManagerModule(null, null, null, null);

        AtomicInteger remainingTaskRuns = new AtomicInteger(1);
        ExecutorService executor = Executors.newSingleThreadExecutor();

        try {
            executor.submit(new Runnable() {
                @Override
                public void run() {
                    TaskRunExecutionSupport.runTaskRunAndNotify(taskRun, remainingTaskRuns);
                }
            });

            assertTrue(task.awaitEntered(10L, TimeUnit.SECONDS), "worker never entered processTask");

            // shutdown force-finalize while the task is still in flight
            Method forceFinalize = ExecutionManagerModule.class.getDeclaredMethod("forceFinalizeRun", ActiveWorkloadRun.class);
            forceFinalize.setAccessible(true);
            forceFinalize.invoke(manager, activeRun);

            // the slot was claimed FAILED through the atomic path and
            // the consumer notification was claimed WITHOUT firing —
            // D3: force-finalize still emits no onWorkloadFinished
            assertEquals(TaskRunOutcome.FAILED, taskRun.getOutcome());
            assertEquals(ExecutionLifecycleState.FAILED, taskRun.getState());
            assertEquals("shutdown-drain-exceeded", taskRun.getErrorMessage());
            assertTrue(activeRun.getCompletionLatch().getCount() == 0L, "force-finalize must release the completion latch");
            assertEquals(0, listener.taskFinishedCount.get());
            assertEquals(0, listener.workloadFinishedCount.get());

            // release the straggler — it completes its local COMPLETED
            // computation but loses the outcome claim and the
            // notification claim, so nothing reaches the listeners
            task.release();

            assertTrue(awaitCounter(remainingTaskRuns, 0, 10L, TimeUnit.SECONDS), "straggler slot was not consumed");
            Thread.sleep(100L);

            assertEquals(TaskRunOutcome.FAILED, taskRun.getOutcome(), "straggler must not overwrite the force-finalized outcome");
            assertEquals(0, listener.taskFinishedCount.get(), "no post-finalize onTaskRunFinished may fire");
            assertEquals(0, listener.workloadFinishedCount.get(), "force-finalize must not emit onWorkloadFinished");
        }
        finally {
            task.release();
            executor.shutdownNow();
        }
    }

    // HELPERS
    private static WorkloadRun newWorkloadRun(
        String runId
    ) {
        return new WorkloadRun(runId, new FakeWorkload());
    }

    private static TaskRun newTaskRun(
        WorkloadRun run,
        int index,
        LxTaskInt task
    ) {
        TaskRun taskRun = new TaskRun("task-run-" + index, index, task, run);
        taskRun.setContext(new FakeTaskContext(null));
        taskRun.setCancellationToken(null);
        return taskRun;
    }

    private static boolean awaitCounter(
        AtomicInteger counter,
        int expected,
        long timeout,
        TimeUnit unit
    ) throws InterruptedException {
        long deadline = System.nanoTime() + unit.toNanos(timeout);

        while (counter.get() != expected && System.nanoTime() < deadline)
            Thread.sleep(5L);

        return counter.get() == expected;
    }

    // FAKES
    // completes immediately — used only as the TaskRun task payload for
    // the pure claim race (never dispatched)
    private static class InstantTask implements LxTaskInt, LxTaskProcessorInt {

        @Override
        public String getTaskId() { return "instant-task"; }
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
            return ProcessingResult.success(true);
        }
    }

    // parks inside processTask until the test releases it — models an
    // in-flight worker racing a manager-side terminal claim; honors
    // interrupts only by ending early, which the tests never trigger
    private static class LatchTask implements LxTaskInt, LxTaskProcessorInt {

        private final CountDownLatch enteredLatch;
        private final CountDownLatch releaseLatch;

        private LatchTask(

        ) {
            this.enteredLatch = new CountDownLatch(1);
            this.releaseLatch = new CountDownLatch(1);
        }

        public boolean awaitEntered(
            long timeout,
            TimeUnit unit
        ) throws InterruptedException {
            return this.enteredLatch.await(timeout, unit);
        }

        public void release() {
            this.releaseLatch.countDown();
        }

        @Override
        public String getTaskId() { return "latch-task"; }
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

            try {
                this.releaseLatch.await(30L, TimeUnit.SECONDS);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return ProcessingResult.error(LogStatus.WARNING, "latch task interrupted.", e);
            }

            return ProcessingResult.success(true);
        }
    }

    private static class TestListener implements io.github.dp3510.core.interfaces.execution.LxExecutionListenerInt {

        private final AtomicInteger taskFinishedCount;
        private final AtomicInteger workloadFinishedCount;
        private final List<TaskRunResult> taskResults;

        private TestListener(

        ) {
            this.taskFinishedCount = new AtomicInteger(0);
            this.workloadFinishedCount = new AtomicInteger(0);
            this.taskResults = new java.util.concurrent.CopyOnWriteArrayList<>();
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

    private static class FakeTaskContext implements LxExecutionContextInt {

        private final LxCancellationTokenInt taskToken;

        private FakeTaskContext(
            LxCancellationTokenInt taskToken
        ) {
            this.taskToken = taskToken;
        }

        @Override
        public String getWorkloadId() { return "fake-workload"; }
        @Override
        public LxCancellationTokenInt getCancellationToken() { return this.taskToken; }
        @Override
        public LxCancellationTokenInt getWorkloadCancellationToken() { return this.taskToken; }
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
        public String getTaskId() { return "latch-task"; }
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
        public LxCancellationTokenInt getTaskCancellationToken() { return this.taskToken; }
    }
}
