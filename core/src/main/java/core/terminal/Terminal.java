package core.terminal;
// java
import java.util.LinkedHashMap;
// own
import core.tools.Main_Tools;
import core.interfaces.Command_Int;
import core.terminal.available_commands.configurations_secrets_managment.*;
import core.terminal.available_commands.main.*;
import core.terminal.available_commands.status.*;

public class Terminal {
    public static LinkedHashMap<String, Command_Int> commandsPerClassMap; // is an a public var to allow upper layer create it`s own commands.

    private static void loadCommands() {
        commandsPerClassMap = new LinkedHashMap<>();
        // main
        commandsPerClassMap.put("help", new Help_Command());
        commandsPerClassMap.put("start", new Start_Command());
        commandsPerClassMap.put("stop", new Stop_Command());
        commandsPerClassMap.put("clear", new Clear_Command());
        commandsPerClassMap.put("exit", new Exit_Command());
        // status
        commandsPerClassMap.put("all-status", new AllStatus_Command());
        // main
        commandsPerClassMap.put("main-status", new MainStatus_Command());
        commandsPerClassMap.put("status", new MainStatus_Command());
        // debugging
        commandsPerClassMap.put("debugging-status", new DebuggingStatus_Command());
        commandsPerClassMap.put("dbg-status", new DebuggingStatus_Command());
        // network
        commandsPerClassMap.put("network-status", new NetworkStatus_Command());
        commandsPerClassMap.put("ntw-status", new NetworkStatus_Command());
        // infrastructure
        commandsPerClassMap.put("infrastructure-status", new InfrastructureStatus_Command());
        commandsPerClassMap.put("infr-status", new InfrastructureStatus_Command());
        // vault
        commandsPerClassMap.put("vault-status", new VaultStatus_Command());
        commandsPerClassMap.put("vlt-status", new VaultStatus_Command());
        // clients
        commandsPerClassMap.put("clients-status", new ClientsStatus_Command());
        commandsPerClassMap.put("clnts-status", new ClientsStatus_Command());
        commandsPerClassMap.put("clnt-status", new ClientsStatus_Command());
        // end points
        commandsPerClassMap.put("endpoints-status", new EndPointStatus_Command());
        // secrets
        commandsPerClassMap.put("all-secrets-status", new AllSecretsStatus_Command());
        commandsPerClassMap.put("secrets-status", new AllSecretsStatus_Command());
        commandsPerClassMap.put("src-status", new AllSecretsStatus_Command());
        // configurations & secrets managment
        commandsPerClassMap.put("rebuild-tools", new RebuildTools_Command());
        commandsPerClassMap.put("load-conf", new LoadConfigurations_Command());
        commandsPerClassMap.put("load-secrets", new LoadSecretsAnyWay_Command());        
        // test only
    }

    public static void processing() {
        loadCommands();
        while(true) {
            System.out.print("$ ");
            String input = Main_Tools.SCANNER.nextLine();
            
            if (input != null && commandsPerClassMap.containsKey(input)) {
                commandsPerClassMap.get(input).processing();
            }
            else {
                System.out.println("Input is null or empty or, doesn`t contain any exist command.");
            }
        }
    }
}
