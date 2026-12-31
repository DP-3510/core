package io.github.dp3510.core.terminal.tools;
// java
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharsetEncoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.BooleanSupplier;
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.terminal.LxTerminalCompletionProviderInt;
import io.github.dp3510.core.modules.TerminalConfigurationsModule;
import io.github.dp3510.core.terminal.invocation.TerminalCompletionCandidate;
import io.github.dp3510.core.terminal.invocation.TerminalCompletionResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class TerminalInputStreamModule extends InputStream {

    // VARIABLES
    private static final int DEFAULT_HISTORY_MAX_SIZE = 100;
    private static final int DEFAULT_COMPLETION_MAX_ROWS = 8;
    private static final int DEFAULT_ESCAPE_SEQUENCE_TIMEOUT_MS = 100;
    private static final long ESCAPE_POLL_SLICE_MILLIS = 10;
    private static final String ANSI_DIM = "\u001B[2m";

    private final ConsoleControllerModule CONSOLE_CONTROLLER;
    private final InterruptibleInputStreamModule INPUT_STREAM;

    private final ArrayList<String> HISTORY;

    private byte[] pendingLine;
    private int pendingLinePosition;

    private final StringBuilder BUFFER;
    private int cursorPosition;
    private int historyPosition;

    private boolean promptDrawn;
    private boolean lineActive;
    private boolean inputLineDrawn;
    private int progressRowsDrawn;
    private TerminalFooterBlock footerBlock;
    private boolean metricsLineDrawn;
    private boolean cursorAtLineStart;
    private boolean skipNextLineFeed;
    private int pushedBackByte;

    // `\` line continuation (line-editor.md §2.4): BUFFER always holds the
    // LOGICAL line; a trailing backslash at Enter commits the fragment
    // for scrollback echo and defers the submit. committedEchoLength is
    // the BUFFER offset up to which fragments were already echoed —
    // echo bookkeeping only, the logical line is always correct. All
    // fields are only touched under the CONSOLE_CONTROLLER monitor
    private boolean continuationActive;
    private int committedEchoLength;

    // TAB completion (line-editor.md §2.2-2.3): the provider is wired by
    // TerminalModule.start() via setCompletionProvider; null keeps TAB a
    // no-op so test/simple constructions stay unchanged. All fields are
    // only touched under the CONSOLE_CONTROLLER monitor
    private LxTerminalCompletionProviderInt completionProvider;
    private List<TerminalCompletionCandidate> completionCandidates;
    private String completionTokenPrefix;
    private boolean completionListVisible;
    private int completionRowsDrawn;

    // history suppression seams (line-editor.md §2.5 / terminal-loop
    // §1.5, ruling C3-B3 — editor-04 sole owner): the
    // interactiveInputActive supplier is wired by TerminalModule.start()
    // (interactive-command AND approval-prompt answers are command
    // ANSWERS, not commands — they must never enter history) and the
    // historySuppressed flag is toggled by the approval controller's
    // HistorySuppressionInt seam for the duration of each prompt; both
    // are read only inside submitLine under the CONSOLE_CONTROLLER
    // monitor, so plain fields suffice
    private BooleanSupplier interactiveInputActive;
    private boolean historySuppressed;

    // secret-zero s3 late-flag routing: the terminal thread pushes the
    // isSecretInputExpected() result it already computed in
    // TerminalModule.processPendingSecretInput onto this volatile
    // snapshot once per await cycle — a single-writer volatile store,
    // NO lock and NO user callback (isSecretInputExpected invokes the
    // command's fetchSecretInputExpected callback and must never run
    // under CONSOLE_CONTROLLER). submitLine/commitContinuationFragment
    // read it inside the monitor to divert a committed secret line
    // WITHOUT materializing it as a String
    private volatile boolean secretInputExpectedSnapshot;

    // single-slot consume-once marker for the MOST RECENTLY submitted
    // line — set EVERY submitLine (true or false) under
    // CONSOLE_CONTROLLER; the terminal loop consumes it through
    // consumeLastLineSecretMarker() to route the delivered bytes
    // through writeSecretCommandInput without a String
    private boolean lastLineSecret;

    // CONSTRUCTORS
    public TerminalInputStreamModule(
        ConsoleControllerModule consoleController,
        InputStream inputStream
    ) {
        this.CONSOLE_CONTROLLER = consoleController;
        this.INPUT_STREAM = new InterruptibleInputStreamModule(inputStream);
        this.HISTORY = new ArrayList<>();

        this.pendingLine = new byte[0];
        this.pendingLinePosition = 0;

        this.BUFFER = new StringBuilder();
        this.cursorPosition = 0;
        this.historyPosition = -1;

        this.promptDrawn = false;
        this.lineActive = false;
        this.inputLineDrawn = false;
        this.progressRowsDrawn = 0;
        this.footerBlock = null;
        this.metricsLineDrawn = false;
        this.cursorAtLineStart = true;
        this.skipNextLineFeed = false;
        this.pushedBackByte = -1;

        this.continuationActive = false;
        this.committedEchoLength = 0;

        this.completionProvider = null;
        this.completionCandidates = Collections.emptyList();
        this.completionTokenPrefix = "";
        this.completionListVisible = false;
        this.completionRowsDrawn = 0;

        this.interactiveInputActive = null;
        this.historySuppressed = false;

        this.secretInputExpectedSnapshot = false;
        this.lastLineSecret = false;
    }

    // READ
    @Override
    public int read() throws IOException {
        synchronized (CONSOLE_CONTROLLER) {
            if (pendingLinePosition < pendingLine.length)
                return pendingLine[pendingLinePosition++] & 0xFF;
        }

        boolean wasLineRead = readNewLine();
        if (!wasLineRead)
            return -1;

        synchronized (CONSOLE_CONTROLLER) {
            return pendingLine[pendingLinePosition++] & 0xFF;
        }
    }

    @Override
    public int read(
        byte[] targetBuffer,
        int offset,
        int length
    ) throws IOException {
        if (length == 0)
            return 0;

        int firstByte = read();
        if (firstByte == -1)
            return -1;

        targetBuffer[offset] = (byte) firstByte;

        int readBytesCount = 1;
        synchronized (CONSOLE_CONTROLLER) {
            while (readBytesCount < length && pendingLinePosition < pendingLine.length) {
                targetBuffer[offset + readBytesCount] = pendingLine[pendingLinePosition++];
                readBytesCount++;
            }
        }

        return readBytesCount;
    }

    @Override
    public int available() throws IOException {
        synchronized (CONSOLE_CONTROLLER) {
            return pendingLine.length - pendingLinePosition;
        }
    }

    // c-05 masked-lane wake support: true when reads on this session
    // return -1 immediately — the session was closed or the shared
    // source hit EOF. Lets the terminal's parked-input poll distinguish
    // "no committed line yet" from "input closed" without blocking in
    // the line editor
    public boolean isEnded() {
        return INPUT_STREAM.isEnded();
    }

    // s3 masked-lane wake support: true when the INNER session stream
    // already holds undelivered bytes — keystrokes waiting for the
    // line editor. Lets the terminal's parked-input poll distinguish
    // "operator is mid-line" (the editor's blocking read() must run to
    // process them — it parks inside readNewLine exactly like the
    // pre-fix Scanner read did) from "nothing typed yet" (keep
    // polling so a rising secret flag still engages the masked lane
    // first). Non-blocking: InterruptibleInputStreamModule.available()
    // covers the pump ring AND the OS pipe without consuming
    public boolean hasPendingInput() {
        try {
            return this.INPUT_STREAM.available() > 0;
        }
        catch (IOException e) {
            // an availability failure must not hide input — degrade to
            // ready and let the read path surface the real error
            return true;
        }
    }

    // closing unblocks the inner read loop so the terminal thread can stop
    @Override
    public void close() {
        INPUT_STREAM.close();
    }

    // GETTERS
    public boolean fetchCursorAtLineStart() {
        synchronized (CONSOLE_CONTROLLER) {
            return this.cursorAtLineStart;
        }
    }

    public boolean fetchFooterBlockDrawn() {
        synchronized (CONSOLE_CONTROLLER) {
            return this.inputLineDrawn || this.progressRowsDrawn > 0
                || this.metricsLineDrawn || this.completionRowsDrawn > 0;
        }
    }

    public boolean isInputLineActive() {
        synchronized (CONSOLE_CONTROLLER) {
            return this.lineActive;
        }
    }

    // IMPL
    public void reopen() {
        INPUT_STREAM.reopen();
    }

    public void eraseInputLine() {
        eraseFooter();
    }

    public void redrawInputLine() {
        redrawFooter();
    }

    public void eraseFooter() {
        Exception caughtException = null;

        synchronized (CONSOLE_CONTROLLER) {
            try {
                eraseFooterUnsafe();
            }
            catch (Exception e) {
                caughtException = e;
            }
        }

        if (caughtException != null)
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while erasing terminal footer.", caughtException);
    }

    public void redrawFooter() {
        Exception caughtException = null;

        synchronized (CONSOLE_CONTROLLER) {
            try {
                redrawFooterUnsafe();
            }
            catch (Exception e) {
                caughtException = e;
            }
        }

        if (caughtException != null)
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while redrawing terminal footer.", caughtException);
    }

    // on-demand terminal width re-probe (`stty size`) — delegates to the
    // console controller; call after a detected resize or on a timer so
    // erase geometry and footer validation track the new width
    public ProcessingResult<Integer> refreshTerminalWidth() {
        return CONSOLE_CONTROLLER.refreshTerminalWidth();
    }

    public void markCursorAtLineStart(
        boolean cursorAtLineStart
    ) {
        synchronized (CONSOLE_CONTROLLER) {
            this.cursorAtLineStart = cursorAtLineStart;
        }
    }

    // a footer block replaces the single progress row with N rows root->leaf;
    // a null block restores the single footer line stored on the console controller
    void setFooterBlock(
        TerminalFooterBlock footerBlock
    ) {
        synchronized (CONSOLE_CONTROLLER) {
            this.footerBlock = footerBlock;
        }
    }

    TerminalFooterBlock fetchFooterBlock() {
        synchronized (CONSOLE_CONTROLLER) {
            return this.footerBlock;
        }
    }

    // TAB-completion seam (line-editor.md §2.1): wired by
    // TerminalModule.start() with a registry-backed provider; null keeps
    // TAB a no-op so test/simple constructions stay unchanged
    public void setCompletionProvider(
        LxTerminalCompletionProviderInt completionProvider
    ) {
        synchronized (CONSOLE_CONTROLLER) {
            this.completionProvider = completionProvider;
        }
    }

    // history suppression seam (line-editor.md §2.5a): wired once by
    // TerminalModule.start(); null keeps every submitted line storable
    // so test/simple constructions stay unchanged
    public void setInteractiveInputActiveSupplier(
        BooleanSupplier interactiveInputActive
    ) {
        synchronized (CONSOLE_CONTROLLER) {
            this.interactiveInputActive = interactiveInputActive;
        }
    }

    // history suppression seam (line-editor.md §2.5b): toggled by the
    // approval controller's HistorySuppressionInt for the duration of
    // each approval prompt so `y`/`n`/`--change-args …` replies are
    // never stored in line history
    public void setHistorySuppressed(
        boolean historySuppressed
    ) {
        synchronized (CONSOLE_CONTROLLER) {
            this.historySuppressed = historySuppressed;
        }
    }

    // s3 late-flag routing: pushed volatile snapshot of the active
    // command's pending-secret flag — written ONLY by the terminal
    // thread inside TerminalModule.processPendingSecretInput (one
    // await-cycle cadence); a cheap volatile store, never a lock and
    // never a callback. submitLine reads it under CONSOLE_CONTROLLER
    // to choose the no-String secret branch; any future reader must
    // not invoke user callbacks while holding the monitor
    public void setSecretInputExpectedSnapshot(
        boolean secretInputExpected
    ) {
        this.secretInputExpectedSnapshot = secretInputExpected;
    }

    // consume-once marker for the most recently submitted line:
    // returns true iff that submit took the secret branch and ALWAYS
    // clears — one line per readNewLine makes staleness impossible,
    // and consuming unconditionally prevents a '$'-escaped line's
    // state from leaking into the next line
    public boolean consumeLastLineSecretMarker() {
        synchronized (CONSOLE_CONTROLLER) {
            boolean marker = this.lastLineSecret;
            this.lastLineSecret = false;
            return marker;
        }
    }

    // P2 terminal input gate: delivers ONE externally submitted line as
    // a committed pendingLine — the same byte contract a submitted
    // editor line produces, so the terminal loop's line read, the
    // interactive guard, continuation accumulation, approval answers
    // and session capture all treat it identically to typed input.
    //
    // WHY pendingLine AND NOT KEYSTROKE INJECTION: routing the bytes
    // through INPUT_STREAM as fake keystrokes would (a) merge the line
    // into an operator's half-typed BUFFER and (b) DEADLOCK on a
    // gate-driven `\`-continuation — the busy check below rejects while
    // BUFFER/continuationActive is set, but a continuation fragment
    // keeps BOTH set until the NEXT fragment arrives, so the second
    // fragment could never be injected. The pendingLine slot bypasses
    // the editor buffer entirely: the loop-level continuation
    // accumulator in TerminalModule joins the fragments exactly like
    // typed input, and the busy check becomes exact — inject only when
    // the editor is completely idle (no undelivered committed line, no
    // buffer content, no unprocessed keystrokes in the inner stream).
    //
    // BUSY CONTRACT: success=false WITHOUT injecting means "remains
    // queued" — the gate requeues and retries on the next await cycle;
    // lines never overtake each other. The injected line is NOT echoed
    // to the physical console (the submitting frontend owns its own
    // display; session capture still records it) and does NOT enter
    // line history — identical to the interactive-answer suppression
    // outcome, documented honestly.
    public ProcessingResult<Boolean> injectExternalLine(
        String line
    ) {
        try {
            if (line == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Variable [line] is null.");

            if (line.indexOf('\n') >= 0 || line.indexOf('\r') >= 0)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Terminal input gate line must not contain an embedded line break; the gate owns the terminator.");

            boolean injected = false;
            synchronized (CONSOLE_CONTROLLER) {
                if (this.pendingLinePosition >= this.pendingLine.length
                    && this.BUFFER.length() == 0
                    && !this.continuationActive
                    && !hasPendingKeystrokesUnsafe()) {
                    this.pendingLine = (line + "\n")
                        .getBytes(StandardCharsets.UTF_8);
                    this.pendingLinePosition = 0;
                    // the injected line never passed submitLine, so no
                    // secret marker can describe it — clearing here
                    // keeps a stale marker from a previous submit from
                    // being misattributed to this line's read
                    this.lastLineSecret = false;
                    injected = true;
                }
            }

            if (!injected)
                return ProcessingResult.errorWithoutOutput(LogStatus.INFO,
                    "Terminal input gate line remains queued: the line editor is busy.");

            return ProcessingResult.success(LogStatus.INFO,
                "Terminal input gate line was injected.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while injecting a terminal input gate line.", e);
        }
    }

    // RAW-KEY LANE — appends externally submitted KEYSTROKE bytes to
    // the SAME inner session ring real stdin bytes feed, so the
    // editor's processKey treats them as genuine typing: BUFFER
    // editing, history, TAB completion, the '\'-continuation
    // accumulator, the secret echo mask and the '> ' prompt redraws
    // all run unchanged. This is the deliberate counterpart of
    // injectExternalLine: gate LINES bypass the editor buffer (they
    // must never merge into a half-typed operator line), while UI
    // keystrokes MUST merge — the submitting frontend IS the
    // keyboard, so its bytes interleave with stdin bytes on the
    // shared ring in plain FIFO order. Fail-fast bounds come from
    // InterruptibleInputStreamModule.injectInputBytes: a closed
    // session or a full ring rejects honestly and the caller
    // re-delivers.
    public ProcessingResult<Boolean> injectKeyBytes(
        byte[] bytes,
        int offset,
        int length
    ) {
        return this.INPUT_STREAM.injectInputBytes(bytes, offset, length);
    }

    // CONSOLE_CONTROLLER-monitor variant of hasPendingInput(): true
    // when the inner session stream still holds undelivered bytes —
    // operator keystrokes or a previous injection the editor has not
    // consumed yet. An IOException degrades to BUSY (true): an
    // availability failure must never let a gate line merge into
    // unverifiable input
    private boolean hasPendingKeystrokesUnsafe() {
        try {
            return this.INPUT_STREAM.available() > 0;
        }
        catch (IOException e) {
            return true;
        }
    }

    // IMPL INTERNAL
    void eraseFooterUnderLock() {
        eraseFooterUnsafe();
    }

    void redrawFooterUnderLock() {
        redrawFooterUnsafe();
    }

    void repaintFooterUnderLock() {
        repaintFooterUnsafe();
    }

    // TOOLS
    private boolean readNewLine() throws IOException {
        startLineSession();

        while (true) {
            int inputByte;

            if (this.pushedBackByte != -1) {
                inputByte = this.pushedBackByte;
                this.pushedBackByte = -1;
            }
            else
                inputByte = INPUT_STREAM.read();

            if (inputByte == -1) {
                ProcessingResult.error(LogStatus.ERROR, "Terminal input stream was closed.");
                return false;
            }

            boolean wasLineSubmitted = processKey(inputByte);
            if (wasLineSubmitted)
                return true;
        }
    }

    private void startLineSession() {
        Exception caughtException = null;

        synchronized (CONSOLE_CONTROLLER) {
            try {
                startLineSessionUnsafe();
            }
            catch (Exception e) {
                caughtException = e;
            }
        }

        if (caughtException != null)
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while starting terminal input line session.", caughtException);
    }

    private void startLineSessionUnsafe() {
        if (this.inputLineDrawn)
            return;

        boolean inputShouldBeActive = CONSOLE_CONTROLLER.fetchWaitingForCommand();

        // the session start composes erase, line break and redraw into one write
        StringBuilder startSequence = new StringBuilder();

        if (hasDrawnFooterRowUnsafe() && inputShouldBeActive) {
            appendEraseSequenceUnsafe(startSequence);
            markFooterRowsErasedUnsafe();
        }
        else if (!hasDrawnFooterRowUnsafe() && !this.cursorAtLineStart) {
            startSequence.append("\n");
            this.cursorAtLineStart = true;
        }

        if (inputShouldBeActive) {
            this.promptDrawn = true;
            this.lineActive = true;
            appendRedrawSequenceUnsafe(startSequence);
        }

        writeRawSequenceUnsafe(startSequence);
    }

    private boolean processKey(
        int inputByte
    ) {
        Exception caughtException = null;
        boolean lineSubmitted = false;

        synchronized (CONSOLE_CONTROLLER) {
            try {
                // duplicated line feed after carriage return is skipped
                if (this.skipNextLineFeed) {
                    this.skipNextLineFeed = false;
                    if (inputByte == '\n')
                        return false;
                }

                // enter
                if (inputByte == '\n' || inputByte == '\r') {
                    if (inputByte == '\r')
                        this.skipNextLineFeed = true;

                    if (isContinuationPending()) {
                        // a trailing backslash defers the submit: the
                        // fragment is echoed for scrollback and the
                        // logical line keeps accumulating in BUFFER —
                        // the Scanner still sees ONE submitted line
                        // (line-editor.md §2.4)
                        commitContinuationFragment();
                    }
                    else {
                        submitLine();
                        lineSubmitted = true;
                    }
                }
                else if (inputByte == 27) {
                    lineSubmitted = processEscapeSequence();
                }
                else if (inputByte == 1) {
                    moveCursorHome();
                }
                else if (inputByte == 3) {
                    clearLine();
                }
                else if (inputByte == 5) {
                    moveCursorEnd();
                }
                else if (inputByte == 21) {
                    clearLineBeforeCursor();
                }
                else if (inputByte == 8 || inputByte == 127) {
                    backspace();
                }
                else if (inputByte == 9) {
                    handleTabCompletion();
                }
                else if (inputByte >= 32 && inputByte < 127) {
                    insertChars(String.valueOf((char) inputByte));
                }
                else if (inputByte >= 128) {
                    insertChars(readMultiByteChar(inputByte));
                }
            }
            catch (Exception e) {
                caughtException = e;
            }
        }

        if (caughtException != null)
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing terminal input key [" + inputByte + "].", caughtException);

        return lineSubmitted;
    }

    // escape-sequence parsing (line-editor.md §2.7): every follow-up
    // byte goes through waitForInputByte — a bounded poll on
    // available() — instead of a bare available() gate, so a sequence
    // split across separate pump deliveries (slow terminal, split
    // paste) still parses. A follower byte that does not continue the
    // sequence is pushed back through pushedBackByte and reprocessed as
    // a normal key; a sequence whose bytes never arrive inside the
    // grace window degrades to the old no-op (lone ESC documented
    // no-op). All of this runs under the CONSOLE_CONTROLLER monitor —
    // the hold is bounded by TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS so a
    // lone ESC stalls footer redraws for at most the timeout
    private boolean processEscapeSequence() throws IOException {
        if (!waitForInputByte())
            return false;

        int secondByte = INPUT_STREAM.read();
        if (secondByte == -1)
            return false;

        if (secondByte != '[') {
            this.pushedBackByte = secondByte;
            return false;
        }

        if (!waitForInputByte())
            return false;

        int thirdByte = INPUT_STREAM.read();
        if (thirdByte == -1)
            return false;

        // unmodified single-byte finals (ESC[A/B/C/D/H/F)
        // arrow up
        if (thirdByte == 'A') { loadHistoryEntry(-1); return false; }
        // arrow down
        if (thirdByte == 'B') { loadHistoryEntry(1); return false; }
        // arrow right
        if (thirdByte == 'C') { moveCursorRight(); return false; }
        // arrow left
        if (thirdByte == 'D') { moveCursorLeft(); return false; }
        // home
        if (thirdByte == 'H') { moveCursorHome(); return false; }
        // end
        if (thirdByte == 'F') { moveCursorEnd(); return false; }

        // parameterized CSI (ESC[<params><final>): a digit or ';' opens
        // the parameter field — ESC[3~, ESC[1~, ESC[200~ (bracketed
        // paste markers) and the modified-key forms ESC[1;<mod>A-D all
        // flow through the same collector so split deliveries still
        // parse and NO parameter tail can leak into the line buffer as
        // literal characters (the pre-2.0.1 degradation documented in
        // known-issues: modified arrows timed out or inserted their
        // tail bytes)
        if (isCsiParameterByte(thirdByte))
            return processParameterizedSequence(thirdByte);

        skipSequenceTail();
        return false;
    }

    // CSI parameter bytes are digits and semicolons only — the same set
    // skipSequenceTail historically accepted
    private static boolean isCsiParameterByte(
        int inputByte
    ) {
        return inputByte == ';' || (inputByte >= '0' && inputByte <= '9');
    }

    // collects <params> until the first non-parameter byte — that byte IS
    // the sequence final and is consumed, never pushed back. Every read
    // goes through waitForInputByte so a sequence split across pump
    // deliveries still parses; a grace-window timeout drops the partial
    // sequence quietly (the documented lone-ESC degrade). The parameter
    // field is capped at CSI_PARAMS_MAX_LENGTH chars: on overflow the
    // collector keeps consuming parameter bytes WITHOUT appending until
    // the final byte arrives, so an absurdly long field still cannot
    // grow RAM or leak tail bytes into the buffer — the sequence is then
    // ignored wholesale
    private static final int CSI_PARAMS_MAX_LENGTH = 32;

    private boolean processParameterizedSequence(
        int firstParameterByte
    ) throws IOException {
        StringBuilder params = new StringBuilder();
        params.append((char) firstParameterByte);

        boolean paramsOverflow = false;
        int finalByte = -1;

        while (waitForInputByte()) {
            int nextByte = INPUT_STREAM.read();
            if (nextByte == -1)
                return false;

            if (isCsiParameterByte(nextByte)) {
                if (!paramsOverflow) {
                    if (params.length() < CSI_PARAMS_MAX_LENGTH)
                        params.append((char) nextByte);
                    else
                        paramsOverflow = true;
                }

                continue;
            }

            finalByte = nextByte;
            break;
        }

        if (finalByte == -1 || paramsOverflow)
            return false;

        // a CSI final byte lives in 0x40-0x7E; anything outside that
        // range is NOT part of the sequence (a UTF-8 lead byte, a
        // control char) — push it back so it is reprocessed as a normal
        // key instead of being swallowed, mirroring skipSequenceTail's
        // contract for non-parameter followers
        if (finalByte < 0x40 || finalByte > 0x7E) {
            this.pushedBackByte = finalByte;
            return false;
        }

        return dispatchParameterizedSequence(params.toString(), finalByte);
    }

    // dispatch on <params><final>: '~'-terminated forms are the
    // ESC[<n>~ family (home/end/delete/insert/page keys — only the keys
    // the editor models are acted on, the rest are consumed and
    // ignored); letter finals are cursor/editing keys where a
    // "1;<mod>" parameter field marks a MODIFIED key (xterm modifier
    // encoding: 2=Shift, 3=Alt, 4=Shift+Alt, 5=Ctrl, 6=Shift+Ctrl,
    // 7=Alt+Ctrl, 8=all). The recognized modified subset maps onto
    // existing editor semantics: modified Left/Right = word-wise cursor
    // movement (readline M-b/M-f), modified Up/Down = jump to the
    // oldest/newest history boundary, modified Home/End = line bounds,
    // modified Delete (3;<mod>~) = word-wise forward delete. Any other
    // modifier or key combination is consumed and ignored — never
    // inserted as literal text
    private boolean dispatchParameterizedSequence(
        String params,
        int finalByte
    ) {
        if (finalByte == '~') {
            String keyNumber = params;
            int separatorIndex = params.indexOf(';');
            if (separatorIndex >= 0)
                keyNumber = params.substring(0, separatorIndex);

            // home
            if ("1".equals(keyNumber) || "7".equals(keyNumber)) { moveCursorHome(); return false; }
            // end
            if ("4".equals(keyNumber) || "8".equals(keyNumber)) { moveCursorEnd(); return false; }
            // delete — modified form (3;<mod>~) erases word-wise forward
            if ("3".equals(keyNumber)) {
                if (separatorIndex >= 0)
                    deleteWordForward();
                else
                    deleteAtCursor();

                return false;
            }

            return false;
        }

        if (finalByte != 'A' && finalByte != 'B' && finalByte != 'C' && finalByte != 'D'
            && finalByte != 'H' && finalByte != 'F')
            return false;

        // single numeric parameter (ESC[1A-style) decodes to the plain
        // key; "1;<mod>" decodes to the modified form; anything else is
        // an unrecognized parameterization — consumed, ignored
        int modifier = 1;
        if (params.indexOf(';') >= 0) {
            String[] parts = params.split(";", -1);
            if (parts.length != 2 || !"1".equals(parts[0]))
                return false;

            try {
                modifier = Integer.parseInt(parts[1]);
            }
            catch (NumberFormatException e) {
                return false;
            }
        }

        boolean modified = modifier >= 2;

        switch (finalByte) {
            // arrow up — modified jumps straight to the oldest entry
            case 'A':
                if (modified) jumpToOldestHistoryEntry();
                else loadHistoryEntry(-1);
                return false;
            // arrow down — modified jumps to the newest boundary (the
            // same "past the end" state plain Down reaches stepwise)
            case 'B':
                if (modified) jumpToNewestHistoryEntry();
                else loadHistoryEntry(1);
                return false;
            // arrow right — modified = word-wise forward
            case 'C':
                if (modified) moveCursorWordRight();
                else moveCursorRight();
                return false;
            // arrow left — modified = word-wise backward
            case 'D':
                if (modified) moveCursorWordLeft();
                else moveCursorLeft();
                return false;
            // home / end — identical bounds under any modifier
            case 'H': moveCursorHome(); return false;
            case 'F': moveCursorEnd(); return false;
            default: return false;
        }
    }

    // modified-arrow history boundaries (word-wise analogues of the
    // stepwise Up/Down recalls): oldest jumps directly to index 0,
    // newest exits history browsing to the cleared current line —
    // both keep the same bookkeeping loadHistoryEntry maintains
    // (completion list cleared, continuation state reset, full redraw)
    private void jumpToOldestHistoryEntry() {
        if (HISTORY.isEmpty())
            return;

        clearCompletionList();

        this.historyPosition = 0;
        BUFFER.setLength(0);
        BUFFER.append(HISTORY.get(0));
        this.cursorPosition = BUFFER.length();

        this.continuationActive = false;
        this.committedEchoLength = 0;

        drawInputLine();
    }

    private void jumpToNewestHistoryEntry() {
        // only meaningful while browsing history — a modified Down on a
        // freshly typed line must NOT wipe the buffer
        if (this.historyPosition == -1)
            return;

        clearCompletionList();

        this.historyPosition = HISTORY.size();
        BUFFER.setLength(0);
        this.cursorPosition = 0;

        this.continuationActive = false;
        this.committedEchoLength = 0;

        drawInputLine();
    }

    // word-wise cursor movement (readline M-b/M-f semantics): words are
    // maximal non-whitespace runs; Left skips trailing whitespace then
    // the word, Right skips the word then following whitespace so the
    // cursor lands on the next word start
    private void moveCursorWordLeft() {
        int target = this.cursorPosition;

        while (target > 0 && Character.isWhitespace(BUFFER.charAt(target - 1)))
            target--;
        while (target > 0 && !Character.isWhitespace(BUFFER.charAt(target - 1)))
            target--;

        if (target != this.cursorPosition) {
            this.cursorPosition = target;
            positionCursorRespectingCompletion();
        }
    }

    private void moveCursorWordRight() {
        int target = this.cursorPosition;
        int length = BUFFER.length();

        while (target < length && !Character.isWhitespace(BUFFER.charAt(target)))
            target++;
        while (target < length && Character.isWhitespace(BUFFER.charAt(target)))
            target++;

        if (target != this.cursorPosition) {
            this.cursorPosition = target;
            positionCursorRespectingCompletion();
        }
    }

    // modified-Delete (ESC[3;<mod>~): erase from the cursor to the end
    // of the current/next word plus trailing whitespace — the
    // word-wise counterpart of deleteAtCursor
    private void deleteWordForward() {
        if (this.cursorPosition >= BUFFER.length())
            return;

        clearCompletionList();

        int deleteEnd = this.cursorPosition;
        int length = BUFFER.length();

        while (deleteEnd < length && !Character.isWhitespace(BUFFER.charAt(deleteEnd)))
            deleteEnd++;
        while (deleteEnd < length && Character.isWhitespace(BUFFER.charAt(deleteEnd)))
            deleteEnd++;

        BUFFER.delete(this.cursorPosition, deleteEnd);
        clampCommittedEchoLength();

        drawInputLine();
    }

    // parameter tails are digits and semicolons (ESC[<n>~ forms):
    // '~' terminates the sequence; the first byte outside [0-9;] is
    // pushed back so it is reprocessed as a normal key instead of
    // being swallowed; a grace-window timeout ends the tail quietly
    private void skipSequenceTail() throws IOException {
        while (waitForInputByte()) {
            int tailByte = INPUT_STREAM.read();
            if (tailByte == -1 || tailByte == '~')
                return;

            if (tailByte != ';' && (tailByte < '0' || tailByte > '9')) {
                this.pushedBackByte = tailByte;
                return;
            }
        }
    }

    private String readMultiByteChar(
        int leadByte
    ) throws IOException {
        ByteArrayOutputStream charBytesCollector = new ByteArrayOutputStream();
        charBytesCollector.write(leadByte);

        // continuation bytes are 10xxxxxx; the first byte that does not
        // match is pushed back for reprocessing, and a grace-window
        // timeout simply ends the (possibly truncated) character
        while (waitForInputByte()) {
            int nextByte = INPUT_STREAM.read();

            if (nextByte == -1)
                break;

            if ((nextByte & 0xC0) != 0x80) {
                this.pushedBackByte = nextByte;
                break;
            }

            charBytesCollector.write(nextByte);
        }

        return new String(charBytesCollector.toByteArray(), StandardCharsets.UTF_8);
    }

    // bounded grace probe (line-editor.md §2.7 decision revision):
    // the fast path is a single available() check; when the pump ring
    // is momentarily empty the probe repeats in ~10 ms slices until
    // TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS elapses. NEVER blocks
    // unboundedly — InterruptibleInputStreamModule has no timed-read
    // API and a true blocking read inside the CONSOLE_CONTROLLER
    // monitor would freeze footer redraws until the next keystroke
    // (risk R-editor-2). Returns false on timeout/interrupt so callers
    // degrade to the documented no-op paths
    private boolean waitForInputByte() throws IOException {
        if (INPUT_STREAM.available() > 0)
            return true;

        long deadlineNanos = System.nanoTime()
            + resolveEscapeSequenceTimeoutMs() * 1_000_000L;

        while (System.nanoTime() < deadlineNanos) {
            long remainingMillis =
                (deadlineNanos - System.nanoTime()) / 1_000_000L;
            if (remainingMillis < 1)
                break;

            try {
                Thread.sleep(Math.min(ESCAPE_POLL_SLICE_MILLIS, remainingMillis));
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }

            if (INPUT_STREAM.available() > 0)
                return true;
        }

        return false;
    }

    private void insertChars(
        String chars
    ) {
        if (chars == null || chars.isEmpty())
            return;

        clearCompletionList();

        BUFFER.insert(this.cursorPosition, chars);
        this.cursorPosition = this.cursorPosition + chars.length();
        clampCommittedEchoLength();

        // the fast path is only safe while no completion rows are drawn:
        // a visible candidate list must be erased through the full
        // drawInputLine geometry or stale rows would survive the insert
        if (this.inputLineDrawn && this.cursorPosition == BUFFER.length()
            && this.completionRowsDrawn == 0)
            CONSOLE_CONTROLLER.writeRawString(chars);
        else
            drawInputLine();
    }

    private void backspace() {
        if (this.cursorPosition < 1)
            return;

        clearCompletionList();

        BUFFER.deleteCharAt(this.cursorPosition - 1);
        this.cursorPosition = this.cursorPosition - 1;
        clampCommittedEchoLength();

        drawInputLine();
    }

    private void deleteAtCursor() {
        if (this.cursorPosition >= BUFFER.length())
            return;

        clearCompletionList();

        BUFFER.deleteCharAt(this.cursorPosition);
        clampCommittedEchoLength();

        drawInputLine();
    }

    private void clearLine() {
        clearCompletionList();

        BUFFER.setLength(0);
        this.cursorPosition = 0;
        // a cleared buffer starts a fresh logical line — any pending
        // continuation state is discarded with it
        this.continuationActive = false;
        this.committedEchoLength = 0;

        drawInputLine();
    }

    private void clearLineBeforeCursor() {
        clearCompletionList();

        BUFFER.delete(0, this.cursorPosition);
        this.cursorPosition = 0;
        clampCommittedEchoLength();

        drawInputLine();
    }

    private void moveCursorLeft() {
        if (this.cursorPosition < 1)
            return;

        this.cursorPosition = this.cursorPosition - 1;
        positionCursorRespectingCompletion();
    }

    private void moveCursorRight() {
        if (this.cursorPosition >= BUFFER.length())
            return;

        this.cursorPosition = this.cursorPosition + 1;
        positionCursorRespectingCompletion();
    }

    private void moveCursorHome() {
        this.cursorPosition = 0;
        positionCursorRespectingCompletion();
    }

    private void moveCursorEnd() {
        this.cursorPosition = BUFFER.length();
        positionCursorRespectingCompletion();
    }

    private void loadHistoryEntry(
        int direction
    ) {
        if (HISTORY.isEmpty())
            return;

        clearCompletionList();

        if (this.historyPosition == -1)
            this.historyPosition = HISTORY.size();

        this.historyPosition = this.historyPosition + direction;

        if (this.historyPosition < 0)
            this.historyPosition = 0;

        if (this.historyPosition > HISTORY.size() - 1) {
            this.historyPosition = HISTORY.size();
            BUFFER.setLength(0);
            this.cursorPosition = 0;
        }
        else {
            BUFFER.setLength(0);
            BUFFER.append(HISTORY.get(this.historyPosition));
            this.cursorPosition = BUFFER.length();
        }

        // history recall replaces the whole buffer — a recalled entry
        // is a fresh logical line, never a continuation fragment
        this.continuationActive = false;
        this.committedEchoLength = 0;

        drawInputLine();
    }

    // echo bookkeeping is cosmetic-only (scrollback is immutable
    // anyway); the LOGICAL line is always correct because BUFFER is the
    // single source of truth — mutations can only shrink it, so the
    // committed-echo offset is clamped to the new length
    private void clampCommittedEchoLength() {
        if (this.committedEchoLength > BUFFER.length())
            this.committedEchoLength = BUFFER.length();
    }

    // continuation triggers ONLY when the backslash is the LAST char of
    // BUFFER — trailing whitespace after `\` makes it a literal, and a
    // mid-line `\` is an ordinary character (line-editor.md §2.4)
    private boolean isContinuationPending() {
        return BUFFER.length() > 0
            && BUFFER.charAt(BUFFER.length() - 1) == '\\';
    }

    // commits the current BUFFER fragment for scrollback echo WITHOUT
    // submitting: the trailing `\` is removed (bash `\<newline>`
    // deletion semantics — `a\`+`b` joins to `ab`), the prompt+fragment
    // is echoed as one physical line, and the editor keeps reading into
    // the same logical line. Composes erase + echo + redraw into one
    // batched write like submitLine does
    private void commitContinuationFragment() {
        // s3 late-flag routing: when the pushed snapshot is active the
        // fragment is NEVER materialized as a String — mask glyphs are
        // echoed for the same span (INCLUDING the trailing '\' that is
        // deleted below) and the &&-pad is skipped because a secret
        // answer is opaque, never a chain operator. '$'-prefixed
        // continued lines over-mask here — cosmetic only; the FINAL
        // submitLine still applies bufferStartsWithDollar() to the
        // whole logical line
        boolean secretFragment = this.secretInputExpectedSnapshot;
        int fragmentStart = Math.min(this.committedEchoLength, BUFFER.length());
        int fragmentLength = BUFFER.length() - fragmentStart;
        // the fragment INCLUDING the trailing backslash is echoed; it
        // is computed before the backslash is removed
        String fragment = secretFragment
            ? null
            : BUFFER.substring(fragmentStart);
        boolean wasPromptDrawn = this.promptDrawn;

        StringBuilder fragmentOutput = new StringBuilder();
        if (this.inputLineDrawn || hasDrawnFooterRowUnsafe()) {
            appendEraseSequenceUnsafe(fragmentOutput);
            markFooterRowsErasedUnsafe();
        }

        // the first fragment echoes under the input prompt; later
        // fragments echo under the continuation prompt (PS2 parity)
        if (wasPromptDrawn) {
            String echoPrompt = this.continuationActive
                ? CONSOLE_CONTROLLER.fetchContinuationPrompt()
                : CONSOLE_CONTROLLER.fetchInputPrompt();
            fragmentOutput.append(echoPrompt);
        }
        if (secretFragment)
            appendMaskGlyphs(fragmentOutput, fragmentLength);
        else
            fragmentOutput.append(fragment);
        fragmentOutput.append("\n");

        BUFFER.deleteCharAt(BUFFER.length() - 1);
        if (!secretFragment)
            padContinuationOperatorSeparation();
        // the cursor may have sat past the removed backslash (it is
        // deleted at BUFFER end, not at the cursor) — clamp it back
        // inside the shrunken logical line
        if (this.cursorPosition > BUFFER.length())
            this.cursorPosition = BUFFER.length();

        this.committedEchoLength = BUFFER.length();
        this.continuationActive = true;
        this.historyPosition = -1;
        clearCompletionList();

        // lineActive/promptDrawn stay true so the next
        // appendPromptAndBufferUnsafe re-renders prompt+accumulated
        // BUFFER under the continuation prompt
        appendRedrawSequenceUnsafe(fragmentOutput);
        writeRawSequenceUnsafe(fragmentOutput);
    }

    // orchestrator ruling (editor-03 review B1): the engine's chain
    // grammar is whitespace-separated — `&&` glued to the next fragment
    // (`ping &&\`+`deploy` → `ping &&deploy`) would never chain-split.
    // When the accumulated logical line ends in a bare `&&`/`&&*`
    // operator token, pad ONE space so the next fragment cannot glue
    // onto it; every other trailing token (incl. lone `&`, `\`-escaped
    // forms and already-separated `&& \`) stays literal per grammar.
    // The pad is part of BUFFER (the logical line) but not of the echo —
    // committedEchoLength is assigned after this runs
    private void padContinuationOperatorSeparation() {
        int length = BUFFER.length();
        if (length < 1 || Character.isWhitespace(BUFFER.charAt(length - 1)))
            return;

        int tokenStart = length;
        while (tokenStart > 0
            && !Character.isWhitespace(BUFFER.charAt(tokenStart - 1)))
            tokenStart--;

        String lastToken = BUFFER.substring(tokenStart);
        if (!"&&".equals(lastToken) && !"&&*".equals(lastToken))
            return;

        // a cursor sitting at the buffer end follows the appended space
        // so the next fragment cannot glue onto the operator either
        boolean cursorAtEnd = this.cursorPosition >= length;
        BUFFER.append(' ');
        if (cursorAtEnd)
            this.cursorPosition = BUFFER.length();
    }

    private void submitLine() {
        // s3 late-flag routing: the pushed snapshot is consulted BEFORE
        // any String materialization and the '$' escape hatch is
        // checked FIRST (trim-parity) — a '$'-prefixed line commits
        // normally even while the flag is pending. lastLineSecret is
        // set EVERY submit (true or false) so the terminal loop's
        // consume-once marker always reflects THIS line
        boolean secretAnswer = this.secretInputExpectedSnapshot
            && !bufferStartsWithDollar();
        this.lastLineSecret = secretAnswer;

        String line = secretAnswer ? null : BUFFER.toString();
        boolean wasPromptDrawn = this.promptDrawn;

        // erase, submitted line echo and footer repaint are emitted as one write
        StringBuilder submittedLineOutput = new StringBuilder();
        if (this.inputLineDrawn || hasDrawnFooterRowUnsafe()) {
            appendEraseSequenceUnsafe(submittedLineOutput);
            markFooterRowsErasedUnsafe();
        }

        if (secretAnswer) {
            // mask-glyph echo — the same prompt/continuation geometry
            // as the normal branch but one '*' per echoed logical
            // char; the secret never reaches scrollback
            appendSecretEcho(submittedLineOutput, wasPromptDrawn);
        }
        else if (this.continuationActive) {
            // earlier fragments were already echoed at each continuation
            // commit; only the final fragment is echoed here, under the
            // continuation prompt (line-editor.md §2.4)
            if (wasPromptDrawn)
                submittedLineOutput.append(CONSOLE_CONTROLLER.fetchContinuationPrompt());
            submittedLineOutput.append(
                line.substring(Math.min(this.committedEchoLength, line.length())))
                .append("\n");
        }
        else {
            if (wasPromptDrawn)
                submittedLineOutput.append(CONSOLE_CONTROLLER.fetchInputPrompt());
            submittedLineOutput.append(line).append("\n");
        }

        if (!secretAnswer) {
            // history (line-editor.md §2.5 / terminal-loop §1.5): EVERY
            // non-empty logical line is stored AS TYPED — bare commands,
            // `$`-prefixed aliases and `&&`/`&&*` chains alike (the
            // `$`-prefix rule is dropped; the registry accepts bare names)
            // — except lines submitted while an interactive command holds
            // the input slot or an approval prompt is active (those are
            // command ANSWERS, not commands) and consecutive duplicates.
            // The secret branch skips this UNCONDITIONALLY — a secret
            // answer is never a history entry
            if (shouldStoreHistoryEntry(line)) {
                HISTORY.add(line);

                // the cap resolves lazily per mutation through
                // TerminalConfigurationsModule — an absent module (or an
                // out-of-range value) reproduces the old default exactly
                int historyMaxSize = resolveHistoryMaxSize();
                while (HISTORY.size() > historyMaxSize)
                    HISTORY.remove(0);
            }
        }
        this.historyPosition = -1;
        clearCompletionList();
        this.continuationActive = false;
        this.committedEchoLength = 0;

        // pending line — the secret branch encodes UTF-8 bytes
        // directly from BUFFER chars so NO String is materialized
        this.pendingLine = secretAnswer
            ? encodeSecretPendingLine()
            : (line + "\n").getBytes(StandardCharsets.UTF_8);
        this.pendingLinePosition = 0;

        BUFFER.setLength(0);
        this.cursorPosition = 0;

        this.lineActive = false;
        this.inputLineDrawn = false;
        this.promptDrawn = false;
        this.cursorAtLineStart = true;

        appendRedrawSequenceUnsafe(submittedLineOutput);
        writeRawSequenceUnsafe(submittedLineOutput);
    }

    // s3 secret echo: identical prompt/continuation geometry to the
    // normal submit branch but the line content is replaced by one
    // mask glyph ('*' — the same glyph SecretInputModule prints per
    // entered char) per echoed logical char; on a continued line only
    // the final fragment's span echoes, exactly like the normal
    // branch's committedEchoLength substring
    private void appendSecretEcho(
        StringBuilder submittedLineOutput,
        boolean wasPromptDrawn
    ) {
        if (this.continuationActive) {
            if (wasPromptDrawn)
                submittedLineOutput.append(CONSOLE_CONTROLLER.fetchContinuationPrompt());
            appendMaskGlyphs(submittedLineOutput,
                BUFFER.length()
                    - Math.min(this.committedEchoLength, BUFFER.length()));
        }
        else {
            if (wasPromptDrawn)
                submittedLineOutput.append(CONSOLE_CONTROLLER.fetchInputPrompt());
            appendMaskGlyphs(submittedLineOutput, BUFFER.length());
        }

        submittedLineOutput.append("\n");
    }

    private static void appendMaskGlyphs(
        StringBuilder output,
        int count
    ) {
        for (int i = 0; i < count; i++)
            output.append('*');
    }

    // s3 '$' escape hatch — TRIM-PARITY with String.trim(): trim()
    // strips chars <= U+0020, so the scan skips exactly that set
    // before checking for '$' — identical semantics to
    // processTerminalInput's trimmedLogicalLine.startsWith("$").
    // Do NOT widen to Character.isWhitespace (it strips more than
    // trim and would diverge from the byte[] check in TerminalModule)
    private boolean bufferStartsWithDollar() {
        for (int i = 0; i < BUFFER.length(); i++) {
            char bufferChar = BUFFER.charAt(i);
            if (bufferChar > ' ')
                return bufferChar == '$';
        }

        return false;
    }

    // s3 secret pendingLine: BUFFER's chars are UTF-8 encoded straight
    // into bytes — NO String is materialized (byte-identical image to
    // the normal branch's (line + "\n").getBytes(UTF_8)). UTF-8 is
    // chosen deliberately for the secret lane — the same discipline
    // SecretInputModule applies — while the non-secret path keeps
    // Charset.defaultCharset(). Capacity 3*length+2 covers the
    // worst-case UTF-8 expansion of a UTF-16 char sequence plus the
    // appended '\n'; REPLACE actions match the masked lane's decoder
    // so a malformed char degrades to U+FFFD instead of throwing
    // inside the monitor. ALL intermediates are wiped in finally; the
    // returned array becomes pendingLine — the delivery residual
    // consumed by read() and replaced on the next submit
    private byte[] encodeSecretPendingLine() {
        int length = BUFFER.length();
        char[] secretChars = new char[length];
        ByteBuffer encodedBytes = null;

        try {
            BUFFER.getChars(0, length, secretChars, 0);

            CharsetEncoder encoder = StandardCharsets.UTF_8.newEncoder()
                .onMalformedInput(CodingErrorAction.REPLACE)
                .onUnmappableCharacter(CodingErrorAction.REPLACE);

            // the 3-arg encode/flush return CoderResult (never throw
            // with REPLACE actions); the buffer is sized to the
            // worst-case UTF-8 expansion plus '\n', so OVERFLOW cannot
            // occur and the results are intentionally not inspected
            ByteBuffer byteBuffer = ByteBuffer.allocate(3 * length + 2);
            encoder.encode(CharBuffer.wrap(secretChars), byteBuffer, true);
            encoder.flush(byteBuffer);
            byteBuffer.put((byte) '\n');
            byteBuffer.flip();
            encodedBytes = byteBuffer;

            byte[] result = new byte[byteBuffer.remaining()];
            byteBuffer.get(result);
            return result;
        }
        finally {
            Arrays.fill(secretChars, '\0');
            if (encodedBytes != null && encodedBytes.hasArray())
                Arrays.fill(encodedBytes.array(), (byte) 0);
        }
    }

    private void drawInputLine() {
        // a keystroke repaint is emitted as one batched write
        StringBuilder drawSequence = new StringBuilder();

        if (this.inputLineDrawn || hasDrawnFooterRowUnsafe()) {
            appendEraseSequenceUnsafe(drawSequence);
            markFooterRowsErasedUnsafe();
        }
        else if (!this.cursorAtLineStart) {
            drawSequence.append("\n");
        }

        appendRedrawSequenceUnsafe(drawSequence);
        writeRawSequenceUnsafe(drawSequence);
    }

    private boolean hasDrawnFooterRowUnsafe() {
        return this.progressRowsDrawn > 0 || this.metricsLineDrawn
            || this.completionRowsDrawn > 0;
    }

    private void eraseFooterUnsafe() {
        if (!this.inputLineDrawn && !hasDrawnFooterRowUnsafe())
            return;

        StringBuilder eraseSequence = new StringBuilder();
        appendEraseSequenceUnsafe(eraseSequence);
        CONSOLE_CONTROLLER.writeRawString(eraseSequence.toString());

        markFooterRowsErasedUnsafe();
    }

    private void appendEraseSequenceUnsafe(
        StringBuilder eraseSequence
    ) {
        // metrics, progress and transient completion rows sit above the
        // input row (ordering: metrics -> progress -> completion ->
        // input, line-editor.md §2.3)
        int drawnFooterRowCount = 0;
        if (this.metricsLineDrawn)
            drawnFooterRowCount++;
        drawnFooterRowCount = drawnFooterRowCount + this.progressRowsDrawn;
        drawnFooterRowCount = drawnFooterRowCount + this.completionRowsDrawn;

        int rowsAboveCursor = 0;
        if (this.inputLineDrawn) {
            int terminalWidth = Math.max(1, CONSOLE_CONTROLLER.fetchTerminalWidth());
            int inputCursorRow = fetchCursorColumn() / terminalWidth;
            rowsAboveCursor = inputCursorRow + drawnFooterRowCount;
        }
        else {
            // without an input row the cursor rests on the last drawn footer row
            rowsAboveCursor = drawnFooterRowCount - 1;
        }

        eraseSequence.append("\r");
        if (rowsAboveCursor > 0)
            eraseSequence.append(String.format("\u001B[%dA", rowsAboveCursor));
        eraseSequence.append("\u001B[J");
    }

    private void markFooterRowsErasedUnsafe() {
        this.inputLineDrawn = false;
        this.progressRowsDrawn = 0;
        this.metricsLineDrawn = false;
        this.completionRowsDrawn = 0;
        this.cursorAtLineStart = true;
    }

    private void redrawFooterUnsafe() {
        StringBuilder redrawSequence = new StringBuilder();
        appendRedrawSequenceUnsafe(redrawSequence);
        writeRawSequenceUnsafe(redrawSequence);
    }

    private void repaintFooterUnsafe() {
        // the full repaint is one write: cursor-up erase, footer rows and the
        // cursor reposition reach the console with a single print+flush
        StringBuilder repaintSequence = new StringBuilder();

        if (this.inputLineDrawn || hasDrawnFooterRowUnsafe()) {
            appendEraseSequenceUnsafe(repaintSequence);
            markFooterRowsErasedUnsafe();
        }

        appendRedrawSequenceUnsafe(repaintSequence);
        writeRawSequenceUnsafe(repaintSequence);
    }

    private void appendRedrawSequenceUnsafe(
        StringBuilder redrawSequence
    ) {
        if (CONSOLE_CONTROLLER.fetchMetricsLineActive() && CONSOLE_CONTROLLER.fetchMetricsLineColoredText() != null) {
            redrawSequence.append(CONSOLE_CONTROLLER.fetchMetricsLineColoredText());
            this.metricsLineDrawn = true;
            this.cursorAtLineStart = false;
        }

        appendProgressRowsUnsafe(redrawSequence);

        // transient TAB-completion rows sit directly above the input row
        // so they read as belonging to the prompt (line-editor.md §2.3)
        appendCompletionRowsUnsafe(redrawSequence);

        if (this.lineActive) {
            if (hasDrawnFooterRowUnsafe())
                redrawSequence.append("\n");

            appendPromptAndBufferUnsafe(redrawSequence);
        }
    }

    // a footer block renders its lines root->leaf as N progress rows; a null
    // or empty block falls back to the single footer line stored on the
    // console controller so single-bar behavior is preserved
    private void appendProgressRowsUnsafe(
        StringBuilder redrawSequence
    ) {
        TerminalFooterBlock block = this.footerBlock;

        if (block != null && !block.getLines().isEmpty()) {
            boolean lineBreakNeeded = this.metricsLineDrawn;
            int progressRowCount = 0;

            for (int i = 0; i < block.getLines().size(); i++) {
                if (lineBreakNeeded)
                    redrawSequence.append("\n");

                String coloredText = block.getLines().get(i).getColoredText();
                if (coloredText != null)
                    redrawSequence.append(coloredText);

                progressRowCount++;
                lineBreakNeeded = true;
            }

            this.progressRowsDrawn = progressRowCount;
            this.cursorAtLineStart = false;

            return;
        }

        if (CONSOLE_CONTROLLER.fetchFooterLineActive() && CONSOLE_CONTROLLER.fetchFooterLineColoredText() != null) {
            if (this.metricsLineDrawn)
                redrawSequence.append("\n");

            redrawSequence.append(CONSOLE_CONTROLLER.fetchFooterLineColoredText());
            this.progressRowsDrawn = 1;
            this.cursorAtLineStart = false;
        }
    }

    private void appendPromptAndBufferUnsafe(
        StringBuilder redrawSequence
    ) {
        if (this.promptDrawn)
            redrawSequence.append(fetchActivePromptUnsafe());

        redrawSequence.append(BUFFER);

        this.lineActive = true;
        this.inputLineDrawn = true;
        this.cursorAtLineStart = false;

        // cursor is already at the end of drawn buffer, only editing position needs a move
        if (this.cursorPosition < BUFFER.length())
            redrawSequence.append(buildCursorMoveSequenceUnsafe());
    }

    // TAB COMPLETION (line-editor.md §2.2): runs inside the
    // CONSOLE_CONTROLLER monitor like every other key; the token being
    // completed is the text between the last whitespace boundary and the
    // cursor — text after the cursor is preserved untouched
    private void handleTabCompletion() {
        if (!this.lineActive)
            return;

        LxTerminalCompletionProviderInt provider = this.completionProvider;
        if (provider == null) {
            clearCompletionList();
            return;
        }

        int tokenStart = this.cursorPosition;
        while (tokenStart > 0
            && !Character.isWhitespace(BUFFER.charAt(tokenStart - 1)))
            tokenStart--;

        String currentToken = BUFFER.substring(tokenStart, this.cursorPosition);
        String linePrefix = BUFFER.substring(0, this.cursorPosition);

        ProcessingResult<TerminalCompletionResult> candidatesResult = null;
        try {
            candidatesResult = provider.fetchCandidates(linePrefix, this.cursorPosition);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while fetching terminal completion candidates.", e);
        }

        List<TerminalCompletionCandidate> candidates = new ArrayList<>();
        if (candidatesResult != null
            && Boolean.TRUE.equals(candidatesResult.getSuccess())
            && candidatesResult.getData() != null
            && candidatesResult.getData().fetchCandidates() != null) {
            for (TerminalCompletionCandidate candidate
                : candidatesResult.getData().fetchCandidates()) {
                // defensive prefix filter: the built-in provider already
                // matches, but custom providers may return unfiltered
                // sets; a single leading '$' sigil and letter case are
                // ignored (the parser normalizes both)
                if (candidate != null
                    && matchesCompletionPrefix(candidate.fetchInsertText(), currentToken))
                    candidates.add(candidate);
            }
        }

        if (candidates.isEmpty()) {
            // empty candidates clear an already-visible list — stale
            // candidates are worse than none (line-editor.md §2.2.6)
            boolean listWasVisible = this.completionListVisible
                || this.completionRowsDrawn > 0;
            clearCompletionList();
            if (listWasVisible)
                drawInputLine();
            return;
        }

        // unique/extension case: the longest common prefix of the
        // insert texts is longer than the typed token — replace the
        // token with that prefix
        String commonPrefix = fetchLongestCommonPrefix(candidates);
        String matchToken = stripCompletionSigil(currentToken);
        if (commonPrefix.length() > matchToken.length()) {
            BUFFER.replace(tokenStart, this.cursorPosition, commonPrefix);
            this.cursorPosition = tokenStart + commonPrefix.length();
            clampCommittedEchoLength();
            clearCompletionList();
            drawInputLine();
            return;
        }

        // exact-single case: one candidate already fully typed — only
        // the declared trailing space remains to insert
        if (candidates.size() == 1) {
            TerminalCompletionCandidate onlyCandidate = candidates.get(0);
            String insertText = onlyCandidate.fetchInsertText();

            if (insertText.equals(currentToken) || insertText.equals(matchToken)) {
                clearCompletionList();
                if (onlyCandidate.fetchAppendSpace()) {
                    BUFFER.insert(this.cursorPosition, " ");
                    this.cursorPosition = this.cursorPosition + 1;
                    clampCommittedEchoLength();
                    drawInputLine();
                }
                else if (this.completionRowsDrawn > 0) {
                    drawInputLine();
                }
                return;
            }
        }

        // ambiguous case: multiple candidates with no common-prefix
        // extension — show the candidate rows; a repeated TAB on an
        // unchanged buffer re-renders them (no-op refresh)
        this.completionCandidates = Collections.unmodifiableList(candidates);
        this.completionTokenPrefix = currentToken;
        this.completionListVisible = true;
        drawInputLine();
    }

    // clearing the completion state never touches completionRowsDrawn —
    // the drawn-row count is geometry owned by the erase/redraw batch and
    // is reset only by markFooterRowsErasedUnsafe
    private void clearCompletionList() {
        this.completionListVisible = false;
        this.completionCandidates = Collections.emptyList();
        this.completionTokenPrefix = "";
    }

    // cursor moves keep the cheap reposition path while no completion
    // rows are visible; a visible list is stale under a new cursor
    // position, so it is cleared through a full repaint instead
    private void positionCursorRespectingCompletion() {
        if (this.completionListVisible || this.completionRowsDrawn > 0) {
            clearCompletionList();
            drawInputLine();
        }
        else {
            positionCursor();
        }
    }

    // candidate rows are composed by the SAME erase/redraw batch as
    // metrics/progress/input — ordering metrics -> progress ->
    // completion -> input; completionRowsDrawn is (re)assigned on every
    // redraw so stale counts cannot survive
    private void appendCompletionRowsUnsafe(
        StringBuilder redrawSequence
    ) {
        this.completionRowsDrawn = 0;

        if (!this.completionListVisible
            || this.completionCandidates == null
            || this.completionCandidates.isEmpty())
            return;

        int maxRows = resolveCompletionMaxRows();
        int rowWidth = Math.max(1, CONSOLE_CONTROLLER.fetchTerminalWidth() - 1);

        boolean lineBreakNeeded = this.metricsLineDrawn
            || this.progressRowsDrawn > 0;

        int shownCount = Math.min(this.completionCandidates.size(), maxRows);
        int rowsDrawn = 0;

        for (int i = 0; i < shownCount; i++) {
            if (lineBreakNeeded)
                redrawSequence.append("\n");

            redrawSequence.append(
                buildCompletionRowUnsafe(this.completionCandidates.get(i), rowWidth));

            lineBreakNeeded = true;
            rowsDrawn++;
        }

        int hiddenCount = this.completionCandidates.size() - shownCount;
        if (hiddenCount > 0) {
            if (lineBreakNeeded)
                redrawSequence.append("\n");

            redrawSequence.append(AnsiText.truncate(
                "… +" + hiddenCount + " more", rowWidth, '…'));

            rowsDrawn++;
        }

        this.completionRowsDrawn = rowsDrawn;
        this.cursorAtLineStart = false;
    }

    // one candidate row: insert text as the left column plus an optional
    // dim right-column description; ANSI-aware truncate keeps the row
    // inside the terminal width
    private String buildCompletionRowUnsafe(
        TerminalCompletionCandidate candidate,
        int rowWidth
    ) {
        String insertText = candidate.fetchInsertText() == null
            ? "" : candidate.fetchInsertText();
        String displayText = candidate.fetchDisplayText();

        String rowText = insertText;
        if (displayText != null && !displayText.isEmpty())
            rowText = insertText + "  " + ANSI_DIM + displayText + AnsiText.RESET;

        return AnsiText.truncate(rowText, rowWidth, '…');
    }

    private static String fetchLongestCommonPrefix(
        List<TerminalCompletionCandidate> candidates
    ) {
        if (candidates == null || candidates.isEmpty())
            return "";

        String prefix = candidates.get(0).fetchInsertText();
        if (prefix == null)
            prefix = "";

        for (int i = 1; i < candidates.size() && !prefix.isEmpty(); i++) {
            String insertText = candidates.get(i).fetchInsertText();
            if (insertText == null)
                insertText = "";

            int commonLength = 0;
            int maxLength = Math.min(prefix.length(), insertText.length());
            while (commonLength < maxLength
                && prefix.charAt(commonLength) == insertText.charAt(commonLength))
                commonLength++;

            prefix = prefix.substring(0, commonLength);
        }

        return prefix;
    }

    private static boolean matchesCompletionPrefix(
        String insertText,
        String currentToken
    ) {
        if (insertText == null)
            return false;

        String matchToken = stripCompletionSigil(currentToken);
        if (matchToken.isEmpty())
            return true;

        return insertText.regionMatches(
            true, 0, matchToken, 0, matchToken.length());
    }

    private static String stripCompletionSigil(
        String token
    ) {
        if (token != null && token.startsWith("$"))
            return token.substring(1);

        return token == null ? "" : token;
    }

    // history admission rule (terminal-loop §1.5 contract): a submitted
    // line is stored iff its trim() is non-empty AND neither suppression
    // flag is set AND it is not a consecutive duplicate. Called only
    // from submitLine under the CONSOLE_CONTROLLER monitor. A throwing
    // supplier fails SUPPRESS — interactive answers can carry secrets
    // (password prompts), so an unverifiable slot state must never let
    // an answer reach history
    private boolean shouldStoreHistoryEntry(
        String line
    ) {
        if (line == null || line.trim().isEmpty())
            return false;

        if (this.historySuppressed)
            return false;

        BooleanSupplier supplier = this.interactiveInputActive;
        if (supplier != null) {
            boolean interactiveActive;
            try {
                interactiveActive = supplier.getAsBoolean();
            }
            catch (Exception e) {
                ProcessingResult.error(LogStatus.EXCEPTION,
                    "Exception while resolving the interactive-input state; suppressing history storage.", e);
                return false;
            }

            if (interactiveActive)
                return false;
        }

        return HISTORY.isEmpty()
            || !HISTORY.get(HISTORY.size() - 1).equals(line);
    }

    // config knob (absent-module default per line-editor.md §3 — same
    // lazy resolution pattern as resolveCompletionMaxRows below and
    // TerminalProgressModule.resolveBlinkPeriodMillis())
    private static int resolveHistoryMaxSize(
    ) {
        try {
            TerminalConfigurationsModule configurations =
                ModuleManager.getModule(TerminalConfigurationsModule.class);

            if (configurations != null
                && configurations.TERMINAL_HISTORY_MAX_SIZE > 0)
                return configurations.TERMINAL_HISTORY_MAX_SIZE;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while resolving TERMINAL_HISTORY_MAX_SIZE.", e);
        }

        return DEFAULT_HISTORY_MAX_SIZE;
    }

    // config knob (absent-module default per line-editor.md §3 — same
    // lazy resolution pattern as TerminalProgressModule/engine parsers)
    private static int resolveCompletionMaxRows(
    ) {
        try {
            TerminalConfigurationsModule configurations =
                ModuleManager.getModule(TerminalConfigurationsModule.class);

            if (configurations != null
                && configurations.TERMINAL_COMPLETION_MAX_ROWS > 0)
                return configurations.TERMINAL_COMPLETION_MAX_ROWS;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while resolving TERMINAL_COMPLETION_MAX_ROWS.", e);
        }

        return DEFAULT_COMPLETION_MAX_ROWS;
    }

    // config knob (absent-module default per line-editor.md §3 — same
    // lazy resolution pattern as resolveHistoryMaxSize above)
    private static int resolveEscapeSequenceTimeoutMs(
    ) {
        try {
            TerminalConfigurationsModule configurations =
                ModuleManager.getModule(TerminalConfigurationsModule.class);

            if (configurations != null
                && configurations.TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS > 0)
                return configurations.TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while resolving TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS.", e);
        }

        return DEFAULT_ESCAPE_SEQUENCE_TIMEOUT_MS;
    }

    private void positionCursor() {
        CONSOLE_CONTROLLER.writeRawString(buildCursorMoveSequenceUnsafe());
    }

    private String buildCursorMoveSequenceUnsafe() {
        int terminalWidth = Math.max(1, CONSOLE_CONTROLLER.fetchTerminalWidth());

        int cursorColumn = fetchCursorColumn();
        int endColumn = fetchEndColumn();

        int cursorRow = cursorColumn / terminalWidth;
        int cursorColumnInRow = cursorColumn % terminalWidth;

        int endRow = endColumn / terminalWidth;

        StringBuilder moveSequence = new StringBuilder("\r");

        if (endRow > cursorRow)
            moveSequence.append(String.format("\u001B[%dA", endRow - cursorRow));
        if (cursorColumnInRow > 0)
            moveSequence.append(String.format("\u001B[%dC", cursorColumnInRow));

        return moveSequence.toString();
    }

    private void writeRawSequenceUnsafe(
        StringBuilder rawSequence
    ) {
        if (rawSequence.length() < 1)
            return;

        CONSOLE_CONTROLLER.writeRawString(rawSequence.toString());
    }

    private int fetchCursorColumn() {
        return fetchPromptLength() + this.cursorPosition;
    }

    private int fetchEndColumn() {
        return fetchPromptLength() + BUFFER.length();
    }

    // while a continuation is active the live input row renders the
    // continuation prompt (PS2 parity) so scrollback echoes and the
    // drawn prompt always agree
    private String fetchActivePromptUnsafe() {
        return this.continuationActive
            ? CONSOLE_CONTROLLER.fetchContinuationPrompt()
            : CONSOLE_CONTROLLER.fetchInputPrompt();
    }

    private int fetchPromptLength() {
        if (this.promptDrawn)
            return fetchActivePromptUnsafe().length();
        return 0;
    }
}
