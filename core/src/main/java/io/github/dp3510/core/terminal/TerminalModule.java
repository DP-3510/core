package io.github.dp3510.core.terminal;
// java
import java.io.InputStream;
import java.util.Locale;
import java.util.Scanner;
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxCommandControllerInt;
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.interfaces.lifecycle.LxStartableInt;
import io.github.dp3510.core.interfaces.lifecycle.LxStoppableInt;
import io.github.dp3510.core.interfaces.terminal.LxTerminalInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.registry.RegistryModule;
import io.github.dp3510.core.setters.CommandSetterModule;
import io.github.dp3510.core.terminal.tools.ConsoleControllerModule;
import io.github.dp3510.core.terminal.tools.InterruptibleInputStreamModule;
import io.github.dp3510.core.terminal.tools.TerminalInputStreamModule;
import io.github.dp3510.core.tools.debugging.FileLoggingControllerModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.debugging.RuntimeDegradedModeModule;

public class TerminalModule implements LxTerminalInt, LxStartableInt, LxStoppableInt {

    // VARIABLES
    private static final String INPUT_PROMPT = "> ";
    // ur-07: the command registry runs on a dedicated NON-ROOT
    // universal-registry store (own MUTATION_LOCK domain, consumer-owned
    // and never LOCKed because command registration legitimately continues
    // after the core bootstrap window closes)
    private static final String COMMAND_STORE_ID = "core-terminal-command-registry";
    private static final String OWNER_TERMINAL_COMMANDS = "terminal-module";

    private final RegistryModule COMMAND_REGISTRY;
    private final LxCommandControllerInt COMMAND_CONTROLLER;
    // volatile: the keep-alive helper may flip the flag in place between
    // sessions (ensureNonDaemon), and start() reads it while holding the
    // module monitor — the volatile guarantees the upgrade is visible to
    // the next start() even if a caller bypassed the monitor
    private volatile boolean daemonThread;

    // volatile: the terminal thread reads consoleController/terminalScanner
    // without synchronization while start()/stop() mutate them on the caller
    // thread, so every cross-thread field needs a safe-publication guarantee
    private volatile ConsoleControllerModule consoleController;
    private volatile boolean terminalEnabled;
    private volatile Thread terminalThread;
    private volatile Scanner terminalScanner;
    private InputStream terminalInputStream;

    // CONSTRUCTORS
    // the terminal thread is a daemon by default: an interactive input loop
    // must never pin JVM exit on its own; hosts that need the old behavior
    // pass daemonThread=false explicitly (or initTerminal(false))
    @SuppressWarnings("this-escape")
    public TerminalModule() {
        this(true);
    }

    @SuppressWarnings("this-escape")
    public TerminalModule(
        boolean daemonThread
    ) {
        this(daemonThread, new TerminalCommandControllerModule(daemonThread));
    }

    @SuppressWarnings("this-escape")
    public TerminalModule(
        boolean daemonThread,
        LxCommandControllerInt commandController
    ) {
        COMMAND_REGISTRY = new RegistryModule(COMMAND_STORE_ID, false);
        COMMAND_CONTROLLER = commandController == null ? new TerminalCommandControllerModule(daemonThread) : commandController;
        this.daemonThread = daemonThread;

        consoleController = null;
        terminalEnabled = false;
        terminalThread = null;
        terminalScanner = null;
        terminalInputStream = null;

        new CommandSetterModule().setBuildInCommands(this);
    }

    // GETTERS
    public ConsoleControllerModule fetchConsoleController() { return this.consoleController; }

    @Override
    public boolean fetchTerminalEnabled() { return this.terminalEnabled; }

    public LxCommandControllerInt fetchCommandController() { return this.COMMAND_CONTROLLER; }

    // ur-07: the universal-registry store backing the command registry; a
    // NON-ROOT consumer-owned registry that self-registers with the
    // registry-of-registries on the first command mutation. DANGEROUS-USE
    // CONTRACT (ur-16 hardening note): direct register/replace/remove calls
    // bypass the exists-guards and normalization this module applies —
    // test/bootstrap inspection only; production code must go through the
    // LxCommandControllerInt methods
    public RegistryModule getRegistryStore() { return this.COMMAND_REGISTRY; }

    void setConsoleController(
        ConsoleControllerModule consoleController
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
    @Override
    public LxCommandInt fetchCommand(String commandName) {
        String normalizedCommandName = normalizeCommandName(commandName);
        if (normalizedCommandName == null)
            return null;

        return this.COMMAND_REGISTRY.get(normalizedCommandName, LxCommandInt.class);
    }

    @Override
    public ProcessingResult<Boolean> placeCommand(
        String commandName,
        LxCommandInt implementation
    ) {
        try {
            String normalizedCommandName = normalizeCommandName(commandName);
            if (normalizedCommandName == null || implementation == null)
                return ProcessingResult.error(LogStatus.ERROR, "Invalid input arguments.");

            ModuleManager.registerConsumerRegistryStore(this.COMMAND_REGISTRY);

            // putIfAbsent semantics: an existing entry is kept silently —
            // the exists pre-check preserves it and a lost race degrades to
            // the store's WARNING rejection, never to a wrong overwrite
            if (!this.COMMAND_REGISTRY.exists(normalizedCommandName))
                this.COMMAND_REGISTRY.register(OWNER_TERMINAL_COMMANDS, normalizedCommandName, implementation);

            return ProcessingResult.success(LogStatus.INFO, "The terminal command [" + normalizedCommandName + "] was placed.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while placing terminal command [" + commandName + "].", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> replaceCommand(
        String commandName,
        LxCommandInt implementation
    ) {
        try {
            String normalizedCommandName = normalizeCommandName(commandName);
            if (normalizedCommandName == null || implementation == null)
                return ProcessingResult.error(LogStatus.ERROR, "Invalid input arguments.");

            ModuleManager.registerConsumerRegistryStore(this.COMMAND_REGISTRY);

            // the universal replace() is an upsert; the update-only
            // ConcurrentHashMap.replace semantics (absent name -> nothing
            // stored) are kept by the exists pre-check, and the success
            // result is still reported unconditionally exactly like before
            if (this.COMMAND_REGISTRY.exists(normalizedCommandName))
                this.COMMAND_REGISTRY.replace(OWNER_TERMINAL_COMMANDS, normalizedCommandName, implementation);

            return ProcessingResult.success(LogStatus.INFO, "The terminal command [" + normalizedCommandName + "] was replaced.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while replacing terminal command [" + commandName + "].", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> removeCommand(
        String commandName
    ) {
        try {
            String normalizedCommandName = normalizeCommandName(commandName);
            if (normalizedCommandName == null)
                return ProcessingResult.error(LogStatus.ERROR, "Invalid input arguments.");

            ModuleManager.registerConsumerRegistryStore(this.COMMAND_REGISTRY);

            // the universal remove() rejects an absent entry with an ERROR
            // result; the former ConcurrentHashMap.remove was silent, so
            // existence is checked first to preserve it
            if (this.COMMAND_REGISTRY.exists(normalizedCommandName))
                this.COMMAND_REGISTRY.remove(normalizedCommandName);

            return ProcessingResult.success(LogStatus.INFO, "The terminal command [" + normalizedCommandName + "] was removed.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while removing terminal command [" + commandName + "].", e);
        }
    }

    @Override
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

    @Override
    public ProcessingResult<Boolean> interruptActiveCommand() {
        try {
            return COMMAND_CONTROLLER.interruptActiveCommand();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while interrupting active terminal command.", e);
        }
    }

    @Override
    public boolean hasActiveInputCommand() {
        return COMMAND_CONTROLLER.hasActiveInputCommand();
    }

    @Override
    public synchronized ProcessingResult<Boolean> start() {
        try {
            if (terminalThread != null && terminalThread.isAlive())
                return ProcessingResult.success(LogStatus.INFO, "The terminal is already running.", false);

            InputStream inputStream = System.in;

            if (this.consoleController != null) {
                inputStream = this.consoleController.fetchTerminalInputStream();
            }
            else {
                ConsoleControllerModule consoleController = new ConsoleControllerModule();
                ProcessingResult<ConsoleControllerModule> consoleControllerInstallResult = consoleController.processing();

                if (consoleControllerInstallResult.getSuccess()) {
                    this.consoleController = consoleControllerInstallResult.getData();
                    inputStream = this.consoleController.fetchTerminalInputStream();
                }
            }

            // the scanner source must be unblockable so stop() can end the read loop:
            // the console input stream is reopened for the session, while a plain
            // stream is wrapped into a poll-based interruptible one
            if (inputStream instanceof TerminalInputStreamModule) {
                ((TerminalInputStreamModule) inputStream).reopen();
            }
            else {
                inputStream = new InterruptibleInputStreamModule(inputStream);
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

            // sticky session marker (failsafe-survivable-modes): a REAL
            // start — not the "already running" early return — records a
            // normal terminal session only when the session will actually
            // pin the JVM (NON-daemon) and the keep-alive helper did not
            // engage the terminal first; the shutdown layer reads the
            // marker to tell bootstrap keep-alive sessions apart from app
            // sessions. A DAEMON session pins nothing, so it must NOT
            // close the failsafe suppression window (core-survivable-
            // liveness marker fix)
            if (!daemonThread && !ModuleManager.isKeepAliveTerminalEngaged())
                ModuleManager.setNormalTerminalSessionEstablished(true);

            return ProcessingResult.success(LogStatus.MESSAGE, "The terminal was started.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while starting the terminal.", e);
        }
    }

    @Override
    public synchronized ProcessingResult<Boolean> stop() {
        try {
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

            return ProcessingResult.success(LogStatus.MESSAGE, "The terminal was stopped.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while stopping the terminal.", e);
        }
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

    // pre-start daemon-mode upgrade (failsafe-survivable-modes): flips
    // daemonThread to false IN PLACE so an existing — possibly
    // command-registry-carrying — terminal module survives the keep-alive
    // engagement instead of being replaced. Rejected while the terminal
    // thread is alive: the daemon flag is only read inside start(), so a
    // running session cannot be re-moded anyway. Idempotent — an already
    // non-daemon terminal reports success without changes.
    public synchronized ProcessingResult<Boolean> ensureNonDaemon() {
        try {
            Thread thread = terminalThread;

            if (thread != null && thread.isAlive())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot change the daemon mode of a running terminal.");

            if (!this.daemonThread)
                return ProcessingResult.success(LogStatus.INFO, "The terminal is already in non-daemon mode.", true);

            this.daemonThread = false;

            return ProcessingResult.success(LogStatus.INFO, "The terminal was switched to non-daemon mode.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while ensuring the terminal non-daemon mode.", e);
        }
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

        // terminal lifecycle and input prompt stay on the stream (ur-12 stream-level-only)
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
            catch (OutOfMemoryError oom) {
                // ki-10/D4: bounded emergency report — the command loop
                // survives an OOM instead of the terminal thread dying
                RuntimeDegradedModeModule.reportOutOfMemory("processing terminal input", oom);
            }
            catch (Throwable t) {
                ProcessingResult.error(LogStatus.EXCEPTION, "Throwable while processing terminal command.", t);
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

            FileLoggingControllerModule fileLoggingController = ModuleManager.getFileLoggingControllerModule();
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

            // invalid-input feedback is interactive stream output, not a log event (ur-12 stream-level-only)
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
