package core.terminal;
// java
import java.util.LinkedHashMap;
import java.util.Scanner;
// mvn
// own
import core.interfaces.LxCommandInt;
import core.main.ModuleManager;
import core.setters.Command_Setter;
import core.terminal.tools.ConsoleController;
import core.tools.debugging.ProcessingResult;
import core.tools.debugging.ProcessingResult.LogStatus;

public class Terminal {

    private LinkedHashMap<String, LxCommandInt> COMMAND_PER_CLASS_MAP;
    private ConsoleController consoleController;
    private volatile boolean terminalEnabled;

    public Terminal() {
        COMMAND_PER_CLASS_MAP = new LinkedHashMap<>();
        consoleController = null;
        terminalEnabled = true;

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

        while(terminalEnabled) {
            try {
                if (consoleController != null)
                    consoleController.setWaitingForCommand(true);

                if (!ModuleManager.getScanner().hasNextLine()) {
                    ProcessingResult.error(LogStatus.ERROR, "Terminal input was closed, terminal thread will be stopped.");
                    terminalEnabled = false;
                    break;
                }

                String input = ModuleManager.getScanner().nextLine();

                if (consoleController != null)
                    consoleController.setWaitingForCommand(false);
            
                if (input != null && COMMAND_PER_CLASS_MAP.containsKey(input.toLowerCase())) {
                    COMMAND_PER_CLASS_MAP.get(input.toLowerCase()).processing();
                }
                else {
                    System.out.println("Input is empty or does not contain any existing command.");
                }
            }
            catch (Exception e) {
                ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing terminal command.", e);
            }            
        }
    }

    public void start() {
        if (ModuleManager.getScanner() == null)
            ModuleManager.setScanner(new Scanner(System.in));

        ConsoleController consoleController = new ConsoleController();
        ProcessingResult<ConsoleController> consoleControllerInstallResult = consoleController.processing();

        if (consoleControllerInstallResult.getSuccess()) {
            this.consoleController = consoleControllerInstallResult.getData();
            ModuleManager.setScanner(new Scanner(this.consoleController.fetchTerminalInputStream()));
        }

        Thread terminalThread = new Thread(this::processing);
        terminalThread.setName("terminal-thread");
        terminalThread.start();
    }

    public void stop() {
        terminalEnabled = false;
    }

    // GETTERS
    public ConsoleController fetchConsoleController() { return this.consoleController; }
    public boolean fetchTerminalEnabled() { return this.terminalEnabled; }
}