package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.util.LinkedHashMap;
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxNonInteractiveCommandInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.MainModule;
import io.github.dp3510.core.lifecycle.CoreLifecycleState;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class MainStatusCommand implements LxNonInteractiveCommandInt {
    @Override
    public void processing() {
        try {
            MainModule mainModule = ModuleManager.getMainModule();

            if (mainModule == null) {
                LinkedHashMap<String, Object> missingRows = new LinkedHashMap<>();
                missingRows.put("MAIN_MODULE", Output.OutputStatus.MISSING);
                Output.printSection("Main modules", missingRows);
                return;
            }

            LinkedHashMap<String, Object> coreRows = new LinkedHashMap<>();
            coreRows.put("CORE_VERSION", mainModule.CORE_VERSION);
            coreRows.put("MAIN_MODULE_CORE_AUTO_START", mainModule.CORE_AUTO_START);
            coreRows.put("CORE_STATE", ModuleManager.getCoreLifecycleStatus().getState());
            coreRows.put("CORE_STATE_MESSAGE", ModuleManager.getCoreLifecycleStatus().getMessage());

            LinkedHashMap<String, Object> applicationRows = new LinkedHashMap<>();
            applicationRows.put("MAIN_MODULE_IS_APP_ACTIVE", mainModule.IS_APP_ACTIVE);
            applicationRows.put("MAIN_MODULE_APP_NAME", mainModule.APP_NAME);
            applicationRows.put("APP_VERSION", ModuleManager.getAppVersion());

            LinkedHashMap<String, Object> moduleIntegrationRows = new LinkedHashMap<>();
            moduleIntegrationRows.put("CORE", fetchCoreStatus(ModuleManager.getCoreLifecycleStatus().getState()));
            moduleIntegrationRows.put("APPLICATION", mainModule.IS_APP_ACTIVE ? Output.OutputStatus.ACTIVE : Output.OutputStatus.INACTIVE);

            LinkedHashMap<String, Object> outputRows = new LinkedHashMap<>();
            outputRows.put("Module integration", moduleIntegrationRows);
            outputRows.put("Core", coreRows);
            outputRows.put("Application", applicationRows);

            Output.printSection("Main modules", outputRows);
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
