package io.github.dp3510.core.tools.debugging.audit;
// java
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
// mvn
// core
// sdk
// own
import io.github.dp3510.core.interfaces.logging.LxLogAuditVisitorInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class LogAuditStatisticsModule implements LxLogAuditVisitorInt {

    // VARIABLES
    private static final int TOP_MESSAGES_LIMIT = 10;
    private static final int HOURLY_HISTOGRAM_SIZE = 24;

    private long totalRecords;
    private final Map<LogStatus, Integer> levelCounts;
    private long firstTimestampMillis;
    private long lastTimestampMillis;
    private int unparsableLines;

    private long errorEventCount;
    private long errorGapCount;
    private long errorGapTotalMillis;
    private long minErrorGapMillis;
    private long maxErrorGapMillis;
    private long previousErrorTimestampMillis;
    private long longestErrorFreeGapMillis;
    private long errorFreeRunStartMillis;
    private int currentErrorBurstLength;
    private int longestErrorBurst;

    private final Map<String, Integer> topMessageCounts;
    private final long[] hourlyHistogram;

    // CONSTRUCTORS
    public LogAuditStatisticsModule(

    ) {
        this.totalRecords = 0;
        this.levelCounts = new EnumMap<>(LogStatus.class);
        this.firstTimestampMillis = -1;
        this.lastTimestampMillis = -1;
        this.unparsableLines = 0;

        this.errorEventCount = 0;
        this.errorGapCount = 0;
        this.errorGapTotalMillis = 0;
        this.minErrorGapMillis = -1;
        this.maxErrorGapMillis = -1;
        this.previousErrorTimestampMillis = -1;
        this.longestErrorFreeGapMillis = 0;
        this.errorFreeRunStartMillis = -1;
        this.currentErrorBurstLength = 0;
        this.longestErrorBurst = 0;

        this.topMessageCounts = new LinkedHashMap<>();
        this.hourlyHistogram = new long[HOURLY_HISTOGRAM_SIZE];
    }

    // GETTERS & SETTERS
    public long getTotalRecords() { return this.totalRecords; }

    public Map<LogStatus, Integer> getLevelCounts() {
        return new EnumMap<>(this.levelCounts);
    }

    public long getFirstTimestampMillis() { return this.firstTimestampMillis; }
    public long getLastTimestampMillis() { return this.lastTimestampMillis; }
    public int getUnparsableLines() { return this.unparsableLines; }

    public long getErrorEventCount() { return this.errorEventCount; }
    public long getErrorGapCount() { return this.errorGapCount; }
    public long getMinErrorGapMillis() { return this.minErrorGapMillis; }
    public long getMaxErrorGapMillis() { return this.maxErrorGapMillis; }

    public double getAvgErrorGapMillis() {
        if (this.errorGapCount <= 0)
            return -1;

        return (double) this.errorGapTotalMillis / this.errorGapCount;
    }

    public long getLongestErrorFreeGapMillis() {
        long result = this.longestErrorFreeGapMillis;

        // the still-open error-free run at the end of the file is a candidate too
        if (this.errorFreeRunStartMillis >= 0 && this.lastTimestampMillis > this.errorFreeRunStartMillis) {
            long trailingGap = this.lastTimestampMillis - this.errorFreeRunStartMillis;
            if (trailingGap > result)
                result = trailingGap;
        }

        return result;
    }

    public int getLongestErrorBurst() { return this.longestErrorBurst; }

    public List<Map.Entry<String, Integer>> getTopMessages() {
        ArrayList<Map.Entry<String, Integer>> entries = new ArrayList<>(this.topMessageCounts.entrySet());
        Collections.sort(entries, new Comparator<Map.Entry<String, Integer>>() {
            @Override
            public int compare(
                Map.Entry<String, Integer> first,
                Map.Entry<String, Integer> second
            ) {
                int byCount = Integer.compare(second.getValue(), first.getValue());
                if (byCount != 0)
                    return byCount;

                return first.getKey().compareTo(second.getKey());
            }
        });

        if (entries.size() > TOP_MESSAGES_LIMIT)
            return new ArrayList<>(entries.subList(0, TOP_MESSAGES_LIMIT));

        return entries;
    }

    public long[] getHourlyHistogram() {
        return this.hourlyHistogram.clone();
    }

    // OTHER
    @Override
    public ProcessingResult<Boolean> visit(
        LogEntry entry
    ) {
        return accumulate(entry);
    }

    @Override
    public ProcessingResult<Boolean> visitUnparsable(
        String line
    ) {
        try {
            this.unparsableLines++;
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Unparsable line accumulated.", Boolean.TRUE);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while accumulating unparsable line.", e);
        }
    }

    public ProcessingResult<Boolean> accumulate(
        LogEntry entry
    ) {
        try {
            if (!validateInputArgs(entry))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            this.totalRecords++;

            Integer levelCount = this.levelCounts.get(entry.getLevel());
            this.levelCounts.put(entry.getLevel(), levelCount == null ? 1 : levelCount + 1);

            long timestampMillis = entry.getTimestampMillis();
            if (timestampMillis >= 0) {
                if (this.firstTimestampMillis < 0 || timestampMillis < this.firstTimestampMillis)
                    this.firstTimestampMillis = timestampMillis;

                if (timestampMillis > this.lastTimestampMillis)
                    this.lastTimestampMillis = timestampMillis;

                this.hourlyHistogram[fetchHourOfDay(timestampMillis)]++;
            }

            accumulateTopMessage(entry.getMessage());
            accumulateErrorStats(entry);

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Log entry accumulated.", Boolean.TRUE);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while accumulating log entry.", e);
        }
    }

    // VALIDATORS
    private boolean validateInputArgs(
        LogEntry entry
    ) {
        try {
            if (entry == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [entry] is null.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating input args.", e);
            return false;
        }
    }

    // IMPL
    private void accumulateTopMessage(
        String message
    ) {
        try {
            String normalizedMessage = normalizeMessage(message);
            Integer count = this.topMessageCounts.get(normalizedMessage);
            this.topMessageCounts.put(normalizedMessage, count == null ? 1 : count + 1);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while accumulating top message.", e);
        }
    }

    private void accumulateErrorStats(
        LogEntry entry
    ) {
        try {
            boolean isErrorRecord = entry.getLevel() == LogStatus.ERROR || entry.getLevel() == LogStatus.EXCEPTION;
            long timestampMillis = entry.getTimestampMillis();

            if (isErrorRecord) {
                this.errorEventCount++;
                this.currentErrorBurstLength++;

                if (this.currentErrorBurstLength > this.longestErrorBurst)
                    this.longestErrorBurst = this.currentErrorBurstLength;

                if (timestampMillis >= 0) {
                    if (this.previousErrorTimestampMillis >= 0 && timestampMillis >= this.previousErrorTimestampMillis) {
                        long gap = timestampMillis - this.previousErrorTimestampMillis;
                        accumulateErrorGap(gap);
                    }

                    this.previousErrorTimestampMillis = timestampMillis;

                    // the error-free run that just ended at this error record
                    if (this.errorFreeRunStartMillis >= 0 && timestampMillis >= this.errorFreeRunStartMillis) {
                        long freeGap = timestampMillis - this.errorFreeRunStartMillis;
                        if (freeGap > this.longestErrorFreeGapMillis)
                            this.longestErrorFreeGapMillis = freeGap;
                    }

                    this.errorFreeRunStartMillis = -1;
                }
            }
            else {
                this.currentErrorBurstLength = 0;

                if (timestampMillis >= 0 && this.errorFreeRunStartMillis < 0)
                    this.errorFreeRunStartMillis = timestampMillis;
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while accumulating error stats.", e);
        }
    }

    private void accumulateErrorGap(
        long gapMillis
    ) {
        this.errorGapCount++;
        this.errorGapTotalMillis += gapMillis;

        if (this.minErrorGapMillis < 0 || gapMillis < this.minErrorGapMillis)
            this.minErrorGapMillis = gapMillis;

        if (gapMillis > this.maxErrorGapMillis)
            this.maxErrorGapMillis = gapMillis;
    }

    // TOOLS
    private String normalizeMessage(
        String message
    ) {
        try {
            if (message == null)
                return "-";

            String trimmedMessage = message.trim();

            // "[...]" contents collapse to # so ids, dates and counts group together;
            // remaining digit runs collapse to # as well (Java regex lookaround is fine here)
            String normalizedMessage = trimmedMessage.replaceAll("(?<=\\[)[^\\]]*(?=\\])", "#");
            normalizedMessage = normalizedMessage.replaceAll("\\d+", "#");

            return normalizedMessage;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while normalizing message.", e);
            return "-";
        }
    }

    private int fetchHourOfDay(
        long timestampMillis
    ) {
        LocalDateTime localDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(timestampMillis), ZoneId.systemDefault());
        return localDateTime.getHour();
    }
}
