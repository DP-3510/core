package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
// mvn
// core
// sdk
// own
import io.github.dp3510.core.configs.FileLoggingConfigurations;
import io.github.dp3510.core.interfaces.LxNonInteractiveCommandInt;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.terminal.tools.AnsiText;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.FileLoggingController;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.debugging.audit.LogAuditStatistics;
import io.github.dp3510.core.tools.debugging.audit.LogAuditTargetResolver;
import io.github.dp3510.core.tools.debugging.audit.LogAuditVisitorInt;
import io.github.dp3510.core.tools.debugging.audit.LogEntry;
import io.github.dp3510.core.tools.debugging.audit.LogFileReader;

public class LogsAuditCommand implements LxNonInteractiveCommandInt {

    // VARIABLES
    private static final int TIMELINE_BAR_MAX_LENGTH = 40;
    private static final int TIMELINE_HOUR_COUNT = 24;
    private static final int TOP_MESSAGE_MAX_LENGTH = 60;
    private static final char TIMELINE_BAR_CHAR = '#';

    // CONSTRUCTORS
    public LogsAuditCommand(

    ) {

    }

    // OTHER
    @Override
    public void processing() {
        try {
            FileLoggingController fileLoggingController = ModuleManager.getFileLoggingController();
            FileLoggingConfigurations configurations = ModuleManager.getFileLoggingConfigurations();

            if (configurations == null) {
                ProcessingResult.error(LogStatus.ERROR, "The FILE_LOGGING_CONFIGURATIONS module is not registered.");
                return;
            }

            LogAuditTargetResolver targetResolver = new LogAuditTargetResolver();

            ProcessingResult<Path> runDirectoryResult = targetResolver.resolveRunDirectory(fileLoggingController, configurations);
            if (!runDirectoryResult.getSuccess()) {
                ProcessingResult.error(LogStatus.ERROR, "Cannot proceed, failed to resolve the log run directory.");
                return;
            }

            Path runDirectory = runDirectoryResult.getData();

            ProcessingResult<List<Path>> logFilesResult = targetResolver.selectLogFiles(runDirectory, configurations);
            if (!logFilesResult.getSuccess()) {
                ProcessingResult.error(LogStatus.ERROR, "Cannot proceed, failed to select log files.");
                return;
            }

            List<Path> logFiles = logFilesResult.getData();
            if (logFiles == null || logFiles.isEmpty()) {
                Output.printSection("Log audit", "No log files to audit in run directory [" + runDirectory + "] for mode [" + configurations.FILE_LOGGING_MODE + "].");
                ProcessingResult.success(LogStatus.INFO, "Log audit skipped, no log files selected.", 0);
                return;
            }

            // every parsed entry feeds both the per-file statistics (Files table)
            // and the shared statistics (all aggregate sections)
            LogAuditStatistics totalStatistics = new LogAuditStatistics();
            LogFileReader logFileReader = new LogFileReader();
            ArrayList<ArrayList<String>> fileRows = new ArrayList<>();

            for (int i = 0; i < logFiles.size(); i++) {
                Path logFile = logFiles.get(i);

                LogAuditStatistics fileStatistics = new LogAuditStatistics();
                LogAuditVisitorInt fileVisitor = createSharedVisitor(fileStatistics, totalStatistics);
                if (fileVisitor == null) {
                    ProcessingResult.error(LogStatus.ERROR, "Cannot proceed, failed to create the audit visitor for [" + logFile.getFileName() + "].");
                    continue;
                }

                ProcessingResult<Integer> readResult = logFileReader.processing(logFile, fileVisitor);
                if (!readResult.getSuccess()) {
                    ProcessingResult.error(LogStatus.ERROR, "Cannot proceed, failed to read log file [" + logFile.getFileName() + "].");
                    continue;
                }

                ArrayList<String> fileRow = new ArrayList<>();
                fileRow.add(logFile.getFileName().toString());
                fileRow.add(formatFileSize(fetchFileSize(logFile)));
                fileRow.add(String.valueOf(fileStatistics.getTotalRecords()));
                fileRow.add(String.valueOf(fileStatistics.getUnparsableLines()));
                fileRows.add(fileRow);
            }

            printFilesSection(fileRows);
            printLevelsSection(totalStatistics);
            printErrorIntervalsSection(totalStatistics);
            printTimelineSection(totalStatistics);
            printTopMessagesSection(totalStatistics);

            ProcessingResult.success(LogStatus.MESSAGE, "Log audit finished for run directory [" + runDirectory + "] with [" + logFiles.size() + "] file(s).", totalStatistics.getTotalRecords());
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [LogsAuditCommand].", e);
        }
    }

    // TOOLS
    private LogAuditVisitorInt createSharedVisitor(
        LogAuditStatistics fileStatistics,
        LogAuditStatistics totalStatistics
    ) {
        try {
            return new LogAuditVisitorInt() {
                @Override
                public ProcessingResult<Boolean> visit(
                    LogEntry entry
                ) {
                    try {
                        ProcessingResult<Boolean> fileResult = fileStatistics.visit(entry);
                        if (!fileResult.getSuccess())
                            return fileResult;

                        return totalStatistics.visit(entry);
                    }
                    catch (Exception e) {
                        return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while visiting log entry.", e);
                    }
                }

                @Override
                public ProcessingResult<Boolean> visitUnparsable(
                    String line
                ) {
                    try {
                        ProcessingResult<Boolean> fileResult = fileStatistics.visitUnparsable(line);
                        if (!fileResult.getSuccess())
                            return fileResult;

                        return totalStatistics.visitUnparsable(line);
                    }
                    catch (Exception e) {
                        return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while visiting unparsable line.", e);
                    }
                }
            };
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while creating the shared audit visitor.", e);
            return null;
        }
    }

    private long fetchFileSize(
        Path logFile
    ) {
        try {
            return Files.size(logFile);
        }
        catch (IOException e) {
            ProcessingResult.error(LogStatus.WARNING, "Cannot read size of log file [" + logFile.getFileName() + "].");
            return -1;
        }
    }

    private void printFilesSection(
        ArrayList<ArrayList<String>> fileRows
    ) {
        try {
            ArrayList<String> headers = new ArrayList<>();
            headers.add("NAME");
            headers.add("SIZE");
            headers.add("RECORDS");
            headers.add("UNPARSABLE");

            Output.printTable("Files", headers, fileRows);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while printing the files section.", e);
        }
    }

    private void printLevelsSection(
        LogAuditStatistics statistics
    ) {
        try {
            ArrayList<String> headers = new ArrayList<>();
            headers.add("LEVEL");
            headers.add("COUNT");
            headers.add("SHARE");

            Output.printTable("Levels", headers, buildLevelsRows(statistics));
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while printing the levels section.", e);
        }
    }

    private void printErrorIntervalsSection(
        LogAuditStatistics statistics
    ) {
        try {
            ArrayList<String> headers = new ArrayList<>();
            headers.add("EVENTS");
            headers.add("GAPS");
            headers.add("MIN_GAP");
            headers.add("AVG_GAP");
            headers.add("MAX_GAP");
            headers.add("LONGEST_QUIET");
            headers.add("LONGEST_BURST");

            Output.printTable("Error intervals", headers, buildErrorIntervalRows(statistics));
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while printing the error intervals section.", e);
        }
    }

    private void printTimelineSection(
        LogAuditStatistics statistics
    ) {
        try {
            ArrayList<String> headers = new ArrayList<>();
            headers.add("HOUR");
            headers.add("COUNT");
            headers.add("BAR");

            Output.printTable("Timeline", headers, buildTimelineRows(statistics));
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while printing the timeline section.", e);
        }
    }

    private void printTopMessagesSection(
        LogAuditStatistics statistics
    ) {
        try {
            ArrayList<String> headers = new ArrayList<>();
            headers.add("COUNT");
            headers.add("MESSAGE");

            // cell redaction is disabled because MESSAGE legitimately holds
            // arbitrary log text which may contain sensitive-looking words
            Output.printTable("Top messages", headers, buildTopMessageRows(statistics), false);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while printing the top messages section.", e);
        }
    }

    // FORMATTERS (package-private for tests)
    static ArrayList<ArrayList<String>> buildLevelsRows(
        LogAuditStatistics statistics
    ) {
        ArrayList<ArrayList<String>> rows = new ArrayList<>();

        try {
            Map<LogStatus, Integer> levelCounts = statistics.getLevelCounts();
            long totalRecords = statistics.getTotalRecords();
            LogStatus[] levels = LogStatus.values();

            for (int i = 0; i < levels.length; i++) {
                LogStatus level = levels[i];
                Integer levelCount = levelCounts.get(level);
                long count = levelCount == null ? 0 : levelCount.longValue();

                ArrayList<String> row = new ArrayList<>();
                row.add(level.name());
                row.add(String.valueOf(count));
                row.add(formatSharePercent(count, totalRecords));
                rows.add(row);
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the levels rows.", e);
        }

        return rows;
    }

    static ArrayList<ArrayList<String>> buildErrorIntervalRows(
        LogAuditStatistics statistics
    ) {
        ArrayList<ArrayList<String>> rows = new ArrayList<>();

        try {
            ArrayList<String> row = new ArrayList<>();
            row.add(String.valueOf(statistics.getErrorEventCount()));
            row.add(String.valueOf(statistics.getErrorGapCount()));
            row.add(formatGap(statistics.getMinErrorGapMillis()));
            // the average gap is fractional, so it is rounded to whole
            // milliseconds before the shared HH:MM:SS duration formatting;
            // a negative average (no gaps) formats as "-"
            row.add(formatDurationMillis(Math.round(statistics.getAvgErrorGapMillis())));
            row.add(formatGap(statistics.getMaxErrorGapMillis()));
            row.add(formatDurationMillis(statistics.getLongestErrorFreeGapMillis()));
            row.add(String.valueOf(statistics.getLongestErrorBurst()));
            rows.add(row);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the error interval rows.", e);
        }

        return rows;
    }

    static ArrayList<ArrayList<String>> buildTimelineRows(
        LogAuditStatistics statistics
    ) {
        ArrayList<ArrayList<String>> rows = new ArrayList<>();

        try {
            long[] hourlyHistogram = statistics.getHourlyHistogram();
            long maxCount = fetchMaxHistogramCount(hourlyHistogram);
            int rowCount = Math.min(hourlyHistogram.length, TIMELINE_HOUR_COUNT);

            for (int hour = 0; hour < rowCount; hour++) {
                long count = hourlyHistogram[hour];

                ArrayList<String> row = new ArrayList<>();
                row.add(String.format("%02d:00", hour));
                row.add(String.valueOf(count));
                row.add(buildTimelineBar(count, maxCount));
                rows.add(row);
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the timeline rows.", e);
        }

        return rows;
    }

    static ArrayList<ArrayList<String>> buildTopMessageRows(
        LogAuditStatistics statistics
    ) {
        ArrayList<ArrayList<String>> rows = new ArrayList<>();

        try {
            List<Map.Entry<String, Integer>> topMessages = statistics.getTopMessages();
            for (int i = 0; i < topMessages.size(); i++) {
                Map.Entry<String, Integer> topMessage = topMessages.get(i);

                ArrayList<String> row = new ArrayList<>();
                row.add(String.valueOf(topMessage.getValue()));
                row.add(AnsiText.truncate(topMessage.getKey(), TOP_MESSAGE_MAX_LENGTH, '~'));
                rows.add(row);
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the top message rows.", e);
        }

        return rows;
    }

    static String buildTimelineBar(
        long count,
        long maxCount
    ) {
        try {
            if (count <= 0 || maxCount <= 0)
                return "";

            int barLength = (int) Math.round(count * (double) TIMELINE_BAR_MAX_LENGTH / maxCount);
            if (barLength < 1)
                barLength = 1;
            if (barLength > TIMELINE_BAR_MAX_LENGTH)
                barLength = TIMELINE_BAR_MAX_LENGTH;

            StringBuilder barBuilder = new StringBuilder();
            for (int i = 0; i < barLength; i++)
                barBuilder.append(TIMELINE_BAR_CHAR);

            return barBuilder.toString();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the timeline bar.", e);
            return "";
        }
    }

    static String formatDurationMillis(
        long durationMillis
    ) {
        try {
            if (durationMillis < 0)
                return "-";

            long totalSeconds = durationMillis / 1000;
            long hours = totalSeconds / 3600;
            long minutes = (totalSeconds % 3600) / 60;
            long seconds = totalSeconds % 60;

            return String.format("%02d:%02d:%02d", hours, minutes, seconds);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while formatting the duration.", e);
            return "-";
        }
    }

    static String formatFileSize(
        long sizeBytes
    ) {
        try {
            if (sizeBytes < 0)
                return "-";

            if (sizeBytes < 1024)
                return sizeBytes + " B";

            double kilobytes = sizeBytes / 1024.0;
            if (kilobytes < 1024)
                return String.format("%.1f KB", kilobytes);

            double megabytes = kilobytes / 1024.0;
            if (megabytes < 1024)
                return String.format("%.1f MB", megabytes);

            double gigabytes = megabytes / 1024.0;
            return String.format("%.1f GB", gigabytes);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while formatting the file size.", e);
            return "-";
        }
    }

    private static String formatSharePercent(
        long count,
        long totalRecords
    ) {
        try {
            if (totalRecords <= 0)
                return "0.0%";

            double share = count * 100.0 / totalRecords;
            return String.format("%.1f%%", share);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while formatting the share percent.", e);
            return "-";
        }
    }

    private static String formatGap(
        long gapMillis
    ) {
        return formatDurationMillis(gapMillis);
    }

    private static long fetchMaxHistogramCount(
        long[] hourlyHistogram
    ) {
        long maxCount = 0;

        if (hourlyHistogram == null)
            return 0;

        for (int i = 0; i < hourlyHistogram.length; i++) {
            if (hourlyHistogram[i] > maxCount)
                maxCount = hourlyHistogram[i];
        }

        return maxCount;
    }
}
