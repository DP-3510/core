package io.github.dp3510.core.terminal.tools;
// java
import java.io.InputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
// mvn
// own
import io.github.dp3510.core.tools.Parse;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class ConsoleController {

    // VARIABLES
    private static final String INPUT_PROMPT = "> ";

    private final PrintStream ORIGINAL_OUT;
    private final PrintStream ORIGINAL_ERR;
    private final InputStream ORIGINAL_IN;

    private final TerminalInputStream TERMINAL_INPUT_STREAM;

    private String savedConsoleMode;
    private int terminalWidth;
    private boolean rawModeEnabled;
    private boolean consoleStreamsInstalled;
    private boolean waitingForCommand;

    // CONSTRUCTORS
    @SuppressWarnings("this-escape")
    public ConsoleController(
        PrintStream originalOut,
        PrintStream originalErr,
        InputStream originalIn
    ) {
        this.ORIGINAL_OUT = originalOut;
        this.ORIGINAL_ERR = originalErr;
        this.ORIGINAL_IN = originalIn;

        this.TERMINAL_INPUT_STREAM = new TerminalInputStream(this, originalIn);

        this.savedConsoleMode = "not-set";
        this.terminalWidth = 80;
        this.rawModeEnabled = false;
        this.consoleStreamsInstalled = false;
        this.waitingForCommand = true;
    }

    public ConsoleController(

    ) {
        this(System.out, System.err, System.in);
    }

    // GETTERS
    public TerminalInputStream fetchTerminalInputStream() { return this.TERMINAL_INPUT_STREAM; }
    public String fetchInputPrompt() { return INPUT_PROMPT; }
    public int fetchTerminalWidth() { return this.terminalWidth; }
    public boolean fetchWaitingForCommand() { return this.waitingForCommand; }

    // OTHER
    public ProcessingResult<ConsoleController> processing() {
        try {
            if (System.console() == null)
                return ProcessingResult.error(LogStatus.WARNING, "Console is not attached to an interactive terminal. The terminal will work in simple mode.");

            if (this.consoleStreamsInstalled)
                return ProcessingResult.error(LogStatus.WARNING, "The console stream controller is already installed.");

            ProcessingResult<String> rawModeEnableResult = enableRawMode();
            if (!rawModeEnableResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed because raw console mode could not be enabled. The terminal will work in simple mode.");

            ProcessingResult<Integer> terminalWidthResult = readTerminalWidth();
            if (terminalWidthResult.getSuccess())
                this.terminalWidth = terminalWidthResult.getData();

            System.setOut(new PrintStream(new ConsoleOutputStream(ORIGINAL_OUT), true));
            System.setErr(new PrintStream(new ConsoleOutputStream(ORIGINAL_ERR), true));

            Thread consoleRestoreHook = new Thread(this::restoreConsole);
            consoleRestoreHook.setName("console-restore-hook");
            Runtime.getRuntime().addShutdownHook(consoleRestoreHook);

            this.consoleStreamsInstalled = true;

            return ProcessingResult.success(LogStatus.MESSAGE, "The console stream controller was installed; application output will no longer break terminal input.", this);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while installing console stream controller.", e);
        }
    }

    public void restoreConsole() {
        synchronized (this) {
            try {
                if (!this.consoleStreamsInstalled)
                    return;

                TERMINAL_INPUT_STREAM.eraseInputLine();

                System.setOut(ORIGINAL_OUT);
                System.setErr(ORIGINAL_ERR);

                ORIGINAL_OUT.println();

                disableRawMode();

                this.consoleStreamsInstalled = false;
            }
            catch (Exception e) {
                ProcessingResult.error(LogStatus.EXCEPTION, "Exception while restoring console stream.", e);
            }
        }
    }

    public void setWaitingForCommand(
        boolean waitingForCommand
    ) {
        this.waitingForCommand = waitingForCommand;
    }

    // IMPL
    public void writeChunk(
        byte[] outputBytes,
        int offset,
        int length,
        PrintStream targetStream
    ) {
        synchronized (this) {
            try {
                if (outputBytes == null || length < 1)
                    return;

                boolean endsWithNewLine = outputBytes[offset + length - 1] == '\n';

                TERMINAL_INPUT_STREAM.eraseInputLine();

                targetStream.write(outputBytes, offset, length);
                targetStream.flush();

                TERMINAL_INPUT_STREAM.markCursorAtLineStart(endsWithNewLine);

                if (endsWithNewLine)
                    TERMINAL_INPUT_STREAM.redrawInputLine();
            }
            catch (Exception e) {
                ProcessingResult.error(LogStatus.EXCEPTION, "Exception while writing application output into console stream.", e);
            }
        }
    }

    public void writeRawString(
        String rawString
    ) {
        // writes directly into original console, must be called only under console controller lock
        ORIGINAL_OUT.print(rawString);
        ORIGINAL_OUT.flush();
    }

    // TOOLS
    private ProcessingResult<String> enableRawMode() {
        ProcessingResult<String> savedConsoleModeResult = executeSttyCommand("-g");
        if (!savedConsoleModeResult.getSuccess())
            return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed because the current console mode could not be saved.");

        ProcessingResult<String> rawModeEnableResult = executeSttyCommand("-icanon -echo");
        if (!rawModeEnableResult.getSuccess())
            return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed because canonical mode and echo could not be disabled.");

        this.savedConsoleMode = savedConsoleModeResult.getData();
        this.rawModeEnabled = true;

        return ProcessingResult.success(LogStatus.MESSAGE, "The console was switched to raw mode.", this.savedConsoleMode);
    }

    private void disableRawMode() {
        try {
            if (!this.rawModeEnabled)
                return;

            ProcessingResult<String> rawModeDisableResult;

            if (this.savedConsoleMode != null && !this.savedConsoleMode.isEmpty() && !this.savedConsoleMode.equals("not-set"))
                rawModeDisableResult = executeSttyCommand(this.savedConsoleMode);
            else
                rawModeDisableResult = executeSttyCommand("sane");

            if (!rawModeDisableResult.getSuccess())
                ProcessingResult.error(LogStatus.ERROR, "The console mode could not be restored; run command [stty sane] manually if the console looks broken.");

            this.rawModeEnabled = false;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while disabling raw console mode.", e);
        }
    }

    private ProcessingResult<Integer> readTerminalWidth() {
        ProcessingResult<String> consoleSizeResult = executeSttyCommand("size");
        if (!consoleSizeResult.getSuccess())
            return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed because the console size could not be fetched.");

        String[] consoleSizeParts = consoleSizeResult.getData().trim().split(" ");
        if (consoleSizeParts.length != 2)
            return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed because console size output [" + consoleSizeResult.getData() + "] has an unexpected format.");

        ProcessingResult<Integer> widthResult = Parse.toInt("console width", consoleSizeParts[1]);
        if (!widthResult.getSuccess())
            return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed because the console width could not be parsed.");

        if (widthResult.getData() < 1)
            return ProcessingResult.error(LogStatus.ERROR, "Variable [console width] has an invalid value [" + widthResult.getData() + "].");

        return ProcessingResult.success(LogStatus.INFO, "The console width was fetched.", widthResult.getData());
    }

    private ProcessingResult<String> executeSttyCommand(
        String arguments
    ) {
        try {
            ProcessBuilder processBuilder = new ProcessBuilder("sh", "-c", "stty " + arguments + " < /dev/tty");
            processBuilder.redirectErrorStream(true);

            Process process = processBuilder.start();

            boolean wasFinished = process.waitFor(5, TimeUnit.SECONDS);
            if (!wasFinished) {
                process.destroyForcibly();
                return ProcessingResult.error(LogStatus.ERROR, "The console command [stty " + arguments + "] timed out.");
            }

            String commandOutput = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();

            if (process.exitValue() != 0)
                return ProcessingResult.error(LogStatus.ERROR, "The console command [stty " + arguments + "] failed; output [" + commandOutput + "].");

            return ProcessingResult.success(LogStatus.INFO, "The console command [stty " + arguments + "] was executed.", commandOutput);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while executing console command [stty " + arguments + "].", e);
        }
    }

    private class ConsoleOutputStream extends OutputStream {

        // VARIABLES
        private final PrintStream TARGET_STREAM;

        // CONSTRUCTORS
        public ConsoleOutputStream(
            PrintStream targetStream
        ) {
            this.TARGET_STREAM = targetStream;
        }

        // IMPL
        @Override
        public void write(
            int outputByte
        ) throws IOException {
            writeChunk(new byte[] { (byte) outputByte }, 0, 1, TARGET_STREAM);
        }

        @Override
        public void write(
            byte[] outputBytes,
            int offset,
            int length
        ) throws IOException {
            writeChunk(outputBytes, offset, length, TARGET_STREAM);
        }
    }
}
