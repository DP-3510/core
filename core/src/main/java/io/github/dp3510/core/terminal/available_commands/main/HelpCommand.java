package io.github.dp3510.core.terminal.available_commands.main;
// java
import java.util.ArrayList;
// mvn
// own
import io.github.dp3510.core.interfaces.LxNonInteractiveCommandInt;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.LogOutput;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class HelpCommand implements LxNonInteractiveCommandInt {
    
    private String commandText;

    public HelpCommand() {
        try {
            ArrayList<String> headers = new ArrayList<>();
            headers.add("Command");
            headers.add("Description");

            // main
            ArrayList<ArrayList<String>> mainRows = new ArrayList<>();
            mainRows.add(helpRow("[$ help]", "outputs all available commands."));
            mainRows.add(helpRow("[$ clear]", "clears terminal."));
            mainRows.add(helpRow("[$ gc]", "invokes the garbage collector and reports freed heap."));
            mainRows.add(helpRow("[$ start]", "sets business activity of application to true."));
            mainRows.add(helpRow("[$ stop]", "sets business activity of application to false."));
            mainRows.add(helpRow("[$ interrupt]", "interrupts active terminal command processing."));
            mainRows.add(helpRow("[$ terminate]", "stops application."));

            // status
            ArrayList<ArrayList<String>> statusRows = new ArrayList<>();
            statusRows.add(helpRow("[$ all-stats]", "outputs all configurations."));
            statusRows.add(helpRow("[$ main-stats]", "outputs main configurations."));
            statusRows.add(helpRow("[$ rtm-stats]", "outputs live core runtime status."));
            statusRows.add(helpRow("[$ dbg-stats]", "outputs debugging configurations."));
            statusRows.add(helpRow("[$ ntw-stats]", "outputs network configurations."));
            statusRows.add(helpRow("[$ vlt-stats]", "outputs vault configurations."));
            statusRows.add(helpRow("[$ cli-stats]", "outputs clients configurations."));
            statusRows.add(helpRow("[$ sec-stats]", "outputs secrets status."));
            statusRows.add(helpRow("[$ allsec-stats]", "outputs all loaded secrets."));
            statusRows.add(helpRow("[$ prf-stats]", "toggles the live performance metrics row."));
            statusRows.add(helpRow("[$ mod-stats]", "shows all keys in the additional modules map."));
            statusRows.add(helpRow("[$ log-audit]", "audits the core log files of the current or latest run."));

            // configurations & secrets management
            ArrayList<ArrayList<String>> managementRows = new ArrayList<>();
            managementRows.add(helpRow("[$ env]", "lists environment variables visible to core."));
            managementRows.add(helpRow("[$ env-var]", "inspects one environment variable in detail."));
            managementRows.add(helpRow("[$ env-edit]", "edits a runtime environment variable value."));
            managementRows.add(helpRow("[$ rb-tools]", "rebuilds tools used by core and the application."));
            managementRows.add(helpRow("[$ rb-config]", "rebuilds core configuration modules from environment."));
            managementRows.add(helpRow("[$ ld-ntw-sec]", "loads network secrets from environment or Vault."));
            managementRows.add(helpRow("[$ rm-sec]", "removes secrets from the secret manager."));

            StringBuilder sb = new StringBuilder();
            sb.append("\n=== CORE commands ===\n\n");
            sb.append(Output.formatTable("Main", headers, mainRows));
            sb.append(Output.formatTable("Status", headers, statusRows));
            sb.append(Output.formatTable("Configurations & secrets management", headers, managementRows));

            commandText = sb.toString();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [HelpCommand].", e);
        }
    }

    @Override
    public void processing() {
        LogOutput.printCommandOutput(commandText);
    }

    public String fetchCommandText() {
        return commandText;
    }

    private static ArrayList<String> helpRow(
        String command,
        String description
    ) {
        ArrayList<String> row = new ArrayList<>();
        row.add(command);
        row.add(description);
        return row;
    }
}
