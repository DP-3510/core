package io.github.dp3510.core.modules;
// java
import java.util.Locale;
// mvn
// own
import io.github.dp3510.core.interfaces.configuration.LxConfigurableInt;

public class FileLoggingModule implements LxConfigurableInt {

    public static final String MODE_ALL_IN_ONE = "ALL_IN_ONE";
    public static final String MODE_PER_TYPE = "PER_TYPE";
    public static final String MODE_MIXED = "MIXED";

    // core-log-retention defaults: retention OFF and every bound
    // disabled — the delete-nothing mandate; callers built before the
    // retention knobs existed keep these defaults through the
    // compatibility ctor chain
    public static final boolean DEFAULT_RETENTION_ENABLED = false;
    public static final int DEFAULT_RETENTION_KEEP_RUNS = 0;
    public static final long DEFAULT_RETENTION_KEEP_DAYS = 0;
    public static final int DEFAULT_RETENTION_MAX_DELETE_PER_PASS = 1000;
    public static final int DEFAULT_RETENTION_SCAN_LIMIT = 10000;

    public final boolean FILE_LOGGING_ENABLED;
    public final String FILE_LOGGING_BASE_DIRECTORY;
    public final String FILE_LOGGING_MODE;
    public final String FILE_LOGGING_ALL_IN_ONE_FILE_NAME;
    public final String FILE_LOGGING_CORE_EVENT_FILE_NAME;
    public final boolean FILE_LOGGING_TERMINAL_CAPTURE;
    public final String FILE_LOGGING_TERMINAL_SESSION_FILE_NAME;
    public final String FILE_LOGGING_TASKS_DIRECTORY_NAME;
    public final boolean FILE_LOGGING_TASK_LOGS_ENABLED;

    public final boolean FILE_LOGGING_CORE_OUT_PUT;
    public final boolean FILE_LOGGING_CORE_EVENT_OUT_PUT;
    public final boolean FILE_LOGGING_INFO_OUT_PUT;
    public final boolean FILE_LOGGING_MESSAGE_OUT_PUT;
    public final boolean FILE_LOGGING_SECURITY_OUT_PUT;
    public final boolean FILE_LOGGING_WARNING_OUT_PUT;
    public final boolean FILE_LOGGING_ERROR_OUT_PUT;
    public final boolean FILE_LOGGING_EXCEPTION_OUT_PUT;

    public final boolean FILE_LOGGING_RETENTION_ENABLED;
    public final int FILE_LOGGING_RETENTION_KEEP_RUNS;
    public final long FILE_LOGGING_RETENTION_KEEP_DAYS;
    public final int FILE_LOGGING_RETENTION_MAX_DELETE_PER_PASS;
    public final int FILE_LOGGING_RETENTION_SCAN_LIMIT;

    public final boolean ARE_SET;

    public FileLoggingModule() {
        this.FILE_LOGGING_ENABLED = false;
        this.FILE_LOGGING_BASE_DIRECTORY = "not-set";
        this.FILE_LOGGING_MODE = MODE_ALL_IN_ONE;
        this.FILE_LOGGING_ALL_IN_ONE_FILE_NAME = "core.log";
        this.FILE_LOGGING_CORE_EVENT_FILE_NAME = "core-events.log";
        this.FILE_LOGGING_TERMINAL_CAPTURE = true;
        this.FILE_LOGGING_TERMINAL_SESSION_FILE_NAME = "terminal-session.log";
        this.FILE_LOGGING_TASKS_DIRECTORY_NAME = "tasks";
        this.FILE_LOGGING_TASK_LOGS_ENABLED = true;

        this.FILE_LOGGING_CORE_OUT_PUT = true;
        this.FILE_LOGGING_CORE_EVENT_OUT_PUT = true;
        this.FILE_LOGGING_INFO_OUT_PUT = false;
        this.FILE_LOGGING_MESSAGE_OUT_PUT = true;
        this.FILE_LOGGING_SECURITY_OUT_PUT = true;
        this.FILE_LOGGING_WARNING_OUT_PUT = true;
        this.FILE_LOGGING_ERROR_OUT_PUT = true;
        this.FILE_LOGGING_EXCEPTION_OUT_PUT = true;

        this.FILE_LOGGING_RETENTION_ENABLED = DEFAULT_RETENTION_ENABLED;
        this.FILE_LOGGING_RETENTION_KEEP_RUNS = DEFAULT_RETENTION_KEEP_RUNS;
        this.FILE_LOGGING_RETENTION_KEEP_DAYS = DEFAULT_RETENTION_KEEP_DAYS;
        this.FILE_LOGGING_RETENTION_MAX_DELETE_PER_PASS = DEFAULT_RETENTION_MAX_DELETE_PER_PASS;
        this.FILE_LOGGING_RETENTION_SCAN_LIMIT = DEFAULT_RETENTION_SCAN_LIMIT;

        this.ARE_SET = false;
    }

    // compatibility overload: callers built before the CORE status keep the
    // documented default (CORE file output enabled) without naming the new flag
    public FileLoggingModule(
        boolean FILE_LOGGING_ENABLED,
        String FILE_LOGGING_BASE_DIRECTORY,
        String FILE_LOGGING_MODE,
        String FILE_LOGGING_ALL_IN_ONE_FILE_NAME,
        boolean FILE_LOGGING_INFO_OUT_PUT,
        boolean FILE_LOGGING_MESSAGE_OUT_PUT,
        boolean FILE_LOGGING_SECURITY_OUT_PUT,
        boolean FILE_LOGGING_WARNING_OUT_PUT,
        boolean FILE_LOGGING_ERROR_OUT_PUT,
        boolean FILE_LOGGING_EXCEPTION_OUT_PUT,
        boolean FILE_LOGGING_TERMINAL_CAPTURE,
        String FILE_LOGGING_TERMINAL_SESSION_FILE_NAME,
        String FILE_LOGGING_TASKS_DIRECTORY_NAME,
        boolean FILE_LOGGING_TASK_LOGS_ENABLED
    ) {
        this(
            FILE_LOGGING_ENABLED,
            FILE_LOGGING_BASE_DIRECTORY,
            FILE_LOGGING_MODE,
            FILE_LOGGING_ALL_IN_ONE_FILE_NAME,
            true,
            FILE_LOGGING_INFO_OUT_PUT,
            FILE_LOGGING_MESSAGE_OUT_PUT,
            FILE_LOGGING_SECURITY_OUT_PUT,
            FILE_LOGGING_WARNING_OUT_PUT,
            FILE_LOGGING_ERROR_OUT_PUT,
            FILE_LOGGING_EXCEPTION_OUT_PUT,
            FILE_LOGGING_TERMINAL_CAPTURE,
            FILE_LOGGING_TERMINAL_SESSION_FILE_NAME,
            FILE_LOGGING_TASKS_DIRECTORY_NAME,
            FILE_LOGGING_TASK_LOGS_ENABLED
        );
    }

    // compatibility overload: callers built before the CORE-event file
    // channel keep the documented defaults (core-events.log, output
    // enabled) without naming the new fields
    public FileLoggingModule(
        boolean FILE_LOGGING_ENABLED,
        String FILE_LOGGING_BASE_DIRECTORY,
        String FILE_LOGGING_MODE,
        String FILE_LOGGING_ALL_IN_ONE_FILE_NAME,
        boolean FILE_LOGGING_CORE_OUT_PUT,
        boolean FILE_LOGGING_INFO_OUT_PUT,
        boolean FILE_LOGGING_MESSAGE_OUT_PUT,
        boolean FILE_LOGGING_SECURITY_OUT_PUT,
        boolean FILE_LOGGING_WARNING_OUT_PUT,
        boolean FILE_LOGGING_ERROR_OUT_PUT,
        boolean FILE_LOGGING_EXCEPTION_OUT_PUT,
        boolean FILE_LOGGING_TERMINAL_CAPTURE,
        String FILE_LOGGING_TERMINAL_SESSION_FILE_NAME,
        String FILE_LOGGING_TASKS_DIRECTORY_NAME,
        boolean FILE_LOGGING_TASK_LOGS_ENABLED
    ) {
        this(
            FILE_LOGGING_ENABLED,
            FILE_LOGGING_BASE_DIRECTORY,
            FILE_LOGGING_MODE,
            FILE_LOGGING_ALL_IN_ONE_FILE_NAME,
            "core-events.log",
            FILE_LOGGING_CORE_OUT_PUT,
            true,
            FILE_LOGGING_INFO_OUT_PUT,
            FILE_LOGGING_MESSAGE_OUT_PUT,
            FILE_LOGGING_SECURITY_OUT_PUT,
            FILE_LOGGING_WARNING_OUT_PUT,
            FILE_LOGGING_ERROR_OUT_PUT,
            FILE_LOGGING_EXCEPTION_OUT_PUT,
            FILE_LOGGING_TERMINAL_CAPTURE,
            FILE_LOGGING_TERMINAL_SESSION_FILE_NAME,
            FILE_LOGGING_TASKS_DIRECTORY_NAME,
            FILE_LOGGING_TASK_LOGS_ENABLED
        );
    }

    // compatibility overload: callers built before the retention knobs
    // existed keep the documented defaults (retention disabled,
    // disabled bounds — delete nothing) without naming the new fields
    public FileLoggingModule(
        boolean FILE_LOGGING_ENABLED,
        String FILE_LOGGING_BASE_DIRECTORY,
        String FILE_LOGGING_MODE,
        String FILE_LOGGING_ALL_IN_ONE_FILE_NAME,
        String FILE_LOGGING_CORE_EVENT_FILE_NAME,
        boolean FILE_LOGGING_CORE_OUT_PUT,
        boolean FILE_LOGGING_CORE_EVENT_OUT_PUT,
        boolean FILE_LOGGING_INFO_OUT_PUT,
        boolean FILE_LOGGING_MESSAGE_OUT_PUT,
        boolean FILE_LOGGING_SECURITY_OUT_PUT,
        boolean FILE_LOGGING_WARNING_OUT_PUT,
        boolean FILE_LOGGING_ERROR_OUT_PUT,
        boolean FILE_LOGGING_EXCEPTION_OUT_PUT,
        boolean FILE_LOGGING_TERMINAL_CAPTURE,
        String FILE_LOGGING_TERMINAL_SESSION_FILE_NAME,
        String FILE_LOGGING_TASKS_DIRECTORY_NAME,
        boolean FILE_LOGGING_TASK_LOGS_ENABLED
    ) {
        this(
            FILE_LOGGING_ENABLED,
            FILE_LOGGING_BASE_DIRECTORY,
            FILE_LOGGING_MODE,
            FILE_LOGGING_ALL_IN_ONE_FILE_NAME,
            FILE_LOGGING_CORE_EVENT_FILE_NAME,
            FILE_LOGGING_CORE_OUT_PUT,
            FILE_LOGGING_CORE_EVENT_OUT_PUT,
            FILE_LOGGING_INFO_OUT_PUT,
            FILE_LOGGING_MESSAGE_OUT_PUT,
            FILE_LOGGING_SECURITY_OUT_PUT,
            FILE_LOGGING_WARNING_OUT_PUT,
            FILE_LOGGING_ERROR_OUT_PUT,
            FILE_LOGGING_EXCEPTION_OUT_PUT,
            FILE_LOGGING_TERMINAL_CAPTURE,
            FILE_LOGGING_TERMINAL_SESSION_FILE_NAME,
            FILE_LOGGING_TASKS_DIRECTORY_NAME,
            FILE_LOGGING_TASK_LOGS_ENABLED,
            DEFAULT_RETENTION_ENABLED,
            DEFAULT_RETENTION_KEEP_RUNS,
            DEFAULT_RETENTION_KEEP_DAYS,
            DEFAULT_RETENTION_MAX_DELETE_PER_PASS,
            DEFAULT_RETENTION_SCAN_LIMIT
        );
    }

    public FileLoggingModule(
        boolean FILE_LOGGING_ENABLED,
        String FILE_LOGGING_BASE_DIRECTORY,
        String FILE_LOGGING_MODE,
        String FILE_LOGGING_ALL_IN_ONE_FILE_NAME,
        String FILE_LOGGING_CORE_EVENT_FILE_NAME,
        boolean FILE_LOGGING_CORE_OUT_PUT,
        boolean FILE_LOGGING_CORE_EVENT_OUT_PUT,
        boolean FILE_LOGGING_INFO_OUT_PUT,
        boolean FILE_LOGGING_MESSAGE_OUT_PUT,
        boolean FILE_LOGGING_SECURITY_OUT_PUT,
        boolean FILE_LOGGING_WARNING_OUT_PUT,
        boolean FILE_LOGGING_ERROR_OUT_PUT,
        boolean FILE_LOGGING_EXCEPTION_OUT_PUT,
        boolean FILE_LOGGING_TERMINAL_CAPTURE,
        String FILE_LOGGING_TERMINAL_SESSION_FILE_NAME,
        String FILE_LOGGING_TASKS_DIRECTORY_NAME,
        boolean FILE_LOGGING_TASK_LOGS_ENABLED,
        boolean FILE_LOGGING_RETENTION_ENABLED,
        int FILE_LOGGING_RETENTION_KEEP_RUNS,
        long FILE_LOGGING_RETENTION_KEEP_DAYS,
        int FILE_LOGGING_RETENTION_MAX_DELETE_PER_PASS,
        int FILE_LOGGING_RETENTION_SCAN_LIMIT
    ) {
        this.FILE_LOGGING_ENABLED = FILE_LOGGING_ENABLED;
        this.FILE_LOGGING_BASE_DIRECTORY = FILE_LOGGING_BASE_DIRECTORY;
        this.FILE_LOGGING_MODE = FILE_LOGGING_MODE;
        this.FILE_LOGGING_ALL_IN_ONE_FILE_NAME = ensureLogFileSuffix(FILE_LOGGING_ALL_IN_ONE_FILE_NAME);
        this.FILE_LOGGING_CORE_EVENT_FILE_NAME = ensureLogFileSuffix(FILE_LOGGING_CORE_EVENT_FILE_NAME);
        this.FILE_LOGGING_TERMINAL_CAPTURE = FILE_LOGGING_TERMINAL_CAPTURE;
        this.FILE_LOGGING_TERMINAL_SESSION_FILE_NAME = ensureLogFileSuffix(FILE_LOGGING_TERMINAL_SESSION_FILE_NAME);
        this.FILE_LOGGING_TASKS_DIRECTORY_NAME = FILE_LOGGING_TASKS_DIRECTORY_NAME;
        this.FILE_LOGGING_TASK_LOGS_ENABLED = FILE_LOGGING_TASK_LOGS_ENABLED;

        this.FILE_LOGGING_CORE_OUT_PUT = FILE_LOGGING_CORE_OUT_PUT;
        this.FILE_LOGGING_CORE_EVENT_OUT_PUT = FILE_LOGGING_CORE_EVENT_OUT_PUT;
        this.FILE_LOGGING_INFO_OUT_PUT = FILE_LOGGING_INFO_OUT_PUT;
        this.FILE_LOGGING_MESSAGE_OUT_PUT = FILE_LOGGING_MESSAGE_OUT_PUT;
        this.FILE_LOGGING_SECURITY_OUT_PUT = FILE_LOGGING_SECURITY_OUT_PUT;
        this.FILE_LOGGING_WARNING_OUT_PUT = FILE_LOGGING_WARNING_OUT_PUT;
        this.FILE_LOGGING_ERROR_OUT_PUT = FILE_LOGGING_ERROR_OUT_PUT;
        this.FILE_LOGGING_EXCEPTION_OUT_PUT = FILE_LOGGING_EXCEPTION_OUT_PUT;

        this.FILE_LOGGING_RETENTION_ENABLED = FILE_LOGGING_RETENTION_ENABLED;
        this.FILE_LOGGING_RETENTION_KEEP_RUNS = FILE_LOGGING_RETENTION_KEEP_RUNS;
        this.FILE_LOGGING_RETENTION_KEEP_DAYS = FILE_LOGGING_RETENTION_KEEP_DAYS;
        this.FILE_LOGGING_RETENTION_MAX_DELETE_PER_PASS = FILE_LOGGING_RETENTION_MAX_DELETE_PER_PASS;
        this.FILE_LOGGING_RETENTION_SCAN_LIMIT = FILE_LOGGING_RETENTION_SCAN_LIMIT;

        this.ARE_SET = true;
    }

    // the audit/session scanners only recognize *.log files, so an
    // extensionless configured name would produce logs nothing can find;
    // the suffix is owned by core — callers may omit it, never required
    public static String ensureLogFileSuffix(
        String fileName
    ) {
        if (fileName == null || fileName.toLowerCase(Locale.ROOT).endsWith(".log"))
            return fileName;

        return fileName + ".log";
    }

    public boolean hasSameLifecycleSettings(
        FileLoggingModule other
    ) {
        if (other == null)
            return false;

        return this.FILE_LOGGING_ENABLED == other.FILE_LOGGING_ENABLED &&
            this.FILE_LOGGING_BASE_DIRECTORY.equals(other.FILE_LOGGING_BASE_DIRECTORY) &&
            this.FILE_LOGGING_MODE.equals(other.FILE_LOGGING_MODE) &&
            this.FILE_LOGGING_ALL_IN_ONE_FILE_NAME.equals(other.FILE_LOGGING_ALL_IN_ONE_FILE_NAME) &&
            this.FILE_LOGGING_CORE_EVENT_FILE_NAME.equals(other.FILE_LOGGING_CORE_EVENT_FILE_NAME) &&
            this.FILE_LOGGING_TERMINAL_CAPTURE == other.FILE_LOGGING_TERMINAL_CAPTURE &&
            this.FILE_LOGGING_TERMINAL_SESSION_FILE_NAME.equals(other.FILE_LOGGING_TERMINAL_SESSION_FILE_NAME) &&
            this.FILE_LOGGING_TASKS_DIRECTORY_NAME.equals(other.FILE_LOGGING_TASKS_DIRECTORY_NAME) &&
            this.FILE_LOGGING_TASK_LOGS_ENABLED == other.FILE_LOGGING_TASK_LOGS_ENABLED;
    }

    public boolean hasSameSettings(
        FileLoggingModule other
    ) {
        if (!hasSameLifecycleSettings(other))
            return false;

        return this.FILE_LOGGING_CORE_OUT_PUT == other.FILE_LOGGING_CORE_OUT_PUT &&
            this.FILE_LOGGING_CORE_EVENT_OUT_PUT == other.FILE_LOGGING_CORE_EVENT_OUT_PUT &&
            this.FILE_LOGGING_INFO_OUT_PUT == other.FILE_LOGGING_INFO_OUT_PUT &&
            this.FILE_LOGGING_MESSAGE_OUT_PUT == other.FILE_LOGGING_MESSAGE_OUT_PUT &&
            this.FILE_LOGGING_SECURITY_OUT_PUT == other.FILE_LOGGING_SECURITY_OUT_PUT &&
            this.FILE_LOGGING_WARNING_OUT_PUT == other.FILE_LOGGING_WARNING_OUT_PUT &&
            this.FILE_LOGGING_ERROR_OUT_PUT == other.FILE_LOGGING_ERROR_OUT_PUT &&
            this.FILE_LOGGING_EXCEPTION_OUT_PUT == other.FILE_LOGGING_EXCEPTION_OUT_PUT &&
            // retention knobs are lifecycle-neutral: they participate in
            // hasSameSettings (so a knob change triggers the rebuild
            // path) but NOT in hasSameLifecycleSettings (no controller
            // restart for a prune-policy change)
            this.FILE_LOGGING_RETENTION_ENABLED == other.FILE_LOGGING_RETENTION_ENABLED &&
            this.FILE_LOGGING_RETENTION_KEEP_RUNS == other.FILE_LOGGING_RETENTION_KEEP_RUNS &&
            this.FILE_LOGGING_RETENTION_KEEP_DAYS == other.FILE_LOGGING_RETENTION_KEEP_DAYS &&
            this.FILE_LOGGING_RETENTION_MAX_DELETE_PER_PASS == other.FILE_LOGGING_RETENTION_MAX_DELETE_PER_PASS &&
            this.FILE_LOGGING_RETENTION_SCAN_LIMIT == other.FILE_LOGGING_RETENTION_SCAN_LIMIT;
    }
}
