package io.github.dp3510.core.tools.debugging.audit;
// java
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
// mvn
// core
// sdk
// own
import io.github.dp3510.core.interfaces.logging.LxLogLineParserInt;
import io.github.dp3510.core.tools.debugging.FileLogSinkModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class LogLineParserModule implements LxLogLineParserInt {

    // VARIABLES
    // header grammar: "[date] [time]<sep>[STATUS]<sep>message" — the
    // separator is the fixed-column space padding current emitters
    // write (LogLineLayout) or the retired '\t' older files carry;
    // [\t ]+ accepts both so historical logs keep parsing
    private static final Pattern HEADER_PATTERN = Pattern.compile(
        "^\\[(\\d{4}-\\d{2}-\\d{2})\\] \\[(\\d{2}:\\d{2}:\\d{2}\\.\\d{3})\\][\\t ]+\\[([A-Z]+)\\][\\t ]+(.*)"
    );
    private static final DateTimeFormatter LOG_DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");

    // CONSTRUCTORS
    public LogLineParserModule(

    ) {

    }

    // OTHER
    public ProcessingResult<LogEntry> processing(
        String line
    ) {
        try {
            if (line == null)
                return ProcessingResult.error(LogStatus.ERROR, "Variable [line] is null.");

            // strip console colors first: file lines are already stripped by
            // FileLogSinkModule, but session captures and foreign writers may carry ANSI
            String strippedLine = FileLogSinkModule.ANSI_COLOR_PATTERN.matcher(line).replaceAll("");

            Matcher matcher = HEADER_PATTERN.matcher(strippedLine);
            if (!matcher.find())
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Line does not match the log header pattern.");

            String date = matcher.group(1);
            String time = matcher.group(2);
            String levelName = matcher.group(3);
            String message = matcher.group(4);

            LogStatus level;
            try {
                level = LogStatus.valueOf(levelName);
            }
            catch (IllegalArgumentException e) {
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Log level [" + levelName + "] is not supported.");
            }

            // the printed wall time already has DEBUGGING_MODULE_TOGGLE_TIME_HOURS subtracted by
            // ProcessingResult.logBuilder, so it is parsed as-is and the toggle
            // is NOT applied again; epoch millis are only used for ordering,
            // gaps and the hourly histogram, where a constant offset is harmless
            long timestampMillis = parseTimestampMillis(date, time);

            LogEntry entry = new LogEntry(date, time, timestampMillis, level, message);
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Log entry parsed.", entry);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while parsing log line.", e);
        }
    }

    // TOOLS
    private long parseTimestampMillis(
        String date,
        String time
    ) {
        try {
            LocalDateTime localDateTime = LocalDateTime.parse(date + " " + time, LOG_DATE_TIME_FORMATTER);
            return localDateTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        }
        catch (DateTimeParseException e) {
            return -1;
        }
    }
}
