package io.github.dp3510.core.builders.env.configurations;
// java
import java.util.Locale;
// mvn
// own
import io.github.dp3510.core.configs.FileLoggingConfigurations;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.tools.Environment;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class FileLoggingConfigurationsBuilder {

    private final Environment environment;

    public FileLoggingConfigurationsBuilder() {
        this.environment = ModuleManager.getEnvironment();
    }

    public FileLoggingConfigurationsBuilder(
        Environment environment
    ) {
        this.environment = environment == null ? ModuleManager.getEnvironment() : environment;
    }

    private boolean validateInputArgs(
        boolean enabled,
        String baseDirectory,
        String mode,
        String allInOneFileName,
        String sessionFileName
    ) {
        if (enabled && (baseDirectory == null || baseDirectory.isEmpty() || baseDirectory.equals("not-set"))) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [FILE_LOGGING_BASE_DIRECTORY] must be explicitly configured when file logging is enabled.");
            return false;
        }

        if (!FileLoggingConfigurations.MODE_ALL_IN_ONE.equals(mode) &&
            !FileLoggingConfigurations.MODE_PER_TYPE.equals(mode) &&
            !FileLoggingConfigurations.MODE_MIXED.equals(mode)
        ) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [FILE_LOGGING_MODE] must be [ALL_IN_ONE], [PER_TYPE] or [MIXED].");
            return false;
        }

        if (!isValidFileName(allInOneFileName)) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [FILE_LOGGING_ALL_IN_ONE_FILE_NAME] is not a valid file name.");
            return false;
        }

        if (!isValidFileName(sessionFileName)) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [FILE_LOGGING_TERMINAL_SESSION_FILE_NAME] is not a valid file name.");
            return false;
        }

        if (sessionFileName.equals(allInOneFileName)) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [FILE_LOGGING_TERMINAL_SESSION_FILE_NAME] must differ from [FILE_LOGGING_ALL_IN_ONE_FILE_NAME].");
            return false;
        }

        return true;
    }

    private boolean isValidFileName(
        String fileName
    ) {
        if (fileName == null ||
            fileName.isEmpty() ||
            fileName.contains("/") ||
            fileName.contains("\\") ||
            fileName.equals(".") ||
            fileName.equals("..")
        )
            return false;

        return true;
    }

    private FileLoggingConfigurations tryToBuild() {
        ProcessingResult<Boolean> enabledResult = environment.parseBoolean("FILE_LOGGING_ENABLED", false);
        ProcessingResult<String> baseDirectoryResult = environment.parseString("FILE_LOGGING_BASE_DIRECTORY", "not-set");
        ProcessingResult<String> modeResult = environment.parseString("FILE_LOGGING_MODE", FileLoggingConfigurations.MODE_ALL_IN_ONE);
        ProcessingResult<String> allInOneFileNameResult = environment.parseString("FILE_LOGGING_ALL_IN_ONE_FILE_NAME", "core.log");
        ProcessingResult<Boolean> terminalCaptureResult = environment.parseBoolean("FILE_LOGGING_TERMINAL_CAPTURE", true);
        ProcessingResult<String> sessionFileNameResult = environment.parseString("FILE_LOGGING_TERMINAL_SESSION_FILE_NAME", "terminal-session.log");

        ProcessingResult<Boolean> infoOutPutResult = environment.parseBoolean("FILE_LOGGING_INFO_OUT_PUT", false);
        ProcessingResult<Boolean> messageOutPutResult = environment.parseBoolean("FILE_LOGGING_MESSAGE_OUT_PUT", true);
        ProcessingResult<Boolean> securityOutPutResult = environment.parseBoolean("FILE_LOGGING_SECURITY_OUT_PUT", true);
        ProcessingResult<Boolean> warningOutPutResult = environment.parseBoolean("FILE_LOGGING_WARNING_OUT_PUT", true);
        ProcessingResult<Boolean> errorOutPutResult = environment.parseBoolean("FILE_LOGGING_ERROR_OUT_PUT", true);
        ProcessingResult<Boolean> exceptionOutPutResult = environment.parseBoolean("FILE_LOGGING_EXCEPTION_OUT_PUT", true);

        if (enabledResult.getSuccess() &&
            baseDirectoryResult.getSuccess() &&
            modeResult.getSuccess() &&
            allInOneFileNameResult.getSuccess() &&
            terminalCaptureResult.getSuccess() &&
            sessionFileNameResult.getSuccess() &&
            infoOutPutResult.getSuccess() &&
            messageOutPutResult.getSuccess() &&
            securityOutPutResult.getSuccess() &&
            warningOutPutResult.getSuccess() &&
            errorOutPutResult.getSuccess() &&
            exceptionOutPutResult.getSuccess() &&
            validateInputArgs(
                enabledResult.getData(),
                baseDirectoryResult.getData(),
                modeResult.getData().toUpperCase(Locale.ROOT),
                allInOneFileNameResult.getData(),
                sessionFileNameResult.getData()
            )
        ) {
            return new FileLoggingConfigurations(
                enabledResult.getData(),
                baseDirectoryResult.getData(),
                modeResult.getData().toUpperCase(Locale.ROOT),
                allInOneFileNameResult.getData(),
                infoOutPutResult.getData(),
                messageOutPutResult.getData(),
                securityOutPutResult.getData(),
                warningOutPutResult.getData(),
                errorOutPutResult.getData(),
                exceptionOutPutResult.getData(),
                terminalCaptureResult.getData(),
                sessionFileNameResult.getData()
            );
        }
        return null;
    }

    public static ProcessingResult<FileLoggingConfigurations> processing() {
        return new FileLoggingConfigurationsBuilder().processingWithResult();
    }

    public static ProcessingResult<FileLoggingConfigurations> processing(
        Environment environment
    ) {
        return new FileLoggingConfigurationsBuilder(environment).processingWithResult();
    }

    public ProcessingResult<FileLoggingConfigurations> processingWithResult() {
        try {
            FileLoggingConfigurations FILE_LOGGING_CONFIGURATIONS = tryToBuild();
            if (FILE_LOGGING_CONFIGURATIONS == null)
                return ProcessingResult.error(LogStatus.ERROR, "Failed to build the FILE_LOGGING_CONFIGURATIONS module.");

            return ProcessingResult.success(LogStatus.INFO, "The FILE_LOGGING_CONFIGURATIONS module was built successfully.", FILE_LOGGING_CONFIGURATIONS);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the FILE_LOGGING_CONFIGURATIONS module.", e);
        }
    }
}
