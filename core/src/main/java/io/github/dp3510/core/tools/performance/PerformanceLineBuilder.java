package io.github.dp3510.core.tools.performance;
// java
import java.util.ArrayList;
import java.util.Locale;
// mvn
// own
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class PerformanceLineBuilder {

    // VARIABLES
    public static final double LOAD_GREEN_LIMIT = 0.50;
    public static final double LOAD_RED_LIMIT = 0.80;

    private static final double UNAVAILABLE_LOAD = -1.0;

    private static final String RESET = "\u001B[0m";
    private static final String GREEN = "\u001B[32m";
    private static final String YELLOW = "\u001B[33m";
    private static final String RED = "\u001B[31m";

    // CONSTRUCTORS
    public PerformanceLineBuilder() {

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
    public ProcessingResult<TerminalFooterLine> processing(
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
            plainText = padRight(plainText, lineWidth);
            coloredText = padRight(coloredText, lineWidth);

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
            return GREEN;

        if (loadRatio < LOAD_RED_LIMIT)
            return YELLOW;

        return RED;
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
                coloredTextBuilder.append(lineSegment.COLOR).append(segmentText).append(RESET);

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

    private String padRight(
        String text,
        int width
    ) {
        StringBuilder paddingBuilder = new StringBuilder(text);
        int visibleLength = fetchVisibleLength(text);

        while (visibleLength < width) {
            paddingBuilder.append(' ');
            visibleLength++;
        }

        return paddingBuilder.toString();
    }

    private int fetchVisibleLength(
        String text
    ) {
        int visibleLength = 0;
        boolean insideAnsiSequence = false;

        for (int i = 0; i < text.length(); i++) {
            char currentChar = text.charAt(i);

            if (insideAnsiSequence) {
                if (currentChar == 'm')
                    insideAnsiSequence = false;

                continue;
            }

            if (currentChar == 27) {
                insideAnsiSequence = true;
                continue;
            }

            visibleLength++;
        }

        return visibleLength;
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
