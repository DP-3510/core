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
        String arguments
    ) {
        try {
            if (arguments == null || arguments.trim().isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [stty arguments] is null or empty.");
                return false;
            }

            for (int i = 0; i < arguments.length(); i++) {
                char currentChar = arguments.charAt(i);
                if (currentChar < 32 || currentChar == 127) {
                    ProcessingResult.error(LogStatus.ERROR, "Variable [stty arguments] contains control characters.");
                    return false;
                }
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating stty command input arguments.", e);
            return false;
        }
    }

    // IMPL
    public ProcessingResult<String> processing(
        String arguments
    ) {
        try {
            if (!validateInputArgs(arguments))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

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
                return ProcessingResult.error(LogStatus.ERROR, "Variable [stty arguments] has no executable arguments.");

            ProcessBuilder processBuilder = new ProcessBuilder(commandParts);
            processBuilder.redirectInput(CONSOLE_INPUT_DEVICE);
            processBuilder.redirectErrorStream(true);

            Process process = processBuilder.start();

            boolean wasFinished = process.waitFor(5, TimeUnit.SECONDS);
            if (!wasFinished) {
                process.destroyForcibly();
                return ProcessingResult.error(LogStatus.ERROR, "The console command [stty " + arguments + "] timed out.");
            }

            String commandOutput = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();

            if (process.exitValue() != 0)
                return ProcessingResult.error(LogStatus.ERROR, "The console command [stty " + arguments + "] failed; output [" + commandOutput + "].");

            return ProcessingResult.success(LogStatus.INFO, "The console command [stty " + arguments + "] was executed.", commandOutput);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while executing console command [stty " + arguments + "].", e);
        }
    }
}
