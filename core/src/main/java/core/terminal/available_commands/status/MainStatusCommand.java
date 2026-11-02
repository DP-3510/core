package core.terminal.available_commands.status;
// java
// mvn
// own
import core.interfaces.LxCommandInt;
import core.main.ModuleManager;
import core.configs.MainConfigurations;
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;

public class MainStatusCommand implements LxCommandInt {
    @Override
    public void processing() {
        try {
            String rowTemplate = "%-40s [%s]\n";
            StringBuilder sb = new StringBuilder();

            MainConfigurations mainConfigurations = ModuleManager.getMainConfigurations();

            sb.append("\n=== Main configurations ===\n\n");

            sb.append(String.format(rowTemplate, "CORE_VERSION:", mainConfigurations.CORE_VERSION));
            sb.append(String.format(rowTemplate, "CORE_AUTO_START:", mainConfigurations.CORE_AUTO_START));
            sb.append("\n");

            sb.append(String.format(rowTemplate, "IS_APP_ACTIVE:", mainConfigurations.IS_APP_ACTIVE));
            sb.append(String.format(rowTemplate, "APP_NAME:", mainConfigurations.APP_NAME));
            sb.append(String.format(rowTemplate, "APP_VERSION:", ModuleManager.getAppVersion()));
            sb.append("\n");

            System.out.print(sb.toString());
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while trying to processing [MainStatusCommand]", e);
        }
    }
}
