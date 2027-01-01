package io.github.dp3510.core.tools.debugging.audit;
// java
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
// mvn
// core
// sdk
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

public class LogLineParserModuleTest {

    private final LogLineParserModule parser = new LogLineParserModule();

    @Test
    public void testValidHeaderLineParsesIntoEntry() {
        ProcessingResult<LogEntry> result = this.parser.processing("[2026-01-15] [10:20:30.123]\t[INFO]     \tSome message.");

        assertTrue(result.getSuccess());
        LogEntry entry = result.getData();
        assertNotNull(entry);
        assertEquals("2026-01-15", entry.getDate());
        assertEquals("10:20:30.123", entry.getTime());
        assertEquals(LogStatus.INFO, entry.getLevel());
        assertEquals("Some message.", entry.getMessage());
        assertEquals(0, entry.getContinuationCount());
        assertTrue(entry.getTimestampMillis() > 0);
    }

    @Test
    public void testSpacePaddedHeaderParsesIntoEntry() {
        // the CURRENT emitter format — LogLineLayout fixed columns
        // (32/48) instead of the retired '\t' separators; the parser
        // must read both so historical tabbed logs keep working
        ProcessingResult<LogEntry> result = this.parser.processing(
            "[2026-01-15] [10:20:30.123]     [INFO]          Some message.");

        assertTrue(result.getSuccess());
        LogEntry entry = result.getData();
        assertNotNull(entry);
        assertEquals("2026-01-15", entry.getDate());
        assertEquals("10:20:30.123", entry.getTime());
        assertEquals(LogStatus.INFO, entry.getLevel());
        assertEquals("Some message.", entry.getMessage());
    }

    @Test
    public void testTimestampMatchesPrintedWallTime() {
        ProcessingResult<LogEntry> result = this.parser.processing("[2026-01-15] [10:20:30.123]\t[ERROR]    \tFailure.");

        assertTrue(result.getSuccess());
        LogEntry entry = result.getData();

        long expected = LocalDateTime.parse("2026-01-15 10:20:30.123", DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS"))
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli();

        assertEquals(expected, entry.getTimestampMillis());
        assertEquals(LogStatus.ERROR, entry.getLevel());
    }

    @Test
    public void testContinuationLineReturnsErrorResult() {
        ProcessingResult<LogEntry> result = this.parser.processing("\tat com.example.Foo.bar(Foo.java:42)");

        assertFalse(result.getSuccess());
        assertNull(result.getData());
    }

    @Test
    public void testMalformedLineReturnsErrorResult() {
        ProcessingResult<LogEntry> result = this.parser.processing("this is not a log line at all");

        assertFalse(result.getSuccess());
    }

    @Test
    public void testEmptyLineReturnsErrorResult() {
        ProcessingResult<LogEntry> result = this.parser.processing("");

        assertFalse(result.getSuccess());
    }

    @Test
    public void testNullLineReturnsErrorResult() {
        ProcessingResult<LogEntry> result = this.parser.processing(null);

        assertFalse(result.getSuccess());
    }

    @Test
    public void testAnsiColoredLineIsStrippedBeforeParsing() {
        ProcessingResult<LogEntry> result = this.parser.processing("[32m[2026-01-15] [10:20:30.123]\t[INFO]     \tColored entry.[0m");

        assertTrue(result.getSuccess());
        LogEntry entry = result.getData();
        assertEquals("Colored entry.", entry.getMessage());
        assertEquals(LogStatus.INFO, entry.getLevel());
    }

    @Test
    public void testUnknownLogLevelReturnsErrorResult() {
        ProcessingResult<LogEntry> result = this.parser.processing("[2026-01-15] [10:20:30.123]\t[FOO]     \tUnknown level.");

        assertFalse(result.getSuccess());
        assertNull(result.getData());
    }

    @Test
    public void testAllLogStatusesParse() {
        LogStatus[] statuses = LogStatus.values();
        for (int i = 0; i < statuses.length; i++) {
            String line = "[2026-01-15] [10:20:30.123]\t[" + statuses[i].name() + "]\tMessage " + i + ".";
            ProcessingResult<LogEntry> result = this.parser.processing(line);
            assertTrue(result.getSuccess());
            assertEquals(statuses[i], result.getData().getLevel());
        }
    }
}
