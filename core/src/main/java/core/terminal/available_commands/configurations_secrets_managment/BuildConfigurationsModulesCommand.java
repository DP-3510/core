package core.terminal.available_commands.configurations_secrets_managment;
// java
import java.util.LinkedHashMap;
// mvn
// own
import core.builders.ModuleBuilderController;
import core.configs.FileLoggingConfigurations;
import core.main.ModuleManager;
import core.tools.debugging.FileLoggingController;
import core.interfaces.LxNonInteractiveCommandInt;
import core.tools.Output;
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;

public class BuildConfigurationsModulesCommand implements LxNonInteractiveCommandInt {

    @Override
    public void processing() {
        try {
            ModuleBuilderController moduleBuilderController = new ModuleBuilderController();

            FileLoggingConfigurations previousFileLoggingConfigurations = ModuleManager.getFileLoggingConfigurations();

            ProcessingResult<Boolean> basicConfigurationsResult = moduleBuilderController.buildBasicConfigModulesWithResult();
            ProcessingResult<Boolean> additionalConfigurationsResult = moduleBuilderController.buildAdditionalConfigModulesWithResult();

            if (basicConfigurationsResult.getSuccess() && additionalConfigurationsResult.getSuccess()) {
                restartFileLoggingIfNeeded(previousFileLoggingConfigurations, ModuleManager.getFileLoggingConfigurations());
                LinkedHashMap<String, Object> outputRows = new LinkedHashMap<>();
                outputRows.put("CONFIGURATION_MODULES", Output.OutputStatus.LOADED);
                Output.printSection("Configuration modules rebuild", outputRows);
            }
            else {
                ProcessingResult.error(LogStatus.ERROR, "Configuration modules rebuild failed. File logging was not restarted.");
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
