package core.terminal.available_commands.status;
// own
import core.interfaces.Command_Int;
import core.configs.Debugging_Configurations;

public class DebuggingStatus_Command implements Command_Int {
    @Override
    public void processing() {
        String rowTemplate = "%-40s [%s]\n";
        StringBuilder sb = new StringBuilder();
        
        sb.append("Debugging configurations:\n");

        sb.append(String.format(rowTemplate, "TOGGLE_TIME_HOURS:", Debugging_Configurations.TOGGLE_TIME_HOURS));

        sb.append(String.format(rowTemplate, "SSL_ENABLED:", Debugging_Configurations.INFO_OUT_PUT));
        sb.append(String.format(rowTemplate, "SSL_CONTEXT_NAME:", Debugging_Configurations.WARNING_OUT_PUT));
        sb.append(String.format(rowTemplate, "TLS_VERSION:", Debugging_Configurations.ERROR_OUT_PUT));
        sb.append(String.format(rowTemplate, "mTLS_ENABLED:", Debugging_Configurations.EXCEPTION_OUT_PUT));
        
        System.out.println();
        System.out.print(sb.toString());
    }
}
