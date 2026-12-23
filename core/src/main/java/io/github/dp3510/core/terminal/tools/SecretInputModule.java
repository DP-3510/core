package io.github.dp3510.core.terminal.tools;
// java
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.PrintStream;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.function.BooleanSupplier;
// mvn
// own
import io.github.dp3510.core.interfaces.terminal.LxSecretInputInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

/**
 * Default {@link LxSecretInputInt} (lifecycle-hardening c-05): masked
 * interactive secret entry that NEVER materializes the value as a
 * {@code String}.
 *
 * <p><b>Read path:</b> bytes are consumed from an
 * {@link InterruptibleInputStreamModule} over the session input
 * ({@code System.in} by default). The shared-pump design of
 * {@code InterruptibleInputStreamModule} means this wrapper joins the
 * SAME per-source byte stream the terminal line editor uses — exactly
 * one pump ever consumes the underlying source, so no byte theft is
 * possible and reads stay interruptible/close-aware. This module is
 * driven on the terminal thread INSTEAD of the scanner line read, so
 * there is never a concurrent reader.
 *
 * <p><b>Echo suppression:</b> the read is wrapped in an
 * {@code stty -g} / {@code stty -echo} / restore cycle on
 * {@code /dev/tty} ({@link SttyCommandExecutorModule}). In raw console
 * mode echo is already off and the save/restore is exact; in simple
 * mode it suppresses tty echo for the duration of the read. When stty
 * is unavailable — including on piped/non-TTY input, where there is no
 * controlling terminal to suppress — the read proceeds with a WARNING:
 * piped stdin has no tty echo anyway, and typed characters on a real
 * console may echo (documented residual; availability of the recovery
 * lane beats masking).
 *
 * <p><b>Piped/non-TTY input:</b> nothing in the byte loop requires a
 * TTY — the lane engages whenever the secret flag is set, on a console
 * or a pipe alike. {@link #isInteractiveSecretInputAvailable()} reports
 * LANE READINESS, not TTY presence: the default implementation
 * answers {@code true} unconditionally because a non-TTY stream is
 * still a valid masked-lane source (echo suppression simply degrades
 * to the WARNING path above). Only custom implementations that
 * genuinely cannot read report {@code false}.</p>
 *
 * <p><b>Accumulation:</b> input accumulates DIRECTLY into a
 * {@code char[maxLength]} buffer — UTF-8 sequences are decoded
 * incrementally through a {@link CharsetDecoder} into a small scratch
 * {@link CharBuffer}; no {@code String} is ever constructed from the
 * secret chars. Backspace (8/127) deletes the last char, Ctrl-C (3)
 * clears the accumulated input (mirroring the line editor's
 * {@code clearLine}), Enter submits, ESC cancels. Over-length input is
 * rejected DURING accumulation — the buffer is wiped and an error
 * result returned, never silently truncated.
 *
 * <p><b>Wipe contract:</b> the internal accumulation buffer is
 * {@code Arrays.fill(buf, '\0')} on EVERY exit — success (after the
 * fresh defensive copy is taken), error, interrupt, EOF and cancel —
 * see {@link #fetchLastWipedBufferSizeForTest()} for the test hook.
 * The returned {@code char[]} is caller-owned; callers must wipe it
 * (the {@code writeSecret} lane already does).
 *
 * <p><b>Documented deviations from the full line editor:</b> no
 * history, no tab completion, no arrow-key editing — ESC cancels the
 * read (a lone ESC or an arrow-key sequence aborts the prompt; the
 * operator retries). A {@code '\r'} not paired with {@code '\n'} is
 * ignored unless no further byte is available, in which case it
 * submits (a split {@code \r\n} pair can leave one stray empty line on
 * the NEXT consumer — cosmetic residual only).
 */
public class SecretInputModule implements LxSecretInputInt {

    // CONSTANTS
    private static final int MAX_UTF8_SEQUENCE_BYTES = 4;
    private static final int DECODE_SCRATCH_CHARS = 8;
    private static final int ESCAPE_DRAIN_LIMIT = 8;

    // VARIABLES
    private final InterruptibleInputStreamModule INPUT;
    private final PrintStream MASK_OUTPUT;
    private final SttyCommandExecutorModule STTY;
    // lane-readiness probe (the field name predates the non-TTY
    // ungating): true means "this implementation can run the masked
    // byte lane" — console or pipe alike; false is reserved for
    // genuinely unable lanes (custom wiring / tests)
    private final BooleanSupplier INTERACTIVE_AVAILABLE;

    // TEST SUPPORT — size of the internal accumulation buffer last
    // wiped (0 before the first readSecret call); proves the
    // consume-and-destroy discipline without exposing the buffer
    private volatile int lastWipedBufferSize;

    // a '\r' submit may be followed by a '\n' that belongs to the
    // PAIR, not to the next line; the flag makes a SUBSEQUENT
    // readSecret skip one leading line feed (the terminal scanner
    // path cannot be intercepted — documented cosmetic residual)
    private boolean skipNextLineFeed;

    // CONSTRUCTORS
    @SuppressWarnings("this-escape")
    public SecretInputModule() {
        this(
            System.in,
            System.out,
            new SttyCommandExecutorModule(),
            // lane-readiness probe: the default System.in-backed lane
            // engages on ANY input — console or pipe alike — because
            // the byte loop has no TTY dependency and echo suppression
            // already degrades to the existing WARNING paths. Tests and
            // custom wiring may still inject false to simulate a
            // genuinely unavailable lane
            () -> true
        );
    }

    /**
     * Minimal public injectable-stream seam (secret-zero s7): binds the
     * masked lane to an explicit input stream instead of
     * {@code System.in} — used by tests and custom wiring that drive
     * the lane over a piped or redirected source. Echo suppression uses
     * the default {@link SttyCommandExecutorModule} on {@code /dev/tty}
     * (degrading to the existing WARNING path when no controlling
     * terminal exists) and the lane-readiness probe defaults to
     * "always ready", identical to {@link #SecretInputModule()}.
     *
     * @param inputStream the byte source the masked lane reads; must
     *        not be {@code null}
     * @since 2.0.0
     */
    public SecretInputModule(
        InputStream inputStream
    ) {
        this(inputStream, System.out, new SttyCommandExecutorModule(), null);
    }

    // package-private seams for hermetic tests: the input stream,
    // mask output, stty executor (null disables echo suppression) and
    // the lane-readiness probe are all injectable
    SecretInputModule(
        InputStream inputStream,
        PrintStream maskOutput,
        SttyCommandExecutorModule sttyCommandExecutor,
        BooleanSupplier interactiveAvailable
    ) {
        this.INPUT = new InterruptibleInputStreamModule(inputStream);
        this.MASK_OUTPUT = maskOutput == null ? System.out : maskOutput;
        this.STTY = sttyCommandExecutor;
        // same lane-readiness semantics as the default constructor: a
        // null probe means "always ready" — non-TTY input is a valid
        // masked-lane source; only an explicit false (custom wiring)
        // simulates an unavailable lane
        this.INTERACTIVE_AVAILABLE = interactiveAvailable == null
            ? () -> true
            : interactiveAvailable;

        this.lastWipedBufferSize = 0;
        this.skipNextLineFeed = false;
    }

    // LxSecretInputInt
    @Override
    public String getSecretInputId() {
        return "secret-input";
    }

    @Override
    public boolean isInteractiveSecretInputAvailable() {
        try {
            return this.INTERACTIVE_AVAILABLE.getAsBoolean();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while probing interactive secret input availability.", e);
            return false;
        }
    }

    @Override
    public ProcessingResult<char[]> readSecret(
        char[] prompt,
        int maxLength
    ) {
        char[] accumulation = null;
        String savedConsoleMode = null;
        boolean echoSuppressed = false;

        try {
            if (maxLength < 1)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Secret input max length [" + maxLength + "] is invalid; it must be at least [1].");

            if (!isInteractiveSecretInputAvailable())
                return ProcessingResult.error(LogStatus.WARNING,
                    "The masked secret input lane is not available; the caller must fall back to the ordinary input path.");

            // the prompt is caller-supplied PUBLIC text (never the
            // secret itself); callers that already rendered their own
            // prompt pass null/empty
            if (prompt != null && prompt.length > 0)
                this.MASK_OUTPUT.print(new String(prompt));

            // echo suppression on the controlling terminal — exact
            // save/restore so raw-mode flags (-icanon) survive; when
            // stty is absent the read still proceeds (residual:
            // characters may echo — warned, never silent)
            if (this.STTY != null) {
                ProcessingResult<String> savedModeResult = this.STTY.processing("-g");

                if (savedModeResult != null
                    && Boolean.TRUE.equals(savedModeResult.getSuccess())
                    && savedModeResult.getData() != null) {
                    savedConsoleMode = savedModeResult.getData();

                    ProcessingResult<String> noEchoResult = this.STTY.processing("-echo");
                    if (noEchoResult != null && Boolean.TRUE.equals(noEchoResult.getSuccess()))
                        echoSuppressed = true;
                    else
                        ProcessingResult.error(LogStatus.WARNING,
                            "Secret input echo could not be disabled; typed characters may be echoed by the console.");
                }
                else {
                    ProcessingResult.error(LogStatus.WARNING,
                        "Secret input echo suppression is unavailable; typed characters may be echoed by the console.");
                }
            }

            accumulation = new char[maxLength];

            SecretReadOutcome outcome = readSecretChars(accumulation, maxLength);

            if (outcome.failureReason != null)
                return ProcessingResult.error(
                    outcome.interrupted
                        ? LogStatus.WARNING
                        : LogStatus.ERROR,
                    "Secret input failed: " + outcome.failureReason + ".");

            // success: hand out a FRESH defensive copy — the internal
            // buffer is wiped by the finally below before return
            char[] secretChars = Arrays.copyOf(accumulation, outcome.charCount);

            this.MASK_OUTPUT.print('\n');
            this.MASK_OUTPUT.flush();

            return ProcessingResult.success(LogStatus.INFO,
                "Secret input was read.", secretChars);
        }
        catch (InterruptedIOException e) {
            return ProcessingResult.error(LogStatus.WARNING,
                "Secret input reading was interrupted.", e);
        }
        catch (IOException e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while reading secret input.", e);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while reading secret input.", e);
        }
        finally {
            // consume-and-destroy: the accumulation buffer is wiped on
            // EVERY exit path — success, error, interrupt, EOF, cancel
            if (accumulation != null) {
                Arrays.fill(accumulation, '\0');
                this.lastWipedBufferSize = accumulation.length;
            }

            // restore the console mode exactly as found; a failed
            // restore is reported but never masks the read outcome
            if (echoSuppressed && savedConsoleMode != null && this.STTY != null) {
                ProcessingResult<String> restoreResult = this.STTY.processing(savedConsoleMode);
                if (restoreResult == null || !Boolean.TRUE.equals(restoreResult.getSuccess()))
                    ProcessingResult.error(LogStatus.ERROR,
                        "The console mode could not be restored after secret input; run command [stty sane] manually if the console looks broken.");
            }
        }
    }

    // TEST SUPPORT (package-private): size of the accumulation buffer
    // wiped by the most recent readSecret call — 0 before the first
    // call; lets tests prove the wipe discipline without reflection
    int fetchLastWipedBufferSizeForTest() {
        return this.lastWipedBufferSize;
    }

    // READ LOOP DRIVER — owns the decoder and the two intermediate
    // staging buffers; the loop itself never constructs a String from
    // secret chars. Both intermediates held secret material during the
    // read, so they are wiped on EVERY exit path — submit, error,
    // interrupt, EOF and cancel — before the outcome is returned
    private SecretReadOutcome readSecretChars(
        char[] accumulation,
        int maxLength
    ) throws IOException {
        CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPLACE)
            .onUnmappableCharacter(CodingErrorAction.REPLACE);

        CharBuffer decodeScratch = CharBuffer.allocate(DECODE_SCRATCH_CHARS);
        byte[] sequenceBytes = new byte[MAX_UTF8_SEQUENCE_BYTES];

        try {
            return readSecretCharsLoop(decoder, decodeScratch, sequenceBytes, accumulation, maxLength);
        }
        finally {
            // wipe contract: zero the FULL backing array of the decode
            // scratch (array() exposes every capacity slot regardless of
            // position/limit) and the UTF-8 sequence staging bytes
            Arrays.fill(decodeScratch.array(), '\0');
            Arrays.fill(sequenceBytes, (byte) 0);
        }
    }

    // READ LOOP — accumulates into the caller-provided char[] buffer;
    // never constructs a String from secret chars. Returns the outcome
    // (char count on submit, failure reason otherwise). The decoder,
    // decode scratch and sequence staging array are caller-owned and
    // wiped by readSecretChars on every exit path.
    private SecretReadOutcome readSecretCharsLoop(
        CharsetDecoder decoder,
        CharBuffer decodeScratch,
        byte[] sequenceBytes,
        char[] accumulation,
        int maxLength
    ) throws IOException {
        int sequencePosition = 0;
        int sequenceLength = 0;
        int charCount = 0;
        boolean skipLineFeed = this.skipNextLineFeed;
        this.skipNextLineFeed = false;

        while (true) {
            int inputByte = this.INPUT.read();

            if (inputByte == -1)
                return SecretReadOutcome.failure("the input stream was closed", false);

            // a '\n' immediately following a submitted '\r' belongs to
            // the pair, not to the next line
            if (skipLineFeed) {
                skipLineFeed = false;
                if (inputByte == '\n')
                    continue;
            }

            if (inputByte == '\n')
                return SecretReadOutcome.success(charCount);

            if (inputByte == '\r') {
                // Enter arrives as '\n' on every supported console
                // configuration (icrnl stays enabled); a bare '\r' is
                // only a submit when a paired '\n' confirms it or no
                // further byte is available — otherwise it is noise
                if (this.INPUT.available() > 0) {
                    int nextByte = this.INPUT.read();
                    if (nextByte == '\n' || nextByte == -1)
                        return SecretReadOutcome.success(charCount);

                    // lone CR before a real byte: ignore the CR and
                    // reprocess the byte that followed it
                    inputByte = nextByte;
                }
                else {
                    this.skipNextLineFeed = true;
                    return SecretReadOutcome.success(charCount);
                }
            }

            if (inputByte == 8 || inputByte == 127) {
                // backspace — mirrors the line editor minimally: drop
                // the last accumulated char (and any partial UTF-8
                // sequence), erase one mask glyph
                if (sequencePosition > 0) {
                    sequencePosition = 0;
                    sequenceLength = 0;
                }
                else if (charCount > 0) {
                    charCount--;
                    accumulation[charCount] = '\0';
                    eraseMaskGlyph();
                }
                continue;
            }

            if (inputByte == 3) {
                // Ctrl-C — mirrors the editor's clearLine: drop the
                // accumulated input and keep reading
                eraseMaskGlyphs(charCount);
                charCount = 0;
                sequencePosition = 0;
                sequenceLength = 0;
                continue;
            }

            if (inputByte == 27) {
                // ESC cancels the read (minimal editing: no arrow-key
                // support); drain a bounded tail so a following escape
                // sequence cannot leak into the next line
                drainEscapeTail();
                return SecretReadOutcome.failure("the input was cancelled", true);
            }

            if (inputByte == 4) {
                // Ctrl-D is not handled by the line editor either —
                // ignored, never a submit
                continue;
            }

            if (inputByte < 32)
                continue;

            // printable ASCII fast path — one byte, one char, no decode
            if (inputByte < 128) {
                if (sequencePosition > 0) {
                    // a non-continuation byte mid-sequence: flush the
                    // truncated sequence as malformed, then reprocess
                    // this byte normally
                    int flushed = decodeSequence(
                        decoder, decodeScratch, sequenceBytes,
                        sequencePosition, accumulation, charCount, maxLength);
                    if (flushed < 0)
                        return SecretReadOutcome.failure(
                            "the input exceeded the maximum length [" + maxLength + "]", false);
                    charCount = flushed;
                    sequencePosition = 0;
                    sequenceLength = 0;
                }

                if (charCount >= maxLength)
                    return SecretReadOutcome.failure(
                        "the input exceeded the maximum length [" + maxLength + "]", false);

                accumulation[charCount++] = (char) inputByte;
                printMaskGlyph();
                continue;
            }

            // UTF-8 multi-byte assembly: continuation bytes extend the
            // current sequence; a new lead byte or stray continuation
            // flushes the pending sequence as malformed first
            if ((inputByte & 0xC0) == 0x80 && sequencePosition > 0) {
                sequenceBytes[sequencePosition++] = (byte) inputByte;
                if (sequencePosition == sequenceLength) {
                    int decoded = decodeSequence(
                        decoder, decodeScratch, sequenceBytes,
                        sequencePosition, accumulation, charCount, maxLength);
                    if (decoded < 0)
                        return SecretReadOutcome.failure(
                            "the input exceeded the maximum length [" + maxLength + "]", false);
                    charCount = decoded;
                    sequencePosition = 0;
                    sequenceLength = 0;
                }
                continue;
            }

            if (sequencePosition > 0) {
                int flushed = decodeSequence(
                    decoder, decodeScratch, sequenceBytes,
                    sequencePosition, accumulation, charCount, maxLength);
                if (flushed < 0)
                    return SecretReadOutcome.failure(
                        "the input exceeded the maximum length [" + maxLength + "]", false);
                charCount = flushed;
                sequencePosition = 0;
                sequenceLength = 0;
            }

            sequenceLength = utf8SequenceLength(inputByte);
            sequenceBytes[0] = (byte) inputByte;
            sequencePosition = 1;

            if (sequenceLength == 1) {
                int decoded = decodeSequence(
                    decoder, decodeScratch, sequenceBytes,
                    sequencePosition, accumulation, charCount, maxLength);
                if (decoded < 0)
                    return SecretReadOutcome.failure(
                        "the input exceeded the maximum length [" + maxLength + "]", false);
                charCount = decoded;
                sequencePosition = 0;
                sequenceLength = 0;
            }
        }
    }

    // decodes one complete (possibly truncated/malformed) UTF-8
    // sequence into the accumulation buffer; returns the new char
    // count or -1 when appending would exceed maxLength — the caller
    // then rejects the whole input (never truncates a secret)
    private int decodeSequence(
        CharsetDecoder decoder,
        CharBuffer decodeScratch,
        byte[] sequenceBytes,
        int sequenceLength,
        char[] accumulation,
        int charCount,
        int maxLength
    ) {
        // the 3-arg decode/flush return CoderResult (never throw with
        // REPLACE actions); the scratch is sized for the largest
        // possible expansion of one UTF-8 sequence, so OVERFLOW cannot
        // occur — the result is intentionally not inspected
        decodeScratch.clear();
        decoder.decode(ByteBuffer.wrap(sequenceBytes, 0, sequenceLength), decodeScratch, true);
        decoder.flush(decodeScratch);
        decoder.reset();
        decodeScratch.flip();

        while (decodeScratch.hasRemaining()) {
            if (charCount >= maxLength)
                return -1;

            accumulation[charCount++] = decodeScratch.get();
            printMaskGlyph();
        }

        return charCount;
    }

    private static int utf8SequenceLength(
        int leadByte
    ) {
        if (leadByte >= 0xF0 && leadByte <= 0xF7)
            return 4;
        if (leadByte >= 0xE0 && leadByte <= 0xEF)
            return 3;
        if (leadByte >= 0xC0 && leadByte <= 0xDF)
            return 2;

        // stray continuation byte or out-of-range lead — decode the
        // single byte so the decoder emits U+FFFD
        return 1;
    }

    // MASKING — the only feedback the operator gets per entered char
    private void printMaskGlyph() {
        try {
            this.MASK_OUTPUT.print('*');
            this.MASK_OUTPUT.flush();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while printing the secret input mask glyph.", e);
        }
    }

    private void eraseMaskGlyph() {
        try {
            this.MASK_OUTPUT.print("\b \b");
            this.MASK_OUTPUT.flush();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while erasing the secret input mask glyph.", e);
        }
    }

    private void eraseMaskGlyphs(
        int count
    ) {
        for (int i = 0; i < count; i++)
            eraseMaskGlyph();
    }

    // bounded drain of an escape-sequence tail after ESC-cancel so a
    // following "[A"/"[3~" cannot leak into the next submitted line;
    // best-effort — bytes that arrive after the drain window are the
    // documented residual
    private void drainEscapeTail() {
        try {
            for (int i = 0; i < ESCAPE_DRAIN_LIMIT && this.INPUT.available() > 0; i++) {
                if (this.INPUT.read() == -1)
                    break;
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while draining the secret input escape tail.", e);
        }
    }

    // READ OUTCOME
    private static final class SecretReadOutcome {
        final int charCount;
        final String failureReason;
        final boolean interrupted;

        private SecretReadOutcome(
            int charCount,
            String failureReason,
            boolean interrupted
        ) {
            this.charCount = charCount;
            this.failureReason = failureReason;
            this.interrupted = interrupted;
        }

        static SecretReadOutcome success(
            int charCount
        ) {
            return new SecretReadOutcome(charCount, null, false);
        }

        static SecretReadOutcome failure(
            String failureReason,
            boolean interrupted
        ) {
            return new SecretReadOutcome(0, failureReason, interrupted);
        }
    }
}
