package io.github.dp3510.core.terminal.available_commands.configurations_secrets_managment;
// java
import java.util.LinkedHashMap;
// mvn
// own
import io.github.dp3510.core.builders.ModuleBuilderController;
import io.github.dp3510.core.configs.FileLoggingConfigurations;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.tools.debugging.FileLoggingController;
import io.github.dp3510.core.interfaces.LxNonInteractiveCommandInt;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class BuildConfigurationsModulesCommand implements LxNonInteractiveCommandInt {

    @Override
    public void processing() {
        try {
            ModuleBuilderController moduleBuilderController = new ModuleBuilderController();

            FileLoggingConfigurations previousFileLoggingConfigurations = ModuleManager.getFileLoggingConfigurations();

            ProcessingResult<Boolean> basicConfigurationsResult = moduleBuilderController.buildBasicConfigModulesWithResult();
            ProcessingResult<Boolean> additionalConfigurationsResult = moduleBuilderController.buildAdditionalConfigModulesWithResult();

            restartFileLoggingIfNeeded(previousFileLoggingConfigurations, ModuleManager.getFileLoggingConfigurations());

            if (basicConfigurationsResult.getSuccess() && additionalConfigurationsResult.getSuccess()) {
                LinkedHashMap<String, Object> outputRows = new LinkedHashMap<>();
                outputRows.put("CONFIGURATION_MODULES", Output.OutputStatus.LOADED);
                Output.printSection("Configuration modules rebuild", outputRows);
            }
            else {
                ProcessingResult.error(LogStatus.ERROR, "Configuration modules rebuild failed.");
                LinkedHashMap<String, Object> outputRows = new LinkedHashMap<>();
                outputRows.put("CONFIGURATION_MODULES", Output.OutputStatus.FAILED);
                Output.printSection("Configuration modules rebuild", outputRows);
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [BuildConfigurationsModulesCommand].", e);
        }
    }

    private void restartFileLoggingIfNeeded(
        FileLoggingConfigurations previousConfigurations,
        FileLoggingConfigurations currentConfigurations
    ) {
        try {
            if (currentConfigurations == null)
                return;
            if (previousConfigurations != null && previousConfigurations.hasSameSettings(currentConfigurations))
                return;

            FileLoggingController activeController = ModuleManager.getFileLoggingController();
            if (activeController != null &&
                activeController.isRunning() &&
                previousConfigurations != null &&
                previousConfigurations.hasSameLifecycleSettings(currentConfigurations) &&
                currentConfigurations.FILE_LOGGING_ENABLED
            ) {
                activeController.updateConfigurations(currentConfigurations);
                ProcessingResult.success(LogStatus.INFO, "File logging configurations were updated without restarting the run folder.", true);
                return;
            }

            if (activeController != null)
                activeController.stopWithResult();

            FileLoggingController replacementController = new FileLoggingController(currentConfigurations);
            ProcessingResult<Boolean> startResult = replacementController.startWithResult();
            if (!startResult.getSuccess()) {
                ProcessingResult.error(LogStatus.ERROR, "Cannot restart file logging after configuration rebuild.");
                return;
            }

            ModuleManager.setFileLoggingController(replacementController);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while restarting file logging after configuration rebuild.", e);
        }
    }
}
