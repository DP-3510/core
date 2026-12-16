package io.github.dp3510.core.execution;
// java
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
import org.junit.jupiter.api.Test;
// core
import io.github.dp3510.core.execution.models.TaskRun;
import io.github.dp3510.core.execution.models.TaskRunOutcome;
import io.github.dp3510.core.execution.models.WorkloadRun;
import io.github.dp3510.core.interfaces.execution.LxCancellationTokenInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionCheckpointInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionContextInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionCycleInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionMetricsInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionProfileInt;
import io.github.dp3510.core.interfaces.progress.LxProgressSessionInt;
import io.github.dp3510.core.interfaces.configuration.LxTaskConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxTaskInt;
import io.github.dp3510.core.interfaces.execution.LxTaskProcessorInt;
import io.github.dp3510.core.interfaces.configuration.LxWorkloadConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadContextInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

import static org.junit.jupiter.api.Assertions.*;

// fix-03 regression (D19 ENABLE): TaskRunExecutionSupport.runTaskRunAndNotify
// must register the executing worker thread on the concrete
// ExecutionCancellationToken (and every ancestor) before user code runs and
// unregister it in a finally, so requestCancellation(reason) escalation and
// the shutdown escalation phase actually interrupt engine work
public class TaskRunExecutionSupportCancellationTest {

    // single-arg requestCancellation(reason) escalates to
    // interruptThreads=true — a task parked in a long interruptible sleep
    // must be woken and land CANCELLED, and no tracked thread may leak
    @Test
    public void testWorkerThreadIsInterruptedOnCancellationEscalation() throws Exception {
        ExecutionCancellationToken workloadToken = new ExecutionCancellationToken("wl-token", null);
        ExecutionCancellationToken taskToken = workloadToken.createChildToken("task-0").getData();

        WorkloadRun run = newWorkloadRun("run-escalation");
        run.setCancellationToken(workloadToken);

        TaskRun taskRun = newTaskRun(run, 0, new SleepingTask(60000L), taskToken);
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

            // the worker thread registers itself on the task token AND the
            // workload ancestor before user code runs
            waitForTrackedThreads(workloadToken, 1);
            assertEquals(1, workloadToken.getTrackedThreadCount());
            assertEquals(1, taskToken.getTrackedThreadCount());

            assertTrue(workloadToken.requestCancellation("test-escalation").getSuccess());

            // without the tracking wiring the worker would stay parked in
            // its 60s sleep long past this deadline
            assertTrue(awaitTrackedThreadsReleased(workloadToken), "worker thread was not interrupted/untracked after escalation");

            assertEquals(TaskRunOutcome.CANCELLED, taskRun.getOutcome());
            assertEquals(0, taskToken.getTrackedThreadCount());
            assertEquals(0, workloadToken.getTrackedThreadCount());
        }
        finally {
            executor.shutdownNow();
        }
    }

    // a task that completes normally must leave zero tracked threads on
    // every token of the chain — no leak of tracked threads
    @Test
    public void testTrackedThreadIsReleasedAfterTaskCompletion() throws Exception {
        ExecutionCancellationToken workloadToken = new ExecutionCancellationToken("wl-token-2", null);
        ExecutionCancellationToken taskToken = workloadToken.createChildToken("task-0").getData();

        WorkloadRun run = newWorkloadRun("run-complete");
        run.setCancellationToken(workloadToken);

        TaskRun taskRun = newTaskRun(run, 0, new SleepingTask(0L), taskToken);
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

            waitForTrackedThreads(workloadToken, 1);
            assertTrue(awaitOutcome(taskRun), "task run did not reach a terminal outcome");
            assertEquals(TaskRunOutcome.COMPLETED, taskRun.getOutcome());
            assertEquals(0, taskToken.getTrackedThreadCount());
            assertEquals(0, workloadToken.getTrackedThreadCount());
        }
        finally {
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
        LxTaskInt task,
        LxCancellationTokenInt token
    ) {
        TaskRun taskRun = new TaskRun("task-run-" + index, index, task, run);
        taskRun.setContext(new FakeTaskContext(token));
        taskRun.setCancellationToken(token);
        return taskRun;
    }

    private static void waitForTrackedThreads(
        ExecutionCancellationToken token,
        int expected
    ) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10L);

        while (token.getTrackedThreadCount() < expected && System.nanoTime() < deadline) {
            try {
                Thread.sleep(10L);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    private static boolean awaitTrackedThreadsReleased(
        ExecutionCancellationToken token
    ) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10L);

        while (token.getTrackedThreadCount() != 0 && System.nanoTime() < deadline)
            Thread.sleep(10L);

        return token.getTrackedThreadCount() == 0;
    }

    private static boolean awaitOutcome(
        TaskRun taskRun
    ) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10L);

        while (taskRun.getOutcome() == null && System.nanoTime() < deadline)
            Thread.sleep(10L);

        return taskRun.getOutcome() != null;
    }

    // FAKES
    // task that parks in an interruptible sleep — models engine work that
    // honors interrupts; the sleep length is far beyond the test deadline so
    // only a real interrupt can end it early
    private static class SleepingTask implements LxTaskInt, LxTaskProcessorInt {

        private final long sleepMillis;

        private SleepingTask(
            long sleepMillis
        ) {
            this.sleepMillis = sleepMillis;
        }

        @Override
        public String getTaskId() { return "sleeping-task"; }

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
            try {
                if (this.sleepMillis > 0L)
                    Thread.sleep(this.sleepMillis);

                return ProcessingResult.success(true);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return ProcessingResult.error(LogStatus.WARNING, "Task sleep was interrupted.", e);
            }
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
        public String getTaskId() { return "sleeping-task"; }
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
