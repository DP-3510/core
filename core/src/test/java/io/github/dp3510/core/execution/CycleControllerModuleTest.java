package io.github.dp3510.core.execution;

// java
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.execution.models.BatchDistributionMode;
import io.github.dp3510.core.execution.models.CycleRunOutcome;
import io.github.dp3510.core.execution.models.DataStrategyType;
import io.github.dp3510.core.execution.models.ExecutionProfile;
import io.github.dp3510.core.execution.models.ExecutionStrategyType;
import io.github.dp3510.core.execution.models.TaskRun;
import io.github.dp3510.core.execution.models.TaskSchedulingMode;
import io.github.dp3510.core.execution.models.WorkloadRun;
import io.github.dp3510.core.interfaces.configuration.LxBatchConfigurationInt;
import io.github.dp3510.core.interfaces.configuration.LxCancellationConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxCancellationTokenInt;
import io.github.dp3510.core.interfaces.configuration.LxConcurrencyConfigurationInt;
import io.github.dp3510.core.interfaces.configuration.LxCycleConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxCycleProcessorInt;
import io.github.dp3510.core.interfaces.execution.LxCycleTerminationConditionInt;
import io.github.dp3510.core.interfaces.configuration.LxDataConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxDataHandleInt;
import io.github.dp3510.core.interfaces.execution.LxDataSourceInt;
import io.github.dp3510.core.interfaces.execution.LxDataStrategyInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionCheckpointInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionContextInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionCycleInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionMetricsInt;
import io.github.dp3510.core.interfaces.execution.LxExecutionProfileInt;
import io.github.dp3510.core.interfaces.progress.LxProgressSessionInt;
import io.github.dp3510.core.interfaces.configuration.LxResourceConfigurationInt;
import io.github.dp3510.core.interfaces.configuration.LxWorkloadConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadContextInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

import static org.junit.jupiter.api.Assertions.*;

// CycleControllerModule contract tests (sections/05 §5.6, EXE-10 acceptance):
// bounded completion, max-duration termination, mid-sleep cancellation,
// per-cycle reload data swap, exactly-once release+finalize on every exit
// path, scope-correct shared/task data preparation, termination condition,
// cooperative early termination, boundary checkpoints, arg validation
public class CycleControllerModuleTest {

    // FAKE DATA HANDLE
    private static class FakeDataHandle implements LxDataHandleInt {

        private final int handleId;

        FakeDataHandle(
            int handleId
        ) {
            this.handleId = handleId;
        }

        @Override
        public int getPartitionCount() {
            return 1;
        }

        @Override
        public ProcessingResult<Object> fetchPartition(
            int partitionIndex
        ) {
            return ProcessingResult.success(new Object());
        }

        @Override
        public boolean isReloadRequired() {
            return false;
        }
    }

    // FAKE DATA STRATEGY — counts every scope-correct call; failure flags
    // inject prepare/release errors per test
    private static class FakeDataStrategy implements LxDataStrategyInt {

        private final DataStrategyType type;
        private final AtomicInteger sharedPrepares = new AtomicInteger(0);
        private final AtomicInteger taskPrepares = new AtomicInteger(0);
        private final AtomicInteger releases = new AtomicInteger(0);
        private final List<LxDataHandleInt> releasedHandles = new CopyOnWriteArrayList<>();
        private final AtomicInteger handleSeq = new AtomicInteger(0);
        private volatile boolean failTaskPrepare;
        private volatile int failTaskPrepareAtCall = -1;
        private volatile boolean failRelease;

        FakeDataStrategy(
            DataStrategyType type
        ) {
            this.type = type;
        }

        @Override
        public DataStrategyType getType() {
            return this.type;
        }

        @Override
        public ProcessingResult<LxDataHandleInt> prepareSharedData(
            LxDataConfigurationInt config,
            LxWorkloadContextInt context
        ) {
            this.sharedPrepares.incrementAndGet();
            return ProcessingResult.success(new FakeDataHandle(this.handleSeq.incrementAndGet()));
        }

        @Override
        public ProcessingResult<LxDataHandleInt> prepareTaskData(
            LxDataConfigurationInt config,
            LxExecutionContextInt context
        ) {
            this.taskPrepares.incrementAndGet();

            if (this.failTaskPrepare || (this.failTaskPrepareAtCall >= 0 && this.taskPrepares.get() == this.failTaskPrepareAtCall))
                return ProcessingResult.error("Fake prepare failure.");

            return ProcessingResult.success(new FakeDataHandle(this.handleSeq.incrementAndGet()));
        }

        @Override
        public ProcessingResult<Boolean> releaseData(
            LxDataHandleInt data,
            LxWorkloadContextInt context
        ) {
            this.releases.incrementAndGet();
            this.releasedHandles.add(data);

            if (this.failRelease)
                return ProcessingResult.error("Fake release failure.");

            return ProcessingResult.success(true);
        }
    }

    // FAKE DATA CONFIGURATION
    private static class FakeDataConfiguration implements LxDataConfigurationInt {

        @Override
        public DataStrategyType getDataStrategy() {
            return DataStrategyType.COPY_PER_TASK;
        }

        @Override
        public String getSourceId() {
            return "fake-source";
        }

        @Override
        public LxDataSourceInt getSource() {
            return null;
        }

        @Override
        public boolean isReloadPerTask() {
            return false;
        }

        @Override
        public boolean isReloadPerCycle() {
            return false;
        }

        @Override
        public boolean isDataReusedAcrossTasks() {
            return true;
        }

        @Override
        public ProcessingResult<Boolean> validate() {
            return ProcessingResult.success(true);
        }
    }

    // FAKE WORKLOAD CONFIGURATION — only the data aspect is populated;
    // every other aspect falls through as null per the composite contract
    private static class FakeWorkloadConfiguration implements LxWorkloadConfigurationInt {

        private final LxDataConfigurationInt data;

        FakeWorkloadConfiguration(
            LxDataConfigurationInt data
        ) {
            this.data = data;
        }

        @Override
        public LxBatchConfigurationInt getBatch() {
            return null;
        }

        @Override
        public LxConcurrencyConfigurationInt getConcurrency() {
            return null;
        }

        @Override
        public LxDataConfigurationInt getData() {
            return this.data;
        }

        @Override
        public LxCycleConfigurationInt getCycle() {
            return null;
        }

        @Override
        public LxResourceConfigurationInt getResource() {
            return null;
        }

        @Override
        public LxCancellationConfigurationInt getCancellation() {
            return null;
        }

        @Override
        public ProcessingResult<Boolean> validate() {
            return ProcessingResult.success(true);
        }
    }

    // FAKE METRICS — records counter names + deltas for assertions
    private static class FakeMetrics implements LxExecutionMetricsInt {

        private final Map<String, Long> counters = new HashMap<>();
        private final Map<String, Long> durations = new HashMap<>();

        @Override
        public ProcessingResult<Boolean> incrementCounter(
            String metricName,
            long delta
        ) {
            this.counters.merge(metricName, delta, Long::sum);
            return ProcessingResult.success(true);
        }

        @Override
        public ProcessingResult<Boolean> recordDurationNanos(
            String metricName,
            long durationNanos
        ) {
            this.durations.merge(metricName, durationNanos, Long::sum);
            return ProcessingResult.success(true);
        }

        @Override
        public ProcessingResult<Boolean> setGauge(
            String metricName,
            long value
        ) {
            return ProcessingResult.success(true);
        }
    }

    // FAKE WORKLOAD CONTEXT
    private static class FakeWorkloadContext implements LxWorkloadContextInt {

        private final String workloadId;
        private final LxCancellationTokenInt workloadToken;
        private final LxExecutionMetricsInt metrics;
        private final LxWorkloadConfigurationInt configuration;

        FakeWorkloadContext(
            String workloadId,
            LxCancellationTokenInt workloadToken,
            LxExecutionMetricsInt metrics,
            LxWorkloadConfigurationInt configuration
        ) {
            this.workloadId = workloadId;
            this.workloadToken = workloadToken;
            this.metrics = metrics;
            this.configuration = configuration;
        }

        @Override
        public String getWorkloadId() {
            return this.workloadId;
        }

        @Override
        public LxCancellationTokenInt getCancellationToken() {
            return this.workloadToken;
        }

        @Override
        public LxCancellationTokenInt getWorkloadCancellationToken() {
            return this.workloadToken;
        }

        @Override
        public LxExecutionMetricsInt getMetrics() {
            return this.metrics;
        }

        @Override
        public LxProgressSessionInt getWorkloadProgress() {
            return null;
        }

        @Override
        public LxWorkloadConfigurationInt getConfiguration() {
            return this.configuration;
        }

        @Override
        public ProcessingResult<Boolean> requestWorkloadTermination(
            String reason
        ) {
            return ProcessingResult.success(true);
        }
    }

    // FAKE TASK CONTEXT
    private static class FakeExecutionContext extends FakeWorkloadContext implements LxExecutionContextInt {

        private final LxExecutionProfileInt profile;
        private final LxCancellationTokenInt taskToken;
        private final List<LxExecutionCheckpointInt> savedCheckpoints = new CopyOnWriteArrayList<>();

        FakeExecutionContext(
            String workloadId,
            LxExecutionProfileInt profile,
            LxCancellationTokenInt taskToken,
            LxWorkloadConfigurationInt configuration,
            LxExecutionMetricsInt metrics
        ) {
            super(workloadId, null, metrics, configuration);
            this.profile = profile;
            this.taskToken = taskToken;
        }

        @Override
        public String getTaskId() {
            return "fake-task";
        }

        @Override
        public LxExecutionProfileInt getProfile() {
            return this.profile;
        }

        @Override
        public LxProgressSessionInt getTaskProgress() {
            return null;
        }

        @Override
        public LxExecutionCycleInt getCurrentCycle() {
            return null;
        }

        @Override
        public ProcessingResult<LxExecutionCheckpointInt> fetchCheckpoint() {
            return ProcessingResult.error("No checkpoint stored.");
        }

        @Override
        public ProcessingResult<Boolean> saveCheckpoint(
            LxExecutionCheckpointInt checkpoint
        ) {
            this.savedCheckpoints.add(checkpoint);
            return ProcessingResult.success(true);
        }

        @Override
        public LxCancellationTokenInt getTaskCancellationToken() {
            return this.taskToken;
        }
    }

    // FAKE CYCLE PROCESSOR — records every visited cycle index + data handle;
    // failure/termination/cancellation injection via fields
    private static class FakeCycleProcessor implements LxCycleProcessorInt {

        private final AtomicInteger calls = new AtomicInteger(0);
        private final List<Long> cycleIndexes = new CopyOnWriteArrayList<>();
        private final List<LxDataHandleInt> dataHandles = new CopyOnWriteArrayList<>();
        private volatile int failAtCycleIndex = -1;
        private volatile int cancelTokenAtCycleIndex = -1;
        private volatile int requestTerminationAtCycleIndex = -1;
        private volatile long sleepMillisPerCycle;

        @Override
        public ProcessingResult<Boolean> processCycle(
            LxExecutionCycleInt cycle,
            LxExecutionContextInt context
        ) {
            long cycleIndex = cycle.getCycleIndex();
            this.calls.incrementAndGet();
            this.cycleIndexes.add(cycleIndex);
            this.dataHandles.add(cycle.getData());

            if (this.sleepMillisPerCycle > 0) {
                try {
                    Thread.sleep(this.sleepMillisPerCycle);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }

            if (this.cancelTokenAtCycleIndex >= 0 && cycleIndex == this.cancelTokenAtCycleIndex) {
                LxCancellationTokenInt token = context.getTaskCancellationToken();

                if (token != null)
                    token.requestCancellation("fake-stop", false);
            }

            if (this.requestTerminationAtCycleIndex >= 0 && cycleIndex == this.requestTerminationAtCycleIndex)
                cycle.requestEarlyTermination("fake-early-stop");

            if (this.failAtCycleIndex >= 0 && cycleIndex == this.failAtCycleIndex)
                return ProcessingResult.error("Fake cycle failure.");

            return ProcessingResult.success(true);
        }
    }

    // FAKE TERMINATION CONDITION — terminates once the cycle index reaches
    // terminateAtIndex; -1 disables
    private static class FakeTerminationCondition implements LxCycleTerminationConditionInt {

        private final AtomicInteger calls = new AtomicInteger(0);
        private volatile long terminateAtIndex = -1;

        @Override
        public ProcessingResult<Boolean> shouldTerminate(
            LxExecutionCycleInt cycle,
            LxExecutionContextInt context
        ) {
            this.calls.incrementAndGet();
            return ProcessingResult.success(this.terminateAtIndex >= 0 && cycle.getCycleIndex() >= this.terminateAtIndex);
        }
    }

    // HELPERS
    private static ExecutionProfile newProfile(
        DataStrategyType dataStrategy,
        long maxCycles,
        long cycleIntervalMillis,
        long maxDurationMillis,
        boolean reloadPerCycle,
        boolean cancellationEnabled,
        LxCycleTerminationConditionInt terminationCondition
    ) {
        return new ExecutionProfile(
            1,
            1,
            1,
            1,
            1,
            dataStrategy,
            "fake-source",
            false,
            reloadPerCycle,
            true,
            maxCycles,
            cycleIntervalMillis,
            maxDurationMillis,
            terminationCondition,
            1,
            1,
            BatchDistributionMode.STATIC,
            false,
            TaskSchedulingMode.SEQUENTIAL,
            ExecutionStrategyType.SEQUENTIAL_SINGLE,
            0,
            0,
            0.0,
            false,
            0,
            cancellationEnabled,
            0
        );
    }

    private static TaskRun newTaskRun(
        String taskRunId,
        WorkloadRun workloadRun
    ) {
        return new TaskRun(taskRunId, 0, null, workloadRun);
    }

    private static WorkloadRun newWorkloadRun(
        String runId
    ) {
        return new WorkloadRun(runId, null);
    }

    private static FakeExecutionContext newContext(
        ExecutionProfile profile,
        LxCancellationTokenInt taskToken,
        LxDataConfigurationInt dataConfig,
        FakeMetrics metrics
    ) {
        return new FakeExecutionContext(
            "wl-1",
            profile,
            taskToken,
            new FakeWorkloadConfiguration(dataConfig),
            metrics
        );
    }

    // BOUNDED COMPLETION — every cycle runs in order, data prepared once at
    // task scope and released exactly once, boundary checkpoints saved per
    // completed cycle, per-cycle + outcome metrics recorded
    @Test
    public void testBoundedCyclesCompleteAndFinalizeOnce() {
        FakeDataStrategy strategy = new FakeDataStrategy(DataStrategyType.COPY_PER_TASK);
        CycleControllerModule controller = new CycleControllerModule(List.of(strategy));
        FakeMetrics metrics = new FakeMetrics();
        FakeDataConfiguration dataConfig = new FakeDataConfiguration();
        ExecutionProfile profile = newProfile(DataStrategyType.COPY_PER_TASK, 3, 0, 0, false, true, null);
        ExecutionCancellationToken taskToken = new ExecutionCancellationToken("task-1", null);
        FakeExecutionContext context = newContext(profile, taskToken, dataConfig, metrics);
        WorkloadRun workloadRun = newWorkloadRun("wl-run-1");
        TaskRun taskRun = newTaskRun("tr-1", workloadRun);
        FakeCycleProcessor processor = new FakeCycleProcessor();

        ProcessingResult<CycleRunOutcome> result = controller.runCycles(taskRun, processor, context);

        assertTrue(result.getSuccess());
        assertEquals(CycleRunOutcome.COMPLETED, result.getData());
        assertEquals(3, processor.calls.get());
        assertEquals(List.of(0L, 1L, 2L), processor.cycleIndexes);
        assertEquals(1, strategy.taskPrepares.get());
        assertEquals(0, strategy.sharedPrepares.get());
        assertEquals(1, strategy.releases.get());

        // one cycle-boundary checkpoint per completed cycle; index = NEXT cycle
        assertEquals(3, context.savedCheckpoints.size());

        for (int i = 0; i < context.savedCheckpoints.size(); i++) {
            assertEquals("cycle-boundary", context.savedCheckpoints.get(i).getCheckpointType());
            assertEquals(i + 1, context.savedCheckpoints.get(i).getCheckpointIndex());
        }

        assertEquals(Long.valueOf(3L), metrics.counters.get("cycles.total"));
        assertEquals(Long.valueOf(1L), metrics.counters.get("cycles.outcome.completed"));
        assertTrue(metrics.durations.containsKey("cycle.duration.nanos"));
    }

    // MAX DURATION — an unbounded-ish run terminates gracefully once the
    // duration budget is exceeded; the in-flight cycle finishes first
    @Test
    public void testMaxDurationTerminatesRun() {
        FakeDataStrategy strategy = new FakeDataStrategy(DataStrategyType.COPY_PER_TASK);
        CycleControllerModule controller = new CycleControllerModule(List.of(strategy));
        FakeMetrics metrics = new FakeMetrics();
        ExecutionProfile profile = newProfile(DataStrategyType.COPY_PER_TASK, 1000, 0, 1, false, true, null);
        ExecutionCancellationToken taskToken = new ExecutionCancellationToken("task-1", null);
        FakeExecutionContext context = newContext(profile, taskToken, new FakeDataConfiguration(), metrics);
        TaskRun taskRun = newTaskRun("tr-1", newWorkloadRun("wl-run-1"));
        FakeCycleProcessor processor = new FakeCycleProcessor();
        processor.sleepMillisPerCycle = 5;

        ProcessingResult<CycleRunOutcome> result = controller.runCycles(taskRun, processor, context);

        assertTrue(result.getSuccess());
        assertEquals(CycleRunOutcome.TERMINATED, result.getData());
        assertTrue(processor.calls.get() >= 1 && processor.calls.get() < 1000, "duration cap must stop the loop early, calls [" + processor.calls.get() + "].");
        assertEquals(1, strategy.releases.get());
        assertEquals(Long.valueOf(1L), metrics.counters.get("cycles.outcome.terminated"));
    }

    // CANCELLATION MID-SLEEP — interval sleep is sliced at <= 100 ms with a
    // token checkpoint per slice, so a cancel lands promptly instead of
    // waiting out the full interval
    @Test
    public void testCancellationDuringCycleIntervalSleep() throws Exception {
        FakeDataStrategy strategy = new FakeDataStrategy(DataStrategyType.COPY_PER_TASK);
        CycleControllerModule controller = new CycleControllerModule(List.of(strategy));
        ExecutionProfile profile = newProfile(DataStrategyType.COPY_PER_TASK, 10, 30000, 0, false, true, null);
        ExecutionCancellationToken taskToken = new ExecutionCancellationToken("task-1", null);
        FakeExecutionContext context = newContext(profile, taskToken, new FakeDataConfiguration(), new FakeMetrics());
        TaskRun taskRun = newTaskRun("tr-1", newWorkloadRun("wl-run-1"));
        FakeCycleProcessor processor = new FakeCycleProcessor();

        Thread canceller = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    Thread.sleep(300);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }

                taskToken.requestCancellation("mid-sleep-stop", false);
            }
        });
        canceller.setDaemon(true);
        canceller.start();

        long startNanos = System.nanoTime();
        ProcessingResult<CycleRunOutcome> result = controller.runCycles(taskRun, processor, context);
        long elapsedMillis = (System.nanoTime() - startNanos) / 1_000_000;

        canceller.join(2000);

        assertTrue(result.getSuccess());
        assertEquals(CycleRunOutcome.CANCELLED, result.getData());
        assertEquals(1, processor.calls.get());
        assertTrue(elapsedMillis < 10000, "cancel must not wait out the 30s interval, took [" + elapsedMillis + "] ms.");
        assertEquals(1, strategy.releases.get());
    }

    // PER-CYCLE RELOAD — RELOAD_PER_TASK swaps the data handle between
    // cycles via releaseData + prepareTaskData; every cycle sees a fresh
    // handle and the last one is released at finalization
    @Test
    public void testReloadPerCycleSwapsDataHandle() {
        FakeDataStrategy strategy = new FakeDataStrategy(DataStrategyType.RELOAD_PER_TASK);
        CycleControllerModule controller = new CycleControllerModule(List.of(strategy));
        ExecutionProfile profile = newProfile(DataStrategyType.RELOAD_PER_TASK, 3, 0, 0, true, true, null);
        ExecutionCancellationToken taskToken = new ExecutionCancellationToken("task-1", null);
        FakeExecutionContext context = newContext(profile, taskToken, new FakeDataConfiguration(), new FakeMetrics());
        TaskRun taskRun = newTaskRun("tr-1", newWorkloadRun("wl-run-1"));
        FakeCycleProcessor processor = new FakeCycleProcessor();

        ProcessingResult<CycleRunOutcome> result = controller.runCycles(taskRun, processor, context);

        assertTrue(result.getSuccess());
        assertEquals(CycleRunOutcome.COMPLETED, result.getData());
        assertEquals(3, processor.calls.get());

        // initial prepare + one reload before cycles 1 and 2
        assertEquals(3, strategy.taskPrepares.get());
        // two reload releases + one final release
        assertEquals(3, strategy.releases.get());

        // every cycle observed a distinct handle
        for (int i = 0; i < processor.dataHandles.size(); i++) {
            for (int j = i + 1; j < processor.dataHandles.size(); j++)
                assertNotSame(processor.dataHandles.get(i), processor.dataHandles.get(j));
        }
    }

    // RELOAD-PREPARE FAILURE — regression for the double-release bug: when
    // releaseData succeeds but the reload prepareTaskData fails, the already
    // -released handle must NOT be released a second time by finalization;
    // every handle is released at most once on this exit path
    @Test
    public void testReloadPrepareFailureReleasesHandleExactlyOnce() {
        FakeDataStrategy strategy = new FakeDataStrategy(DataStrategyType.RELOAD_PER_TASK);
        CycleControllerModule controller = new CycleControllerModule(List.of(strategy));
        ExecutionProfile profile = newProfile(DataStrategyType.RELOAD_PER_TASK, 3, 0, 0, true, true, null);
        ExecutionCancellationToken taskToken = new ExecutionCancellationToken("task-1", null);
        FakeExecutionContext context = newContext(profile, taskToken, new FakeDataConfiguration(), new FakeMetrics());
        TaskRun taskRun = newTaskRun("tr-1", newWorkloadRun("wl-run-1"));
        FakeCycleProcessor processor = new FakeCycleProcessor();

        // call 1 = initial prepare (cycle 0 data), call 2 = the reload
        // prepare between cycles 0 and 1 -> fails after the old handle was
        // already released
        strategy.failTaskPrepareAtCall = 2;

        ProcessingResult<CycleRunOutcome> result = controller.runCycles(taskRun, processor, context);

        assertTrue(result.getSuccess());
        assertEquals(CycleRunOutcome.FAILED, result.getData());
        assertEquals(1, processor.calls.get());
        assertEquals(2, strategy.taskPrepares.get());

        // the initial handle was released once by the reload; finalization
        // must not release it again — releasedHandles holds each handle at
        // most once
        assertEquals(1, strategy.releases.get());
        assertEquals(1, strategy.releasedHandles.size());
    }

    // FAILURE PATH — a failing processor ends the run as FAILED (still a
    // success payload per the SPI contract) and finalization releases the
    // task data exactly once
    @Test
    public void testProcessorFailureEndsRunAndReleasesOnce() {
        FakeDataStrategy strategy = new FakeDataStrategy(DataStrategyType.COPY_PER_TASK);
        CycleControllerModule controller = new CycleControllerModule(List.of(strategy));
        FakeMetrics metrics = new FakeMetrics();
        ExecutionProfile profile = newProfile(DataStrategyType.COPY_PER_TASK, 5, 0, 0, false, true, null);
        ExecutionCancellationToken taskToken = new ExecutionCancellationToken("task-1", null);
        FakeExecutionContext context = newContext(profile, taskToken, new FakeDataConfiguration(), metrics);
        TaskRun taskRun = newTaskRun("tr-1", newWorkloadRun("wl-run-1"));
        FakeCycleProcessor processor = new FakeCycleProcessor();
        processor.failAtCycleIndex = 1;

        ProcessingResult<CycleRunOutcome> result = controller.runCycles(taskRun, processor, context);

        assertTrue(result.getSuccess());
        assertEquals(CycleRunOutcome.FAILED, result.getData());
        assertEquals(2, processor.calls.get());
        assertEquals(1, strategy.releases.get());
        assertEquals(Long.valueOf(1L), metrics.counters.get("cycles.outcome.failed"));
    }

    // SHARED SCOPE — SHARED_* strategies prepare once per workload run and
    // share the handle across task runs; releaseWorkloadData releases it
    // exactly once and is idempotent
    @Test
    public void testSharedStrategyPreparesOncePerWorkloadRun() {
        FakeDataStrategy strategy = new FakeDataStrategy(DataStrategyType.SHARED_READ_ONLY);
        CycleControllerModule controller = new CycleControllerModule(List.of(strategy));
        WorkloadRun workloadRun = newWorkloadRun("wl-run-1");

        ExecutionProfile profile = newProfile(DataStrategyType.SHARED_READ_ONLY, 2, 0, 0, false, true, null);
        FakeExecutionContext contextA = newContext(profile, new ExecutionCancellationToken("task-a", null), new FakeDataConfiguration(), new FakeMetrics());
        FakeExecutionContext contextB = newContext(profile, new ExecutionCancellationToken("task-b", null), new FakeDataConfiguration(), new FakeMetrics());

        ProcessingResult<CycleRunOutcome> resultA = controller.runCycles(newTaskRun("tr-a", workloadRun), new FakeCycleProcessor(), contextA);
        ProcessingResult<CycleRunOutcome> resultB = controller.runCycles(newTaskRun("tr-b", workloadRun), new FakeCycleProcessor(), contextB);

        assertTrue(resultA.getSuccess());
        assertTrue(resultB.getSuccess());
        assertEquals(CycleRunOutcome.COMPLETED, resultA.getData());
        assertEquals(CycleRunOutcome.COMPLETED, resultB.getData());
        assertEquals(1, strategy.sharedPrepares.get());
        assertEquals(0, strategy.taskPrepares.get());
        // shared data is NOT released by runCycles — it survives for the
        // workload finalization hook
        assertEquals(0, strategy.releases.get());

        ProcessingResult<Boolean> releaseResult = controller.releaseWorkloadData(workloadRun);

        assertTrue(releaseResult.getSuccess());
        assertTrue(releaseResult.getData());
        assertEquals(1, strategy.releases.get());

        // idempotent — second call is a no-op success
        ProcessingResult<Boolean> secondRelease = controller.releaseWorkloadData(workloadRun);

        assertTrue(secondRelease.getSuccess());
        assertEquals(1, strategy.releases.get());
    }

    // TERMINATION CONDITION — the consumer condition ends the loop with
    // TERMINATED once it reports true
    @Test
    public void testTerminationConditionStopsLoop() {
        FakeDataStrategy strategy = new FakeDataStrategy(DataStrategyType.COPY_PER_TASK);
        CycleControllerModule controller = new CycleControllerModule(List.of(strategy));
        FakeTerminationCondition condition = new FakeTerminationCondition();
        condition.terminateAtIndex = 2;
        ExecutionProfile profile = newProfile(DataStrategyType.COPY_PER_TASK, 10, 0, 0, false, true, condition);
        ExecutionCancellationToken taskToken = new ExecutionCancellationToken("task-1", null);
        FakeExecutionContext context = newContext(profile, taskToken, new FakeDataConfiguration(), new FakeMetrics());
        TaskRun taskRun = newTaskRun("tr-1", newWorkloadRun("wl-run-1"));
        FakeCycleProcessor processor = new FakeCycleProcessor();

        ProcessingResult<CycleRunOutcome> result = controller.runCycles(taskRun, processor, context);

        assertTrue(result.getSuccess());
        assertEquals(CycleRunOutcome.TERMINATED, result.getData());
        assertEquals(2, processor.calls.get());
        assertEquals(3, condition.calls.get());
        assertEquals(1, strategy.releases.get());
    }

    // EARLY TERMINATION — requestEarlyTermination on the cycle object ends
    // the loop AFTER the current cycle completes
    @Test
    public void testEarlyTerminationViaCycleObject() {
        FakeDataStrategy strategy = new FakeDataStrategy(DataStrategyType.COPY_PER_TASK);
        CycleControllerModule controller = new CycleControllerModule(List.of(strategy));
        ExecutionProfile profile = newProfile(DataStrategyType.COPY_PER_TASK, 5, 0, 0, false, true, null);
        ExecutionCancellationToken taskToken = new ExecutionCancellationToken("task-1", null);
        FakeExecutionContext context = newContext(profile, taskToken, new FakeDataConfiguration(), new FakeMetrics());
        TaskRun taskRun = newTaskRun("tr-1", newWorkloadRun("wl-run-1"));
        FakeCycleProcessor processor = new FakeCycleProcessor();
        processor.requestTerminationAtCycleIndex = 0;

        ProcessingResult<CycleRunOutcome> result = controller.runCycles(taskRun, processor, context);

        assertTrue(result.getSuccess());
        assertEquals(CycleRunOutcome.TERMINATED, result.getData());
        assertEquals(1, processor.calls.get());
        assertEquals(1, strategy.releases.get());
    }

    // PRE-CANCELLED TOKEN — cancellation observed at the first checkpoint
    // before any cycle runs; prepared data is still released
    @Test
    public void testPreCancelledTokenCancelsBeforeFirstCycle() {
        FakeDataStrategy strategy = new FakeDataStrategy(DataStrategyType.COPY_PER_TASK);
        CycleControllerModule controller = new CycleControllerModule(List.of(strategy));
        ExecutionProfile profile = newProfile(DataStrategyType.COPY_PER_TASK, 5, 0, 0, false, true, null);
        ExecutionCancellationToken taskToken = new ExecutionCancellationToken("task-1", null);
        taskToken.requestCancellation("pre-cancelled", false);
        FakeExecutionContext context = newContext(profile, taskToken, new FakeDataConfiguration(), new FakeMetrics());
        TaskRun taskRun = newTaskRun("tr-1", newWorkloadRun("wl-run-1"));
        FakeCycleProcessor processor = new FakeCycleProcessor();

        ProcessingResult<CycleRunOutcome> result = controller.runCycles(taskRun, processor, context);

        assertTrue(result.getSuccess());
        assertEquals(CycleRunOutcome.CANCELLED, result.getData());
        assertEquals(0, processor.calls.get());
        assertEquals(1, strategy.taskPrepares.get());
        assertEquals(1, strategy.releases.get());
    }

    // DATA PREPARE FAILURE — contract violation before the loop: success=false
    @Test
    public void testDataPrepareFailureReturnsError() {
        FakeDataStrategy strategy = new FakeDataStrategy(DataStrategyType.COPY_PER_TASK);
        strategy.failTaskPrepare = true;
        CycleControllerModule controller = new CycleControllerModule(List.of(strategy));
        ExecutionProfile profile = newProfile(DataStrategyType.COPY_PER_TASK, 3, 0, 0, false, true, null);
        ExecutionCancellationToken taskToken = new ExecutionCancellationToken("task-1", null);
        FakeExecutionContext context = newContext(profile, taskToken, new FakeDataConfiguration(), new FakeMetrics());
        TaskRun taskRun = newTaskRun("tr-1", newWorkloadRun("wl-run-1"));

        ProcessingResult<CycleRunOutcome> result = controller.runCycles(taskRun, new FakeCycleProcessor(), context);

        assertFalse(result.getSuccess());
        assertEquals(0, strategy.releases.get());
    }

    // ARG VALIDATION + MISSING STRATEGY — contract violations return
    // success=false before any loop state exists
    @Test
    public void testValidationFailures() {
        CycleControllerModule controller = new CycleControllerModule(List.of(new FakeDataStrategy(DataStrategyType.COPY_PER_TASK)));
        ExecutionProfile profile = newProfile(DataStrategyType.COPY_PER_TASK, 1, 0, 0, false, true, null);
        ExecutionCancellationToken taskToken = new ExecutionCancellationToken("task-1", null);
        FakeExecutionContext context = newContext(profile, taskToken, new FakeDataConfiguration(), new FakeMetrics());
        TaskRun taskRun = newTaskRun("tr-1", newWorkloadRun("wl-run-1"));

        assertFalse(controller.runCycles(null, new FakeCycleProcessor(), context).getSuccess());
        assertFalse(controller.runCycles(taskRun, null, context).getSuccess());
        assertFalse(controller.runCycles(taskRun, new FakeCycleProcessor(), null).getSuccess());

        // resolved strategy type with no registered module
        ExecutionProfile orphanProfile = newProfile(DataStrategyType.SHARED_MUTABLE, 1, 0, 0, false, true, null);
        FakeExecutionContext orphanContext = newContext(orphanProfile, taskToken, new FakeDataConfiguration(), new FakeMetrics());

        assertFalse(controller.runCycles(taskRun, new FakeCycleProcessor(), orphanContext).getSuccess());

        // no data configuration resolved at all
        FakeExecutionContext noDataContext = new FakeExecutionContext("wl-1", profile, taskToken, new FakeWorkloadConfiguration(null), new FakeMetrics());

        assertFalse(controller.runCycles(taskRun, new FakeCycleProcessor(), noDataContext).getSuccess());

        assertFalse(controller.releaseWorkloadData(null).getSuccess());
    }
}
