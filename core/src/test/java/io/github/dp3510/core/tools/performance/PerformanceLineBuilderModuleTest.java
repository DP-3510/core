package io.github.dp3510.core.tools.performance;
// java
import java.lang.reflect.Field;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// core
import io.github.dp3510.core.TestSupport;
// sdk
// own
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class PerformanceLineBuilderModuleTest {

    private static final String RESET = "\u001B[0m";
    private static final String GREEN = "\u001B[32m";
    private static final String YELLOW = "\u001B[33m";
    private static final String RED = "\u001B[31m";

    private static final long ONE_MEGABYTE = 1048576L;

    // SUPPORT
    // PerformanceMetrics has a private capture()-only constructor, so tests
    // capture a live snapshot and then pin the load fields reflectively to
    // exercise the color thresholds deterministically
    private PerformanceMetrics metricsWithLoads(
        double heapUsedPercent,
        long heapUsedBytes,
        long heapMaxBytes,
        double processCpuLoad,
        double systemCpuLoad,
        double systemLoadAverage
    ) throws Exception {
        PerformanceMetrics metrics = PerformanceMetrics.capture();

        setMetricField(metrics, "HEAP_USED_PERCENT", heapUsedPercent);
        setMetricField(metrics, "HEAP_USED_BYTES", heapUsedBytes);
        setMetricField(metrics, "HEAP_MAX_BYTES", heapMaxBytes);
        setMetricField(metrics, "PROCESS_CPU_LOAD", processCpuLoad);
        setMetricField(metrics, "SYSTEM_CPU_LOAD", systemCpuLoad);
        setMetricField(metrics, "SYSTEM_LOAD_AVERAGE", systemLoadAverage);

        return metrics;
    }

    private void setMetricField(
        PerformanceMetrics metrics,
        String fieldName,
        Object fieldValue
    ) throws Exception {
        Field metricField = PerformanceMetrics.class.getDeclaredField(fieldName);
        metricField.setAccessible(true);
        metricField.set(metrics, fieldValue);
    }

    private void assertOnlyCompleteColorSequences(
        String coloredText
    ) {
        // every ANSI byte must sit inside a complete ESC [ <digits> m sequence
        String strippedText = coloredText.replaceAll("\u001B\\[[0-9;]*m", "");
        assertEquals(-1, strippedText.indexOf(27));

        // every color opening is closed by exactly one reset
        int colorSequenceCount = TestSupport.countOccurrences(coloredText, GREEN)
            + TestSupport.countOccurrences(coloredText, YELLOW)
            + TestSupport.countOccurrences(coloredText, RED);
        assertEquals(colorSequenceCount, TestSupport.countOccurrences(coloredText, RESET));
    }

    // TESTS
    @Test
    public void testBuiltLineContainsAllSegmentsAndRequestedWidth() {
        PerformanceMetrics metrics = PerformanceMetrics.capture();

        ProcessingResult<TerminalFooterLine> lineResult = new PerformanceLineBuilderModule().build(metrics, 200);

        assertTrue(lineResult.getSuccess());
        TerminalFooterLine footerLine = lineResult.getData();
        assertNotNull(footerLine);

        String plainText = footerLine.getPlainText();
        assertTrue(plainText.startsWith("perf"));
        assertTrue(plainText.contains(" [cpu "));
        assertTrue(plainText.contains(" [sys "));
        assertTrue(plainText.contains(" [load "));
        assertTrue(plainText.contains(" [heap "));
        assertTrue(plainText.contains(" [nonheap "));
        assertTrue(plainText.contains(" [alloc "));
        assertTrue(plainText.contains(" [direct "));
        assertTrue(plainText.contains(" [rss "));
        assertTrue(plainText.contains(" [gc "));
        assertTrue(plainText.contains(" [thr "));
        assertTrue(plainText.contains(" [up "));
        assertTrue(plainText.contains(" [" + metrics.VM_NAME.trim() + "]"));

        assertEquals(-1, plainText.indexOf(27));
        assertEquals(plainText.length(), footerLine.getVisibleWidth());
        assertEquals(200, footerLine.getAllocatedVisibleWidth());
        assertEquals(TestSupport.stripAnsiSequences(footerLine.getColoredText()), plainText);
    }

    @Test
    public void testNarrowWidthTruncatesWithoutSplittingAnsiSequences() throws Exception {
        PerformanceMetrics metrics = metricsWithLoads(90.0, 900L * ONE_MEGABYTE, 1000L * ONE_MEGABYTE, 0.9, 0.9, -1.0);

        ProcessingResult<TerminalFooterLine> lineResult = new PerformanceLineBuilderModule().build(metrics, 12);

        assertTrue(lineResult.getSuccess());
        TerminalFooterLine footerLine = lineResult.getData();

        assertEquals(12, footerLine.getAllocatedVisibleWidth());
        assertEquals(12, footerLine.getVisibleWidth());
        assertEquals(12, footerLine.getPlainText().length());
        assertTrue(footerLine.getPlainText().startsWith("perf"));

        // truncation never leaves a half-written escape sequence behind
        assertOnlyCompleteColorSequences(footerLine.getColoredText());
        assertEquals(footerLine.getPlainText(), TestSupport.stripAnsiSequences(footerLine.getColoredText()));
    }

    @Test
    public void testTruncationInsideColoredSegmentKeepsResetPair() throws Exception {
        // a colored segment cut mid-text must still emit COLOR + text + RESET
        PerformanceMetrics metrics = metricsWithLoads(0.0, 0L, 0L, 0.9, -1.0, -1.0);

        ProcessingResult<TerminalFooterLine> lineResult = new PerformanceLineBuilderModule().build(metrics, 15);

        assertTrue(lineResult.getSuccess());
        TerminalFooterLine footerLine = lineResult.getData();

        // "perf" (4 visible) + 11 visible chars of the truncated cpu segment
        assertEquals("perf [cpu 90.0%", footerLine.getPlainText());
        assertTrue(footerLine.getColoredText().contains(RED + " [cpu 90.0%" + RESET));
        assertOnlyCompleteColorSequences(footerLine.getColoredText());
    }

    @Test
    public void testHeapRatioBelowGreenLimitIsGreen() throws Exception {
        PerformanceMetrics metrics = metricsWithLoads(30.0, 300L * ONE_MEGABYTE, 1000L * ONE_MEGABYTE, -1.0, -1.0, -1.0);

        ProcessingResult<TerminalFooterLine> lineResult = new PerformanceLineBuilderModule().build(metrics, 200);

        assertTrue(lineResult.getSuccess());
        String coloredText = lineResult.getData().getColoredText();

        assertTrue(coloredText.contains(GREEN + " [heap 300M/1000M]" + RESET));
        assertFalse(coloredText.contains(YELLOW));
        assertFalse(coloredText.contains(RED));
    }

    @Test
    public void testHeapRatioBetweenGreenAndRedLimitIsYellow() throws Exception {
        PerformanceMetrics metrics = metricsWithLoads(60.0, 600L * ONE_MEGABYTE, 1000L * ONE_MEGABYTE, -1.0, -1.0, -1.0);

        ProcessingResult<TerminalFooterLine> lineResult = new PerformanceLineBuilderModule().build(metrics, 200);

        assertTrue(lineResult.getSuccess());
        String coloredText = lineResult.getData().getColoredText();

        assertTrue(coloredText.contains(YELLOW + " [heap 600M/1000M]" + RESET));
        assertFalse(coloredText.contains(GREEN));
        assertFalse(coloredText.contains(RED));
    }

    @Test
    public void testColorThresholdBoundariesAreExclusive() throws Exception {
        // ratio exactly 0.50 is the first yellow value, 0.80 is the first red
        PerformanceMetrics halfMetrics = metricsWithLoads(50.0, 500L * ONE_MEGABYTE, 1000L * ONE_MEGABYTE, -1.0, -1.0, -1.0);
        ProcessingResult<TerminalFooterLine> halfLineResult = new PerformanceLineBuilderModule().build(halfMetrics, 200);
        assertTrue(halfLineResult.getSuccess());
        assertTrue(halfLineResult.getData().getColoredText().contains(YELLOW + " [heap 500M/1000M]" + RESET));

        PerformanceMetrics redLimitMetrics = metricsWithLoads(80.0, 800L * ONE_MEGABYTE, 1000L * ONE_MEGABYTE, -1.0, -1.0, -1.0);
        ProcessingResult<TerminalFooterLine> redLimitLineResult = new PerformanceLineBuilderModule().build(redLimitMetrics, 200);
        assertTrue(redLimitLineResult.getSuccess());
        assertTrue(redLimitLineResult.getData().getColoredText().contains(RED + " [heap 800M/1000M]" + RESET));
    }

    @Test
    public void testUnavailableLoadsRenderUncoloredAsNotAvailable() throws Exception {
        PerformanceMetrics metrics = metricsWithLoads(0.0, 0L, 0L, -1.0, -1.0, -1.0);

        ProcessingResult<TerminalFooterLine> lineResult = new PerformanceLineBuilderModule().build(metrics, 200);

        assertTrue(lineResult.getSuccess());
        TerminalFooterLine footerLine = lineResult.getData();

        assertTrue(footerLine.getPlainText().contains(" [cpu n/a]"));
        assertTrue(footerLine.getPlainText().contains(" [sys n/a]"));
        assertTrue(footerLine.getPlainText().contains(" [load n/a]"));
        assertTrue(footerLine.getPlainText().contains(" [heap n/a]"));

        // nothing is colored, so the colored variant is identical to the plain one
        assertEquals(footerLine.getPlainText(), footerLine.getColoredText());
        assertEquals(-1, footerLine.getColoredText().indexOf(27));
    }

    @Test
    public void testProcessCpuLoadIsColoredBySameThresholds() throws Exception {
        PerformanceMetrics metrics = metricsWithLoads(0.0, 0L, 0L, 0.9, -1.0, -1.0);

        ProcessingResult<TerminalFooterLine> lineResult = new PerformanceLineBuilderModule().build(metrics, 200);

        assertTrue(lineResult.getSuccess());
        String coloredText = lineResult.getData().getColoredText();

        assertTrue(coloredText.contains(RED + " [cpu 90.0%]" + RESET));
        assertFalse(coloredText.contains(GREEN));
        assertFalse(coloredText.contains(YELLOW));
    }

    @Test
    public void testRegistryBackedSegmentsRenderFormattedValues() throws Exception {
        // PERF-09 — the registry-backed fields render human-readable
        // allocation rate and direct-buffer usage inside the one-row footer
        PerformanceMetrics metrics = metricsWithLoads(0.0, 0L, 0L, -1.0, -1.0, -1.0);

        setMetricField(metrics, "ALLOCATION_RATE_BYTES_PER_SEC", 5.5 * ONE_MEGABYTE);
        setMetricField(metrics, "DIRECT_BUFFER_USED_BYTES", 3L * ONE_MEGABYTE);

        ProcessingResult<TerminalFooterLine> lineResult = new PerformanceLineBuilderModule().build(metrics, 200);

        assertTrue(lineResult.getSuccess());
        String plainText = lineResult.getData().getPlainText();

        assertTrue(plainText.contains(" [alloc 5.5M/s]"));
        assertTrue(plainText.contains(" [direct 3M]"));
    }

    @Test
    public void testUnavailableRegistrySegmentsRenderAsNotAvailable() throws Exception {
        // a plain capture() has no allocation rate; -1 direct buffers render n/a
        PerformanceMetrics metrics = metricsWithLoads(0.0, 0L, 0L, -1.0, -1.0, -1.0);

        setMetricField(metrics, "ALLOCATION_RATE_BYTES_PER_SEC", -1.0);
        setMetricField(metrics, "DIRECT_BUFFER_USED_BYTES", -1L);

        ProcessingResult<TerminalFooterLine> lineResult = new PerformanceLineBuilderModule().build(metrics, 200);

        assertTrue(lineResult.getSuccess());
        String plainText = lineResult.getData().getPlainText();

        assertTrue(plainText.contains(" [alloc n/a]"));
        assertTrue(plainText.contains(" [direct n/a]"));
    }

    @Test
    public void testProcessRssSegmentRendersFormattedBytesAndNotAvailable() throws Exception {
        // hard-H — the process RSS reading renders through the same
        // human-readable byte formatter as the other byte segments
        PerformanceMetrics metrics = metricsWithLoads(0.0, 0L, 0L, -1.0, -1.0, -1.0);

        setMetricField(metrics, "PROCESS_RSS_BYTES", 3L * ONE_MEGABYTE);

        ProcessingResult<TerminalFooterLine> rssLineResult = new PerformanceLineBuilderModule().build(metrics, 200);

        assertTrue(rssLineResult.getSuccess());
        assertTrue(rssLineResult.getData().getPlainText().contains(" [rss 3M]"));

        // the -1 sentinel (non-HotSpot JVM / failed read) renders n/a
        setMetricField(metrics, "PROCESS_RSS_BYTES", -1L);

        ProcessingResult<TerminalFooterLine> unavailableLineResult = new PerformanceLineBuilderModule().build(metrics, 200);

        assertTrue(unavailableLineResult.getSuccess());
        assertTrue(unavailableLineResult.getData().getPlainText().contains(" [rss n/a]"));
    }

    @Test
    public void testInvalidInputArgsAreRejected() {
        assertFalse(new PerformanceLineBuilderModule().build(null, 80).getSuccess());
        assertFalse(new PerformanceLineBuilderModule().build(PerformanceMetrics.capture(), 0).getSuccess());
        assertFalse(new PerformanceLineBuilderModule().build(PerformanceMetrics.capture(), -5).getSuccess());
    }
}
