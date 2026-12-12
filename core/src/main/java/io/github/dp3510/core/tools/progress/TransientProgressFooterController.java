package io.github.dp3510.core.tools.progress;
// java
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
// mvn
// own
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.debugging.TerminalSessionCaptureController;

// owns the single bottom-row footer slot of a live pre-terminal progress session;
// it wraps the console output streams so application writes erase the footer row
// before printing and redraw the footer after every newline-terminated write,
// while progress frames bypass the wrappers and write to the saved original streams
public class TransientProgressFooterController {

    // VARIABLES
    private static final Object INSTALL_LOCK = new Object();
    private static PrintStream INSTALLED_WRAPPER = null;

    private static final String FOOTER_ERASE_SEQUENCE = "\r\u001B[K";

    private final PrintStream ORIGINAL_STREAM;
    private final Object WRITE_LOCK;

    private PrintStream originalErrStream;
    private PrintStream wrappedStream;
    private PrintStream wrappedErrStream;
    private volatile boolean wrapperInstalled;
    private volatile boolean sessionCommitted;

    private String footerBody;
    private boolean footerVisible;
    private boolean cursorAtLineStart;

    // CONSTRUCTORS
    public TransientProgressFooterController(
        PrintStream originalStream
    ) {
        this(originalStream, null);
    }

    public TransientProgressFooterController(
        PrintStream originalStream,
        PrintStream originalErrStream
    ) {
        this.ORIGINAL_STREAM = originalStream;
        this.originalErrStream = originalErrStream;
        this.WRITE_LOCK = new Object();

        this.wrappedStream = null;
        this.wrappedErrStream = null;
        this.wrapperInstalled = false;
        this.sessionCommitted = false;

        this.footerBody = null;
        this.footerVisible = false;
        this.cursorAtLineStart = true;
    }

    // GETTERS
    public PrintStream fetchRawStream() { return this.ORIGINAL_STREAM; }

    public PrintStream fetchRawErrStream() { return this.originalErrStream; }

    public PrintStream fetchWrappedStream() {
        synchronized (WRITE_LOCK) {
            return this.wrappedStream;
        }
    }

    public PrintStream fetchWrappedErrStream() {
        synchronized (WRITE_LOCK) {
            return this.wrappedErrStream;
        }
    }

    public boolean fetchFooterVisible() {
        synchronized (WRITE_LOCK) {
            return this.footerVisible;
        }
    }

    public boolean fetchCursorAtLineStart() {
        synchronized (WRITE_LOCK) {
            return this.cursorAtLineStart;
        }
    }

    public boolean fetchSessionCommitted() { return this.sessionCommitted; }

    // VALIDATORS
    private boolean validateInputArgs(
        TerminalFooterLine footerLine
    ) {
        try {
            if (footerLine == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [footerLine] is null.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating transient progress footer input arguments.", e);
            return false;
        }
    }

    // IMPL
    public ProcessingResult<Boolean> render(
        TerminalFooterLine footerLine
    ) {
        try {
            if (!validateInputArgs(footerLine))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            if (this.sessionCommitted)
                return ProcessingResult.success(LogStatus.INFO, "Transient progress footer session is already committed.", false);

            ProcessingResult<Boolean> installResult = ensureInstalled();
            if (!installResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot render transient progress footer because the output stream wrapper could not be installed.");

            Exception caughtException = null;
            boolean frameWasRendered = false;

            synchronized (WRITE_LOCK) {
                try {
                    // a commit that landed while the frame was queued must win:
                    // no footer may be drawn after the session is deactivated
                    if (this.sessionCommitted)
                        return ProcessingResult.success(LogStatus.INFO, "Transient progress footer session is already committed.", false);

                    // a frame is never drawn in the middle of an application
                    // output line: an injected newline plus frame would strand
                    // the partial line and land the frame in the scrollback.
                    // the frame is skipped instead, the last footer body is
                    // kept intact and is repainted by the application newline
                    // write that completes the line
                    if (!this.cursorAtLineStart)
                        return ProcessingResult.success(LogStatus.INFO, "Transient progress footer frame was skipped because application output is mid-line.", false);

                    int paddingWidth = Math.max(0, footerLine.getAllocatedVisibleWidth() - footerLine.getVisibleWidth());
                    String footerBody = footerLine.getColoredText() + repeatChars(' ', paddingWidth);

                    writeRaw(this.ORIGINAL_STREAM, "\r" + footerBody + "\r");

                    this.footerBody = footerBody;
                    this.footerVisible = true;
                    this.cursorAtLineStart = true;
                    frameWasRendered = true;
                }
                catch (Exception e) {
                    caughtException = e;
                }
            }

            if (caughtException != null)
                return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while rendering transient progress footer.", caughtException);

            if (frameWasRendered)
                return ProcessingResult.success(LogStatus.INFO, "Transient progress footer frame was rendered.", true);

            return ProcessingResult.success(LogStatus.INFO, "Transient progress footer frame was not rendered.", false);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing transient progress footer rendering.", e);
        }
    }

    public ProcessingResult<Boolean> commit() {
        try {
            if (!this.wrapperInstalled || this.sessionCommitted)
                return ProcessingResult.success(LogStatus.INFO, "Transient progress footer session is already inactive.", false);

            Exception caughtException = null;
            boolean footerWasDeactivated = false;

            synchronized (WRITE_LOCK) {
                try {
                    if (this.footerVisible) {
                        writeRaw(this.ORIGINAL_STREAM, FOOTER_ERASE_SEQUENCE);
                        this.footerVisible = false;
                        this.cursorAtLineStart = true;
                        footerWasDeactivated = true;
                    }

                    // a partial application line is terminated so the final
                    // progress emission always starts on a fresh line
                    if (!this.cursorAtLineStart) {
                        writeRaw(this.ORIGINAL_STREAM, "\n");
                        this.cursorAtLineStart = true;
                    }

                    this.footerBody = null;
                    this.sessionCommitted = true;
                }
                catch (Exception e) {
                    caughtException = e;
                }
            }

            restoreInstalledStreams();

            if (caughtException != null)
                return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while committing transient progress footer.", caughtException);

            return ProcessingResult.success(LogStatus.INFO, "Transient progress footer session was deactivated.", footerWasDeactivated);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing transient progress footer commit.", e);
        }
    }

    // IMPL INTERNAL
    private ProcessingResult<Boolean> ensureInstalled() {
        try {
            if (this.wrapperInstalled)
                return ProcessingResult.success(LogStatus.INFO, "Transient progress footer output wrapper is already installed.", true);

            if (this.ORIGINAL_STREAM == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot install transient progress footer because variable [originalStream] is null.");

            if (this.originalErrStream == null)
                this.originalErrStream = System.err;

            // the console streams share one physical terminal cursor, so both
            // System.out and System.err are wrapped for the session lifetime;
            // error-level log lines must pass through the same footer protocol.
            // global streams are only replaced when the session owns the real
            // console output stream; injected streams stay local to the session
            boolean wrapsConsoleOut = this.ORIGINAL_STREAM == System.out;
            boolean wrapsConsoleErr = this.originalErrStream == System.err;

            // the footer owner is process-wide: while one session holds the console
            // output wrapper, no second footer controller may install at all
            synchronized (INSTALL_LOCK) {
                if (INSTALLED_WRAPPER != null)
                    return ProcessingResult.error(LogStatus.ERROR, "Cannot install transient progress footer because the console output stream is already wrapped by another footer session.");

                this.wrappedStream = new PrintStream(new FooterAwareOutputStream(this.ORIGINAL_STREAM), true);
                this.wrappedErrStream = new PrintStream(new FooterAwareOutputStream(this.originalErrStream), true);

                if (wrapsConsoleOut) {
                    System.setOut(this.wrappedStream);

                    if (wrapsConsoleErr)
                        System.setErr(this.wrappedErrStream);

                    INSTALLED_WRAPPER = this.wrappedStream;
                }
            }

            this.wrapperInstalled = true;
            this.cursorAtLineStart = true;

            return ProcessingResult.success(LogStatus.INFO, "Transient progress footer output wrapper was installed.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while installing transient progress footer output wrapper.", e);
        }
    }

    private void restoreInstalledStreams() {
        try {
            synchronized (INSTALL_LOCK) {
                if (INSTALLED_WRAPPER == this.wrappedStream)
                    INSTALLED_WRAPPER = null;
            }

            // the original streams are restored before the console controller installs
            // its own wrappers, so System.out and System.err are never wrapped twice
            if (this.wrappedStream != null && System.out == this.wrappedStream)
                System.setOut(this.ORIGINAL_STREAM);

            if (this.wrappedErrStream != null && System.err == this.wrappedErrStream)
                System.setErr(this.originalErrStream);

            this.ORIGINAL_STREAM.flush();
            this.originalErrStream.flush();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while restoring the original console output streams.", e);
        }
    }

    // IMPL INTERNAL APP-WRITE PROTOCOL
    void writeAppChunk(
        PrintStream targetStream,
        byte[] outputBytes,
        int offset,
        int length
    ) {
        Exception caughtException = null;

        synchronized (WRITE_LOCK) {
            try {
                if (length < 1 || outputBytes == null || targetStream == null)
                    return;

                if (!this.wrapperInstalled || this.sessionCommitted) {
                    writeRawBytes(targetStream, outputBytes, offset, length);
                    updateCursorAtLineStart(outputBytes, offset, length);
                    return;
                }

                if (this.footerVisible) {
                    writeRaw(targetStream, FOOTER_ERASE_SEQUENCE);
                    this.footerVisible = false;
                }

                writeRawBytes(targetStream, outputBytes, offset, length);
                updateCursorAtLineStart(outputBytes, offset, length);

                boolean endsWithNewLine = outputBytes[offset + length - 1] == '\n';
                if (endsWithNewLine && this.footerBody != null)
                    redrawFooterUnderLock(targetStream);
            }
            catch (Exception e) {
                caughtException = e;
            }
        }

        if (caughtException != null)
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while writing application output into transient progress footer stream.", caughtException);
    }

    void flushAppStream(
        PrintStream targetStream
    ) {
        try {
            if (targetStream != null)
                targetStream.flush();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while flushing transient progress footer stream.", e);
        }
    }

    // TOOLS
    private void redrawFooterUnderLock(
        PrintStream targetStream
    ) {
        // called only under WRITE_LOCK after an application write reached a line start
        if (!this.cursorAtLineStart || this.footerBody == null)
            return;

        writeRaw(targetStream, "\r" + this.footerBody + "\r");
        this.footerVisible = true;
        this.cursorAtLineStart = true;
    }

    private void updateCursorAtLineStart(
        byte[] outputBytes,
        int offset,
        int length
    ) {
        if (length < 1)
            return;

        byte lastByte = outputBytes[offset + length - 1];
        this.cursorAtLineStart = lastByte == '\n' || lastByte == '\r';
    }

    private void writeRaw(
        PrintStream targetStream,
        String rawString
    ) {
        // writes directly into the original console stream, bypassing the wrapper;
        // must be called only under WRITE_LOCK
        targetStream.print(rawString);
        targetStream.flush();

        TerminalSessionCaptureController.captureDirectWrite(targetStream, rawString, false);
    }

    private void writeRawBytes(
        PrintStream targetStream,
        byte[] outputBytes,
        int offset,
        int length
    ) throws IOException {
        // writes application bytes into the original console stream, bypassing the
        // wrapper; must be called only under WRITE_LOCK
        targetStream.write(outputBytes, offset, length);
        targetStream.flush();
    }

    private String repeatChars(
        char repeatChar,
        int count
    ) {
        StringBuilder repeatBuilder = new StringBuilder();
        for (int i = 0; i < count; i++)
            repeatBuilder.append(repeatChar);

        return repeatBuilder.toString();
    }

    private class FooterAwareOutputStream extends OutputStream {

        // VARIABLES
        private final PrintStream TARGET_STREAM;

        // CONSTRUCTORS
        public FooterAwareOutputStream(
            PrintStream targetStream
        ) {
            this.TARGET_STREAM = targetStream;
        }

        // IMPL
        @Override
        public void write(
            int outputByte
        ) {
            writeAppChunk(this.TARGET_STREAM, new byte[] { (byte) outputByte }, 0, 1);
        }

        @Override
        public void write(
            byte[] outputBytes,
            int offset,
            int length
        ) {
            writeAppChunk(this.TARGET_STREAM, outputBytes, offset, length);
        }

        @Override
        public void flush() {
            flushAppStream(this.TARGET_STREAM);
        }
    }
}
