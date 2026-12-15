package io.github.dp3510.core.modules.perf;
// java
import java.util.Collections;
import java.util.Map;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.modules.perf.models.WorkloadMetricSnapshot;
import io.github.dp3510.core.modules.perf.models.WorkloadPerformanceProfile;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class WorkloadMetricSeriesTest {

    private static final long SECOND_NANOS = 1_000_000_000L;
    private static final long MINUTE_NANOS = 60_000_000_000L;

    // TESTS
    @Test
    public void testLifecycleOpenAndTerminalOutcomePairDuration() {
        WorkloadMetricSeries series = new WorkloadMetricSeries("workload-a/task-1");

        assertTrue(series.recordLifecycle("started", null).getSuccess());
        assertTrue(series.recordLifecycle("processing", "completed").getSuccess());

        WorkloadMetricSnapshot snapshot = series.captureSnapshot();

        assertNotNull(snapshot);
        assertEquals("workload-a", snapshot.getWorkloadId());
        assertEquals("task-1", snapshot.getTaskId());
        // counters are keyed by BOTH phase and outcome per the contract
        assertEquals(Long.valueOf(1L), snapshot.getPhaseCounts().get("started"));
        assertEquals(Long.valueOf(1L), snapshot.getPhaseCounts().get("processing"));
        assertEquals(Long.valueOf(1L), snapshot.getOutcomeCounts().get("completed"));
        // open then terminal → in-flight returns to zero, one duration paired
        assertEquals(0L, snapshot.getInFlightTasks());
        assertEquals(1L, snapshot.getTaskDurationCount());
        assertTrue(snapshot.getLastTaskDurationNanos() >= 0L);
        assertTrue(snapshot.getTaskDurationEwmaNanos() >= 0.0);
        assertFalse(snapshot.isClosed());
    }

    @Test
    public void testMultipleOpenTasksDecrementInFlightPerTerminalOutcome() {
        WorkloadMetricSeries series = new WorkloadMetricSeries("workload-b");

        series.recordLifecycle("started", null);
        series.recordLifecycle("started", null);
        series.recordLifecycle("started", null);

        WorkloadMetricSnapshot midSnapshot = series.captureSnapshot();
        assertEquals(3L, midSnapshot.getInFlightTasks());

        series.recordLifecycle("finished", "failed");
        series.recordLifecycle("finished", "cancelled");

        WorkloadMetricSnapshot snapshot = series.captureSnapshot();
        assertEquals(1L, snapshot.getInFlightTasks());
        assertEquals(Long.valueOf(1L), snapshot.getOutcomeCounts().get("failed"));
        assertEquals(Long.valueOf(1L), snapshot.getOutcomeCounts().get("cancelled"));
        assertEquals(2L, snapshot.getTaskDurationCount());
    }

    @Test
    public void testTerminalOutcomeWithoutOpenStartStillCountsButSkipsDuration() {
        WorkloadMetricSeries series = new WorkloadMetricSeries("workload-c");

        // terminal event with no prior open marker — outcome counted,
        // in-flight floored at zero, no duration paired
        series.recordLifecycle("done", "completed");

        WorkloadMetricSnapshot snapshot = series.captureSnapshot();
        assertEquals(0L, snapshot.getInFlightTasks());
        assertEquals(0L, snapshot.getTaskDurationCount());
        assertEquals(-1L, snapshot.getLastTaskDurationNanos());
    }

    @Test
    public void testElementsAccumulateWithNegativeCorrectionDelta() {
        WorkloadMetricSeries series = new WorkloadMetricSeries("workload-d");

        series.recordElements(1000L);
        series.recordElements(500L);
        series.recordElements(-200L);

        WorkloadMetricSnapshot snapshot = series.captureSnapshot();
        assertEquals(1300L, snapshot.getElementsProcessed());
        assertEquals(-200L, snapshot.getLastElementsDelta());
    }

    @Test
    public void testWorkerAllocationGaugesAndUtilization() {
        WorkloadMetricSeries series = new WorkloadMetricSeries("workload-e");

        series.recordWorkerAllocation(8, 3);
        series.recordWorkerAllocation(8, 6);

        WorkloadMetricSnapshot snapshot = series.captureSnapshot();
        assertEquals(8L, snapshot.getAllocatedWorkers());
        assertEquals(6L, snapshot.getActiveWorkers());
        assertEquals(6L, snapshot.getPeakActiveWorkers());
        assertEquals(0.75, snapshot.getWorkerUtilization(), 0.0001);

        // no allocation recorded → utilization reports -1 (unavailable)
        WorkloadMetricSeries emptySeries = new WorkloadMetricSeries("workload-f");
        assertEquals(-1.0, emptySeries.captureSnapshot().getWorkerUtilization());
    }

    @Test
    public void testRollWindowDerivesRatesFromCumulativeDeltas() {
        WorkloadMetricSeries series = new WorkloadMetricSeries("workload-g");

        // first roll establishes the baseline — rates stay unavailable
        assertTrue(series.rollWindow(SECOND_NANOS).getSuccess());
        WorkloadMetricSnapshot baseline = series.captureSnapshot();
        assertEquals(-1.0, baseline.getLastWindowElementsPerSecond());
        assertEquals(-1.0, baseline.getLastWindowTasksPerMinute());

        series.recordElements(600L);
        series.recordLifecycle("started", null);
        series.recordLifecycle("finished", "completed");

        // second roll one second later → 600 elements/sec, 60 tasks/min
        assertTrue(series.rollWindow(SECOND_NANOS * 2L).getSuccess());

        WorkloadMetricSnapshot snapshot = series.captureSnapshot();
        assertEquals(600.0, snapshot.getLastWindowElementsPerSecond(), 0.0001);
        assertEquals(60.0, snapshot.getLastWindowTasksPerMinute(), 0.0001);
        assertEquals(SECOND_NANOS, snapshot.getLastWindowDurationNanos());
    }

    @Test
    public void testRollWindowWithZeroElapsedKeepsPreviousRates() {
        WorkloadMetricSeries series = new WorkloadMetricSeries("workload-h");

        series.rollWindow(SECOND_NANOS);
        series.recordElements(100L);
        series.rollWindow(SECOND_NANOS * 2L);

        double firstRate = series.captureSnapshot().getLastWindowElementsPerSecond();
        assertEquals(100.0, firstRate, 0.0001);

        // same-nanos roll → no new window, rates unchanged
        series.recordElements(50L);
        series.rollWindow(SECOND_NANOS * 2L);

        WorkloadMetricSnapshot snapshot = series.captureSnapshot();
        assertEquals(firstRate, snapshot.getLastWindowElementsPerSecond(), 0.0001);
        // baseline moved forward so the next real window counts only the
        // post-roll delta
        series.rollWindow(SECOND_NANOS * 3L);
        assertEquals(50.0, series.captureSnapshot().getLastWindowElementsPerSecond(), 0.0001);
    }

    @Test
    public void testProfileSuppliesLabelsAndExpectedElementsBaseline() {
        Map<String, String> labels = Collections.singletonMap("env", "prod");
        WorkloadPerformanceProfile profile = new WorkloadPerformanceProfile(
            "workload-i", "task-9", "Display", 0, 0, 0, 0L, 2048L, labels
        );

        WorkloadMetricSeries series = new WorkloadMetricSeries("workload-i/task-9", profile);

        WorkloadMetricSnapshot snapshot = series.captureSnapshot();
        assertEquals("prod", snapshot.getMetricLabels().get("env"));
        assertEquals(2048L, snapshot.getExpectedElementsPerCycle());

        // re-registration replaces labels/baseline
        WorkloadPerformanceProfile updated = WorkloadPerformanceProfile.defaults("workload-i", "task-9");
        assertTrue(series.updateProfile(updated).getSuccess());

        WorkloadMetricSnapshot updatedSnapshot = series.captureSnapshot();
        assertTrue(updatedSnapshot.getMetricLabels().isEmpty());
        assertEquals(0L, updatedSnapshot.getExpectedElementsPerCycle());
    }

    @Test
    public void testCloseMarksSeriesClosedAndSnapshotIsImmutable() {
        WorkloadMetricSeries series = new WorkloadMetricSeries("workload-j");
        series.recordElements(10L);

        assertTrue(series.close().getSuccess());

        WorkloadMetricSnapshot snapshot = series.captureSnapshot();
        assertTrue(snapshot.isClosed());
        assertTrue(series.isClosed());

        // snapshot maps are unmodifiable defensive copies
        assertThrows(UnsupportedOperationException.class,
            () -> snapshot.getPhaseCounts().put("x", Long.valueOf(1L)));
        assertThrows(UnsupportedOperationException.class,
            () -> snapshot.getMetricLabels().put("x", "y"));
    }

    @Test
    public void testGcCorrelationAccumulatesPauseHints() {
        WorkloadMetricSeries series = new WorkloadMetricSeries("workload-k");

        assertTrue(series.recordGcCorrelation(1_700_000_000_000L, 3L).getSuccess());
        assertTrue(series.recordGcCorrelation(1_700_000_001_000L, 2L).getSuccess());

        WorkloadMetricSnapshot snapshot = series.captureSnapshot();
        assertEquals(1_700_000_001_000L, snapshot.getLastGcCorrelationEpochMillis());
        assertEquals(5L, snapshot.getGcCorrelatedPauseCount());
    }

    @Test
    public void testNamedCountersTimersGaugesAndBytesWindowRate() {
        // PERF-10 facade surface — the §2.2 items outside the frozen
        // LxPerfMetricsInt contract
        WorkloadMetricSeries series = new WorkloadMetricSeries("workload-named");

        assertTrue(series.recordNamedCounter(WorkloadMetricSeries.METRIC_BYTES_PROCESSED, 2_000_000L).getSuccess());
        assertTrue(series.recordNamedCounter("cleanup.actions", 3L).getSuccess());
        assertTrue(series.recordNamedTimer("cycle.duration.nanos", 5_000_000L).getSuccess());
        assertTrue(series.recordNamedTimer("cycle.duration.nanos", 15_000_000L).getSuccess());
        assertTrue(series.recordNamedGauge("batch.size", 256L).getSuccess());

        // invalid metric names are rejected
        assertFalse(series.recordNamedCounter("  ", 1L).getSuccess());
        assertFalse(series.recordNamedTimer(null, 1L).getSuccess());
        assertFalse(series.recordNamedGauge("", 1L).getSuccess());

        // baseline roll, then one more MiB inside a one-second window
        series.rollWindow(SECOND_NANOS);
        series.recordNamedCounter(WorkloadMetricSeries.METRIC_BYTES_PROCESSED, 1_048_576L);
        series.rollWindow(SECOND_NANOS * 2L);

        WorkloadMetricSnapshot snapshot = series.captureSnapshot();

        assertEquals(3_048_576L, snapshot.getNamedCounters().get(WorkloadMetricSeries.METRIC_BYTES_PROCESSED).longValue());
        assertEquals(3L, snapshot.getNamedCounters().get("cleanup.actions").longValue());
        assertEquals(256L, snapshot.getNamedGauges().get("batch.size").longValue());

        assertEquals(2L, snapshot.getNamedTimers().get("cycle.duration.nanos").getCount());
        assertEquals(20_000_000L, snapshot.getNamedTimers().get("cycle.duration.nanos").getTotalNanos());
        assertEquals(15_000_000L, snapshot.getNamedTimers().get("cycle.duration.nanos").getLastNanos());
        // EWMA seeds on the first sample then blends 0.75/0.25:
        // 0.75 * 5ms + 0.25 * 15ms = 7.5ms
        assertEquals(7_500_000.0, snapshot.getNamedTimers().get("cycle.duration.nanos").getEwmaNanos(), 0.001);

        // windowed bytes/sec → MB/s derived rate
        assertEquals(1_048_576.0, snapshot.getLastWindowBytesPerSecond(), 0.0001);
        assertEquals(1.048576, snapshot.getLastWindowMegabytesPerSecond(), 0.000001);
    }

    @Test
    public void testNullAndEmptyLabelsNormalizeToUnspecified() {
        WorkloadMetricSeries series = new WorkloadMetricSeries("workload-l");

        series.recordLifecycle(null, "  ");
        series.recordLifecycle("  ", null);

        WorkloadMetricSnapshot snapshot = series.captureSnapshot();
        // empty outcome counts as non-terminal → two open tasks
        assertEquals(2L, snapshot.getInFlightTasks());
        assertEquals(Long.valueOf(2L), snapshot.getPhaseCounts().get("unspecified"));
    }
}
