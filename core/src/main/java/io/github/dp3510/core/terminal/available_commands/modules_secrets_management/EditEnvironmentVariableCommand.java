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
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// "$ env-edit" — edits one runtime environment variable. Hybrid
// arg-or-prompt command (plan/terminal-rework builtin-commands.md §3):
// optional positionals "name" and "value" pre-fill the interactive
// prompts; missing pieces are still prompted on
// ModuleManager.getScanner(), so it explicitly declares
// fetchInteractiveInput()=true. The "value" arg is marked sensitive —
// its VALUE must never reach logs, approval text, --help examples or
// session captures unmasked (engine-side masking via
// TerminalCommandArgSpec.sensitive; this command additionally never
// prints the new value itself).
public class EditEnvironmentVariableCommand implements LxCommandInt {

    // ARGUMENT KEYS
    private static final String ARG_NAME = "name";
    private static final String ARG_VALUE = "value";

    // c-05 secret input lane: volatile — written on the command thread
    // before the secret prompt blocks on input, read on the terminal
    // thread by the controller's isSecretInputExpected() poll, and
    // cleared by consumeSecretInputExpected() after the masked answer
    // is queued (plus defensively in the prompt's finally for
    // non-delivery exits)
    private volatile boolean secretInputExpected;

    // CONSTRUCTORS
    public EditEnvironmentVariableCommand(

    ) {

    }

    // OTHER
    @Override
    public ProcessingResult<Boolean> processing(
        TerminalCommandInvocation invocation
    ) {
        try {
            // interactive prompts are newline-terminated command-output
            // lines through the console command-output channel (ur-12)
            LogOutputModule.getInstance().printCommandOutput("Environment variable editor. Type [quit] to cancel.\n");

            return editEnvironmentVariable(ModuleManager.getScanner(), invocation);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while processing [EditEnvironmentVariableCommand].", e);
        }
    }

    private ProcessingResult<Boolean> editEnvironmentVariable(
        Scanner scanner,
        TerminalCommandInvocation invocation
    ) {
        try {
            // NO upfront scanner validation: a fully arg-supplied
            // invocation ("$ env-edit NAME VALUE") never prompts and must
            // not require a Scanner module; the scanner is validated
            // lazily at each prompt site below (hybrid arg-or-prompt
            // contract, plan/terminal-rework builtin-commands.md §3)

            // args pre-fill; anything still missing is prompted as today
            String variableName = fetchSuppliedArgument(invocation, ARG_NAME);
            if (variableName == null) {
                ProcessingResult<String> variableNameResult = promptForVariableName(scanner);
                if (!variableNameResult.getSuccess())
                    return ProcessingResult.error(LogStatus.ERROR,
                        "Cannot proceed because the environment variable name could not be read.", false);

                if (variableNameResult.getData() == null)
                    return ProcessingResult.success(LogStatus.INFO,
                        "Environment variable editing was terminated by the user.", false);

                variableName = variableNameResult.getData();
            }

            if (!ModuleManager.existEnvironmentVariable(variableName)) {
                LogOutputModule.getInstance().printCommandOutput("Environment variable [" + variableName + "] does not exist.\n");
                return ProcessingResult.success(LogStatus.INFO,
                    "Environment variable [" + variableName + "] does not exist.", false);
            }

            String currentValue = ModuleManager.getEnvironment().get(variableName);

            LogOutputModule.getInstance().printCommandOutput("Current value:\n" + Output.format(variableName, currentValue) + "\n");

            // the supplied "value" arg is secret material: it is consumed
            // here and never logged, echoed or included in any message
            String newValue = fetchSuppliedArgument(invocation, ARG_VALUE);
            if (newValue == null) {
                // lazy scanner validation: only a real prompt needs stdin
                if (!validateInputArgs(scanner))
                    return ProcessingResult.error(LogStatus.ERROR,
                        "Cannot proceed because the new environment variable value could not be read.", false);

                LogOutputModule.getInstance().printCommandOutput("Enter the new environment variable value:\n");

                // c-05: flag the NEXT awaited line as secret BEFORE
                // blocking on input so the terminal loop collects it
                // through the masked char[] lane (writeSecret) instead
                // of the ordinary String line path; the session capture
                // then records only the "<secret>" marker
                this.secretInputExpected = true;
                ProcessingResult<String> newValueInputResult;
                try {
                    newValueInputResult = readInputLine(scanner);
                }
                finally {
                    // defensive clear for non-delivery exits (command
                    // error/interrupt before the lane consumed the
                    // answer); a successful secret delivery already
                    // cleared it via consumeSecretInputExpected()
                    this.secretInputExpected = false;
                }
                if (!newValueInputResult.getSuccess())
                    return ProcessingResult.error(LogStatus.ERROR,
                        "Cannot proceed because the new environment variable value could not be read.", false);

                newValue = newValueInputResult.getData();
                if (newValue.trim().equals("quit")) {
                    LogOutputModule.getInstance().printCommandOutput("Terminated.\n");
                    return ProcessingResult.success(LogStatus.INFO,
                        "Environment variable editing was terminated by the user.", false);
                }
            }

            ProcessingResult<LxEnvironmentInt> environmentUpdateResult =
                ModuleManager.setEnvironmentVariable(variableName, newValue);
            if (environmentUpdateResult == null || !environmentUpdateResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot proceed because environment variable [" + variableName + "] could not be updated.", false);

            LogOutputModule.getInstance().printCommandOutput("Environment variable [" + variableName + "] was updated. Use [$ rb-modules] to rebuild modules.\n");

            EnvironmentInspectorTool.printVariableDetail(variableName);

            return ProcessingResult.successWithoutOutput(LogStatus.INFO,
                "Environment variable [" + variableName + "] was updated.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while editing environment variable.", e);
        }
    }

    // prompt loop for the variable name; returns data=null on user
    // decline ("quit") so the caller can report termination without an
    // error result
    private ProcessingResult<String> promptForVariableName(
        Scanner scanner
    ) {
        try {
            // lazy scanner validation: the name prompt is only reached
            // when the "name" arg was not supplied
            if (!validateInputArgs(scanner))
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot proceed because the environment variable name could not be read.");

            while (true) {
                LogOutputModule.getInstance().printCommandOutput("Enter the environment variable name:\n");

                ProcessingResult<String> variableNameInputResult = readInputLine(scanner);
                if (!variableNameInputResult.getSuccess())
                    return ProcessingResult.error(LogStatus.ERROR,
                        "Cannot proceed because the environment variable name could not be read.");

                String variableNameInput = variableNameInputResult.getData().trim();
                if (variableNameInput.equals("quit")) {
                    LogOutputModule.getInstance().printCommandOutput("Terminated.\n");
                    return ProcessingResult.success(LogStatus.INFO,
                        "Environment variable editing was terminated by the user.", null);
                }

                if (variableNameInput.isEmpty()) {
                    LogOutputModule.getInstance().printCommandOutput("Environment variable name cannot be empty.\n");
                    continue;
                }

                return ProcessingResult.success(LogStatus.INFO,
                    "Environment variable name was read.", variableNameInput);
            }
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while prompting for the environment variable name.", e);
        }
    }

    // reads one declared arg from the invocation map; null/blank means
    // "not supplied" and the interactive prompt collects it instead.
    // For ARG_VALUE the raw value is returned to the caller only — it is
    // never written to any log or message.
    private String fetchSuppliedArgument(
        TerminalCommandInvocation invocation,
        String argumentName
    ) {
        try {
            if (invocation == null)
                return null;

            String value = invocation.fetchArguments().get(argumentName);
            if (value == null)
                return null;

            if (ARG_NAME.equals(argumentName)) {
                value = value.trim();
                if (value.isEmpty())
                    return null;
            }
            else if (value.isEmpty()) {
                return null;
            }

            return value;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while reading the supplied environment variable argument [" + argumentName + "].", e);
            return null;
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
    // "$ env-edit" (or a partial arg set) prompts for the missing pieces
    // on stdin
    @Override
    public boolean fetchInteractiveInput() {
        return true;
    }

    // c-05 secret input lane: true only while the VALUE prompt's answer
    // is awaited — the name prompt stays on the ordinary line path
    @Override
    public boolean fetchSecretInputExpected() {
        return this.secretInputExpected;
    }

    @Override
    public void consumeSecretInputExpected() {
        this.secretInputExpected = false;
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
            "environment variable name to edit; when omitted the command prompts interactively",
            "MY_VARIABLE"
        ));
        args.add(new TerminalCommandArgSpec(
            ARG_VALUE,
            null,
            false,
            true,
            true,
            "new value for the variable; SENSITIVE — masked in approval prompts, --help output and session captures; when omitted the command prompts interactively",
            "***"
        ));

        ArrayList<String> examples = new ArrayList<>();
        examples.add("$ env-edit MY_VARIABLE");
        examples.add("$ env-edit MY_VARIABLE new-value");
        examples.add("$ env-edit");

        ArrayList<String> notes = new ArrayList<>();
        notes.add("The value argument is sensitive: its value is never logged or echoed and is masked everywhere the terminal renders supplied arguments.");
        notes.add("Use [$ rb-modules] afterwards to rebuild modules with the new value.");

        return TerminalCommandDocs.of(
            "Modules & secrets management",
            "edits a runtime environment variable value.",
            "Sets a new value for an existing environment variable. The optional name/value arguments pre-fill the interactive prompts; anything still missing is asked on stdin. The variable must already exist.",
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
