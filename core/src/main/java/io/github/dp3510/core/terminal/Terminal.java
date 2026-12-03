package io.github.dp3510.core.terminal;
// java
import java.util.Locale;
import java.util.Map;
import java.util.Scanner;
import java.util.concurrent.ConcurrentHashMap;
// mvn
// own
import io.github.dp3510.core.interfaces.LxCommandInt;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.setters.CommandSetter;
import io.github.dp3510.core.terminal.tools.ConsoleController;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class Terminal {

    private final Map<String, LxCommandInt> COMMAND_PER_CLASS_MAP;
    private ConsoleController consoleController;
    private volatile boolean terminalEnabled;
    private Thread terminalThread;
    private final boolean daemonThread;

    @SuppressWarnings("this-escape")
    public Terminal() {
        this(false);
    }

    @SuppressWarnings("this-escape")
    public Terminal(
        boolean daemonThread
    ) {
        COMMAND_PER_CLASS_MAP = new ConcurrentHashMap<>();
        consoleController = null;
        terminalEnabled = false;
        terminalThread = null;
        this.daemonThread = daemonThread;

        CommandSetter commandSetter = new CommandSetter();
        commandSetter.setBuildInCommands(this);
    }

    private String normalizeCommandName(
        String commandName
    ) {
        if (commandName == null)
            return null;

        String normalized = commandName.trim().toLowerCase(Locale.ROOT);
        if (normalized.isEmpty())
            return null;

        return normalized;
    }

    public LxCommandInt fetchCommand(String commandName) {
        String normalizedCommandName = normalizeCommandName(commandName);
        if (normalizedCommandName == null)
            return null;

        return COMMAND_PER_CLASS_MAP.get(normalizedCommandName);
    }

    public void placeCommand(String commandName, LxCommandInt implementation) {
        String normalizedCommandName = normalizeCommandName(commandName);
        if (normalizedCommandName == null || implementation == null)
            return;

        COMMAND_PER_CLASS_MAP.putIfAbsent(normalizedCommandName, implementation);
    }

    public void replaceCommand(String commandName, LxCommandInt implementation) {
        String normalizedCommandName = normalizeCommandName(commandName);
        if (normalizedCommandName == null || implementation == null)
            return;

        COMMAND_PER_CLASS_MAP.replace(normalizedCommandName, implementation);
    }

    public void removeCommand(String commandName) {
        String normalizedCommandName = normalizeCommandName(commandName);
        if (normalizedCommandName == null)
            return;

        COMMAND_PER_CLASS_MAP.remove(normalizedCommandName);
    }

    private void processing() {
        try {
            Thread.sleep(500);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            terminalEnabled = false;
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while placing terminal thread on sleep for 500 ms.", e);
            return;
        }

        System.out.println("Terminal enabled.");

        while (terminalEnabled && !Thread.currentThread().isInterrupted()) {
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

    public synchronized void start() {
        if (terminalThread != null && terminalThread.isAlive())
            return;

        if (ModuleManager.getScanner() == null)
            ModuleManager.setScanner(new Scanner(System.in));

        ConsoleController consoleController = new ConsoleController();
        ProcessingResult<ConsoleController> consoleControllerInstallResult = consoleController.processing();

        if (consoleControllerInstallResult.getSuccess()) {
            this.consoleController = consoleControllerInstallResult.getData();
            ModuleManager.setScanner(new Scanner(this.consoleController.fetchTerminalInputStream()));
        }

        terminalEnabled = true;
        terminalThread = new Thread(this::processing);
        terminalThread.setName("terminal-thread");
        terminalThread.setDaemon(daemonThread);
        terminalThread.start();
    }

    public synchronized void stop() {
        terminalEnabled = false;

        if (terminalThread != null)
            terminalThread.interrupt();
    }

    public boolean stopAndWait(
        long timeoutMs
    ) {
        stop();

        Thread thread = terminalThread;
        if (thread == null)
            return true;

        try {
            thread.join(Math.max(0, timeoutMs));
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }

        return !thread.isAlive();
    }

    // GETTERS
    public ConsoleController fetchConsoleController() { return this.consoleController; }
    public boolean fetchTerminalEnabled() { return this.terminalEnabled; }
}
