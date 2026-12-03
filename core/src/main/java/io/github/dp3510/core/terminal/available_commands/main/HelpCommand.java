package io.github.dp3510.core.terminal.available_commands.main;
// java
import java.util.LinkedHashMap;
// mvn
// own
import io.github.dp3510.core.interfaces.LxCommandInt;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class HelpCommand implements LxCommandInt {
    
    private String commandText;

    public HelpCommand() {
        try {
            LinkedHashMap<String, Object> mainCommands = new LinkedHashMap<>();
            mainCommands.put("[$ help]", "outputs all available commands.");
            mainCommands.put("[$ clear]", "clears terminal.");
            mainCommands.put("[$ start]", "sets business activity of application to true.");
            mainCommands.put("[$ stop]", "sets business activity of application to false.");
            mainCommands.put("[$ terminate]", "stops application.");

            LinkedHashMap<String, Object> statusCommands = new LinkedHashMap<>();
            statusCommands.put("[$ all-stats]", "outputs all configurations.");
            statusCommands.put("[$ main-stats]", "outputs main configurations.");
            statusCommands.put("[$ stats]", "outputs main configurations.");
            statusCommands.put("[$ runtime-stats]", "outputs live core runtime status.");
            statusCommands.put("[$ run-stats]", "outputs live core runtime status.");
            statusCommands.put("[$ debugging-stats]", "outputs debugging configurations.");
            statusCommands.put("[$ dbg-stats]", "outputs debugging configurations.");
            statusCommands.put("[$ network-stats]", "outputs network configurations.");
            statusCommands.put("[$ ntw-stats]", "outputs network configurations.");
            statusCommands.put("[$ vault-stats]", "outputs vault configurations.");
            statusCommands.put("[$ vlt-stats]", "outputs vault configurations.");
            statusCommands.put("[$ clients-stats]", "outputs clients configurations.");
            statusCommands.put("[$ clnts-stats]", "outputs clients configurations.");
            statusCommands.put("[$ clnt-stats]", "outputs clients configurations.");
            statusCommands.put("[$ all-secrets-stats]", "outputs secrets status.");
            statusCommands.put("[$ secrets-stats]", "outputs secrets status.");
            statusCommands.put("[$ src-stats]", "outputs secrets status.");

            LinkedHashMap<String, Object> managementCommands = new LinkedHashMap<>();
            managementCommands.put("[$ rebuild-tools]", "rebuilds tools used by core and the application.");
            managementCommands.put("[$ rebuild-conf]", "builds all required configurations from the container env.");
            managementCommands.put("[$ add-modules-stats]", "shows all keys in the additional modules map.");
            managementCommands.put("[$ load-ntw-secrets]", "loads network secrets from env or Vault, depending on configurations.");
            managementCommands.put("[$ remove-secrets]", "removes secrets from the secret manager in the module manager.");

            LinkedHashMap<String, Object> commandGroups = new LinkedHashMap<>();
            commandGroups.put("Main", mainCommands);
            commandGroups.put("Status", statusCommands);
            commandGroups.put("Configurations & secrets management", managementCommands);

            commandText = Output.formatSection("CORE commands", commandGroups);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [HelpCommand].", e);
        }
    }

    @Override
    public void processing() {
        System.out.print(commandText);
    }

    public String fetchCommandText() {
        return commandText;
    }
}
