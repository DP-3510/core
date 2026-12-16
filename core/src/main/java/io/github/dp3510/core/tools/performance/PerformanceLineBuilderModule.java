package io.github.dp3510.core.tools.performance;
// java
import java.util.ArrayList;
import java.util.Locale;
// mvn
// own
import io.github.dp3510.core.interfaces.terminal.LxMetricsLineBuilderInt;
import io.github.dp3510.core.terminal.tools.AnsiText;
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class PerformanceLineBuilderModule implements LxMetricsLineBuilderInt {

    // VARIABLES
    public static final double LOAD_GREEN_LIMIT = 0.50;
    public static final double LOAD_RED_LIMIT = 0.80;

    private static final double UNAVAILABLE_LOAD = -1.0;

    // CONSTRUCTORS
    public PerformanceLineBuilderModule() {

    }

    // VALIDATORS
    private boolean validateInputArgs(
        PerformanceMetrics metrics,
        int terminalWidth
    ) {
        try {
            if (metrics == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [metrics] is null.");
                return false;
            }

            if (terminalWidth < 1) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [terminalWidth] has an invalid value [" + terminalWidth + "].");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating performance line builder input arguments.", e);
            return false;
        }
    }

    // IMPL
    @Override
    public ProcessingResult<TerminalFooterLine> build(
        PerformanceMetrics metrics,
        int terminalWidth
    ) {
        try {
            if (!validateInputArgs(metrics, terminalWidth))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            ArrayList<LineSegment> lineSegments = buildLineSegments(metrics);

            String plainText = assemblePlainText(lineSegments);
            if (plainText.length() > terminalWidth)
                plainText = plainText.substring(0, terminalWidth);

            String coloredText = assembleColoredText(lineSegments, terminalWidth);

            int lineWidth = Math.max(plainText.length(), terminalWidth);
            plainText = AnsiText.padRight(plainText, lineWidth);
            coloredText = AnsiText.padRight(coloredText, lineWidth);

            TerminalFooterLine footerLine = new TerminalFooterLine(coloredText, plainText, plainText.length(), lineWidth);
            return ProcessingResult.success(LogStatus.INFO, "Performance metrics line was built.", footerLine);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building performance metrics line.", e);
        }
    }

    // TOOLS
    private ArrayList<LineSegment> buildLineSegments(
        PerformanceMetrics metrics
    ) {
        ArrayList<LineSegment> lineSegments = new ArrayList<>();
        lineSegments.add(new LineSegment("perf", null));

        double processCpuRatio = metrics.PROCESS_CPU_LOAD;
        lineSegments.add(new LineSegment(" [cpu " + formatCpuLoadText(processCpuRatio) + "]", resolveLoadColor(processCpuRatio)));

        double systemCpuRatio = metrics.SYSTEM_CPU_LOAD;
        lineSegments.add(new LineSegment(" [sys " + formatCpuLoadText(systemCpuRatio) + "]", resolveLoadColor(systemCpuRatio)));

        double loadAverageRatio = metrics.SYSTEM_LOAD_AVERAGE >= 0.0 && metrics.AVAILABLE_PROCESSORS > 0 ?
            metrics.SYSTEM_LOAD_AVERAGE / (double) metrics.AVAILABLE_PROCESSORS : UNAVAILABLE_LOAD;
        lineSegments.add(new LineSegment(" [load " + formatLoadAverageText(metrics.SYSTEM_LOAD_AVERAGE) + "]", resolveLoadColor(loadAverageRatio)));

        double heapRatio = metrics.HEAP_MAX_BYTES > 0 ? metrics.HEAP_USED_PERCENT / 100.0 : UNAVAILABLE_LOAD;
        String heapText = metrics.HEAP_MAX_BYTES > 0 ?
            formatBytesText(metrics.HEAP_USED_BYTES) + "/" + formatBytesText(metrics.HEAP_MAX_BYTES) : "n/a";
        lineSegments.add(new LineSegment(" [heap " + heapText + "]", resolveLoadColor(heapRatio)));

        lineSegments.add(new LineSegment(" [nonheap " + formatBytesText(metrics.NON_HEAP_USED_BYTES) + "]", null));

        // PERF-09 — allocation rate and direct-buffer usage come from the
        // perf-metrics registry sample (PerformanceMetrics.fromPerfSample);
        // a plain capture() reports them as n/a
        lineSegments.add(new LineSegment(" [alloc " + formatAllocationRateText(metrics.ALLOCATION_RATE_BYTES_PER_SEC) + "]", null));
        lineSegments.add(new LineSegment(" [direct " + formatBytesText(metrics.DIRECT_BUFFER_USED_BYTES) + "]", null));

        // process RSS (committed virtual memory) — the -1 sentinel renders
        // n/a through formatBytesText like the other unavailable readings
        lineSegments.add(new LineSegment(" [rss " + formatBytesText(metrics.PROCESS_RSS_BYTES) + "]", null));

        lineSegments.add(new LineSegment(" [gc " + metrics.GC_COLLECTION_COUNT + "/" + metrics.GC_COLLECTION_TIME_MS + "ms]", null));
        lineSegments.add(new LineSegment(" [thr " + metrics.THREAD_COUNT + "]", null));
        lineSegments.add(new LineSegment(" [up " + formatUptimeText(metrics.UPTIME_MS) + "]", null));

        if (metrics.VM_NAME != null && !metrics.VM_NAME.trim().isEmpty())
            lineSegments.add(new LineSegment(" [" + metrics.VM_NAME.trim() + "]", null));

        return lineSegments;
    }

    private String resolveLoadColor(
        double loadRatio
    ) {
        if (loadRatio < 0.0)
            return null;

        if (loadRatio < LOAD_GREEN_LIMIT)
            return AnsiText.GREEN;

        if (loadRatio < LOAD_RED_LIMIT)
            return AnsiText.YELLOW;

        return AnsiText.RED;
    }

    private String assemblePlainText(
        ArrayList<LineSegment> lineSegments
    ) {
        StringBuilder plainTextBuilder = new StringBuilder();
        for (int i = 0; i < lineSegments.size(); i++)
            plainTextBuilder.append(lineSegments.get(i).TEXT);

        return plainTextBuilder.toString();
    }

    private String assembleColoredText(
        ArrayList<LineSegment> lineSegments,
        int visibleWidthBudget
    ) {
        StringBuilder coloredTextBuilder = new StringBuilder();
        int visibleWidthUsed = 0;

        for (int i = 0; i < lineSegments.size(); i++) {
            if (visibleWidthUsed >= visibleWidthBudget)
                break;

            LineSegment lineSegment = lineSegments.get(i);
            int visibleWidthLeft = visibleWidthBudget - visibleWidthUsed;
            String segmentText = lineSegment.TEXT;

            if (segmentText.length() > visibleWidthLeft)
                segmentText = segmentText.substring(0, visibleWidthLeft);

            if (lineSegment.COLOR == null)
                coloredTextBuilder.append(segmentText);
            else
                coloredTextBuilder.append(lineSegment.COLOR).append(segmentText).append(AnsiText.RESET);

            visibleWidthUsed += segmentText.length();
        }

        return coloredTextBuilder.toString();
    }

    private String formatCpuLoadText(
        double cpuLoad
    ) {
        if (cpuLoad < 0.0)
            return "n/a";

        return String.format(Locale.ROOT, "%.1f%%", cpuLoad * 100.0);
    }

    private String formatLoadAverageText(
        double loadAverage
    ) {
        if (loadAverage < 0.0)
            return "n/a";

        return String.format(Locale.ROOT, "%.2f", loadAverage);
    }

    private String formatBytesText(
        long bytes
    ) {
        if (bytes < 0)
            return "n/a";

        if (bytes >= 1073741824L)
            return String.format(Locale.ROOT, "%.1fG", bytes / 1073741824.0);

        if (bytes >= 1048576L)
            return bytes / 1048576L + "M";

        if (bytes >= 1024L)
            return bytes / 1024L + "K";

        return bytes + "B";
    }

    private String formatAllocationRateText(
        double bytesPerSecond
    ) {
        if (bytesPerSecond < 0.0 || Double.isNaN(bytesPerSecond))
            return "n/a";

        if (bytesPerSecond >= 1073741824.0)
            return String.format(Locale.ROOT, "%.1fG/s", bytesPerSecond / 1073741824.0);

        if (bytesPerSecond >= 1048576.0)
            return String.format(Locale.ROOT, "%.1fM/s", bytesPerSecond / 1048576.0);

        if (bytesPerSecond >= 1024.0)
            return String.format(Locale.ROOT, "%.1fK/s", bytesPerSecond / 1024.0);

        return String.format(Locale.ROOT, "%.0fB/s", bytesPerSecond);
    }

    private String formatUptimeText(
        long uptimeMs
    ) {
        if (uptimeMs < 0)
            return "n/a";

        long totalSeconds = uptimeMs / 1000L;
        long hours = totalSeconds / 3600L;
        long minutes = totalSeconds % 3600L / 60L;
        long seconds = totalSeconds % 60L;

        return String.format(Locale.ROOT, "%02d:%02d:%02d", hours, minutes, seconds);
    }

    private static final class LineSegment {

        // VARIABLES
        private final String TEXT;
        private final String COLOR;

        // CONSTRUCTORS
        private LineSegment(
            String text,
            String color
        ) {
            this.TEXT = text;
            this.COLOR = color;
        }
    }
}
