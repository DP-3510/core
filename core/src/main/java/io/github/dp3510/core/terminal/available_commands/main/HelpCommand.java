package io.github.dp3510.core.terminal.available_commands.main;
// java
import java.util.ArrayList;
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxNonInteractiveCommandInt;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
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
            statusRows.add(helpRow("[$ all-stats]", "outputs all modules."));
            statusRows.add(helpRow("[$ main-stats]", "outputs main modules."));
            statusRows.add(helpRow("[$ rtm-stats]", "outputs live core runtime status."));
            statusRows.add(helpRow("[$ dbg-stats]", "outputs debugging modules."));
            statusRows.add(helpRow("[$ ntw-stats]", "outputs network modules."));
            statusRows.add(helpRow("[$ vlt-stats]", "outputs vault modules."));
            statusRows.add(helpRow("[$ cli-stats]", "outputs clients modules."));
            statusRows.add(helpRow("[$ sec-stats]", "outputs secrets status."));
            statusRows.add(helpRow("[$ allsec-stats]", "outputs all loaded secrets."));
            statusRows.add(helpRow("[$ prf-stats]", "toggles the live performance metrics row."));
            statusRows.add(helpRow("[$ mod-stats]", "shows all keys in the additional modules map."));
            statusRows.add(helpRow("[$ exe-stats]", "outputs execution metrics stats."));
            statusRows.add(helpRow("[$ exe-status]", "outputs live execution workload states."));
            statusRows.add(helpRow("[$ log-sessions]", "lists auditable root log-session directories."));
            statusRows.add(helpRow("[$ log-audit]", "interactively picks a log session and audits its log files."));

            // modules & secrets management
            ArrayList<ArrayList<String>> managementRows = new ArrayList<>();
            managementRows.add(helpRow("[$ env]", "lists environment variables visible to core."));
            managementRows.add(helpRow("[$ env-var]", "inspects one environment variable in detail."));
            managementRows.add(helpRow("[$ env-edit]", "edits a runtime environment variable value."));
            managementRows.add(helpRow("[$ rb-tools]", "rebuilds tools used by core and the application."));
            managementRows.add(helpRow("[$ rb-modules]", "rebuilds core modules from environment."));
            managementRows.add(helpRow("[$ ld-ntw-sec]", "loads network secrets from environment or Vault."));
            managementRows.add(helpRow("[$ rm-sec]", "removes secrets from the secret manager."));

            StringBuilder sb = new StringBuilder();
            sb.append("\n=== CORE commands ===\n\n");
            sb.append(Output.formatTable("Main", headers, mainRows));
            sb.append(Output.formatTable("Status", headers, statusRows));
            sb.append(Output.formatTable("Modules & secrets management", headers, managementRows));

            commandText = sb.toString();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [HelpCommand].", e);
        }
    }

    @Override
    public void processing() {
        LogOutputModule.getInstance().printCommandOutput(commandText);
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
