package io.github.dp3510.core.terminal.available_commands.modules_secrets_management;
// java
import java.util.NoSuchElementException;
import java.util.Scanner;
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.terminal.tools.EnvironmentInspectorTool;
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class EditEnvironmentVariableCommand implements LxCommandInt {

    @Override
    public void processing() {
        try {
            // interactive prompts stay on System.out by design (ur-12 stream-level-only)
            System.out.println("Environment variable editor. Type [quit] to cancel.");

            editEnvironmentVariable(ModuleManager.getScanner());
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [EditEnvironmentVariableCommand].", e);
        }
    }

    // VALIDATORS
    private boolean validateInputArgs(
        Scanner scanner
    ) {
        try {
            if (scanner == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [scanner] is null.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating input arguments.", e);
            return false;
        }
    }

    // OTHER
    private ProcessingResult<Boolean> editEnvironmentVariable(
        Scanner scanner
    ) {
        try {
            if (!validateInputArgs(scanner))
                return ProcessingResult.error(LogStatus.ERROR, "Invalid input arguments.");

            String variableName = null;

            while (variableName == null) {
                System.out.println("Enter the environment variable name:");

                ProcessingResult<String> variableNameInputResult = readInputLine(scanner);
                if (!variableNameInputResult.getSuccess())
                    return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed because the environment variable name could not be read.");

                String variableNameInput = variableNameInputResult.getData().trim();
                if (variableNameInput.equals("quit")) {
                    System.out.println("Terminated.");
                    return ProcessingResult.success(LogStatus.INFO, "Environment variable editing was terminated by the user.", false);
                }

                if (variableNameInput.isEmpty()) {
                    System.out.println("Environment variable name cannot be empty.");
                    continue;
                }

                variableName = variableNameInput;
            }

            if (!ModuleManager.existEnvironmentVariable(variableName)) {
                System.out.println("Environment variable [" + variableName + "] does not exist.");
                return ProcessingResult.success(LogStatus.INFO, "Environment variable [" + variableName + "] does not exist.", false);
            }

            String currentValue = ModuleManager.getEnvironment().get(variableName);

            System.out.println("Current value:");
            System.out.println(Output.format(variableName, currentValue));
            System.out.println("Enter the new environment variable value:");

            ProcessingResult<String> newValueInputResult = readInputLine(scanner);
            if (!newValueInputResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed because the new environment variable value could not be read.");

            String newValue = newValueInputResult.getData();
            if (newValue.trim().equals("quit")) {
                System.out.println("Terminated.");
                return ProcessingResult.success(LogStatus.INFO, "Environment variable editing was terminated by the user.", false);
            }

            ProcessingResult<LxEnvironmentInt> environmentUpdateResult = ModuleManager.setEnvironmentVariable(variableName, newValue);
            if (!environmentUpdateResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed because environment variable [" + variableName + "] could not be updated.");

            System.out.println("Environment variable [" + variableName + "] was updated. Use [$ rb-modules] to rebuild modules.");

            EnvironmentInspectorTool.printVariableDetail(variableName);

            return ProcessingResult.success(LogStatus.INFO, "Environment variable [" + variableName + "] was updated.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while editing environment variable.", e);
        }
    }

    // TOOLS
    private ProcessingResult<String> readInputLine(
        Scanner scanner
    ) {
        try {
            String input = scanner.nextLine();

            if (input == null)
                return ProcessingResult.error(LogStatus.ERROR, "Terminal input line is null.");

            return ProcessingResult.success(LogStatus.INFO, "Terminal input line was read.", input);
        }
        catch (NoSuchElementException e) {
            if (Thread.currentThread().isInterrupted())
                return ProcessingResult.error(LogStatus.WARNING, "Terminal input reading was interrupted.", e);

            return ProcessingResult.error(LogStatus.ERROR, "Terminal input was closed.", e);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while reading terminal input line.", e);
        }
    }
}
