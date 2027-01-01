package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.util.LinkedHashMap;
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// "$ filelog-stats" — prints EVERY effective FILE_LOGGING_* value owned by
// FileLoggingModule (audit B6b): the enable flag, base directory, layout
// mode, file/directory names and every per-status output toggle. The
// module is resolved lazily through ModuleManager; an absent module falls
// back to its no-arg defaults (the absent-module-defaults pattern) and the
// section reports the module as INACTIVE so the operator can tell
// var-resolved values from hardcoded defaults. This command never reads
// interactive input.
public class FileLoggingStatsCommand implements LxCommandInt {

    @Override
    public ProcessingResult<Boolean> processing(
        TerminalCommandInvocation invocation
    ) {
        try {
            printFileLoggingSection();

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The file logging stats were printed.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [FileLoggingStatsCommand].", e);
        }
    }

    // the single interactive-input slot is for commands that read stdin;
    // a stats dump must not occupy it
    @Override
    public boolean fetchInteractiveInput() {
        return false;
    }

    @Override
    public TerminalCommandDocs fetchCommandDocs() {
        return TerminalCommandDocs.of(
            "Status",
            "Prints every effective FILE_LOGGING_* configuration value.",
            "Prints the \"File logging\" section: every effective FILE_LOGGING_* var knob owned by FileLoggingModule (enable flag, base directory, mode, file names, terminal capture, task logs, every per-status output toggle and every FILE_LOGGING_RETENTION_* knob) with module registration state and ARE_SET flag. Every section and table title is styled by the owning layer.",
            null,
            null,
            null
        );
    }

    private void printFileLoggingSection() {
        try {
            FileLoggingModule fileLoggingModule = ModuleManager.getModule(FileLoggingModule.class);

            boolean moduleRegistered = fileLoggingModule != null;

            if (!moduleRegistered)
                fileLoggingModule = new FileLoggingModule();

            LinkedHashMap<String, Object> rows = new LinkedHashMap<>();
            rows.put("FILE_LOGGING_MODULE",
                moduleRegistered ? Output.OutputStatus.ACTIVE : Output.OutputStatus.INACTIVE);
            rows.put("FILE_LOGGING_ARE_SET", fileLoggingModule.ARE_SET);
            rows.put("FILE_LOGGING_ENABLED", fileLoggingModule.FILE_LOGGING_ENABLED);
            rows.put("FILE_LOGGING_BASE_DIRECTORY", fileLoggingModule.FILE_LOGGING_BASE_DIRECTORY);
            rows.put("FILE_LOGGING_MODE", fileLoggingModule.FILE_LOGGING_MODE);
            rows.put("FILE_LOGGING_ALL_IN_ONE_FILE_NAME", fileLoggingModule.FILE_LOGGING_ALL_IN_ONE_FILE_NAME);
            rows.put("FILE_LOGGING_CORE_EVENT_FILE_NAME", fileLoggingModule.FILE_LOGGING_CORE_EVENT_FILE_NAME);
            rows.put("FILE_LOGGING_TERMINAL_CAPTURE", fileLoggingModule.FILE_LOGGING_TERMINAL_CAPTURE);
            rows.put("FILE_LOGGING_TERMINAL_SESSION_FILE_NAME", fileLoggingModule.FILE_LOGGING_TERMINAL_SESSION_FILE_NAME);
            rows.put("FILE_LOGGING_TASKS_DIRECTORY_NAME", fileLoggingModule.FILE_LOGGING_TASKS_DIRECTORY_NAME);
            rows.put("FILE_LOGGING_TASK_LOGS_ENABLED", fileLoggingModule.FILE_LOGGING_TASK_LOGS_ENABLED);
            rows.put("FILE_LOGGING_CORE_OUT_PUT", fileLoggingModule.FILE_LOGGING_CORE_OUT_PUT);
            rows.put("FILE_LOGGING_CORE_EVENT_OUT_PUT", fileLoggingModule.FILE_LOGGING_CORE_EVENT_OUT_PUT);
            rows.put("FILE_LOGGING_INFO_OUT_PUT", fileLoggingModule.FILE_LOGGING_INFO_OUT_PUT);
            rows.put("FILE_LOGGING_MESSAGE_OUT_PUT", fileLoggingModule.FILE_LOGGING_MESSAGE_OUT_PUT);
            rows.put("FILE_LOGGING_SECURITY_OUT_PUT", fileLoggingModule.FILE_LOGGING_SECURITY_OUT_PUT);
            rows.put("FILE_LOGGING_WARNING_OUT_PUT", fileLoggingModule.FILE_LOGGING_WARNING_OUT_PUT);
            rows.put("FILE_LOGGING_ERROR_OUT_PUT", fileLoggingModule.FILE_LOGGING_ERROR_OUT_PUT);
            rows.put("FILE_LOGGING_EXCEPTION_OUT_PUT", fileLoggingModule.FILE_LOGGING_EXCEPTION_OUT_PUT);
            rows.put("FILE_LOGGING_RETENTION_ENABLED", fileLoggingModule.FILE_LOGGING_RETENTION_ENABLED);
            rows.put("FILE_LOGGING_RETENTION_KEEP_RUNS", fileLoggingModule.FILE_LOGGING_RETENTION_KEEP_RUNS);
            rows.put("FILE_LOGGING_RETENTION_KEEP_DAYS", fileLoggingModule.FILE_LOGGING_RETENTION_KEEP_DAYS);
            rows.put("FILE_LOGGING_RETENTION_MAX_DELETE_PER_PASS", fileLoggingModule.FILE_LOGGING_RETENTION_MAX_DELETE_PER_PASS);
            rows.put("FILE_LOGGING_RETENTION_SCAN_LIMIT", fileLoggingModule.FILE_LOGGING_RETENTION_SCAN_LIMIT);

            Output.printSection(LayerOutput.resolveCommand(this), "File logging", rows);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while printing the file logging stats section.", e);
        }
    }
}
