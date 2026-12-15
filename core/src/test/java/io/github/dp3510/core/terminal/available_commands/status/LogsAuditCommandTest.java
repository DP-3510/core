package io.github.dp3510.core.terminal.available_commands.status;
// java
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.debugging.audit.LogAuditStatistics;
import io.github.dp3510.core.tools.debugging.audit.LogEntry;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

public class LogsAuditCommandTest {

    private static final long BASE_MILLIS = LocalDateTime.of(2026, 1, 15, 10, 0, 0)
        .atZone(ZoneId.systemDefault())
        .toInstant()
        .toEpochMilli();

    @Test
    public void testBuildLevelsRowsCoversAllStatusesWithShare() {
        LogAuditStatistics statistics = new LogAuditStatistics();
        accumulate(statistics, LogStatus.INFO, BASE_MILLIS, "Info one.");
        accumulate(statistics, LogStatus.INFO, BASE_MILLIS + 1000, "Info two.");
        accumulate(statistics, LogStatus.ERROR, BASE_MILLIS + 2000, "Failure.");

        ArrayList<ArrayList<String>> rows = LogsAuditCommand.buildLevelsRows(statistics);

        assertEquals(LogStatus.values().length, rows.size());
        assertEquals("INFO", rows.get(0).get(0));
        assertEquals("2", rows.get(0).get(1));
        assertEquals("66.7%", rows.get(0).get(2));
        assertEquals("ERROR", rows.get(4).get(0));
        assertEquals("1", rows.get(4).get(1));
        assertEquals("33.3%", rows.get(4).get(2));
        assertEquals("0", rows.get(1).get(1));
        assertEquals("0.0%", rows.get(1).get(2));
    }

    @Test
    public void testBuildErrorIntervalRowsFormatsDurations() {
        LogAuditStatistics statistics = new LogAuditStatistics();
        accumulate(statistics, LogStatus.INFO, BASE_MILLIS, "Quiet.");
        accumulate(statistics, LogStatus.ERROR, BASE_MILLIS + 2000, "First.");
        accumulate(statistics, LogStatus.ERROR, BASE_MILLIS + 5000, "Second.");
        accumulate(statistics, LogStatus.INFO, BASE_MILLIS + 20000, "Recovered.");

        ArrayList<ArrayList<String>> rows = LogsAuditCommand.buildErrorIntervalRows(statistics);

        assertEquals(1, rows.size());
        ArrayList<String> row = rows.get(0);
        assertEquals("2", row.get(0));
        assertEquals("1", row.get(1));
        assertEquals("00:00:03", row.get(2));
        assertEquals("00:00:03", row.get(3));
        assertEquals("00:00:03", row.get(4));
        // the longest error-free window runs from the first record to the
        // first error (2s); the trailing quiet tail after the last error is 0
        assertEquals("00:00:02", row.get(5));
        assertEquals("2", row.get(6));
    }

    @Test
    public void testBuildErrorIntervalRowsWithoutErrorsShowsDashGaps() {
        LogAuditStatistics statistics = new LogAuditStatistics();
        accumulate(statistics, LogStatus.INFO, BASE_MILLIS, "Only info.");

        ArrayList<ArrayList<String>> rows = LogsAuditCommand.buildErrorIntervalRows(statistics);
        ArrayList<String> row = rows.get(0);

        assertEquals("0", row.get(0));
        assertEquals("0", row.get(1));
        assertEquals("-", row.get(2));
        assertEquals("-", row.get(3));
        assertEquals("-", row.get(4));
        assertEquals("00:00:00", row.get(5));
        assertEquals("0", row.get(6));
    }

    @Test
    public void testBuildTimelineRowsScalesBarsToFortyChars() {
        LogAuditStatistics statistics = new LogAuditStatistics();
        accumulate(statistics, LogStatus.INFO, BASE_MILLIS, "Peak hour.");
        accumulate(statistics, LogStatus.INFO, BASE_MILLIS + 1000, "Peak hour two.");
        accumulate(statistics, LogStatus.INFO, BASE_MILLIS + 2 * 3600 * 1000, "Later hour.");

        ArrayList<ArrayList<String>> rows = LogsAuditCommand.buildTimelineRows(statistics);

        assertEquals(24, rows.size());
        // BASE_MILLIS is 10:00 local; two records land in hour 10, one in hour 12
        ArrayList<String> peakRow = rows.get(10);
        assertEquals("10:00", peakRow.get(0));
        assertEquals("2", peakRow.get(1));
        assertEquals(40, peakRow.get(2).length());

        ArrayList<String> laterRow = rows.get(12);
        assertEquals("1", laterRow.get(1));
        assertTrue(laterRow.get(2).length() < 40);
        assertTrue(laterRow.get(2).length() >= 1);

        ArrayList<String> emptyRow = rows.get(0);
        assertEquals("0", emptyRow.get(1));
        assertEquals("", emptyRow.get(2));
    }

    @Test
    public void testBuildTimelineBarEdgeCases() {
        assertEquals("", LogsAuditCommand.buildTimelineBar(0, 10));
        assertEquals("", LogsAuditCommand.buildTimelineBar(5, 0));
        assertEquals(40, LogsAuditCommand.buildTimelineBar(10, 10).length());
        assertEquals(20, LogsAuditCommand.buildTimelineBar(5, 10).length());
        assertEquals(1, LogsAuditCommand.buildTimelineBar(1, 1000).length());
    }

    @Test
    public void testBuildTopMessageRowsTruncatesToSixtyChars() {
        LogAuditStatistics statistics = new LogAuditStatistics();
        StringBuilder longMessage = new StringBuilder();
        for (int i = 0; i < 80; i++)
            longMessage.append('x');

        accumulate(statistics, LogStatus.INFO, BASE_MILLIS, longMessage.toString());
        accumulate(statistics, LogStatus.INFO, BASE_MILLIS + 1, longMessage.toString());
        accumulate(statistics, LogStatus.INFO, BASE_MILLIS + 2, "Short message.");

        ArrayList<ArrayList<String>> rows = LogsAuditCommand.buildTopMessageRows(statistics);

        assertEquals(2, rows.size());
        // the repeated long message ranks first by count
        assertEquals("2", rows.get(0).get(0));
        assertEquals(60, rows.get(0).get(1).length());
        assertEquals("1", rows.get(1).get(0));
        assertEquals("Short message.", rows.get(1).get(1));
    }

    @Test
    public void testFormatDurationMillis() {
        assertEquals("-", LogsAuditCommand.formatDurationMillis(-1));
        assertEquals("00:00:00", LogsAuditCommand.formatDurationMillis(0));
        assertEquals("00:00:05", LogsAuditCommand.formatDurationMillis(5000));
        assertEquals("00:01:30", LogsAuditCommand.formatDurationMillis(90000));
        assertEquals("01:00:00", LogsAuditCommand.formatDurationMillis(3600000));
        assertEquals("25:00:00", LogsAuditCommand.formatDurationMillis(90000000));
    }

    @Test
    public void testFormatFileSize() {
        assertEquals("-", LogsAuditCommand.formatFileSize(-1));
        assertEquals("512 B", LogsAuditCommand.formatFileSize(512));
        assertEquals("1.0 KB", LogsAuditCommand.formatFileSize(1024));
        assertEquals("1.5 MB", LogsAuditCommand.formatFileSize(1572864));
        assertEquals("2.0 GB", LogsAuditCommand.formatFileSize(2147483648L));
    }

    private void accumulate(
        LogAuditStatistics statistics,
        LogStatus level,
        long timestampMillis,
        String message
    ) {
        LocalDateTime localDateTime = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(timestampMillis), ZoneId.systemDefault());
        String date = String.format("%04d-%02d-%02d", localDateTime.getYear(), localDateTime.getMonthValue(), localDateTime.getDayOfMonth());
        String time = String.format("%02d:%02d:%02d.%03d", localDateTime.getHour(), localDateTime.getMinute(), localDateTime.getSecond(), localDateTime.getNano() / 1000000);

        LogEntry entry = new LogEntry(date, time, timestampMillis, level, message);
        statistics.accumulate(entry);
    }
}
