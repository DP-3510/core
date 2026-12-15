package io.github.dp3510.core.tools.debugging.audit;
// java
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

public class LogAuditStatisticsModuleTest {

    private static final long BASE_MILLIS = LocalDateTime.of(2026, 1, 15, 10, 0, 0)
        .atZone(ZoneId.systemDefault())
        .toInstant()
        .toEpochMilli();

    private final LogAuditStatisticsModule statistics = new LogAuditStatisticsModule();

    @Test
    public void testAccumulateCountsRecordsAndLevels() {
        accumulate(LogStatus.INFO, BASE_MILLIS, "Alpha.");
        accumulate(LogStatus.INFO, BASE_MILLIS + 1000, "Beta.");
        accumulate(LogStatus.ERROR, BASE_MILLIS + 2000, "Gamma.");
        accumulate(LogStatus.WARNING, -1, "No timestamp.");

        assertEquals(4, this.statistics.getTotalRecords());
        assertEquals(2, this.statistics.getLevelCounts().get(LogStatus.INFO).intValue());
        assertEquals(1, this.statistics.getLevelCounts().get(LogStatus.ERROR).intValue());
        assertEquals(1, this.statistics.getLevelCounts().get(LogStatus.WARNING).intValue());
        assertEquals(BASE_MILLIS, this.statistics.getFirstTimestampMillis());
        assertEquals(BASE_MILLIS + 2000, this.statistics.getLastTimestampMillis());
    }

    @Test
    public void testErrorGapsBurstAndFreeWindow() {
        accumulate(LogStatus.INFO, BASE_MILLIS, "Quiet start.");
        accumulate(LogStatus.ERROR, BASE_MILLIS + 2000, "First failure.");
        accumulate(LogStatus.ERROR, BASE_MILLIS + 4000, "Second failure.");
        accumulate(LogStatus.EXCEPTION, BASE_MILLIS + 7000, "Third failure.");
        accumulate(LogStatus.INFO, BASE_MILLIS + 20000, "Recovered.");
        accumulate(LogStatus.INFO, BASE_MILLIS + 30000, "Still quiet.");

        assertEquals(3, this.statistics.getErrorEventCount());
        assertEquals(2, this.statistics.getErrorGapCount());
        assertEquals(2000, this.statistics.getMinErrorGapMillis());
        assertEquals(3000, this.statistics.getMaxErrorGapMillis());
        assertEquals(2500.0, this.statistics.getAvgErrorGapMillis(), 0.001);
        assertEquals(3, this.statistics.getLongestErrorBurst());
        assertEquals(10000, this.statistics.getLongestErrorFreeGapMillis());
    }

    @Test
    public void testNoErrorsYieldEmptyErrorStats() {
        accumulate(LogStatus.INFO, BASE_MILLIS, "Only info.");
        accumulate(LogStatus.MESSAGE, BASE_MILLIS + 5000, "Only message.");

        assertEquals(0, this.statistics.getErrorEventCount());
        assertEquals(0, this.statistics.getErrorGapCount());
        assertEquals(-1, this.statistics.getMinErrorGapMillis());
        assertEquals(-1, this.statistics.getMaxErrorGapMillis());
        assertEquals(-1.0, this.statistics.getAvgErrorGapMillis(), 0.001);
        assertEquals(0, this.statistics.getLongestErrorBurst());
        // the whole file span is one error-free window
        assertEquals(5000, this.statistics.getLongestErrorFreeGapMillis());
    }

    @Test
    public void testTopMessagesAreNormalizedAndLimited() {
        accumulate(LogStatus.INFO, BASE_MILLIS, "Started asset [BTC] with 100 units.");
        accumulate(LogStatus.INFO, BASE_MILLIS + 1, "Started asset [ETH] with 200 units.");
        accumulate(LogStatus.ERROR, BASE_MILLIS + 2, "Failed step 5.");
        accumulate(LogStatus.ERROR, BASE_MILLIS + 3, "Failed step 9.");
        accumulate(LogStatus.WARNING, BASE_MILLIS + 4, "Unique warning.");

        List<Map.Entry<String, Integer>> topMessages = this.statistics.getTopMessages();

        assertEquals(3, topMessages.size());
        // count 2 entries sort first; equal counts fall back to key order
        assertEquals("Failed step #.", topMessages.get(0).getKey());
        assertEquals(2, topMessages.get(0).getValue().intValue());
        assertEquals("Started asset [#] with # units.", topMessages.get(1).getKey());
        assertEquals(2, topMessages.get(1).getValue().intValue());
        assertEquals("Unique warning.", topMessages.get(2).getKey());
        assertEquals(1, topMessages.get(2).getValue().intValue());
    }

    @Test
    public void testHourlyHistogramCountsByHourOfDay() {
        long hourMillis = 3_600_000;
        int baseHour = LocalDateTime.ofInstant(Instant.ofEpochMilli(BASE_MILLIS), ZoneId.systemDefault()).getHour();

        accumulate(LogStatus.INFO, BASE_MILLIS, "At base hour.");
        accumulate(LogStatus.INFO, BASE_MILLIS + hourMillis, "Next hour.");
        accumulate(LogStatus.INFO, BASE_MILLIS - hourMillis, "Previous hour.");
        accumulate(LogStatus.INFO, -1, "No timestamp.");

        long[] histogram = this.statistics.getHourlyHistogram();

        assertEquals(24, histogram.length);
        assertEquals(1, histogram[baseHour]);
        assertEquals(1, histogram[(baseHour + 1) % 24]);
        assertEquals(1, histogram[(baseHour + 23) % 24]);

        long total = 0;
        for (int i = 0; i < histogram.length; i++)
            total += histogram[i];

        assertEquals(3, total);
    }

    @Test
    public void testVisitUnparsableCountsLines() {
        ProcessingResult<Boolean> result = this.statistics.visitUnparsable("some garbage");

        assertTrue(result.getSuccess());
        assertEquals(1, this.statistics.getUnparsableLines());
    }

    @Test
    public void testAccumulateRejectsNullEntry() {
        ProcessingResult<Boolean> result = this.statistics.accumulate(null);

        assertFalse(result.getSuccess());
        assertEquals(0, this.statistics.getTotalRecords());
    }

    private void accumulate(
        LogStatus level,
        long timestampMillis,
        String message
    ) {
        LogEntry entry = new LogEntry("2026-01-15", "10:00:00.000", timestampMillis, level, message);
        ProcessingResult<Boolean> result = this.statistics.accumulate(entry);
        assertTrue(result.getSuccess());
    }
}
