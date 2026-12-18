package io.github.dp3510.core.execution;
// java
import java.lang.reflect.Field;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// core
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.execution.models.ExecutionTask;
import io.github.dp3510.core.execution.models.TaskRun;
import io.github.dp3510.core.execution.models.TaskRunOutcome;
import io.github.dp3510.core.execution.models.WorkloadOutcome;
import io.github.dp3510.core.execution.models.WorkloadRun;
import io.github.dp3510.core.execution.spi.ExecutionPermitInt;
import io.github.dp3510.core.execution.spi.WorkerPoolInt;
import io.github.dp3510.core.fault.FaultPolicy;
import io.github.dp3510.core.fault.ModuleFaultSupport;
import io.github.dp3510.core.fault.modules.FakeExecutionListener;
import io.github.dp3510.core.fault.modules.ThrowingTask;
import io.github.dp3510.core.interfaces.configuration.LxWorkloadConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxCancellationCheckpointInt;
import io.github.dp3510.core.interfaces.execution.LxCancellationTokenInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionMetricsInt;
import io.github.dp3510.core.interfaces.execution.LxTaskInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadContextInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadInt;
import io.github.dp3510.core.interfaces.performance.LxPerformanceConstraintsInt;
import io.github.dp3510.core.interfaces.progress.LxProgressSessionInt;
import io.github.dp3510.core.modules.ExecutionModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

import static org.junit.jupiter.api.Assertions.*;

// mat-09d leg 4 — Error-path probes at the permit/dispatch seams
// (ki-16 theme: catch (Exception)-only paths must be probed with Error).
// Leg A drives the REAL permit gate internals: an LxPerformanceConstraintsInt
// fake whose getters throw Error makes resolveLiveCeiling propagate the
// Error out of the synchronized permitGate — distinct from ki-16's
// acquirePermit-override subclass — and runSubmittedTask's catch
// (Throwable) must still run the task permit-free so the
// remainingTaskRuns slot is consumed and the workload finalizes.
// Leg B pins that a generic (non-OOM) Error escaping a task does NOT
// trip the ki-10 degraded-mode flag and still finalizes FAILED.
// Leg C pins the same survival contract for an Error escaping
// task.run() itself on the worker thread.
public class ExecutionWorkerPoolErrorPathTest {

    private static final List<WorkerPoolInt> CREATED_POOLS = new CopyOnWriteArrayList<>();

    private LxPerformanceConstraintsInt originalConstraints;

    @BeforeEach
    public void captureConstraints() {
        ModuleManager.resetForTests();
        ModuleManager.resetOutOfMemoryDetectedForTests();
        this.originalConstraints = ModuleFaultSupport.captureTyped(LxPerformanceConstraintsInt.class);
    }

    @AfterEach
    public void restoreState() {
        ModuleFaultSupport.restoreTyped(LxPerformanceConstraintsInt.class, this.originalConstraints);
        ModuleManager.resetOutOfMemoryDetectedForTests();

        for (int i = 0; i < CREATED_POOLS.size(); i++)
            CREATED_POOLS.get(i).shutdown(1000L);

        CREATED_POOLS.clear();
        ModuleManager.resetForTests();
    }

    // PERMIT GATE — the live-ceiling read inside the synchronized gate
    // throws Error (thrown by the constraints fake, not by an
    // acquirePermit override): the Error escapes acquirePermitUnits'
    // and acquirePermit's catch (Exception), runSubmittedTask catches
    // Throwable, runs the task permit-free and every slot still reaches
    // its terminal notification exactly once
    @Test
    public void testPermitGateErrorViaLiveConstraintsStillRunsTasksAndFinalizes() throws Exception {
        ExecutionWorkerPoolModule pool = newPool(2);
        CREATED_POOLS.add(pool);

        // install the faulting constraints AFTER pool construction —
        // the ctor resolves the boot ceiling once; the Error must fire
        // on the per-acquisition live re-read inside the gate
        ModuleFaultSupport.installTyped(LxPerformanceConstraintsInt.class, new ErrorThrowingConstraints());

        ParallelTaskSchedulerModule scheduler = new ParallelTaskSchedulerModule(pool);

        WorkloadRun run = newWorkloadRun("run-permit-constraints-error", 2);
        FakeExecutionListener listener = new FakeExecutionListener();
        run.addListener(listener);

        ProcessingResult<Boolean> scheduleResult = scheduler.scheduleTasks(run.getTaskRuns(), new FakeWorkloadContext(new FakeCancellationToken()));
        assertTrue(scheduleResult.getSuccess());

        // every slot consumed -> exactly one workload-finished; the tasks
        // carry no execution context so they finalize FAILED, which is
        // fine — the assertion is the notification/slot contract
        assertTrue(awaitListenerCount(listener, 1, 10L, TimeUnit.SECONDS), "workload finished was not notified");
        assertEquals(2, listener.getTaskFinishedCount(), "both task slots must notify exactly once");
        assertEquals(WorkloadOutcome.FAILED, listener.getWorkloadResult().getOutcome());

        // the gate recovers once the faulting module is gone — a direct
        // acquisition succeeds again, proving the worker pool survived
        ModuleFaultSupport.restoreTyped(LxPerformanceConstraintsInt.class, this.originalConstraints);

        ProcessingResult<ExecutionPermitInt> permit = pool.acquirePermit("post-check", 1);
        assertTrue(permit.getSuccess(), "the permit gate must work again after the constraints fault is removed");
        assertTrue(pool.releasePermit(permit.getData()).getSuccess());
    }

    // PERMIT GRANT — a Throwable (e.g. OutOfMemoryError) from WorkerPermit
    // construction AFTER tryAcquire succeeded must release the acquired
    // semaphore units (hard-A/R-4): with ceiling 1 a leaked unit would
    // park every later acquisition forever; the gate must recover
    @Test
    public void testPermitConstructionErrorReleasesAcquiredUnits() throws Exception {
        final AtomicBoolean failOnce = new AtomicBoolean(true);

        ExecutionWorkerPoolModule pool = new ExecutionWorkerPoolModule(newExecutionModule(1, 16)) {
            @Override
            WorkerPermit createWorkerPermit(
                String ownerId,
                int units
            ) {
                if (failOnce.compareAndSet(true, false))
                    throw new StackOverflowError("permit-construction-error");

                return super.createWorkerPermit(ownerId, units);
            }
        };
        CREATED_POOLS.add(pool);

        try {
            pool.acquirePermit("leak-check", 1);
            fail("the injected permit-construction Error must propagate");
        }
        catch (StackOverflowError expected) {
            // expected — the Error escapes acquirePermit like the
            // constraints-gate Error does (catch (Exception) does not
            // intercept it)
        }

        // ceiling is 1 — a leaked unit would leave the semaphore empty
        Field permitsField = ExecutionWorkerPoolModule.class.getDeclaredField("permits");
        permitsField.setAccessible(true);
        Semaphore semaphore = (Semaphore) permitsField.get(pool);
        assertEquals(1, semaphore.availablePermits(), "the acquired units must be released when permit construction fails");

        ProcessingResult<ExecutionPermitInt> permit = pool.acquirePermit("post-check", 1);
        assertTrue(permit.getSuccess(), "the permit gate must recover after the construction failure");
        assertTrue(pool.releasePermit(permit.getData()).getSuccess());
    }

    // TASK — a generic Error (not OutOfMemoryError) escaping processTask
    // finalizes the slot FAILED through the Throwable path and must NOT
    // set the ki-10 degraded-mode flag (that flag is OOM-only)
    @Test
    public void testTaskRunGenericErrorFinalizesFailedWithoutDegradedFlag() {
        WorkloadRun run = newWorkloadRun("run-task-generic-error", 1);
        FakeExecutionListener listener = new FakeExecutionListener();
        run.addListener(listener);

        ThrowingTask task = new ThrowingTask("error-task");
        task.setFaultPolicy(FaultPolicy.once().asError("generic-task-error"));

        TaskRun taskRun = new TaskRun("task-run-error", 0, task, run);
        taskRun.setContext(new FakeTaskContext(null));
        taskRun.setCancellationToken(null);
        run.addTaskRun(taskRun);

        AtomicInteger remainingTaskRuns = new AtomicInteger(1);
        TaskRunExecutionSupport.runTaskRunAndNotify(taskRun, remainingTaskRuns);

        assertFalse(ModuleManager.isOutOfMemoryDetected(), "a generic Error must not trip the OOM degraded flag");
        assertEquals(0, remainingTaskRuns.get(), "the slot counter must be consumed exactly once");
        assertEquals(TaskRunOutcome.FAILED, taskRun.getOutcome());
        assertEquals(1, listener.getTaskFinishedCount());
        assertEquals(1, listener.getWorkloadFinishedCount());
        assertEquals(WorkloadOutcome.FAILED, listener.getWorkloadResult().getOutcome());
    }

    // WORKER — an Error escaping task.run() itself is caught by
    // runSubmittedTask's catch (Throwable): the worker thread survives,
    // a follow-up submission executes, and the degraded flag stays clear
    @Test
    public void testSubmittedTaskErrorDoesNotKillWorkerOrSetDegradedFlag() throws Exception {
        ExecutionWorkerPoolModule pool = newPool(1);
        CREATED_POOLS.add(pool);

        final CountDownLatch errorRan = new CountDownLatch(1);
        final CountDownLatch followUpRan = new CountDownLatch(1);

        ProcessingResult<Boolean> submitResult = pool.submit(new ExecutionTask(
            "error-owner",
            "error-task",
            new Runnable() {
                @Override
                public void run() {
                    errorRan.countDown();
                    throw new StackOverflowError("worker-body-error");
                }
            }
        ));
        assertTrue(submitResult.getSuccess());

        assertTrue(errorRan.await(10L, TimeUnit.SECONDS), "the erroring task body must have run");

        // the worker thread survives the Error — a follow-up submission
        // executes on the same pool
        ProcessingResult<Boolean> secondSubmit = pool.submit(new ExecutionTask(
            "error-owner-2",
            "follow-up-task",
            new Runnable() {
                @Override
                public void run() {
                    followUpRan.countDown();
                }
            }
        ));
        assertTrue(secondSubmit.getSuccess());

        assertTrue(followUpRan.await(10L, TimeUnit.SECONDS), "the worker pool must keep running after the task Error");
        assertFalse(ModuleManager.isOutOfMemoryDetected(), "a generic Error must not trip the OOM degraded flag");
    }

    // HELPERS
    private static ExecutionWorkerPoolModule newPool(
        int maxConcurrency
    ) {
        return new ExecutionWorkerPoolModule(newExecutionModule(maxConcurrency, 16));
    }

    private static ExecutionModule newExecutionModule(
        int maxConcurrency,
        int queueCapacity
    ) {
        return new ExecutionModule(
            true,
            maxConcurrency,
            8,
            4,
            -1L,
            queueCapacity,
            5000L,
            0,
            true,
            250L,
            true,
            60000L
        );
    }

    private static WorkloadRun newWorkloadRun(
        String runId,
        int taskCount
    ) {
        WorkloadRun run = new WorkloadRun(runId, new FakeWorkload());

        for (int i = 0; i < taskCount; i++) {
            TaskRun taskRun = new TaskRun("task-run-" + runId + "-" + i, i, null, run);
            run.addTaskRun(taskRun);
        }

        return run;
    }

    private static boolean awaitListenerCount(
        FakeExecutionListener listener,
        int expected,
        long timeout,
        TimeUnit unit
    ) throws InterruptedException {
        long deadline = System.nanoTime() + unit.toNanos(timeout);

        while (listener.getWorkloadFinishedCount() != expected && System.nanoTime() < deadline)
            Thread.sleep(5L);

        return listener.getWorkloadFinishedCount() == expected;
    }

    private static boolean awaitCounter(
        java.util.concurrent.atomic.AtomicInteger counter,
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
    // LxPerformanceConstraintsInt whose getMaxWorkerThreads throws Error —
    // resolveLiveCeiling reads it FIRST inside the synchronized
    // permitGate, so the Error escapes the monitor on every acquisition
    // attempt; the remaining getters stay sane because the worker
    // thread factory re-reads getDefaultWorkerPriority on every
    // newThread and must not fault
    private static class ErrorThrowingConstraints implements LxPerformanceConstraintsInt {

        @Override
        public int getMaxWorkerThreads() {
            throw new StackOverflowError("constraints-gate-error");
        }

        @Override
        public int getMaxRealCores() {
            return Runtime.getRuntime().availableProcessors();
        }

        @Override
        public int getReservedCores() {
            return 0;
        }

        @Override
        public int getDefaultWorkerPriority() {
            return Thread.NORM_PRIORITY;
        }
    }

    private static class FakeWorkload implements LxWorkloadInt {

        @Override
        public String getWorkloadId() { return "fake-workload"; }
        @Override
        public String getWorkloadName() { return "Fake Workload"; }
        @Override
        public ProcessingResult<List<LxTaskInt>> fetchTasks() {
            return ProcessingResult.success(new java.util.ArrayList<>());
        }
        @Override
        public LxWorkloadConfigurationInt getConfiguration() { return null; }
        @Override
        public ProcessingResult<Boolean> validate() {
            return ProcessingResult.success(true);
        }
    }

    private static class FakeWorkloadContext implements LxWorkloadContextInt {

        private final LxCancellationTokenInt token;

        private FakeWorkloadContext(
            LxCancellationTokenInt token
        ) {
            this.token = token;
        }

        @Override
        public String getWorkloadId() { return "fake-workload"; }
        @Override
        public LxCancellationTokenInt getCancellationToken() { return this.token; }
        @Override
        public LxCancellationTokenInt getWorkloadCancellationToken() { return this.token; }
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
    }

    private static class FakeCancellationToken implements LxCancellationTokenInt {

        private final AtomicBoolean cancelled;

        private FakeCancellationToken() {
            this.cancelled = new AtomicBoolean(false);
        }

        @Override
        public boolean isCancellationRequested() { return this.cancelled.get(); }
        @Override
        public String getCancellationReason() { return this.isCancellationRequested() ? "test-cancel" : null; }
        @Override
        public boolean checkpoint(
            String location
        ) {
            return !this.isCancellationRequested();
        }
        @Override
        public ProcessingResult<Boolean> requestCancellation(
            String reason
        ) {
            this.cancelled.set(true);
            return ProcessingResult.success(true);
        }
        @Override
        public ProcessingResult<Boolean> requestCancellation(
            String reason,
            boolean interruptThreads
        ) {
            this.cancelled.set(true);
            return ProcessingResult.success(true);
        }
        @Override
        public void registerCheckpoint(
            LxCancellationCheckpointInt checkpoint
        ) {
        }
        @Override
        public ProcessingResult<Boolean> awaitCheckpoint(
            long timeoutMillis
        ) {
            return ProcessingResult.success(!this.isCancellationRequested());
        }
        @Override
        public LxCancellationTokenInt getParentToken() { return null; }
    }

    private static class FakeTaskContext implements io.github.dp3510.core.interfaces.execution.LxExecutionContextInt {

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
        public String getTaskId() { return "error-task"; }
        @Override
        public io.github.dp3510.core.interfaces.execution.LxExecutionProfileInt getProfile() { return null; }
        @Override
        public LxProgressSessionInt getTaskProgress() { return null; }
        @Override
        public io.github.dp3510.core.interfaces.execution.LxExecutionCycleInt getCurrentCycle() { return null; }
        @Override
        public ProcessingResult<io.github.dp3510.core.interfaces.execution.LxExecutionCheckpointInt> fetchCheckpoint() {
            return ProcessingResult.success((io.github.dp3510.core.interfaces.execution.LxExecutionCheckpointInt) null);
        }
        @Override
        public ProcessingResult<Boolean> saveCheckpoint(
            io.github.dp3510.core.interfaces.execution.LxExecutionCheckpointInt checkpoint
        ) {
            return ProcessingResult.success(true);
        }
        @Override
        public LxCancellationTokenInt getTaskCancellationToken() { return this.taskToken; }
    }
}
