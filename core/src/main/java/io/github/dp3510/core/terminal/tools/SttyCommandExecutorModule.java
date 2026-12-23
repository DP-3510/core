package io.github.dp3510.core.terminal.tools;
// java
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class SttyCommandExecutorModule {

    // VARIABLES
    private static final File CONSOLE_INPUT_DEVICE = new File("/dev/tty");

    // CONSTRUCTORS
    public SttyCommandExecutorModule() {

    }

    // VALIDATORS
    private boolean validateInputArgs(
        String arguments,
        boolean quiet
    ) {
        try {
            if (arguments == null || arguments.trim().isEmpty()) {
                fail(LogStatus.ERROR, "Variable [stty arguments] is null or empty.", quiet);
                return false;
            }

            for (int i = 0; i < arguments.length(); i++) {
                char currentChar = arguments.charAt(i);
                if (currentChar < 32 || currentChar == 127) {
                    fail(LogStatus.ERROR, "Variable [stty arguments] contains control characters.", quiet);
                    return false;
                }
            }

            return true;
        }
        catch (Exception e) {
            fail(LogStatus.EXCEPTION, "Exception while validating stty command input arguments.", e, quiet);
            return false;
        }
    }

    // IMPL
    public ProcessingResult<String> processing(
        String arguments
    ) {
        return doProcessing(arguments, false);
    }

    // quiet variant for high-frequency internal callers (the terminal
    // width watcher probes on every tick): identical execution and
    // result payloads, but every outcome is built through the
    // *WithoutOutput fabrics so a per-tick probe never floods the log
    // sinks. Interactive/host-driven callers keep processing()
    public ProcessingResult<String> processingQuietly(
        String arguments
    ) {
        return doProcessing(arguments, true);
    }

    private ProcessingResult<String> doProcessing(
        String arguments,
        boolean quiet
    ) {
        try {
            if (!validateInputArgs(arguments, quiet))
                return fail(LogStatus.ERROR, "Wrong input args.", quiet);

            // arguments are passed as direct process arguments without a shell,
            // so no argument can ever be interpreted as a command injection
            List<String> commandParts = new ArrayList<>();
            commandParts.add("stty");

            String[] argumentParts = arguments.trim().split("\\s+");
            for (int i = 0; i < argumentParts.length; i++) {
                if (!argumentParts[i].isEmpty())
                    commandParts.add(argumentParts[i]);
            }

            if (commandParts.size() < 2)
                return fail(LogStatus.ERROR, "Variable [stty arguments] has no executable arguments.", quiet);

            ProcessBuilder processBuilder = new ProcessBuilder(commandParts);
            processBuilder.redirectInput(CONSOLE_INPUT_DEVICE);
            processBuilder.redirectErrorStream(true);

            Process process = processBuilder.start();

            boolean wasFinished = process.waitFor(5, TimeUnit.SECONDS);
            if (!wasFinished) {
                process.destroyForcibly();
                return fail(LogStatus.ERROR, "The console command [stty " + arguments + "] timed out.", quiet);
            }

            String commandOutput = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();

            if (process.exitValue() != 0)
                return fail(LogStatus.ERROR, "The console command [stty " + arguments + "] failed; output [" + commandOutput + "].", quiet);

            return ok(LogStatus.INFO, "The console command [stty " + arguments + "] was executed.", commandOutput, quiet);
        }
        catch (Exception e) {
            return fail(LogStatus.EXCEPTION, "Exception while executing console command [stty " + arguments + "].", e, quiet);
        }
    }

    // quiet-aware result fabrics: identical payloads either way, only
    // the automatic log emission differs
    private static ProcessingResult<String> ok(
        LogStatus logStatus,
        String message,
        String data,
        boolean quiet
    ) {
        return quiet
            ? ProcessingResult.successWithoutOutput(logStatus, message, data)
            : ProcessingResult.success(logStatus, message, data);
    }

    private static ProcessingResult<String> fail(
        LogStatus logStatus,
        String message,
        boolean quiet
    ) {
        return quiet
            ? ProcessingResult.errorWithoutOutput(logStatus, message)
            : ProcessingResult.error(logStatus, message);
    }

    private static ProcessingResult<String> fail(
        LogStatus logStatus,
        String message,
        Throwable throwable,
        boolean quiet
    ) {
        return quiet
            ? ProcessingResult.errorWithoutOutput(logStatus, message, throwable)
            : ProcessingResult.error(logStatus, message, throwable);
    }
}
