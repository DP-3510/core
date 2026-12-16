package io.github.dp3510.core.terminal;
// java
import java.util.Scanner;
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxCommandControllerInt;
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.interfaces.commands.LxInterruptibleCommandInt;
import io.github.dp3510.core.interfaces.commands.LxNonInteractiveCommandInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.terminal.tools.CommandInputStreamModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class TerminalCommandControllerModule implements LxCommandControllerInt {

    // VARIABLES
    private final Object COMMAND_LOCK;
    private final CommandInputStreamModule COMMAND_INPUT_STREAM;
    private final boolean daemonThreads;

    private Thread activeInputCommandThread;
    private String activeInputCommandName;
    private LxCommandInt activeInputCommand;

    // CONSTRUCTORS
    public TerminalCommandControllerModule() {
        this(false);
    }

    public TerminalCommandControllerModule(
        boolean daemonThreads
    ) {
        this.COMMAND_LOCK = new Object();
        this.COMMAND_INPUT_STREAM = new CommandInputStreamModule();
        this.daemonThreads = daemonThreads;

        this.activeInputCommandThread = null;
        this.activeInputCommandName = null;
        this.activeInputCommand = null;
    }

    // GETTERS
    @Override
    public CommandInputStreamModule fetchCommandInputStream() { return this.COMMAND_INPUT_STREAM; }

    @Override
    public boolean hasActiveInputCommand() {
        synchronized (COMMAND_LOCK) {
            return this.activeInputCommandThread != null && this.activeInputCommandThread.isAlive();
        }
    }

    @Override
    public String fetchActiveInputCommandName() {
        synchronized (COMMAND_LOCK) {
            return this.activeInputCommandName;
        }
    }

    // VALIDATORS
    private boolean validateInputArgs(
        String commandName,
        LxCommandInt command
    ) {
        try {
            if (commandName == null || commandName.isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [commandName] is null or empty.");
                return false;
            }

            if (command == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [command] is null.");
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
    @Override
    public ProcessingResult<Boolean> startCommand(
        String commandName,
        LxCommandInt command
    ) {
        try {
            if (!validateInputArgs(commandName, command))
                return ProcessingResult.error(LogStatus.ERROR, "Invalid input arguments.");

            final String commandNameToExecute = commandName;
            final LxCommandInt commandToExecute = command;
            final boolean nonInteractiveCommand = command instanceof LxNonInteractiveCommandInt;

            boolean commandStartDenied = false;
            String conflictingCommandName = null;

            // the lock covers only the active-command check and the
            // command-thread start — no ProcessingResult is constructed
            // inside the monitor (T-0002 lock-audit rule); the deny
            // result is built after the release below
            synchronized (COMMAND_LOCK) {
                if (!nonInteractiveCommand && hasActiveInputCommand()) {
                    commandStartDenied = true;
                    conflictingCommandName = activeInputCommandName;
                }
                else {
                    Thread commandThread = new Thread(new Runnable() {
                        @Override
                        public void run() {
                            executeCommand(commandNameToExecute, commandToExecute, nonInteractiveCommand);
                        }
                    });
                    commandThread.setName("terminal-command-" + normalizeThreadName(commandName));
                    commandThread.setDaemon(daemonThreads);

                    if (!nonInteractiveCommand) {
                        COMMAND_INPUT_STREAM.clear();
                        ModuleManager.setScanner(new Scanner(COMMAND_INPUT_STREAM));

                        activeInputCommandThread = commandThread;
                        activeInputCommandName = commandName;
                        activeInputCommand = command;
                    }

                    try {
                        commandThread.start();
                    }
                    catch (RuntimeException e) {
                        if (!nonInteractiveCommand) {
                            activeInputCommandThread = null;
                            activeInputCommandName = null;
                            activeInputCommand = null;
                        }

                        throw e;
                    }
                }
            }

            if (commandStartDenied)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot start the terminal command [" + commandName + "] because the terminal command [" + conflictingCommandName + "] is already active. Use [$ interrupt] to interrupt it.");

            return ProcessingResult.success(LogStatus.INFO, "The terminal command [" + commandName + "] was started.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while starting terminal command [" + commandName + "].", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> interruptActiveCommand() {
        try {
            Thread threadToInterrupt = null;
            String commandNameToInterrupt = null;
            LxCommandInt commandToInterrupt = null;
            boolean noActiveCommand = false;

            // no ProcessingResult is constructed inside the monitor
            // (T-0002 lock-audit rule); the deny result is built after
            // the release below
            synchronized (COMMAND_LOCK) {
                if (activeInputCommandThread == null || !activeInputCommandThread.isAlive())
                    noActiveCommand = true;
                else {
                    threadToInterrupt = activeInputCommandThread;
                    commandNameToInterrupt = activeInputCommandName;
                    commandToInterrupt = activeInputCommand;
                }
            }

            if (noActiveCommand)
                return ProcessingResult.error(LogStatus.WARNING, "There is no active terminal command to interrupt.");

            threadToInterrupt.interrupt();

            ProcessingResult<Boolean> interruptHookResult = null;
            if (commandToInterrupt instanceof LxInterruptibleCommandInt)
                interruptHookResult = ((LxInterruptibleCommandInt) commandToInterrupt).interrupt();

            if (interruptHookResult != null && !interruptHookResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "The interrupt hook for terminal command [" + commandNameToInterrupt + "] failed; thread interruption was still requested.");

            return ProcessingResult.success(LogStatus.MESSAGE, "Interrupt was requested for the terminal command [" + commandNameToInterrupt + "].", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while interrupting active terminal command.", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> writeCommandInput(
        String input
    ) {
        try {
            if (input == null)
                return ProcessingResult.error(LogStatus.ERROR, "Variable [terminal command input] is null.");

            if (!hasActiveInputCommand())
                return ProcessingResult.error(LogStatus.WARNING, "Cannot write terminal command input because there is no active terminal command.");

            return COMMAND_INPUT_STREAM.writeLine(input);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while writing terminal command input.", e);
        }
    }

    @Override
    public boolean waitForActiveCommand(
        long timeoutMs
    ) {
        Thread thread;

        synchronized (COMMAND_LOCK) {
            thread = activeInputCommandThread;
        }

        if (thread == null)
            return true;

        if (thread == Thread.currentThread())
            return false;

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
    private void executeCommand(
        String commandName,
        LxCommandInt command,
        boolean nonInteractiveCommand
    ) {
        try {
            command.processing();
        }
        catch (Throwable t) {
            if (Thread.currentThread().isInterrupted())
                ProcessingResult.error(LogStatus.WARNING, "The terminal command [" + commandName + "] was interrupted.", t);
            else
                ProcessingResult.error(LogStatus.EXCEPTION, "Throwable while processing terminal command [" + commandName + "].", t);
        }
        finally {
            if (!nonInteractiveCommand) {
                synchronized (COMMAND_LOCK) {
                    if (activeInputCommandThread == Thread.currentThread()) {
                        activeInputCommandThread = null;
                        activeInputCommandName = null;
                        activeInputCommand = null;
                    }

                    COMMAND_INPUT_STREAM.clear();
                }
            }
        }
    }

    private String normalizeThreadName(
        String commandName
    ) {
        if (commandName == null)
            return "unknown";

        String normalized = commandName.trim().replaceAll("[^a-zA-Z0-9._-]", "-");
        if (normalized.isEmpty())
            return "unknown";

        return normalized;
    }
}
