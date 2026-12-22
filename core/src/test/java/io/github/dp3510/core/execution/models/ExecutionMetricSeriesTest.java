package io.github.dp3510.core.execution.models;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.execution.models.ExecutionMetricSeries;
import io.github.dp3510.core.execution.models.ExecutionMetricsSnapshot;
import org.junit.jupiter.api.Test;

public class ExecutionMetricSeriesTest {

    @Test
    public void testMetricNamesAreCappedWithOverflowBucket() {
        ExecutionMetricSeries series = new ExecutionMetricSeries("bounded-scope");

        // fill the counter namespace exactly to the cap
        for (int i = 0; i < ExecutionMetricSeries.MAX_METRIC_NAMES_PER_KIND; i++)
            series.incrementCounter("counter-" + i, 1);

        // names past the cap aggregate into the shared overflow bucket
        series.incrementCounter("overflow-a", 5);
        series.incrementCounter("overflow-b", 7);

        assertEquals(5 + 7, series.fetchCounter(ExecutionMetricSeries.OVERFLOW_METRIC_NAME));
        assertEquals(0, series.fetchCounter("overflow-a"));
        assertEquals(1, series.fetchCounter("counter-0"));

        // established names keep their identity past the cap
        series.incrementCounter("counter-0", 4);
        assertEquals(5, series.fetchCounter("counter-0"));

        ExecutionMetricsSnapshot snapshot = series.fetchSnapshot();
        assertNotNull(snapshot);
        assertTrue(snapshot.getCounters().size() <= ExecutionMetricSeries.MAX_METRIC_NAMES_PER_KIND + 1,
            "Counter map must stay within the declared bound; size was [" + snapshot.getCounters().size() + "].");
        assertEquals(12L, snapshot.getCounters().get(ExecutionMetricSeries.OVERFLOW_METRIC_NAME));
    }

    @Test
    public void testTimerAndGaugeNamespacesAreCappedIndependently() {
        ExecutionMetricSeries series = new ExecutionMetricSeries("bounded-scope-kinds");

        for (int i = 0; i < ExecutionMetricSeries.MAX_METRIC_NAMES_PER_KIND; i++) {
            series.recordDurationNanos("timer-" + i, 100);
            series.setGauge("gauge-" + i, i);
        }

        series.recordDurationNanos("timer-overflow", 50);
        series.recordDurationNanos("timer-overflow-2", 70);
        series.setGauge("gauge-overflow", 9);
        series.setGauge("gauge-overflow-2", 11);

        ExecutionMetricsSnapshot snapshot = series.fetchSnapshot();
        assertNotNull(snapshot);

        assertTrue(snapshot.getTimers().size() <= ExecutionMetricSeries.MAX_METRIC_NAMES_PER_KIND + 1);
        assertTrue(snapshot.getGauges().size() <= ExecutionMetricSeries.MAX_METRIC_NAMES_PER_KIND + 1);

        // overflow timer aggregated both samples; overflow gauge keeps the
        // last written value of the shared bucket
        ExecutionTimerSnapshot overflowTimer = snapshot.getTimers().get(ExecutionMetricSeries.OVERFLOW_METRIC_NAME);
        assertNotNull(overflowTimer);
        assertEquals(2, overflowTimer.getSampleCount());
        assertEquals(120L, overflowTimer.getTotalNanos());
        assertEquals(11L, snapshot.getGauges().get(ExecutionMetricSeries.OVERFLOW_METRIC_NAME));
    }
}
