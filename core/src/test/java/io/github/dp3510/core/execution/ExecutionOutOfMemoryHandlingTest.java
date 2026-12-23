package io.github.dp3510.core.execution;
// java
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// core
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.RuntimeDegradedState;
import io.github.dp3510.core.execution.models.ExecutionFailurePolicy;
import io.github.dp3510.core.execution.models.ExecutionTask;
import io.github.dp3510.core.execution.models.TaskRun;
import io.github.dp3510.core.execution.models.TaskRunOutcome;
import io.github.dp3510.core.execution.models.TaskRunResult;
import io.github.dp3510.core.execution.models.WorkloadOutcome;
import io.github.dp3510.core.execution.models.WorkloadRun;
import io.github.dp3510.core.execution.models.WorkloadRunResult;
import io.github.dp3510.core.interfaces.configuration.LxTaskConfigurationInt;
import io.github.dp3510.core.interfaces.configuration.LxWorkloadConfigurationInt;
import io.github.dp3510.core.interfaces.execution.AdmissionContext;
import io.github.dp3510.core.interfaces.execution.AdmissionDecision;
import io.github.dp3510.core.interfaces.execution.LxAdmissionPolicyInt;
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
import io.github.dp3510.core.interfaces.logging.LxLogSinkInt;
import io.github.dp3510.core.interfaces.runtime.LxDegradedModeInt;
import io.github.dp3510.core.lifecycle.CoreLifecycleState;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.MemoryReserveModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

import static org.junit.jupiter.api.Assertions.*;

// ki-10 / D4 — injected OutOfMemoryError through the real dispatch
// paths: the worker/task-run machinery must survive, flip the
// ModuleManager degraded flag exactly once, still claim the FAILED
// terminal outcome and release the remaining-task counter slot, and
// the processor adapter must return a bounded error result instead of
// propagating the Error
public class ExecutionOutOfMemoryHandlingTest {

    @BeforeEach
    public void clearDegradedFlag() {
        MemoryReserveModule.resetForTests();
        ModuleManager.resetOutOfMemoryDetectedForTests();
    }

    @AfterEach
    public void clearDegradedFlagAfter() {
        MemoryReserveModule.resetForTests();
        ModuleManager.resetOutOfMemoryDetectedForTests();
    }

    // a task whose processTask throws OutOfMemoryError — the error is
    // caught by executeTaskRun's dedicated OOM branch, reported once,
    // and finalized through the same first-wins FAILED claim as any
    // other throwable; the slot counter and both listener events still
    // fire exactly once
    @Test
    public void testTaskRunOutOfMemorySetsFlagAndReleasesSlot() {
        WorkloadRun run = new WorkloadRun("run-oom", new OomWorkload());
        TestListener listener = new TestListener();
        run.addListener(listener);

        OomTask task = new OomTask();
        TaskRun taskRun = newTaskRun(run, 0, task);
        run.addTaskRun(taskRun);

        AtomicInteger remainingTaskRuns = new AtomicInteger(1);

        TaskRunExecutionSupport.runTaskRunAndNotify(taskRun, remainingTaskRuns);

        assertTrue(ModuleManager.isOutOfMemoryDetected(), "an injected OOM must flip the degraded flag");
        assertEquals(0, remainingTaskRuns.get(), "the slot counter must be released exactly once");
        assertEquals(TaskRunOutcome.FAILED, taskRun.getOutcome(), "the OOM'd task run must still reach a FAILED terminal outcome");
        assertEquals(1, listener.taskFinishedCount.get(), "exactly one onTaskRunFinished must fire");
        assertEquals(1, listener.workloadFinishedCount.get(), "exactly one onWorkloadFinished must fire");
        assertEquals(TaskRunOutcome.FAILED, listener.taskResults.get(0).getOutcome());
        assertEquals("OutOfMemoryError", listener.taskResults.get(0).getFailureResultSummary());
        assertEquals(WorkloadOutcome.FAILED, listener.workloadResult.getOutcome());
    }

    // lifecycle-hardening c-02 — a held emergency memory reserve is
    // released on the first caught OutOfMemoryError through the real
    // task-run dispatch path, before the bounded emergency report runs
    @Test
    public void testTaskRunOutOfMemoryReleasesEmergencyReserve() {
        MemoryReserveModule.installReserveForTests(new byte[4096]);
        assertTrue(MemoryReserveModule.isReserveHeld());

        WorkloadRun run = new WorkloadRun("run-oom-reserve", new OomWorkload());
        OomTask task = new OomTask();
        TaskRun taskRun = newTaskRun(run, 0, task);
        run.addTaskRun(taskRun);

        AtomicInteger remainingTaskRuns = new AtomicInteger(1);

        TaskRunExecutionSupport.runTaskRunAndNotify(taskRun, remainingTaskRuns);

        assertTrue(ModuleManager.isOutOfMemoryDetected());
        assertFalse(MemoryReserveModule.isReserveHeld(), "the first OOM must release the emergency reserve");
        assertTrue(MemoryReserveModule.isReserveReleased());
        assertEquals(0, remainingTaskRuns.get());
        assertEquals(TaskRunOutcome.FAILED, taskRun.getOutcome());
    }

    // the processor adapter wraps the same OOM — dispatchOnce's OOM
    // branch returns the bounded reporter result, so processTask
    // surfaces a failed ProcessingResult and never lets the Error
    // escape into the worker thread
    @Test
    public void testProcessorAdapterReturnsBoundedResultOnOutOfMemory() {
        ModuleManager.resetOutOfMemoryDetectedForTests();

        ExecutionTaskProcessorAdapter adapter = new ExecutionTaskProcessorAdapter(
            new OomTask(),
            null,
            ExecutionFailurePolicy.FAIL_FAST
        );

        ProcessingResult<Boolean> result = adapter.processTask(null);

        assertNotNull(result);
        assertFalse(result.getSuccess(), "the adapter must convert the OOM into a failed result");
        assertEquals(LogStatus.EXCEPTION, result.getLogStatus());
        assertTrue(ModuleManager.isOutOfMemoryDetected());
    }

    // the worker-pool body catches OOM around task.run() — the permit
    // is still released in finally and the submitting thread observes
    // a completed submit with the degraded flag set
    @Test
    public void testWorkerPoolSurvivesTaskOutOfMemoryAndReleasesPermit() throws Exception {
        ModuleManager.resetOutOfMemoryDetectedForTests();

        ExecutionWorkerPoolModule pool = new ExecutionWorkerPoolModule();

        try {
            final AtomicInteger taskRan = new AtomicInteger(0);

            ProcessingResult<Boolean> submitResult = pool.submit(new ExecutionTask(
                "oom-owner",
                "oom-task",
                new Runnable() {
                    @Override
                    public void run() {
                        taskRan.incrementAndGet();
                        throw new OutOfMemoryError("worker-oom");
                    }
                }
            ));

            assertTrue(submitResult.getSuccess(), "the submit itself must succeed");

            // wait for the worker to reach the OOM catch — the degraded
            // flag is the observable completion signal
            long deadline = System.nanoTime() + 10_000_000_000L;
            while (!ModuleManager.isOutOfMemoryDetected() && System.nanoTime() < deadline)
                Thread.sleep(10L);

            assertEquals(1, taskRan.get(), "the task body must have run on the worker");
            assertTrue(ModuleManager.isOutOfMemoryDetected(), "the worker-path OOM must flip the degraded flag");

            // lifecycle-hardening c-03: while the OOM has the runtime in
            // EMERGENCY the admission gate must reject new workload
            // submits — the worker thread survived, but new work is
            // shed until the degraded state recovers
            final AtomicInteger secondRan = new AtomicInteger(0);
            ProcessingResult<Boolean> secondSubmit = pool.submit(new ExecutionTask(
                "oom-owner-2",
                "post-oom-task",
                new Runnable() {
                    @Override
                    public void run() {
                        secondRan.incrementAndGet();
                    }
                }
            ));

            assertFalse(secondSubmit.getSuccess(), "EMERGENCY admission must reject the post-OOM submit");
            assertEquals(0, secondRan.get(), "a rejected submit must never reach the worker");

            // simulate recovery — the test-scoped reset restores the
            // degraded controller to NORMAL; the pool must then accept
            // and run work again, proving the worker survived the OOM
            ModuleManager.resetOutOfMemoryDetectedForTests();

            final AtomicInteger thirdRan = new AtomicInteger(0);
            ProcessingResult<Boolean> thirdSubmit = pool.submit(new ExecutionTask(
                "oom-owner-3",
                "post-recovery-task",
                new Runnable() {
                    @Override
                    public void run() {
                        thirdRan.incrementAndGet();
                    }
                }
            ));

            assertTrue(thirdSubmit.getSuccess());

            deadline = System.nanoTime() + 10_000_000_000L;
            while (thirdRan.get() == 0 && System.nanoTime() < deadline)
                Thread.sleep(10L);

            assertEquals(1, thirdRan.get(), "the worker pool must keep running after an OOM and recovery");
        }
        finally {
            pool.shutdown(2000L);
        }
    }

    // lifecycle-hardening c-08 REQUIRED — post-exhaustion read-path
    // verification. After a simulated exhaustion (injected OOM through
    // the real task-run dispatch latching EMERGENCY) every hot read
    // path shed guards and producers call under real heap pressure is
    // invoked repeatedly while a COUNTING-Fake log sink is installed:
    //   - LxDegradedModeInt.getState()/isDegraded()
    //   - ModuleManager.isOutOfMemoryDetected()
    //   - MemoryReserveModule.releaseForEmergency() (idempotent)
    //   - LxAdmissionPolicyInt.evaluate()/evaluateWithDefer() for ADMIT
    //     and every deterministically reachable rejection kind
    //
    // ACHIEVED LEVEL (documented per the c-08 spec): the committed
    // counting-fake mechanism — the suite does NOT run a real
    // allocation-failing JVM, so the assertions prove ZERO logging
    // calls on those paths and, for the admission decisions, ZERO
    // allocation by SINGLETON IDENTITY (a fresh AdmissionDecision
    // could never == the shared ADMIT / per-kind rejection singletons).
    // The POLICY / DEFER_TIMEOUT / INTERRUPTED rejection kinds are not
    // deterministically reachable without a fault-injecting policy or
    // a parked defer — they are covered by DefaultAdmissionPolicyModuleTest.
    @Test
    public void testPostExhaustionReadPathsAreLogAndAllocationFree() {
        LogOutputModule logOutput = LogOutputModule.getInstance();
        CountingLogSink countingSink = new CountingLogSink();
        logOutput.setSink(countingSink);

        try {
            // simulate the exhaustion through the real dispatch path —
            // the OOM report itself may legitimately log BEFORE the
            // counting window opens
            WorkloadRun run = new WorkloadRun("run-oom-readpaths", new OomWorkload());
            OomTask task = new OomTask();
            TaskRun taskRun = newTaskRun(run, 0, task);
            run.addTaskRun(taskRun);

            TaskRunExecutionSupport.runTaskRunAndNotify(taskRun, new AtomicInteger(1));

            assertTrue(ModuleManager.isOutOfMemoryDetected(), "the injected OOM must latch the degraded state");

            // open the counting window — only the read paths below may
            // not log
            countingSink.reset();

            LxDegradedModeInt degradedMode = ModuleManager.getDegradedMode();
            LxAdmissionPolicyInt policy = ModuleManager.getAdmissionPolicy();
            assertNotNull(policy, "the seeded admission policy must be reachable");

            for (int i = 0; i < 100; i++) {
                // allocation-free degraded-state reads — pinned values
                if (degradedMode != null) {
                    assertEquals(RuntimeDegradedState.EMERGENCY, degradedMode.getState());
                    assertTrue(degradedMode.isDegraded());
                }
                assertTrue(ModuleManager.isOutOfMemoryDetected());

                // idempotent reserve release — allocation-free
                MemoryReserveModule.releaseForEmergency();

                // admission decisions — singleton identity IS the
                // zero-allocation proof: evaluate() must return the
                // shared ADMIT or a per-kind preallocated rejection,
                // never a fresh object
                assertSame(AdmissionDecision.ADMIT,
                    policy.evaluate(context(RuntimeDegradedState.NORMAL, CoreLifecycleState.STARTED,
                        AdmissionContext.WORK_KIND_WORKLOAD, false)));
                assertSame(AdmissionDecision.AdmissionRejection.DEGRADED,
                    policy.evaluate(context(RuntimeDegradedState.EMERGENCY, CoreLifecycleState.STARTED,
                        AdmissionContext.WORK_KIND_WORKLOAD, false)));
                assertSame(AdmissionDecision.ADMIT,
                    policy.evaluate(context(RuntimeDegradedState.EMERGENCY, CoreLifecycleState.STARTED,
                        AdmissionContext.WORK_KIND_WORKLOAD, true)));
                assertSame(AdmissionDecision.AdmissionRejection.SHUTTING_DOWN,
                    policy.evaluate(context(RuntimeDegradedState.NORMAL, CoreLifecycleState.SHUTTING_DOWN,
                        AdmissionContext.WORK_KIND_WORKLOAD, false)));
                assertSame(AdmissionDecision.AdmissionRejection.SHUTTING_DOWN,
                    policy.evaluate(context(RuntimeDegradedState.NORMAL, CoreLifecycleState.FAILED,
                        AdmissionContext.WORK_KIND_WORKLOAD, true)));
                assertSame(AdmissionDecision.ADMIT,
                    policy.evaluate(context(RuntimeDegradedState.PRESSURE, CoreLifecycleState.STARTED,
                        AdmissionContext.WORK_KIND_TERMINAL_COMMAND, false)));
                assertSame(AdmissionDecision.AdmissionRejection.DEGRADED,
                    policy.evaluate(context(RuntimeDegradedState.PRESSURE, CoreLifecycleState.STARTED,
                        AdmissionContext.WORK_KIND_NETWORK_REQUEST, false)));
                assertSame(AdmissionDecision.AdmissionRejection.DEGRADED,
                    policy.evaluateWithDefer(context(RuntimeDegradedState.PRESSURE, CoreLifecycleState.STARTED,
                        AdmissionContext.WORK_KIND_WORKLOAD, false)));

                // the live-snapshot entry point shed guards actually
                // use — captures the real EMERGENCY state through
                // ModuleManager and must also stay singleton + silent
                assertSame(AdmissionDecision.AdmissionRejection.DEGRADED,
                    policy.evaluate(AdmissionContext.snapshot(
                        AdmissionContext.WORK_KIND_WORKLOAD, "post-exhaustion", false)));
            }

            assertEquals(0, countingSink.getPrintCount(),
                "the post-exhaustion read paths must not emit a single log call");
        }
        finally {
            logOutput.resetSink();
        }
    }

    private static AdmissionContext context(
        RuntimeDegradedState degradedState,
        CoreLifecycleState lifecycleState,
        String workKind,
        boolean controlPlane
    ) {
        return new AdmissionContext(degradedState, lifecycleState, workKind, "post-exhaustion", controlPlane);
    }

    // HELPERS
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

    // counting-fake log sink — every print overload funnels into the
    // 2-arg record via the interface defaults, so one counter covers
    // console, status-aware and category-aware dispatch
    private static class CountingLogSink implements LxLogSinkInt {

        private final AtomicInteger printCount = new AtomicInteger();

        @Override
        public void print(
            String output,
            boolean errorStream
        ) {
            this.printCount.incrementAndGet();
        }

        public int getPrintCount(
        ) {
            return this.printCount.get();
        }

        public void reset(
        ) {
            this.printCount.set(0);
        }
    }

    // FAKES
    private static class OomTask implements LxTaskInt, LxTaskProcessorInt {

        @Override
        public String getTaskId() { return "oom-task"; }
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
            throw new OutOfMemoryError("injected-oom");
        }
    }

    private static class OomWorkload implements LxWorkloadInt {

        @Override
        public String getWorkloadId() { return "oom-workload"; }
        @Override
        public String getWorkloadName() { return "OOM Workload"; }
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

    private static class TestListener implements io.github.dp3510.core.interfaces.execution.LxExecutionListenerInt {

        private final AtomicInteger taskFinishedCount;
        private final AtomicInteger workloadFinishedCount;
        private final List<TaskRunResult> taskResults;
        private volatile WorkloadRunResult workloadResult;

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
            this.workloadResult = result;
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
        public String getWorkloadId() { return "oom-workload"; }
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
        public String getTaskId() { return "oom-task"; }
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
