package io.github.dp3510.core.terminal;
// java
import java.io.InputStream;
import java.util.Locale;
import java.util.Map;
import java.util.Scanner;
import java.util.concurrent.ConcurrentHashMap;
// mvn
// own
import io.github.dp3510.core.interfaces.LxCommandControllerInt;
import io.github.dp3510.core.interfaces.LxCommandInt;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.setters.CommandSetter;
import io.github.dp3510.core.terminal.tools.ConsoleController;
import io.github.dp3510.core.terminal.tools.InterruptibleInputStream;
import io.github.dp3510.core.terminal.tools.TerminalInputStream;
import io.github.dp3510.core.tools.debugging.FileLoggingController;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class Terminal {

    // VARIABLES
    private static final String INPUT_PROMPT = "> ";

    private final Map<String, LxCommandInt> COMMAND_PER_CLASS_MAP;
    private final LxCommandControllerInt COMMAND_CONTROLLER;
    private final boolean daemonThread;

    private ConsoleController consoleController;
    private volatile boolean terminalEnabled;
    private Thread terminalThread;
    private Scanner terminalScanner;
    private InputStream terminalInputStream;

    // CONSTRUCTORS
    @SuppressWarnings("this-escape")
    public Terminal() {
        this(false);
    }

    @SuppressWarnings("this-escape")
    public Terminal(
        boolean daemonThread
    ) {
        this(daemonThread, new TerminalCommandController(daemonThread));
    }

    @SuppressWarnings("this-escape")
    public Terminal(
        boolean daemonThread,
        LxCommandControllerInt commandController
    ) {
        COMMAND_PER_CLASS_MAP = new ConcurrentHashMap<>();
        COMMAND_CONTROLLER = commandController == null ? new TerminalCommandController(daemonThread) : commandController;
        this.daemonThread = daemonThread;

        consoleController = null;
        terminalEnabled = false;
        terminalThread = null;
        terminalScanner = null;
        terminalInputStream = null;

        CommandSetter commandSetter = new CommandSetter();
        commandSetter.setBuildInCommands(this);
    }

    // GETTERS
    public ConsoleController fetchConsoleController() { return this.consoleController; }
    public boolean fetchTerminalEnabled() { return this.terminalEnabled; }
    public LxCommandControllerInt fetchCommandController() { return this.COMMAND_CONTROLLER; }

    void setConsoleController(
        ConsoleController consoleController
    ) {
        this.consoleController = consoleController;
    }

    // VALIDATORS
    private boolean validateInputArgs(
        String commandName
    ) {
        try {
            if (commandName == null || commandName.trim().isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [commandName] is null or empty.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating input arguments.", e);
            return false;
        }
    }

    // OTHER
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

    public ProcessingResult<Boolean> invokeCommand(
        String commandName
    ) {
        try {
            if (!validateInputArgs(commandName))
                return ProcessingResult.error(LogStatus.ERROR, "Invalid input arguments.");

            String normalizedCommandName = normalizeCommandName(commandName);

            LxCommandInt command = fetchCommand(normalizedCommandName);
            if (command == null)
                return ProcessingResult.error(LogStatus.WARNING, "The terminal command [" + normalizedCommandName + "] does not exist.");

            return COMMAND_CONTROLLER.startCommand(normalizedCommandName, command);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while invoking terminal command [" + commandName + "].", e);
        }
    }

    public ProcessingResult<Boolean> interruptActiveCommand() {
        try {
            return COMMAND_CONTROLLER.interruptActiveCommand();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while interrupting active terminal command.", e);
        }
    }

    public boolean hasActiveInputCommand() {
        return COMMAND_CONTROLLER.hasActiveInputCommand();
    }

    public synchronized void start() {
        if (terminalThread != null && terminalThread.isAlive())
            return;

        InputStream inputStream = System.in;

        if (this.consoleController != null) {
            inputStream = this.consoleController.fetchTerminalInputStream();
        }
        else {
            ConsoleController consoleController = new ConsoleController();
            ProcessingResult<ConsoleController> consoleControllerInstallResult = consoleController.processing();

            if (consoleControllerInstallResult.getSuccess()) {
                this.consoleController = consoleControllerInstallResult.getData();
                inputStream = this.consoleController.fetchTerminalInputStream();
            }
        }

        // the scanner source must be unblockable so stop() can end the read loop:
        // the console input stream is reopened for the session, while a plain
        // stream is wrapped into a poll-based interruptible one
        if (inputStream instanceof TerminalInputStream) {
            ((TerminalInputStream) inputStream).reopen();
        }
        else {
            inputStream = new InterruptibleInputStream(inputStream);
        }

        this.terminalInputStream = inputStream;
        terminalScanner = new Scanner(inputStream);
        ModuleManager.setScanner(new Scanner(COMMAND_CONTROLLER.fetchCommandInputStream()));

        terminalEnabled = true;
        terminalThread = new Thread(new Runnable() {
            @Override
            public void run() {
                processing();
            }
        });
        terminalThread.setName("terminal-thread");
        terminalThread.setDaemon(daemonThread);
        terminalThread.start();
    }

    public synchronized void stop() {
        terminalEnabled = false;

        // closing the session input stream wakes the blocked read so the
        // read loop can exit; the underlying console input stays open
        InputStream inputStream = this.terminalInputStream;
        if (inputStream != null) {
            try {
                inputStream.close();
            }
            catch (Exception e) {
                ProcessingResult.error(LogStatus.EXCEPTION, "Exception while closing terminal input stream.", e);
            }
        }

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

    // TOOLS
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

        Scanner scanner = terminalScanner;
        if (scanner == null) {
            ProcessingResult.error(LogStatus.ERROR, "Terminal scanner is null; the terminal thread will be stopped.");
            terminalEnabled = false;
            return;
        }

        while (terminalEnabled && !Thread.currentThread().isInterrupted()) {
            try {
                if (consoleController != null)
                    consoleController.setWaitingForCommand(true);
                else
                    System.out.print(INPUT_PROMPT);

                if (!scanner.hasNextLine()) {
                    ProcessingResult.error(LogStatus.ERROR, "Terminal input was closed; the terminal thread will be stopped.");
                    terminalEnabled = false;
                    break;
                }

                String input = scanner.nextLine();
                processTerminalInput(input);
            }
            catch (Exception e) {
                ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing terminal command.", e);
            }
        }
    }

    private void processTerminalInput(
        String input
    ) {
        try {
            if (input == null)
                return;

            String trimmedInput = input.trim();
            boolean activeInputCommand = COMMAND_CONTROLLER.hasActiveInputCommand();

            // every submitted line is mirrored into the terminal session capture file:
            // $-commands, interactive-command answers and invalid input are all user input
            String inputKind = null;
            if (trimmedInput.startsWith("$"))
                inputKind = "command";
            else if (activeInputCommand)
                inputKind = "command-answer";
            else
                inputKind = "invalid";

            FileLoggingController fileLoggingController = ModuleManager.getFileLoggingController();
            if (fileLoggingController != null)
                fileLoggingController.recordTerminalSessionInput(input, inputKind);

            if (trimmedInput.startsWith("$")) {
                invokeCommand(trimmedInput);
                return;
            }

            if (activeInputCommand) {
                COMMAND_CONTROLLER.writeCommandInput(input);
                return;
            }

            if (trimmedInput.isEmpty())
                System.out.println("Input is empty.");
            else
                System.out.println("Input must start with [$] to invoke a terminal command.");
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing terminal input.", e);
        }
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
}
