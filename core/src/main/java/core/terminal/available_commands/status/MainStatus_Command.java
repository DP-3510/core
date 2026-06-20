package core.terminal.available_commands.status;
// java
// spring
// own
import core.interfaces.Command_Int;
import core.configs.*;

public class MainStatus_Command implements Command_Int {
    @Override
    public void processing() {
        String rowTemplate = "%-40s [%s]\n";

        StringBuilder sb = new StringBuilder();
        
        sb.append(String.format(rowTemplate, "CORE_VERSION:", Main_Configurations.CORE_VERSION));
        sb.append(String.format(rowTemplate, "CORE_AUTO_START:", Main_Configurations.CORE_AUTO_START));
        sb.append("\n");

        sb.append(String.format(rowTemplate, "APP_NAME:", Main_Configurations.APP_NAME));
        sb.append(String.format(rowTemplate, "APP_VERSION:", Main_Configurations.APP_VERSION));
        sb.append(String.format(rowTemplate, "IS_APP_ACTIVE:", Main_Configurations.IS_APP_ACTIVE));
        
        System.out.println();
        System.out.print(sb.toString());
    }
}