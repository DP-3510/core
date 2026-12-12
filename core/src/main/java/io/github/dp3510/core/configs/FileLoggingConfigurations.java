package io.github.dp3510.core.configs;
// java
// mvn
// own

public class FileLoggingConfigurations {

    public static final String MODE_ALL_IN_ONE = "ALL_IN_ONE";
    public static final String MODE_PER_TYPE = "PER_TYPE";
    public static final String MODE_MIXED = "MIXED";

    public final boolean FILE_LOGGING_ENABLED;
    public final String FILE_LOGGING_BASE_DIRECTORY;
    public final String FILE_LOGGING_MODE;
    public final String FILE_LOGGING_ALL_IN_ONE_FILE_NAME;
    public final boolean FILE_LOGGING_TERMINAL_CAPTURE;
    public final String FILE_LOGGING_TERMINAL_SESSION_FILE_NAME;

    public final boolean FILE_LOGGING_INFO_OUT_PUT;
    public final boolean FILE_LOGGING_MESSAGE_OUT_PUT;
    public final boolean FILE_LOGGING_SECURITY_OUT_PUT;
    public final boolean FILE_LOGGING_WARNING_OUT_PUT;
    public final boolean FILE_LOGGING_ERROR_OUT_PUT;
    public final boolean FILE_LOGGING_EXCEPTION_OUT_PUT;

    public final boolean ARE_SET;

    public FileLoggingConfigurations() {
        this.FILE_LOGGING_ENABLED = false;
        this.FILE_LOGGING_BASE_DIRECTORY = "not-set";
        this.FILE_LOGGING_MODE = MODE_ALL_IN_ONE;
        this.FILE_LOGGING_ALL_IN_ONE_FILE_NAME = "core.log";
        this.FILE_LOGGING_TERMINAL_CAPTURE = true;
        this.FILE_LOGGING_TERMINAL_SESSION_FILE_NAME = "terminal-session.log";

        this.FILE_LOGGING_INFO_OUT_PUT = false;
        this.FILE_LOGGING_MESSAGE_OUT_PUT = true;
        this.FILE_LOGGING_SECURITY_OUT_PUT = true;
        this.FILE_LOGGING_WARNING_OUT_PUT = true;
        this.FILE_LOGGING_ERROR_OUT_PUT = true;
        this.FILE_LOGGING_EXCEPTION_OUT_PUT = true;

        this.ARE_SET = false;
    }

    public FileLoggingConfigurations(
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
        String FILE_LOGGING_TERMINAL_SESSION_FILE_NAME
    ) {
        this.FILE_LOGGING_ENABLED = FILE_LOGGING_ENABLED;
        this.FILE_LOGGING_BASE_DIRECTORY = FILE_LOGGING_BASE_DIRECTORY;
        this.FILE_LOGGING_MODE = FILE_LOGGING_MODE;
        this.FILE_LOGGING_ALL_IN_ONE_FILE_NAME = FILE_LOGGING_ALL_IN_ONE_FILE_NAME;
        this.FILE_LOGGING_TERMINAL_CAPTURE = FILE_LOGGING_TERMINAL_CAPTURE;
        this.FILE_LOGGING_TERMINAL_SESSION_FILE_NAME = FILE_LOGGING_TERMINAL_SESSION_FILE_NAME;

        this.FILE_LOGGING_INFO_OUT_PUT = FILE_LOGGING_INFO_OUT_PUT;
        this.FILE_LOGGING_MESSAGE_OUT_PUT = FILE_LOGGING_MESSAGE_OUT_PUT;
        this.FILE_LOGGING_SECURITY_OUT_PUT = FILE_LOGGING_SECURITY_OUT_PUT;
        this.FILE_LOGGING_WARNING_OUT_PUT = FILE_LOGGING_WARNING_OUT_PUT;
        this.FILE_LOGGING_ERROR_OUT_PUT = FILE_LOGGING_ERROR_OUT_PUT;
        this.FILE_LOGGING_EXCEPTION_OUT_PUT = FILE_LOGGING_EXCEPTION_OUT_PUT;

        this.ARE_SET = true;
    }

    public boolean hasSameLifecycleSettings(
        FileLoggingConfigurations other
    ) {
        if (other == null)
            return false;

        return this.FILE_LOGGING_ENABLED == other.FILE_LOGGING_ENABLED &&
            this.FILE_LOGGING_BASE_DIRECTORY.equals(other.FILE_LOGGING_BASE_DIRECTORY) &&
            this.FILE_LOGGING_MODE.equals(other.FILE_LOGGING_MODE) &&
            this.FILE_LOGGING_ALL_IN_ONE_FILE_NAME.equals(other.FILE_LOGGING_ALL_IN_ONE_FILE_NAME) &&
            this.FILE_LOGGING_TERMINAL_CAPTURE == other.FILE_LOGGING_TERMINAL_CAPTURE &&
            this.FILE_LOGGING_TERMINAL_SESSION_FILE_NAME.equals(other.FILE_LOGGING_TERMINAL_SESSION_FILE_NAME);
    }

    public boolean hasSameSettings(
        FileLoggingConfigurations other
    ) {
        if (!hasSameLifecycleSettings(other))
            return false;

        return this.FILE_LOGGING_INFO_OUT_PUT == other.FILE_LOGGING_INFO_OUT_PUT &&
            this.FILE_LOGGING_MESSAGE_OUT_PUT == other.FILE_LOGGING_MESSAGE_OUT_PUT &&
            this.FILE_LOGGING_SECURITY_OUT_PUT == other.FILE_LOGGING_SECURITY_OUT_PUT &&
            this.FILE_LOGGING_WARNING_OUT_PUT == other.FILE_LOGGING_WARNING_OUT_PUT &&
            this.FILE_LOGGING_ERROR_OUT_PUT == other.FILE_LOGGING_ERROR_OUT_PUT &&
            this.FILE_LOGGING_EXCEPTION_OUT_PUT == other.FILE_LOGGING_EXCEPTION_OUT_PUT;
    }
}
