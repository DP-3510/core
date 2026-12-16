package io.github.dp3510.core.terminal.available_commands.main;
// java
import java.util.LinkedHashMap;
// mvn
// own
import io.github.dp3510.core.interfaces.lifecycle.LxAppActivityInt;
import io.github.dp3510.core.interfaces.commands.LxNonInteractiveCommandInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.MainModule;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class StartCommand implements LxNonInteractiveCommandInt {
    @Override
    public void processing() {
        try {
            boolean activated = requestActivation();

            if (!activated) {
                ProcessingResult.error(LogStatus.ERROR, "Cannot activate the application because the MAIN_MODULE module is not available.");
                return;
            }

            LinkedHashMap<String, Object> outputRows = new LinkedHashMap<>();
            outputRows.put("APPLICATION", Output.OutputStatus.ACTIVE);
            Output.printSection("Business activity", outputRows);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [StartCommand].", e);
        }
    }

    private boolean requestActivation() {
        try {
            LxAppActivityInt appActivity = ModuleManager.getAppActivity();

            if (appActivity != null) {
                ProcessingResult<Boolean> activationResult = appActivity.requestActivation();

                if (activationResult != null && activationResult.getSuccess())
                    return true;
            }

            // fallback: direct flag write; the app-activity watchdog propagates it
            MainModule mainModule = ModuleManager.getMainModule();

            if (mainModule == null)
                return false;

            mainModule.IS_APP_ACTIVE = true;
            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while requesting app activation.", e);
            return false;
        }
    }
}
