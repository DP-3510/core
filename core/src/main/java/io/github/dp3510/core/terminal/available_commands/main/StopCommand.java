package io.github.dp3510.core.terminal.available_commands.main;
// java
import java.util.LinkedHashMap;
// mvn
// own
import io.github.dp3510.core.interfaces.lifecycle.LxAppActivityInt;
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.MainModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// "$ stop" — sets business activity of the application to false via the
// app-activity module, falling back to a direct MAIN_MODULE flag write
// (the app-activity watchdog propagates it). Arg-less and never reads
// stdin, so it explicitly overrides fetchInteractiveInput() to false
// (the LxCommandInt default is false since 2.0.0).
// The printed "Business activity" section IS the command
// output, so the returned result is a quiet success that only feeds the
// && chain gate.
public class StopCommand implements LxCommandInt {

    @Override
    public ProcessingResult<Boolean> processing(
        TerminalCommandInvocation invocation
    ) {
        try {
            boolean deactivated = requestDeactivation();

            if (!deactivated)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot deactivate the application because the MAIN_MODULE module is not available.", false);

            LinkedHashMap<String, Object> outputRows = new LinkedHashMap<>();
            outputRows.put("APPLICATION", Output.OutputStatus.INACTIVE);
            Output.printSection(LayerOutput.resolveCommand(this), "Business activity", outputRows);

            return ProcessingResult.successWithoutOutput(LogStatus.INFO,
                "The application business activity was deactivated.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [StopCommand].", e);
        }
    }

    // the single interactive-input slot is for commands that read stdin;
    // stop is a pure arg-map command and must not occupy it
    @Override
    public boolean fetchInteractiveInput() {
        return false;
    }

    @Override
    public TerminalCommandDocs fetchCommandDocs() {
        return TerminalCommandDocs.of(
            "Main",
            "sets business activity of application to false.",
            "Requests application deactivation through the app-activity module (falling back to a direct MAIN_MODULE flag write) and prints the \"Business activity\" section. Every section and table title is styled by the owning layer.",
            null,
            null,
            null
        );
    }

    private boolean requestDeactivation() {
        try {
            LxAppActivityInt appActivity = ModuleManager.getAppActivity();

            if (appActivity != null) {
                ProcessingResult<Boolean> deactivationResult = appActivity.requestDeactivation("$ stop command");

                if (deactivationResult != null && deactivationResult.getSuccess())
                    return true;
            }

            // fallback: direct flag write; the app-activity watchdog propagates it
            MainModule mainModule = ModuleManager.getMainModule();

            if (mainModule == null)
                return false;

            mainModule.IS_APP_ACTIVE = false;
            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while requesting app deactivation.", e);
            return false;
        }
    }
}
