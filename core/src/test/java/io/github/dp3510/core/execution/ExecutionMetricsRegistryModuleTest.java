package io.github.dp3510.core.execution;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.execution.models.ExecutionMetricsSnapshot;
import io.github.dp3510.core.execution.models.ExecutionTimerSnapshot;
import io.github.dp3510.core.execution.models.TaskRun;
import io.github.dp3510.core.execution.models.TaskRunOutcome;
import io.github.dp3510.core.execution.models.WorkloadOutcome;
import io.github.dp3510.core.execution.models.WorkloadRun;
import io.github.dp3510.core.execution.models.WorkloadRunResult;
import io.github.dp3510.core.interfaces.execution.LxExecutionMetricsInt;
import io.github.dp3510.core.interfaces.configuration.LxTaskConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxTaskInt;
import io.github.dp3510.core.interfaces.configuration.LxWorkloadConfigurationInt;
import io.github.dp3510.core.interfaces.execution.LxWorkloadInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import java.util.List;
import org.junit.jupiter.api.Test;

public class ExecutionMetricsRegistryModuleTest {

    private static LxTaskInt fakeTask(
        String taskId
    ) {
        return new LxTaskInt() {
            @Override
            public String getTaskId() { return taskId; }

            @Override
            public LxTaskConfigurationInt getConfiguration() { return null; }

            @Override
            public ProcessingResult<Boolean> validate() {
                return ProcessingResult.success(true);
            }
        };
    }

    private static LxWorkloadInt fakeWorkload(
        String workloadId
    ) {
        return new LxWorkloadInt() {
            @Override
            public String getWorkloadId() { return workloadId; }

            @Override
            public String getWorkloadName() { return workloadId; }

            @Override
            public ProcessingResult<List<LxTaskInt>> fetchTasks() {
                return ProcessingResult.success(List.of());
            }

            @Override
            public LxWorkloadConfigurationInt getConfiguration() { return null; }

            @Override
            public ProcessingResult<Boolean> validate() {
                return ProcessingResult.success(true);
            }
        };
    }

    private static WorkloadRun fakeWorkloadRun(
        String workloadRunId
    ) {
        return new WorkloadRun(workloadRunId, fakeWorkload("test-workload"));
    }

    private static TaskRun fakeTaskRun(
        String taskRunId,
        int taskIndex,
        WorkloadRun workloadRun
    ) {
        return new TaskRun(taskRunId, taskIndex, fakeTask("task-" + taskIndex), workloadRun);
    }

    private static WorkloadRunResult fakeWorkloadRunResult(
        String workloadRunId,
        WorkloadOutcome outcome,
        long durationNanos,
        long itemsProcessed
    ) {
        return new WorkloadRunResult(
            workloadRunId,
            "test-workload",
            outcome,
            durationNanos,
            2,
            1,
            1,
            0,
            itemsProcessed,
            null
        );
    }

    @Test
    public void scopedHandleRecordsCounterTimerAndGauge() {
        ExecutionMetricsRegistryModule registry = new ExecutionMetricsRegistryModule(false, 0);

        ProcessingResult<LxExecutionMetricsInt> handleResult = registry.createTaskMetricsHandle("run-1", "task-run-1");
        assertTrue(handleResult.getSuccess());
        LxExecutionMetricsInt handle = handleResult.getData();

        // disabled registry accepts writes silently — enable for assertions
        assertTrue(registry.updateMetricsConfiguration(true, 0).getSuccess());

        assertTrue(handle.incrementCounter("rows.processed", 10).getSuccess());
        assertTrue(handle.incrementCounter("rows.processed", -3).getSuccess());
        assertTrue(handle.recordDurationNanos("batch.nanos", 100).getSuccess());
        assertTrue(handle.recordDurationNanos("batch.nanos", 300).getSuccess());
        assertTrue(handle.setGauge("queue.depth", 7).getSuccess());

        ProcessingResult<ExecutionMetricsSnapshot> snapshotResult = registry.fetchMetricsSnapshot(
            ExecutionMetricsRegistryModule.taskScopeKey("run-1", "task-run-1")
        );
        assertTrue(snapshotResult.getSuccess());
        ExecutionMetricsSnapshot snapshot = snapshotResult.getData();

        assertEquals(7L, snapshot.getCounters().get("rows.processed").longValue());
        assertEquals(7L, snapshot.getGauges().get("queue.depth").longValue());

        ExecutionTimerSnapshot timer = snapshot.getTimers().get("batch.nanos");
        assertNotNull(timer);
        assertEquals(2L, timer.getSampleCount());
        assertEquals(400L, timer.getTotalNanos());
        assertEquals(100L, timer.getMinNanos());
        assertEquals(300L, timer.getMaxNanos());
        assertEquals(300L, timer.getLastNanos());
        assertEquals(200L, timer.getAverageNanos());
    }

    @Test
    public void moduleLevelHandleWritesGlobalScope() {
        ExecutionMetricsRegistryModule registry = new ExecutionMetricsRegistryModule();

        assertTrue(registry.incrementCounter("engine.writes", 5).getSuccess());
        assertTrue(registry.recordDurationNanos("engine.op.nanos", 50).getSuccess());

        ProcessingResult<ExecutionMetricsSnapshot> snapshotResult = registry.fetchMetricsSnapshot(
            ExecutionMetricsRegistryModule.GLOBAL_SCOPE_KEY
        );
        assertTrue(snapshotResult.getSuccess());
        assertEquals(5L, snapshotResult.getData().getCounters().get("engine.writes").longValue());
        assertEquals(1L, snapshotResult.getData().getTimers().get("engine.op.nanos").getSampleCount());
    }

    @Test
    public void recordTaskCompletionAggregatesTaskAndWorkloadScopes() {
        ExecutionMetricsRegistryModule registry = new ExecutionMetricsRegistryModule(false, 0);
        assertTrue(registry.updateMetricsConfiguration(true, 0).getSuccess());

        WorkloadRun workloadRun = fakeWorkloadRun("run-1");
        TaskRun completedTask = fakeTaskRun("task-run-1", 0, workloadRun);
        TaskRun failedTask = fakeTaskRun("task-run-2", 1, workloadRun);

        assertTrue(registry.recordTaskCompletion(completedTask, TaskRunOutcome.COMPLETED, 100, 10).getSuccess());
        assertTrue(registry.recordTaskCompletion(failedTask, TaskRunOutcome.FAILED, 200, 5).getSuccess());

        // task scope carries the full per-run record incl. items + throughput
        ProcessingResult<ExecutionMetricsSnapshot> taskSnapshotResult = registry.fetchMetricsSnapshot(
            ExecutionMetricsRegistryModule.taskScopeKey("run-1", "task-run-1")
        );
        assertTrue(taskSnapshotResult.getSuccess());
        ExecutionMetricsSnapshot taskSnapshot = taskSnapshotResult.getData();
        assertEquals(1L, taskSnapshot.getCounters().get("tasks.total").longValue());
        assertEquals(1L, taskSnapshot.getCounters().get("tasks.completed").longValue());
        assertEquals(10L, taskSnapshot.getItemsProcessedTotal());
        assertEquals(1L, taskSnapshot.getRunsRecorded());
        assertEquals(100_000_000.0, taskSnapshot.getThroughputItemsPerSecond(), 0.001);

        // workload scope aggregates task counters but NOT items/runs yet —
        // those land once via recordWorkloadCompletion
        ProcessingResult<ExecutionMetricsSnapshot> workloadSnapshotResult = registry.fetchMetricsSnapshot("run-1");
        assertTrue(workloadSnapshotResult.getSuccess());
        ExecutionMetricsSnapshot workloadSnapshot = workloadSnapshotResult.getData();
        assertEquals(2L, workloadSnapshot.getCounters().get("tasks.total").longValue());
        assertEquals(1L, workloadSnapshot.getCounters().get("tasks.completed").longValue());
        assertEquals(1L, workloadSnapshot.getCounters().get("tasks.failed").longValue());
        assertEquals(2L, workloadSnapshot.getTimers().get("task.duration.nanos").getSampleCount());
        assertEquals(300L, workloadSnapshot.getTimers().get("task.duration.nanos").getTotalNanos());
        assertEquals(0L, workloadSnapshot.getItemsProcessedTotal());

        assertTrue(registry.recordWorkloadCompletion(
            fakeWorkloadRunResult("run-1", WorkloadOutcome.COMPLETED, 1000, 15)
        ).getSuccess());

        ProcessingResult<ExecutionMetricsSnapshot> afterResult = registry.fetchMetricsSnapshot("run-1");
        assertTrue(afterResult.getSuccess());
        ExecutionMetricsSnapshot after = afterResult.getData();
        assertEquals(1L, after.getCounters().get("workloads.total").longValue());
        assertEquals(1L, after.getCounters().get("workloads.completed").longValue());
        assertEquals(1L, after.getTimers().get("workload.duration.nanos").getSampleCount());
        assertEquals(15L, after.getItemsProcessedTotal());
        assertEquals(1L, after.getRunsRecorded());
        assertEquals(15_000_000.0, after.getThroughputItemsPerSecond(), 0.001);
    }

    // b-04 — ABANDONED outcomes get their OWN counters (tasks.abandoned /
    // workloads.abandoned); an abandoned run must never inflate the
    // *.failed counters — terminal counters tell the truth
    @Test
    public void abandonedOutcomesIncrementDedicatedCountersNotFailed() {
        ExecutionMetricsRegistryModule registry = new ExecutionMetricsRegistryModule(false, 0);
        assertTrue(registry.updateMetricsConfiguration(true, 0).getSuccess());

        WorkloadRun workloadRun = fakeWorkloadRun("run-abandoned");
        TaskRun abandonedTask = fakeTaskRun("task-run-abandoned", 0, workloadRun);

        assertTrue(registry.recordTaskCompletion(abandonedTask, TaskRunOutcome.ABANDONED, 100, 10).getSuccess());

        ProcessingResult<ExecutionMetricsSnapshot> taskSnapshotResult = registry.fetchMetricsSnapshot(
            ExecutionMetricsRegistryModule.taskScopeKey("run-abandoned", "task-run-abandoned")
        );
        assertTrue(taskSnapshotResult.getSuccess());
        assertEquals(1L, taskSnapshotResult.getData().getCounters().get("tasks.abandoned").longValue());
        assertNull(taskSnapshotResult.getData().getCounters().get("tasks.failed"),
            "an ABANDONED task outcome must not increment tasks.failed");

        ProcessingResult<ExecutionMetricsSnapshot> workloadSnapshotResult = registry.fetchMetricsSnapshot("run-abandoned");
        assertTrue(workloadSnapshotResult.getSuccess());
        assertEquals(1L, workloadSnapshotResult.getData().getCounters().get("tasks.abandoned").longValue());

        assertTrue(registry.recordWorkloadCompletion(
            fakeWorkloadRunResult("run-abandoned", WorkloadOutcome.ABANDONED, 500, 10)
        ).getSuccess());

        ProcessingResult<ExecutionMetricsSnapshot> afterResult = registry.fetchMetricsSnapshot("run-abandoned");
        assertTrue(afterResult.getSuccess());
        assertEquals(1L, afterResult.getData().getCounters().get("workloads.abandoned").longValue());
        assertNull(afterResult.getData().getCounters().get("workloads.failed"),
            "an ABANDONED workload outcome must not increment workloads.failed");
    }

    @Test
    public void disabledRegistrySkipsRecordingAndFileLine() {
        ExecutionMetricsRegistryModule registry = new ExecutionMetricsRegistryModule(false, 0);

        WorkloadRun workloadRun = fakeWorkloadRun("run-2");
        TaskRun taskRun = fakeTaskRun("task-run-1", 0, workloadRun);

        assertTrue(registry.recordTaskCompletion(taskRun, TaskRunOutcome.COMPLETED, 100, 10).getSuccess());
        assertTrue(registry.recordWorkloadCompletion(
            fakeWorkloadRunResult("run-2", WorkloadOutcome.COMPLETED, 500, 10)
        ).getSuccess());
        assertTrue(registry.incrementCounter("any.metric", 1).getSuccess());

        // no series were created — every scope lookup reports "not found"
        assertFalse(registry.fetchMetricsSnapshot("run-2").getSuccess());
        assertFalse(registry.fetchMetricsSnapshot(
            ExecutionMetricsRegistryModule.taskScopeKey("run-2", "task-run-1")
        ).getSuccess());
        assertEquals(0L, registry.getLastMetricsFileWriteAtNanos());
    }

    @Test
    public void metricsFileLineRespectsIntervalThrottle() {
        ExecutionMetricsRegistryModule registry = new ExecutionMetricsRegistryModule(true, 60000);

        WorkloadRun workloadRun = fakeWorkloadRun("run-3");
        TaskRun taskRun = fakeTaskRun("task-run-1", 0, workloadRun);

        // first record emits immediately (lastWriteAtMs starts at 0, same
        // first-tick-writes semantics as PerformanceMonitor)
        assertTrue(registry.recordTaskCompletion(taskRun, TaskRunOutcome.COMPLETED, 100, 10).getSuccess());
        long firstWriteAt = registry.getLastMetricsFileWriteAtNanos();
        // nanoTime has an arbitrary (possibly negative) origin — the
        // sentinel contract is "non-zero once written", not "> 0"
        assertNotEquals(0L, firstWriteAt);

        // interval not yet elapsed — the write timestamp must not advance
        assertTrue(registry.recordTaskCompletion(taskRun, TaskRunOutcome.COMPLETED, 100, 10).getSuccess());
        assertEquals(firstWriteAt, registry.getLastMetricsFileWriteAtNanos());

        // interval 0 disables the file line entirely
        assertTrue(registry.updateMetricsConfiguration(true, 0).getSuccess());
        assertTrue(registry.recordWorkloadCompletion(
            fakeWorkloadRunResult("run-3", WorkloadOutcome.COMPLETED, 1000, 20)
        ).getSuccess());
        assertEquals(firstWriteAt, registry.getLastMetricsFileWriteAtNanos());

        // a tiny interval lets the next record emit again once the throttle
        // window has passed; poll with a bounded wait so a coarse
        // currentTimeMillis tick can never make this assertion flaky
        assertTrue(registry.updateMetricsConfiguration(true, 1).getSuccess());

        boolean emittedAgain = false;
        for (int attempt = 0; attempt < 200 && !emittedAgain; attempt++) {
            assertTrue(registry.recordTaskCompletion(taskRun, TaskRunOutcome.COMPLETED, 100, 10).getSuccess());

            if (registry.getLastMetricsFileWriteAtNanos() > firstWriteAt)
                emittedAgain = true;
            else {
                try {
                    Thread.sleep(5);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }

        assertTrue(emittedAgain, "throttled metrics file line did not re-emit within the bounded wait");
    }

    @Test
    public void invalidArgsAreRejected() {
        ExecutionMetricsRegistryModule registry = new ExecutionMetricsRegistryModule();

        assertFalse(registry.recordTaskCompletion(null, TaskRunOutcome.COMPLETED, 1, 1).getSuccess());
        assertFalse(registry.recordTaskCompletion(fakeTaskRun("t", 0, fakeWorkloadRun("r")), null, 1, 1).getSuccess());
        assertFalse(registry.recordWorkloadCompletion(null).getSuccess());
        assertFalse(registry.incrementCounter(null, 1).getSuccess());
        assertFalse(registry.incrementCounter("", 1).getSuccess());
        assertFalse(registry.recordDurationNanos(null, 1).getSuccess());
        assertFalse(registry.setGauge(null, 1).getSuccess());
        assertFalse(registry.createMetricsHandle(null).getSuccess());
        assertFalse(registry.createMetricsHandle("").getSuccess());
        assertFalse(registry.createTaskMetricsHandle("run", null).getSuccess());
        assertFalse(registry.fetchMetricsSnapshot("never-recorded").getSuccess());
        assertFalse(registry.updateMetricsConfiguration(true, -1).getSuccess());
    }

    @Test
    public void fetchAllMetricsSnapshotsReturnsEveryScopeSorted() {
        ExecutionMetricsRegistryModule registry = new ExecutionMetricsRegistryModule(false, 0);
        assertTrue(registry.updateMetricsConfiguration(true, 0).getSuccess());

        WorkloadRun workloadRun = fakeWorkloadRun("run-9");
        assertTrue(registry.recordTaskCompletion(fakeTaskRun("task-run-1", 0, workloadRun), TaskRunOutcome.COMPLETED, 10, 1).getSuccess());
        assertTrue(registry.recordWorkloadCompletion(
            fakeWorkloadRunResult("run-9", WorkloadOutcome.COMPLETED, 100, 1)
        ).getSuccess());

        ProcessingResult<List<ExecutionMetricsSnapshot>> allResult = registry.fetchAllMetricsSnapshots();
        assertTrue(allResult.getSuccess());
        List<ExecutionMetricsSnapshot> snapshots = allResult.getData();

        // workload scope + one task scope = 2 series
        assertEquals(2, snapshots.size());
        assertEquals("run-9", snapshots.get(0).getScopeKey());
        assertEquals("run-9/task-run-1", snapshots.get(1).getScopeKey());
    }
}
