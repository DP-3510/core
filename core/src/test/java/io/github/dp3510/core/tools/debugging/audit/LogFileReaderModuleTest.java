package io.github.dp3510.core.tools.debugging.audit;
// java
import io.github.dp3510.core.interfaces.logging.LxLogAuditVisitorInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

public class LogFileReaderModuleTest {

    @TempDir
    Path tempDir;

    @Test
    public void testReaderGroupsContinuationLinesIntoPreviousRecord() throws Exception {
        Path logFile = writeLogFile(
            "garbage line before the first header",
            "[2026-01-15] [10:00:00.000]\t[INFO]     \tFirst entry.",
            "continuation one",
            "continuation two",
            "[2026-01-15] [10:00:05.000]\t[ERROR]    \tBoom 123.",
            "stack trace line",
            "[2026-01-15] [10:00:10.000]\t[WARNING]  \tWarn entry."
        );

        CollectingVisitor visitor = new CollectingVisitor();
        ProcessingResult<Integer> result = new LogFileReaderModule().processing(logFile, visitor);

        assertTrue(result.getSuccess());
        assertEquals(3, result.getData().intValue());
        assertEquals(3, visitor.entries.size());
        assertEquals(1, visitor.unparsableCount);

        assertEquals(LogStatus.INFO, visitor.entries.get(0).getLevel());
        assertEquals(2, visitor.entries.get(0).getContinuationCount());

        assertEquals(LogStatus.ERROR, visitor.entries.get(1).getLevel());
        assertEquals(1, visitor.entries.get(1).getContinuationCount());

        assertEquals(LogStatus.WARNING, visitor.entries.get(2).getLevel());
        assertEquals(0, visitor.entries.get(2).getContinuationCount());
    }

    @Test
    public void testReaderWorksWithStatisticsVisitor() throws Exception {
        Path logFile = writeLogFile(
            "[2026-01-15] [10:00:00.000]\t[INFO]     \tAlpha.",
            "[2026-01-15] [10:00:01.000]\t[ERROR]    \tBeta.",
            "noise line",
            "[2026-01-15] [10:00:03.000]\t[EXCEPTION]\tGamma."
        );

        LogAuditStatisticsModule statistics = new LogAuditStatisticsModule();
        ProcessingResult<Integer> result = new LogFileReaderModule().processing(logFile, statistics);

        assertTrue(result.getSuccess());
        assertEquals(3, result.getData().intValue());
        assertEquals(3, statistics.getTotalRecords());
        assertEquals(0, statistics.getUnparsableLines());
        assertEquals(2, statistics.getErrorEventCount());
    }

    @Test
    public void testReaderReturnsErrorForMissingFile() {
        ProcessingResult<Integer> result = new LogFileReaderModule().processing(tempDir.resolve("missing.log"), new CollectingVisitor());

        assertFalse(result.getSuccess());
    }

    @Test
    public void testReaderReturnsErrorForNullArgs() throws Exception {
        Path logFile = writeLogFile("[2026-01-15] [10:00:00.000]\t[INFO]     \tOnly.");
        LogFileReaderModule reader = new LogFileReaderModule();

        assertFalse(reader.processing(null, new CollectingVisitor()).getSuccess());
        assertFalse(reader.processing(logFile, null).getSuccess());
    }

    @Test
    public void testReaderStopsWhenVisitorFails() throws Exception {
        Path logFile = writeLogFile(
            "[2026-01-15] [10:00:00.000]\t[INFO]     \tFirst.",
            "[2026-01-15] [10:00:01.000]\t[INFO]     \tSecond."
        );

        LxLogAuditVisitorInt failingVisitor = new LxLogAuditVisitorInt() {
            @Override
            public ProcessingResult<Boolean> visit(
                LogEntry entry
            ) {
                return ProcessingResult.error(LogStatus.ERROR, "Visitor failure.");
            }
        };

        ProcessingResult<Integer> result = new LogFileReaderModule().processing(logFile, failingVisitor);

        assertFalse(result.getSuccess());
    }

    private Path writeLogFile(
        String... lines
    ) throws Exception {
        Path logFile = tempDir.resolve("audit-fixture.log");
        StringBuilder content = new StringBuilder();
        for (int i = 0; i < lines.length; i++)
            content.append(lines[i]).append("\n");

        Files.write(logFile, content.toString().getBytes(StandardCharsets.UTF_8));
        return logFile;
    }

    private static class CollectingVisitor implements LxLogAuditVisitorInt {

        private final ArrayList<LogEntry> entries = new ArrayList<>();
        private int unparsableCount = 0;

        @Override
        public ProcessingResult<Boolean> visit(
            LogEntry entry
        ) {
            this.entries.add(entry);
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Entry visited.", Boolean.TRUE);
        }

        @Override
        public ProcessingResult<Boolean> visitUnparsable(
            String line
        ) {
            this.unparsableCount++;
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Unparsable line visited.", Boolean.TRUE);
        }
    }
}
