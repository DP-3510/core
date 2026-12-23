package io.github.dp3510.core.terminal.available_commands.modules_secrets_management;
// java
import java.util.ArrayList;
import java.util.NoSuchElementException;
import java.util.Scanner;
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.terminal.invocation.TerminalCommandArgSpec;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.terminal.tools.EnvironmentInspectorTool;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// "$ env-var" — inspects one environment variable in detail. Hybrid
// arg-or-prompt command (plan/terminal-rework builtin-commands.md §3):
// the optional positional "name" arg drives a direct inspection
// ("$ env-var PATH"); a bare "$ env-var" keeps the interactive prompt
// loop on ModuleManager.getScanner(), so it explicitly declares
// fetchInteractiveInput()=true. The command name is not secret
// material, so the arg is not marked sensitive.
public class EnvVarInspectCommand implements LxCommandInt {

    // ARGUMENT KEYS
    private static final String ARG_NAME = "name";

    // CONSTRUCTORS
    public EnvVarInspectCommand(

    ) {

    }

    // OTHER
    @Override
    public ProcessingResult<Boolean> processing(
        TerminalCommandInvocation invocation
    ) {
        try {
            String variableName = fetchSuppliedVariableName(invocation);
            if (variableName != null)
                return inspectEnvironmentVariableByName(variableName);

            // interactive prompts are newline-terminated command-output
            // lines through the console command-output channel (ur-12)
            LogOutputModule.getInstance().printCommandOutput("Environment variable inspector. Type [quit] to cancel.\n");

            return inspectEnvironmentVariable(ModuleManager.getScanner());
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while processing [EnvVarInspectCommand].", e);
        }
    }

    // reads the optional positional "name" arg; null/blank means "not
    // supplied" and falls back to the interactive prompt loop
    private String fetchSuppliedVariableName(
        TerminalCommandInvocation invocation
    ) {
        try {
            if (invocation == null)
                return null;

            String variableName = invocation.fetchArguments().get(ARG_NAME);
            if (variableName == null)
                return null;

            variableName = variableName.trim();
            if (variableName.isEmpty())
                return null;

            return variableName;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while reading the supplied environment variable name argument.", e);
            return null;
        }
    }

    // arg-driven path: "$ env-var NAME" inspects directly without
    // occupying the interactive prompt loop
    private ProcessingResult<Boolean> inspectEnvironmentVariableByName(
        String variableName
    ) {
        try {
            ProcessingResult<Boolean> detailResult =
                EnvironmentInspectorTool.printVariableDetail(variableName);

            if (detailResult == null || !detailResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot proceed because environment variable [" + variableName + "] could not be inspected.", false);

            if (!Boolean.TRUE.equals(detailResult.getData()))
                return ProcessingResult.success(LogStatus.INFO,
                    "Environment variable [" + variableName + "] is missing.", false);

            return ProcessingResult.successWithoutOutput(LogStatus.INFO,
                "Environment variable [" + variableName + "] was inspected.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while inspecting environment variable [" + variableName + "].", e);
        }
    }

    // interactive path: unchanged prompt loop for bare "$ env-var"
    private ProcessingResult<Boolean> inspectEnvironmentVariable(
        Scanner scanner
    ) {
        try {
            if (!validateInputArgs(scanner))
                return ProcessingResult.error(LogStatus.ERROR, "Invalid input arguments.", false);

            String variableName = null;

            while (variableName == null) {
                LogOutputModule.getInstance().printCommandOutput("Enter the environment variable name:\n");

                ProcessingResult<String> variableNameInputResult = readInputLine(scanner);
                if (!variableNameInputResult.getSuccess())
                    return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed because the environment variable name could not be read.", false);

                String variableNameInput = variableNameInputResult.getData().trim();
                if (variableNameInput.equals("quit")) {
                    LogOutputModule.getInstance().printCommandOutput("Terminated.\n");
                    return ProcessingResult.success(LogStatus.INFO, "Environment variable inspection was terminated by the user.", false);
                }

                if (variableNameInput.isEmpty()) {
                    LogOutputModule.getInstance().printCommandOutput("Environment variable name cannot be empty.\n");
                    continue;
                }

                variableName = variableNameInput;
            }

            ProcessingResult<Boolean> detailResult = EnvironmentInspectorTool.printVariableDetail(variableName);
            if (detailResult == null || !detailResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed because environment variable [" + variableName + "] could not be inspected.", false);

            if (!Boolean.TRUE.equals(detailResult.getData()))
                return ProcessingResult.success(LogStatus.INFO,
                    "Environment variable [" + variableName + "] is missing.", false);

            return ProcessingResult.successWithoutOutput(LogStatus.INFO,
                "Environment variable [" + variableName + "] was inspected.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while inspecting environment variable.", e);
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

    // this command occupies the single interactive-input slot: bare
    // "$ env-var" prompts for the variable name on stdin
    @Override
    public boolean fetchInteractiveInput() {
        return true;
    }

    @Override
    public TerminalCommandDocs fetchCommandDocs() {
        ArrayList<TerminalCommandArgSpec> args = new ArrayList<>();
        args.add(new TerminalCommandArgSpec(
            ARG_NAME,
            null,
            false,
            true,
            false,
            "environment variable name to inspect; when omitted the command prompts interactively",
            "PATH"
        ));

        ArrayList<String> examples = new ArrayList<>();
        examples.add("$ env-var PATH");
        examples.add("$ env-var");

        ArrayList<String> notes = new ArrayList<>();
        notes.add("Sensitive-looking values are redacted by the inspector; the supplied name argument is not secret material.");

        return TerminalCommandDocs.of(
            "Modules & secrets management",
            "inspects one environment variable in detail.",
            "Prints the full detail of one environment variable (value, length, state, sensitivity). With the optional name argument the inspection runs directly; without it the command prompts for the name interactively.",
            args,
            examples,
            notes
        );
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
