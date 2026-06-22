package core.terminal;
// java
import java.util.LinkedHashMap;
// spring
// own
import core.tools.Main_Tools;
import core.interfaces.Command_Int;
import core.terminal.available_commands.configurations_secrets_managment.*;
import core.terminal.available_commands.main.*;
import core.terminal.available_commands.status.*;

public class Terminal {
    private static LinkedHashMap<String, Command_Int> COMMAND_PER_CLASS_MAP; 

    public static Command_Int fetchCommand(String commandName) {
        if (commandName == null || commandName.isEmpty())
            return null;
        
        if (!COMMAND_PER_CLASS_MAP.containsKey(commandName))
            return null;

        return COMMAND_PER_CLASS_MAP.get(commandName);
    }

    public static void placeCommand(String commandName, Command_Int implementation) {
        if (commandName == null || commandName.isEmpty())
            return;
        if (implementation == null)
            return;
        
        if (COMMAND_PER_CLASS_MAP.containsKey(commandName))
            return;

        COMMAND_PER_CLASS_MAP.put(commandName, implementation);
    }

    public static void replaceCommand(String commandName, Command_Int implementation) {
        if (commandName == null || commandName.isEmpty())
            return;
        if (implementation == null)
            return;

        if (COMMAND_PER_CLASS_MAP.containsKey(commandName)) {
            COMMAND_PER_CLASS_MAP.remove(commandName);
            COMMAND_PER_CLASS_MAP.put(commandName, implementation);
        }
    }

    public static void removeCommand(String commandName) {
        if (commandName == null || commandName.isEmpty())
            return;
        if (!COMMAND_PER_CLASS_MAP.containsKey(commandName))
            return;

        COMMAND_PER_CLASS_MAP.remove(commandName);
    }

    public static void setBuildInCommands() {
        COMMAND_PER_CLASS_MAP = new LinkedHashMap<>();
        // main
        COMMAND_PER_CLASS_MAP.put("help", new Help_Command());
        COMMAND_PER_CLASS_MAP.put("start", new Start_Command());
        COMMAND_PER_CLASS_MAP.put("stop", new Stop_Command());
        COMMAND_PER_CLASS_MAP.put("clear", new Clear_Command());
        COMMAND_PER_CLASS_MAP.put("exit", new Exit_Command());
        // status
        COMMAND_PER_CLASS_MAP.put("all-status", new AllStatus_Command());
        // main
        COMMAND_PER_CLASS_MAP.put("main-status", new MainStatus_Command());
        COMMAND_PER_CLASS_MAP.put("status", new MainStatus_Command());
        // debugging
        COMMAND_PER_CLASS_MAP.put("debugging-status", new DebuggingStatus_Command());
        COMMAND_PER_CLASS_MAP.put("dbg-status", new DebuggingStatus_Command());
        // network
        COMMAND_PER_CLASS_MAP.put("network-status", new NetworkStatus_Command());
        COMMAND_PER_CLASS_MAP.put("ntw-status", new NetworkStatus_Command());
        // infrastructure
        COMMAND_PER_CLASS_MAP.put("infrastructure-status", new InfrastructureStatus_Command());
        COMMAND_PER_CLASS_MAP.put("infr-status", new InfrastructureStatus_Command());
        // vault
        COMMAND_PER_CLASS_MAP.put("vault-status", new VaultStatus_Command());
        COMMAND_PER_CLASS_MAP.put("vlt-status", new VaultStatus_Command());
        // clients
        COMMAND_PER_CLASS_MAP.put("clients-status", new ClientsStatus_Command());
        COMMAND_PER_CLASS_MAP.put("clnts-status", new ClientsStatus_Command());
        COMMAND_PER_CLASS_MAP.put("clnt-status", new ClientsStatus_Command());
        // end points
        COMMAND_PER_CLASS_MAP.put("endpoints-status", new EndPointStatus_Command());
        // secrets
        COMMAND_PER_CLASS_MAP.put("all-secrets-status", new AllSecretsStatus_Command());
        COMMAND_PER_CLASS_MAP.put("secrets-status", new AllSecretsStatus_Command());
        COMMAND_PER_CLASS_MAP.put("src-status", new AllSecretsStatus_Command());
        // configurations & secrets managment
        COMMAND_PER_CLASS_MAP.put("rebuild-tools", new RebuildTools_Command());
        COMMAND_PER_CLASS_MAP.put("load-conf", new LoadConfigurations_Command());
        COMMAND_PER_CLASS_MAP.put("load-secrets", new LoadSecretsAnyWay_Command());        
        // test only
    }

    private static void processing() {
        if (COMMAND_PER_CLASS_MAP == null)
            setBuildInCommands();
        

        while(true) {
            System.out.print("$ ");
            String input = Main_Tools.SCANNER.nextLine();
            
            if (input != null && COMMAND_PER_CLASS_MAP.containsKey(input.toLowerCase())) {
                COMMAND_PER_CLASS_MAP.get(input.toLowerCase()).processing();
            }
            else {
                System.out.println("Input is null or empty or, doesn`t contain any exist command.");
            }
        }
    }

    public static void start() {
        Thread terminalThread = new Thread(Terminal::processing);
        terminalThread.setName("terminal-thread");
        terminalThread.start();
    }
}
