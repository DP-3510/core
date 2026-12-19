package io.github.dp3510.core.builders.env.modules;
// java
import java.util.Locale;
import java.util.Map;
// mvn
// own
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.modules.LxBuildableInt;
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class FileLoggingModuleBuilder implements LxBuildableInt<FileLoggingModule> {

    private final LxEnvironmentInt environment;

    public FileLoggingModuleBuilder() {
        this.environment = ModuleManager.getEnvironment();
    }

    public FileLoggingModuleBuilder(
        LxEnvironmentInt environment
    ) {
        this.environment = environment == null ? ModuleManager.getEnvironment() : environment;
    }

    private boolean validateInputArgs(
        boolean enabled,
        String baseDirectory,
        String mode,
        String allInOneFileName,
        String coreEventFileName,
        String sessionFileName,
        String tasksDirectoryName
    ) {
        if (enabled && (baseDirectory == null || baseDirectory.isEmpty() || baseDirectory.equals("not-set"))) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [FILE_LOGGING_BASE_DIRECTORY] must be explicitly configured when file logging is enabled.");
            return false;
        }

        if (!FileLoggingModule.MODE_ALL_IN_ONE.equals(mode) &&
            !FileLoggingModule.MODE_PER_TYPE.equals(mode) &&
            !FileLoggingModule.MODE_MIXED.equals(mode)
        ) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [FILE_LOGGING_MODE] must be [ALL_IN_ONE], [PER_TYPE] or [MIXED].");
            return false;
        }

        // validity is checked on the raw configured names — appending the
        // suffix must never rescue a rejected name like ".." — while the
        // differ-checks compare the normalized names the module will
        // actually use, so "core" and "core.log" collide
        String normalizedAllInOneFileName = FileLoggingModule.ensureLogFileSuffix(allInOneFileName);
        String normalizedCoreEventFileName = FileLoggingModule.ensureLogFileSuffix(coreEventFileName);
        String normalizedSessionFileName = FileLoggingModule.ensureLogFileSuffix(sessionFileName);

        if (!isValidFileName(allInOneFileName)) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [FILE_LOGGING_ALL_IN_ONE_FILE_NAME] is not a valid file name.");
            return false;
        }

        if (!isValidFileName(coreEventFileName)) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [FILE_LOGGING_CORE_EVENT_FILE_NAME] is not a valid file name.");
            return false;
        }

        if (normalizedCoreEventFileName.equals(normalizedAllInOneFileName)) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [FILE_LOGGING_CORE_EVENT_FILE_NAME] must differ from [FILE_LOGGING_ALL_IN_ONE_FILE_NAME].");
            return false;
        }

        if (!isValidFileName(sessionFileName)) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [FILE_LOGGING_TERMINAL_SESSION_FILE_NAME] is not a valid file name.");
            return false;
        }

        if (normalizedSessionFileName.equals(normalizedAllInOneFileName)) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [FILE_LOGGING_TERMINAL_SESSION_FILE_NAME] must differ from [FILE_LOGGING_ALL_IN_ONE_FILE_NAME].");
            return false;
        }

        if (normalizedCoreEventFileName.equals(normalizedSessionFileName)) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [FILE_LOGGING_CORE_EVENT_FILE_NAME] must differ from [FILE_LOGGING_TERMINAL_SESSION_FILE_NAME].");
            return false;
        }

        if (!isValidFileName(tasksDirectoryName)) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [FILE_LOGGING_TASKS_DIRECTORY_NAME] is not a valid directory name.");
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

    private FileLoggingModule tryToBuild() {
        ProcessingResult<Boolean> isCustomResult = environment.parseBoolean("FILE_LOGGING_IS_CUSTOM", true);

        if (!isCustomResult.getSuccess())
            return null;

        if (!isCustomResult.getData())
            return new FileLoggingModuleBuilder(EnvironmentModule.of(Map.of())).tryToBuild();

        ProcessingResult<Boolean> enabledResult = environment.parseBoolean("FILE_LOGGING_ENABLED", false);
        ProcessingResult<String> baseDirectoryResult = environment.parseString("FILE_LOGGING_BASE_DIRECTORY", "not-set");
        ProcessingResult<String> modeResult = environment.parseString("FILE_LOGGING_MODE", FileLoggingModule.MODE_ALL_IN_ONE);
        ProcessingResult<String> allInOneFileNameResult = environment.parseString("FILE_LOGGING_ALL_IN_ONE_FILE_NAME", "core.log");
        ProcessingResult<String> coreEventFileNameResult = environment.parseString("FILE_LOGGING_CORE_EVENT_FILE_NAME", "core-events.log");
        ProcessingResult<Boolean> terminalCaptureResult = environment.parseBoolean("FILE_LOGGING_TERMINAL_CAPTURE", true);
        ProcessingResult<String> sessionFileNameResult = environment.parseString("FILE_LOGGING_TERMINAL_SESSION_FILE_NAME", "terminal-session.log");
        ProcessingResult<String> tasksDirectoryNameResult = environment.parseString("FILE_LOGGING_TASKS_DIRECTORY_NAME", "tasks");
        ProcessingResult<Boolean> taskLogsEnabledResult = environment.parseBoolean("FILE_LOGGING_TASK_LOGS_ENABLED", true);

        ProcessingResult<Boolean> coreOutPutResult = environment.parseBoolean("FILE_LOGGING_CORE_OUT_PUT", true);
        ProcessingResult<Boolean> coreEventOutPutResult = environment.parseBoolean("FILE_LOGGING_CORE_EVENT_OUT_PUT", true);
        ProcessingResult<Boolean> infoOutPutResult = environment.parseBoolean("FILE_LOGGING_INFO_OUT_PUT", false);
        ProcessingResult<Boolean> messageOutPutResult = environment.parseBoolean("FILE_LOGGING_MESSAGE_OUT_PUT", true);
        ProcessingResult<Boolean> securityOutPutResult = environment.parseBoolean("FILE_LOGGING_SECURITY_OUT_PUT", true);
        ProcessingResult<Boolean> warningOutPutResult = environment.parseBoolean("FILE_LOGGING_WARNING_OUT_PUT", true);
        ProcessingResult<Boolean> errorOutPutResult = environment.parseBoolean("FILE_LOGGING_ERROR_OUT_PUT", true);
        ProcessingResult<Boolean> exceptionOutPutResult = environment.parseBoolean("FILE_LOGGING_EXCEPTION_OUT_PUT", true);

        // normalize before validation so the differ-checks compare the
        // names the module will actually use — "core" and "core.log"
        // must collide, not slip through as distinct raw strings
        String allInOneFileName = allInOneFileNameResult.getSuccess() ? FileLoggingModule.ensureLogFileSuffix(allInOneFileNameResult.getData()) : null;
        String coreEventFileName = coreEventFileNameResult.getSuccess() ? FileLoggingModule.ensureLogFileSuffix(coreEventFileNameResult.getData()) : null;
        String sessionFileName = sessionFileNameResult.getSuccess() ? FileLoggingModule.ensureLogFileSuffix(sessionFileNameResult.getData()) : null;

        if (enabledResult.getSuccess() &&
            baseDirectoryResult.getSuccess() &&
            modeResult.getSuccess() &&
            allInOneFileNameResult.getSuccess() &&
            coreEventFileNameResult.getSuccess() &&
            terminalCaptureResult.getSuccess() &&
            sessionFileNameResult.getSuccess() &&
            tasksDirectoryNameResult.getSuccess() &&
            taskLogsEnabledResult.getSuccess() &&
            coreOutPutResult.getSuccess() &&
            coreEventOutPutResult.getSuccess() &&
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
                coreEventFileNameResult.getData(),
                sessionFileNameResult.getData(),
                tasksDirectoryNameResult.getData()
            )
        ) {
            return new FileLoggingModule(
                enabledResult.getData(),
                baseDirectoryResult.getData(),
                modeResult.getData().toUpperCase(Locale.ROOT),
                allInOneFileName,
                coreEventFileName,
                coreOutPutResult.getData(),
                coreEventOutPutResult.getData(),
                infoOutPutResult.getData(),
                messageOutPutResult.getData(),
                securityOutPutResult.getData(),
                warningOutPutResult.getData(),
                errorOutPutResult.getData(),
                exceptionOutPutResult.getData(),
                terminalCaptureResult.getData(),
                sessionFileName,
                tasksDirectoryNameResult.getData(),
                taskLogsEnabledResult.getData()
            );
        }
        return null;
    }

    @Override
    public ProcessingResult<FileLoggingModule> build() {
        try {
            FileLoggingModule FILE_LOGGING_MODULE = tryToBuild();
            if (FILE_LOGGING_MODULE == null)
                return ProcessingResult.error(LogStatus.ERROR, "Failed to build the FILE_LOGGING_MODULE module.");

            return ProcessingResult.success(LogStatus.INFO, "The FILE_LOGGING_MODULE module was built successfully.", FILE_LOGGING_MODULE);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the FILE_LOGGING_MODULE module.", e);
        }
    }

    @Override
    public ProcessingResult<FileLoggingModule> buildDefaultPreset() {
        try {
            return new FileLoggingModuleBuilder(EnvironmentModule.of(Map.of())).build();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the default preset for the FILE_LOGGING_MODULE module.", e);
        }
    }
}
