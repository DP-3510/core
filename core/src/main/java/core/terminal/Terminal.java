package core.terminal;
// java
import java.util.LinkedHashMap;
import java.util.Scanner;
// mvn
// own
import core.interfaces.LxCommandInt;
import core.main.ModuleManager;
import core.setters.Command_Setter;
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;

public class Terminal {
    
    private LinkedHashMap<String, LxCommandInt> COMMAND_PER_CLASS_MAP;

    public Terminal() {
        COMMAND_PER_CLASS_MAP = new LinkedHashMap<>();
        Command_Setter commandSetter = new Command_Setter();
        commandSetter.setBuildInCommands(this);
    }

    public LxCommandInt fetchCommand(String commandName) {
        if (commandName == null || commandName.isEmpty())
            return null;
        
        if (!COMMAND_PER_CLASS_MAP.containsKey(commandName))
            return null;

        return COMMAND_PER_CLASS_MAP.get(commandName);
    }

    public void placeCommand(String commandName, LxCommandInt implementation) {
        if (commandName == null || commandName.isEmpty())
            return;
        if (implementation == null)
            return;
        
        if (COMMAND_PER_CLASS_MAP.containsKey(commandName))
            return;

        COMMAND_PER_CLASS_MAP.put(commandName, implementation);
    }

    public void replaceCommand(String commandName, LxCommandInt implementation) {
        if (commandName == null || commandName.isEmpty())
            return;
        if (implementation == null)
            return;

        if (COMMAND_PER_CLASS_MAP.containsKey(commandName)) {
            COMMAND_PER_CLASS_MAP.remove(commandName);
            COMMAND_PER_CLASS_MAP.put(commandName, implementation);
        }
    }

    public void removeCommand(String commandName) {
        if (commandName == null || commandName.isEmpty())
            return;
        if (!COMMAND_PER_CLASS_MAP.containsKey(commandName))
            return;

        COMMAND_PER_CLASS_MAP.remove(commandName);
    }

    private void processing() {
        try {
            Thread.sleep(500);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, 
                "Exception while placing terminal thread on sleep for 5 sec.", e);        
        }
        
        System.out.print("Terminal enabled.");
        System.out.println("");

        while(true) {
            try {
                String input = ModuleManager.getScanner().nextLine();
            
                if (input != null && COMMAND_PER_CLASS_MAP.containsKey(input.toLowerCase())) {
                    COMMAND_PER_CLASS_MAP.get(input.toLowerCase()).processing();
                }
                else {
                    System.out.println("Input is null or empty or, doesn`t contain any exist command.");
                }
            }
            catch (Exception e) {
                ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing command", e);
            }            
        }
    }

    public void start() {
        if (ModuleManager.getScanner() == null)
            ModuleManager.setScanner(new Scanner(System.in));
        
        Thread terminalThread = new Thread(this::processing);
        terminalThread.setName("terminal-thread");
        terminalThread.start();
    }
}