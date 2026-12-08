package core.terminal.available_commands.status;
// java
import java.util.LinkedHashMap;
// mvn
// own
import core.interfaces.LxNonInteractiveCommandInt;
import core.main.ModuleManager;
import core.configs.MainConfigurations;
import core.lifecycle.CoreLifecycleState;
import core.tools.Output;
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;

public class MainStatusCommand implements LxNonInteractiveCommandInt {
    @Override
    public void processing() {
        try {
            MainConfigurations mainConfigurations = ModuleManager.getMainConfigurations();

            LinkedHashMap<String, Object> coreRows = new LinkedHashMap<>();
            coreRows.put("CORE_VERSION", mainConfigurations.CORE_VERSION);
            coreRows.put("CORE_AUTO_START", mainConfigurations.CORE_AUTO_START);
            coreRows.put("CORE_STATE", ModuleManager.getCoreLifecycleStatus().getState());
            coreRows.put("CORE_STATE_MESSAGE", ModuleManager.getCoreLifecycleStatus().getMessage());

            LinkedHashMap<String, Object> applicationRows = new LinkedHashMap<>();
            applicationRows.put("IS_APP_ACTIVE", mainConfigurations.IS_APP_ACTIVE);
            applicationRows.put("APP_NAME", mainConfigurations.APP_NAME);
            applicationRows.put("APP_VERSION", ModuleManager.getAppVersion());

            LinkedHashMap<String, Object> moduleIntegrationRows = new LinkedHashMap<>();
            moduleIntegrationRows.put("CORE", fetchCoreStatus(ModuleManager.getCoreLifecycleStatus().getState()));
            moduleIntegrationRows.put("APPLICATION", mainConfigurations.IS_APP_ACTIVE ? Output.OutputStatus.ACTIVE : Output.OutputStatus.INACTIVE);

            LinkedHashMap<String, Object> outputRows = new LinkedHashMap<>();
            outputRows.put("Module integration", moduleIntegrationRows);
            outputRows.put("Core", coreRows);
            outputRows.put("Application", applicationRows);

            Output.printSection("Main configurations", outputRows);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [MainStatusCommand].", e);
        }
    }

    private Output.OutputStatus fetchCoreStatus(
        CoreLifecycleState state
    ) {
        if (state == CoreLifecycleState.STARTED || state == CoreLifecycleState.BASIC_STARTED)
            return Output.OutputStatus.ACTIVE;
        if (state == CoreLifecycleState.FAILED)
            return Output.OutputStatus.FAILED;
        if (state == CoreLifecycleState.NOT_STARTED)
            return Output.OutputStatus.INACTIVE;

        return Output.OutputStatus.UNKNOWN;
    }
}
