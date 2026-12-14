package io.github.dp3510.core.tools.debugging;
// java
import java.io.BufferedWriter;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.regex.Pattern;
// mvn
// own
import io.github.dp3510.core.configs.FileLoggingConfigurations;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// mirrors the whole terminal session into a dedicated session file inside the
// file-logging run directory: every byte written to System.out/System.err is
// forwarded downstream AND appended (ANSI/C0-sanitized) to the session writer,
// while submitted user input lines are recorded explicitly through
// recordUserInput. the capture wrapper is a pass-through once deactivated, so a
// leftover wrapper inside the stream chain never breaks terminal output
public class TerminalSessionCaptureController {

    // VARIABLES
    private static final Pattern OSC_SEQUENCE_PATTERN = Pattern.compile("\u001B\\][^\u0007\u001B]*(?:\u0007|\u001B\\\\)");
    private static final Pattern CSI_SEQUENCE_PATTERN = Pattern.compile("\u001B\\[[0-?]*[ -/]*[@-~]");
    private static final Pattern C0_CONTROL_PATTERN = Pattern.compile("[\u0000-\u0008\u000B\u000C\u000E-\u001F\u007F]");

    private volatile static TerminalSessionCaptureController ACTIVE_CONTROLLER;

    // shared result for the inactive-capture fast path: built once at class
    // load so the per-fragment hook never allocates a ProcessingResult
    // (timestamp and output checks) while capture is off
    private static final ProcessingResult<Boolean> INACTIVE_CAPTURE_RESULT = ProcessingResult.success(LogStatus.INFO, "Terminal session capture is not active.", false);

    private final Object CAPTURE_LOCK;

    private Path runDirectory;
    private String sessionFileName;
    private PrintStream originalOutStream;
    private PrintStream originalErrStream;
    private SessionCapturePrintStream captureOutStream;
    private SessionCapturePrintStream captureErrStream;
    private BufferedWriter sessionWriter;
    private CaptureByteDecoder outByteDecoder;
    private CaptureByteDecoder errByteDecoder;

    private boolean captureActive;
    private boolean writerFailed;
    private boolean downstreamFailureWasReported;

    // CONSTRUCTORS
    public TerminalSessionCaptureController() {
        this.CAPTURE_LOCK = new Object();

        this.runDirectory = null;
        this.sessionFileName = null;
        this.originalOutStream = null;
        this.originalErrStream = null;
        this.captureOutStream = null;
        this.captureErrStream = null;
        this.sessionWriter = null;
        this.outByteDecoder = null;
        this.errByteDecoder = null;

        this.captureActive = false;
        this.writerFailed = false;
        this.downstreamFailureWasReported = false;
    }

    // GETTERS & SETTERS
    public Path getRunDirectory() { return this.runDirectory; }
    public String getSessionFileName() { return this.sessionFileName; }
    public boolean isCaptureActive() { return this.captureActive; }

    // VALIDATORS
    private boolean validateStartInputArgs(
        Path runDirectory,
        String sessionFileName
    ) {
        try {
            if (runDirectory == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [runDirectory] is null.");
                return false;
            }

            if (sessionFileName == null || sessionFileName.isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [sessionFileName] is null or empty.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating terminal session capture start input arguments.", e);
            return false;
        }
    }

    private boolean validateRecordInputArgs(
        String input,
        String inputKind
    ) {
        try {
            if (input == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [input] is null.");
                return false;
            }

            if (inputKind == null || inputKind.isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [inputKind] is null or empty.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating terminal session input record arguments.", e);
            return false;
        }
    }

    private boolean validateSessionEntryArgs(
        String entry
    ) {
        try {
            if (entry == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [entry] is null.");
                return false;
            }

            if (entry.isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [entry] is empty.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating terminal session entry arguments.", e);
            return false;
        }
    }

    // IMPL
    public ProcessingResult<Boolean> start(
        FileLoggingConfigurations configurations,
        Path runDirectory
    ) {
        try {
            if (configurations == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [configurations] is null.");
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");
            }

            if (!configurations.FILE_LOGGING_TERMINAL_CAPTURE)
                return ProcessingResult.success(LogStatus.INFO, "Terminal session capture is disabled.", false);

            return start(runDirectory, configurations.FILE_LOGGING_TERMINAL_SESSION_FILE_NAME);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while starting terminal session capture from configurations.", e);
        }
    }

    public ProcessingResult<Boolean> start(
        Path runDirectory,
        String sessionFileName
    ) {
        try {
            if (!validateStartInputArgs(runDirectory, sessionFileName))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            synchronized (CAPTURE_LOCK) {
                if (this.captureActive)
                    return ProcessingResult.success(LogStatus.INFO, "Terminal session capture is already active.", true);

                Path sessionFilePath = runDirectory.resolve(sessionFileName);
                BufferedWriter newSessionWriter = Files.newBufferedWriter(sessionFilePath, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);

                try {
                    this.originalOutStream = System.out;
                    this.originalErrStream = System.err;
                    this.captureOutStream = new SessionCapturePrintStream(this.originalOutStream, false, this);
                    this.captureErrStream = new SessionCapturePrintStream(this.originalErrStream, true, this);

                    System.setOut(this.captureOutStream);
                    System.setErr(this.captureErrStream);
                }
                catch (Exception e) {
                    try {
                        newSessionWriter.close();
                    }
                    catch (Exception ignored) {

                    }

                    return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while installing terminal session capture streams.", e);
                }

                this.sessionWriter = newSessionWriter;
                this.outByteDecoder = new CaptureByteDecoder();
                this.errByteDecoder = new CaptureByteDecoder();

                this.runDirectory = runDirectory;
                this.sessionFileName = sessionFileName;
                this.captureActive = true;
                this.writerFailed = false;
                this.downstreamFailureWasReported = false;

                ACTIVE_CONTROLLER = this;

                return ProcessingResult.success(LogStatus.MESSAGE, "Terminal session capture was started in file [" + sessionFilePath.toString() + "].", true);
            }
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while starting terminal session capture.", e);
        }
    }

    public ProcessingResult<Boolean> stop() {
        try {
            synchronized (CAPTURE_LOCK) {
                if (!this.captureActive)
                    return ProcessingResult.success(LogStatus.INFO, "Terminal session capture is not active.", false);

                // deactivation comes first: a leftover capture wrapper inside the
                // stream chain keeps forwarding bytes downstream but appends nothing
                if (this.captureOutStream != null)
                    this.captureOutStream.deactivate();
                if (this.captureErrStream != null)
                    this.captureErrStream.deactivate();

                // the original streams are restored only when the capture wrapper
                // is still the installed System stream; an outer wrapper installed
                // on top keeps the capture stream in the chain as an inert
                // pass-through, mirroring the restore discipline of
                // TransientProgressFooterController.restoreInstalledStreams
                if (this.captureOutStream != null && this.originalOutStream != null && System.out == this.captureOutStream)
                    System.setOut(this.originalOutStream);

                if (this.captureErrStream != null && this.originalErrStream != null && System.err == this.captureErrStream)
                    System.setErr(this.originalErrStream);

                flushCapturedBytes(false, true);
                flushCapturedBytes(true, true);

                if (this.sessionWriter != null) {
                    try {
                        this.sessionWriter.close();
                    }
                    catch (Exception e) {
                        reportFailure(e);
                    }

                    this.sessionWriter = null;
                }

                this.outByteDecoder = null;
                this.errByteDecoder = null;
                this.captureActive = false;

                if (ACTIVE_CONTROLLER == this)
                    ACTIVE_CONTROLLER = null;

                return ProcessingResult.success(LogStatus.MESSAGE, "Terminal session capture was stopped.", true);
            }
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while stopping terminal session capture.", e);
        }
    }

    public ProcessingResult<Boolean> recordUserInput(
        String input,
        String inputKind
    ) {
        try {
            if (!validateRecordInputArgs(input, inputKind))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            synchronized (CAPTURE_LOCK) {
                if (!this.captureActive || this.writerFailed || this.sessionWriter == null)
                    return ProcessingResult.success(LogStatus.INFO, "Terminal session capture is not active.", false);

                String sanitizedInput = sanitizeCapturedText(input);
                return appendSessionEntry("[user-input:" + inputKind + "] " + sanitizedInput + "\n");
            }
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording terminal session input.", e);
        }
    }

    public ProcessingResult<Boolean> recordSessionEntry(
        String entry
    ) {
        try {
            if (!validateSessionEntryArgs(entry))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            synchronized (CAPTURE_LOCK) {
                if (!this.captureActive || this.writerFailed || this.sessionWriter == null)
                    return ProcessingResult.success(LogStatus.INFO, "Terminal session capture is not active.", false);

                String sanitizedEntry = sanitizeCapturedText(entry);
                return appendSessionEntry(sanitizedEntry + "\n");
            }
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while recording terminal session entry.", e);
        }
    }

    public static boolean isActiveCaptureStream(
        PrintStream stream
    ) {
        try {
            if (!(stream instanceof SessionCapturePrintStream))
                return false;

            return ((SessionCapturePrintStream) stream).isActive();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while checking terminal session capture stream.", e);
            return false;
        }
    }

    public static ProcessingResult<Boolean> captureDirectWrite(
        PrintStream targetStream,
        String text,
        boolean errorStream
    ) {
        // fast path: with no active capture session the hook is a no-op, so the
        // shared result is returned instead of allocating a ProcessingResult
        // (timestamp and output checks) for every raw terminal write fragment
        TerminalSessionCaptureController activeController = ACTIVE_CONTROLLER;
        if (activeController == null)
            return INACTIVE_CAPTURE_RESULT;

        try {
            if (text == null || text.isEmpty())
                return ProcessingResult.success(LogStatus.INFO, "Variable [text] is null or empty, nothing to capture.", false);

            if (isActiveCaptureStream(targetStream))
                return ProcessingResult.success(LogStatus.INFO, "Target stream is the active terminal session capture stream, the write is already captured.", false);

            return activeController.appendDirectSessionText(text);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while capturing direct terminal write.", e);
        }
    }

    // IMPL INTERNAL
    private ProcessingResult<Boolean> appendDirectSessionText(
        String text
    ) {
        synchronized (CAPTURE_LOCK) {
            if (!this.captureActive || this.writerFailed || this.sessionWriter == null)
                return ProcessingResult.success(LogStatus.INFO, "Terminal session capture is not active.", false);

            return appendSessionEntry(sanitizeCapturedText(text));
        }
    }

    private ProcessingResult<Boolean> appendSessionEntry(
        String sessionEntry
    ) {
        // caller must hold CAPTURE_LOCK with an active writer
        try {
            this.sessionWriter.write(sessionEntry);
            this.sessionWriter.flush();

            return ProcessingResult.success(LogStatus.INFO, "Entry was written into terminal session file.", true);
        }
        catch (Exception e) {
            reportFailure(e);
            return ProcessingResult.error(LogStatus.ERROR, "Cannot write entry into terminal session file.");
        }
    }

    private void appendCapturedBytes(
        byte[] bytes,
        int offset,
        int length,
        boolean errorStream
    ) {
        synchronized (CAPTURE_LOCK) {
            if (!this.captureActive || this.writerFailed || this.sessionWriter == null)
                return;

            CaptureByteDecoder byteDecoder = errorStream ? this.errByteDecoder : this.outByteDecoder;
            if (byteDecoder == null)
                return;

            String decodedText = byteDecoder.decode(bytes, offset, length, false);
            if (decodedText == null || decodedText.isEmpty())
                return;

            writeSessionText(decodedText);
        }
    }

    private void flushCapturedBytes(
        boolean errorStream,
        boolean endOfInput
    ) {
        synchronized (CAPTURE_LOCK) {
            if (!this.captureActive || this.writerFailed || this.sessionWriter == null)
                return;

            CaptureByteDecoder byteDecoder = errorStream ? this.errByteDecoder : this.outByteDecoder;
            if (byteDecoder == null)
                return;

            String remainingText = byteDecoder.decode(new byte[0], 0, 0, endOfInput);
            if (remainingText != null && !remainingText.isEmpty())
                writeSessionText(remainingText);
            else {
                try {
                    this.sessionWriter.flush();
                }
                catch (Exception e) {
                    reportFailure(e);
                }
            }
        }
    }

    private void writeSessionText(
        String text
    ) {
        // caller must hold CAPTURE_LOCK with an active writer; a failure degrades
        // to a one-time console warning and never breaks terminal output
        try {
            this.sessionWriter.write(sanitizeCapturedText(text));
            this.sessionWriter.flush();
        }
        catch (Exception e) {
            reportFailure(e);
        }
    }

    private void reportFailure(
        Exception exception
    ) {
        if (this.writerFailed)
            return;

        this.writerFailed = true;
        System.err.println("Terminal session capture failure: " + exception.getClass().getSimpleName() + ": " + exception.getMessage());
    }

    private void reportDownstreamFailure(
        Exception exception
    ) {
        if (this.downstreamFailureWasReported)
            return;

        this.downstreamFailureWasReported = true;
        ProcessingResult.error(LogStatus.EXCEPTION, "Exception while forwarding output through terminal session capture stream.", exception);
    }

    // TOOLS
    private static String sanitizeCapturedText(
        String text
    ) {
        if (text == null || text.isEmpty())
            return text;

        // order matters: OSC first (its payload may contain CSI-looking bytes),
        // then CSI (SGR colors, cursor moves, erase sequences), then the
        // remaining ESC and C0 controls except \n and \t, and finally the
        // carriage returns so footer frames land as readable lines
        String sanitizedText = OSC_SEQUENCE_PATTERN.matcher(text).replaceAll("");
        sanitizedText = CSI_SEQUENCE_PATTERN.matcher(sanitizedText).replaceAll("");
        sanitizedText = C0_CONTROL_PATTERN.matcher(sanitizedText).replaceAll("");
        sanitizedText = sanitizedText.replace("\r\n", "\n");
        sanitizedText = sanitizedText.replace("\r", "\n");

        return sanitizedText;
    }

    // INNER CLASSES
    public static class SessionCapturePrintStream extends PrintStream {

        // VARIABLES
        private volatile boolean active;

        // CONSTRUCTORS
        public SessionCapturePrintStream(
            PrintStream downstreamStream,
            boolean errorStream,
            TerminalSessionCaptureController controller
        ) {
            super(new SessionCaptureOutputStream(downstreamStream, errorStream, controller), true);
            this.active = true;
        }

        // GETTERS & SETTERS
        public boolean isActive() { return this.active; }

        // IMPL
        public void deactivate() { this.active = false; }
    }

    private static class SessionCaptureOutputStream extends OutputStream {

        // VARIABLES
        private final PrintStream TARGET_STREAM;
        private final boolean ERROR_STREAM;
        private final TerminalSessionCaptureController CONTROLLER;

        // CONSTRUCTORS
        public SessionCaptureOutputStream(
            PrintStream targetStream,
            boolean errorStream,
            TerminalSessionCaptureController controller
        ) {
            this.TARGET_STREAM = targetStream;
            this.ERROR_STREAM = errorStream;
            this.CONTROLLER = controller;
        }

        // IMPL
        @Override
        public void write(
            int outputByte
        ) {
            try {
                this.TARGET_STREAM.write(outputByte);
            }
            catch (Exception e) {
                this.CONTROLLER.reportDownstreamFailure(e);
            }

            this.CONTROLLER.appendCapturedBytes(new byte[] { (byte) outputByte }, 0, 1, this.ERROR_STREAM);
        }

        @Override
        public void write(
            byte[] outputBytes,
            int offset,
            int length
        ) {
            try {
                this.TARGET_STREAM.write(outputBytes, offset, length);
            }
            catch (Exception e) {
                this.CONTROLLER.reportDownstreamFailure(e);
            }

            this.CONTROLLER.appendCapturedBytes(outputBytes, offset, length, this.ERROR_STREAM);
        }

        @Override
        public void flush() {
            try {
                this.TARGET_STREAM.flush();
            }
            catch (Exception e) {
                this.CONTROLLER.reportDownstreamFailure(e);
            }

            this.CONTROLLER.flushCapturedBytes(this.ERROR_STREAM, false);
        }
    }

    private static class CaptureByteDecoder {

        // VARIABLES
        private final CharsetDecoder DECODER;
        private byte[] pendingBytes;
        private int pendingLength;

        // CONSTRUCTORS
        public CaptureByteDecoder() {
            this.DECODER = StandardCharsets.UTF_8.newDecoder();
            this.pendingBytes = new byte[16];
            this.pendingLength = 0;
        }

        // IMPL
        public String decode(
            byte[] bytes,
            int offset,
            int length,
            boolean endOfInput
        ) {
            try {
                int combinedLength = this.pendingLength + length;
                byte[] combinedBytes;
                int combinedOffset = 0;

                if (this.pendingLength > 0) {
                    combinedBytes = new byte[combinedLength];
                    System.arraycopy(this.pendingBytes, 0, combinedBytes, 0, this.pendingLength);
                    System.arraycopy(bytes, offset, combinedBytes, this.pendingLength, length);
                }
                else {
                    combinedBytes = bytes;
                    combinedOffset = offset;
                }

                ByteBuffer byteBuffer = ByteBuffer.wrap(combinedBytes, combinedOffset, combinedLength);
                CharBuffer charBuffer = CharBuffer.allocate(combinedLength + 16);

                this.DECODER.decode(byteBuffer, charBuffer, endOfInput);

                if (endOfInput) {
                    this.DECODER.flush(charBuffer);
                    this.DECODER.reset();
                }

                carryRemainingBytes(byteBuffer);

                charBuffer.flip();
                return charBuffer.toString();
            }
            catch (Exception e) {
                ProcessingResult.error(LogStatus.EXCEPTION, "Exception while decoding terminal session capture bytes.", e);
                return "";
            }
        }

        // TOOLS
        private void carryRemainingBytes(
            ByteBuffer byteBuffer
        ) {
            int remainingLength = byteBuffer.remaining();
            if (remainingLength < 1) {
                this.pendingLength = 0;
                return;
            }

            if (remainingLength > this.pendingBytes.length)
                this.pendingBytes = new byte[remainingLength * 2];

            byteBuffer.get(this.pendingBytes, 0, remainingLength);
            this.pendingLength = remainingLength;
        }
    }
}
