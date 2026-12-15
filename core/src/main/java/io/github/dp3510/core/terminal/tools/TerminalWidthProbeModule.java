package io.github.dp3510.core.terminal.tools;
// java
// mvn
// own
import io.github.dp3510.core.tools.Parse;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class TerminalWidthProbeModule {

    // VARIABLES
    private final SttyCommandExecutorModule STTY_COMMAND_EXECUTOR;

    // CONSTRUCTORS
    public TerminalWidthProbeModule() {
        this(new SttyCommandExecutorModule());
    }

    public TerminalWidthProbeModule(
        SttyCommandExecutorModule sttyCommandExecutor
    ) {
        this.STTY_COMMAND_EXECUTOR = sttyCommandExecutor == null ? new SttyCommandExecutorModule() : sttyCommandExecutor;
    }

    // IMPL
    public ProcessingResult<Integer> processing() {
        try {
            ProcessingResult<String> consoleSizeResult = STTY_COMMAND_EXECUTOR.processing("size");
            if (!consoleSizeResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed because the console size could not be fetched.");

            String[] consoleSizeParts = consoleSizeResult.getData().trim().split(" ");
            if (consoleSizeParts.length != 2)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed because console size output [" + consoleSizeResult.getData() + "] has an unexpected format.");

            ProcessingResult<Integer> widthResult = Parse.toInt("console width", consoleSizeParts[1]);
            if (!widthResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed because the console width could not be parsed.");

            if (widthResult.getData() < 1)
                return ProcessingResult.error(LogStatus.ERROR, "Variable [console width] has an invalid value [" + widthResult.getData() + "].");

            return ProcessingResult.success(LogStatus.INFO, "The console width was fetched.", widthResult.getData());
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while reading terminal width.", e);
        }
    }
}
