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
        return doProcessing(false);
    }

    // quiet variant for high-frequency internal callers (the terminal
    // width watcher probes on every tick): identical parsing and result
    // payloads, but every outcome — including the `stty size` executor
    // call and the width parse — is built through the *WithoutOutput
    // fabrics so a per-tick probe never floods the log sinks.
    // Interactive/host-driven callers keep processing()
    public ProcessingResult<Integer> processingQuietly() {
        return doProcessing(true);
    }

    private ProcessingResult<Integer> doProcessing(
        boolean quiet
    ) {
        try {
            ProcessingResult<String> consoleSizeResult = quiet
                ? STTY_COMMAND_EXECUTOR.processingQuietly("size")
                : STTY_COMMAND_EXECUTOR.processing("size");

            if (!consoleSizeResult.getSuccess())
                return fail(LogStatus.ERROR, "Cannot proceed because the console size could not be fetched.", quiet);

            String[] consoleSizeParts = consoleSizeResult.getData().trim().split(" ");
            if (consoleSizeParts.length != 2)
                return fail(LogStatus.ERROR, "Cannot proceed because console size output [" + consoleSizeResult.getData() + "] has an unexpected format.", quiet);

            // the loud path keeps Parse.toInt (its parse event is part of
            // the interactive diagnostics); the quiet path parses
            // identically but without the per-tick emission
            ProcessingResult<Integer> widthResult = quiet
                ? parseWidthQuietly(consoleSizeParts[1])
                : Parse.toInt("console width", consoleSizeParts[1]);

            if (!widthResult.getSuccess())
                return fail(LogStatus.ERROR, "Cannot proceed because the console width could not be parsed.", quiet);

            if (widthResult.getData() < 1)
                return fail(LogStatus.ERROR, "Variable [console width] has an invalid value [" + widthResult.getData() + "].", quiet);

            return ok(LogStatus.INFO, "The console width was fetched.", widthResult.getData(), quiet);
        }
        catch (Exception e) {
            return quiet
                ? ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION, "Exception while reading terminal width.", e)
                : ProcessingResult.error(LogStatus.EXCEPTION, "Exception while reading terminal width.", e);
        }
    }

    // quiet twin of Parse.toInt("console width", value): same acceptance
    // rules (null/empty rejected, Integer.parseInt, NumberFormatException
    // -> EXCEPTION), same payload shape, zero emission
    private static ProcessingResult<Integer> parseWidthQuietly(
        String consoleWidth
    ) {
        try {
            if (consoleWidth == null || consoleWidth.isEmpty())
                return ProcessingResult.errorWithoutOutput(LogStatus.ERROR, "Variable [console width] is null or empty; expected type is [Integer].");

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Variable [console width] was parsed successfully.", Integer.parseInt(consoleWidth));
        }
        catch (NumberFormatException e) {
            return ProcessingResult.errorWithoutOutput(LogStatus.EXCEPTION, "Exception while parsing data to [Integer].", e);
        }
    }

    private static ProcessingResult<Integer> ok(
        LogStatus logStatus,
        String message,
        Integer data,
        boolean quiet
    ) {
        return quiet
            ? ProcessingResult.successWithoutOutput(logStatus, message, data)
            : ProcessingResult.success(logStatus, message, data);
    }

    private static ProcessingResult<Integer> fail(
        LogStatus logStatus,
        String message,
        boolean quiet
    ) {
        return quiet
            ? ProcessingResult.errorWithoutOutput(logStatus, message)
            : ProcessingResult.error(logStatus, message);
    }
}
