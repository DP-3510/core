package io.github.dp3510.core.terminal.available_commands.modules_secrets_management;
// java
import java.util.LinkedHashMap;
// mvn
// own
import io.github.dp3510.core.builders.ModuleBuilderControllerModule;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.tools.debugging.FileLoggingControllerModule;
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// "$ rb-modules" — rebuilds core modules from the environment. Pure
// arg-map command: no declared args, never reads stdin, so it
// explicitly overrides fetchInteractiveInput() to false (the
// LxCommandInt default is true for backward compatibility — see
// contract-01). The printed section IS the command output; the
// returned result reports the combined basic+additional rebuild
// outcome for the && chain gate.
public class BuildModulesCommand implements LxCommandInt {

    // CONSTRUCTORS
    public BuildModulesCommand(

    ) {

    }

    // OTHER
    @Override
    public ProcessingResult<Boolean> processing(
        TerminalCommandInvocation invocation
    ) {
        try {
            ModuleBuilderControllerModule moduleBuilderController = new ModuleBuilderControllerModule();

            FileLoggingModule previousFileLoggingModule = ModuleManager.getFileLoggingModule();

            ProcessingResult<Boolean> basicModuleResult = moduleBuilderController.buildBasicModulesWithResult();
            ProcessingResult<Boolean> additionalModuleResult = moduleBuilderController.buildAdditionalModulesWithResult();

            restartFileLoggingIfNeeded(previousFileLoggingModule, ModuleManager.getFileLoggingModule());

            boolean rebuildSucceeded =
                isSuccessfulRebuild(basicModuleResult) &&
                isSuccessfulRebuild(additionalModuleResult);

            LinkedHashMap<String, Object> outputRows = new LinkedHashMap<>();
            outputRows.put("MODULES",
                rebuildSucceeded ? Output.OutputStatus.LOADED : Output.OutputStatus.FAILED);
            Output.printSection("Modules rebuild", outputRows);

            if (!rebuildSucceeded)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Modules rebuild failed.", false);

            return ProcessingResult.successWithoutOutput(LogStatus.INFO,
                "Core modules were rebuilt.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while processing [BuildModulesCommand].", e);
        }
    }

    // the single interactive-input slot is for commands that read stdin;
    // rb-modules never reads input and must not occupy it
    @Override
    public boolean fetchInteractiveInput() {
        return false;
    }

    @Override
    public TerminalCommandDocs fetchCommandDocs() {
        return TerminalCommandDocs.of(
            "Modules & secrets management",
            "rebuilds core modules from environment.",
            "Rebuilds the basic and additional core modules from the current environment (picking up changes made via [$ env-edit] or secret loading), restarts file logging when its settings changed, then prints the \"Modules rebuild\" section.",
            null,
            null,
            null
        );
    }

    // a rebuild step counts as succeeded only when the builder reported
    // success AND carried data=true — the same honest signal the &&
    // chain gate consumes
    private boolean isSuccessfulRebuild(
        ProcessingResult<Boolean> rebuildResult
    ) {
        try {
            return rebuildResult != null &&
                rebuildResult.getSuccess() &&
                Boolean.TRUE.equals(rebuildResult.getData());
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while evaluating the modules rebuild result.", e);
            return false;
        }
    }

    private void restartFileLoggingIfNeeded(
        FileLoggingModule previousModule,
        FileLoggingModule currentModule
    ) {
        try {
            if (currentModule == null)
                return;
            if (previousModule != null && previousModule.hasSameSettings(currentModule))
                return;

            FileLoggingControllerModule activeController = ModuleManager.getFileLoggingControllerModule();
            if (activeController != null &&
                activeController.isRunning() &&
                previousModule != null &&
                previousModule.hasSameLifecycleSettings(currentModule) &&
                currentModule.FILE_LOGGING_ENABLED
            ) {
                activeController.updateModule(currentModule);
                ProcessingResult.success(LogStatus.INFO, "File logging modules were updated without restarting the run folder.", true);
                return;
            }

            if (activeController != null)
                activeController.stop();

            FileLoggingControllerModule replacementController = new FileLoggingControllerModule(currentModule);
            ProcessingResult<Boolean> startResult = replacementController.start();
            if (!startResult.getSuccess()) {
                ProcessingResult.error(LogStatus.ERROR, "Cannot restart file logging after modules rebuild.");
                return;
            }

            ModuleManager.setFileLoggingControllerModule(replacementController);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while restarting file logging after modules rebuild.", e);
        }
    }
}
