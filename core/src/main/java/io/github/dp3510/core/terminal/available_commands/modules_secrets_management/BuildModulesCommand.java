package io.github.dp3510.core.terminal.available_commands.modules_secrets_management;
// java
import java.util.LinkedHashMap;
// mvn
// own
import io.github.dp3510.core.builders.ModuleBuilderControllerModule;
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.tools.debugging.FileLoggingControllerModule;
import io.github.dp3510.core.interfaces.commands.LxNonInteractiveCommandInt;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class BuildModulesCommand implements LxNonInteractiveCommandInt {

    @Override
    public void processing() {
        try {
            ModuleBuilderControllerModule moduleBuilderController = new ModuleBuilderControllerModule();

            FileLoggingModule previousFileLoggingModule = ModuleManager.getFileLoggingModule();

            ProcessingResult<Boolean> basicModuleResult = moduleBuilderController.buildBasicModulesWithResult();
            ProcessingResult<Boolean> additionalModuleResult = moduleBuilderController.buildAdditionalModulesWithResult();

            restartFileLoggingIfNeeded(previousFileLoggingModule, ModuleManager.getFileLoggingModule());

            if (basicModuleResult.getSuccess() && additionalModuleResult.getSuccess()) {
                LinkedHashMap<String, Object> outputRows = new LinkedHashMap<>();
                outputRows.put("MODULES", Output.OutputStatus.LOADED);
                Output.printSection("Modules rebuild", outputRows);
            }
            else {
                ProcessingResult.error(LogStatus.ERROR, "Modules rebuild failed.");
                LinkedHashMap<String, Object> outputRows = new LinkedHashMap<>();
                outputRows.put("MODULES", Output.OutputStatus.FAILED);
                Output.printSection("Modules rebuild", outputRows);
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [BuildModulesCommand].", e);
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
