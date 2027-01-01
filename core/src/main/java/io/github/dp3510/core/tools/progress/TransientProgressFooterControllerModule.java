package io.github.dp3510.core.tools.progress;
// java
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.util.List;
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.terminal.LxTerminalLeaseOwnerInt;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.terminal.tools.AnsiText;
import io.github.dp3510.core.terminal.tools.ConsoleControllerModule;
import io.github.dp3510.core.terminal.tools.TerminalFooterBlock;
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.terminal.tools.TerminalSessionTapModule;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.debugging.TerminalSessionCaptureControllerModule;

// owns the single bottom-row footer slot of a live pre-terminal progress session;
// it wraps the console output streams so application writes erase the footer row
// before printing and redraw the footer after every newline-terminated write,
// while progress frames bypass the wrappers and write to the saved original streams.
// once the interactive console stream controller is installed the line editor
// owns the physical cursor, so every footer operation is delegated to the
// console footer machinery — the transient \r-frames must never paint on the
// live input row
public class TransientProgressFooterControllerModule implements LxTerminalLeaseOwnerInt {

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
    private int footerRowCount;
    private int footerWidth;
    private boolean footerVisible;
    private boolean cursorAtLineStart;

    // CONSTRUCTORS
    public TransientProgressFooterControllerModule(
        PrintStream originalStream
    ) {
        this(originalStream, null);
    }

    public TransientProgressFooterControllerModule(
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
        this.footerRowCount = 0;
        this.footerWidth = 0;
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

    // LxTerminalLeaseOwnerInt: while this session's frames are delegated to
    // the console footer the controller is the recorded lease owner; once
    // the session commits, a still-recorded lease is stale and may be
    // reclaimed by the console controller
    @Override
    public boolean isLeaseOwnerAlive() { return !this.sessionCommitted; }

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

    private boolean validateInputArgs(
        TerminalFooterBlock footerBlock
    ) {
        try {
            if (footerBlock == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [footerBlock] is null.");
                return false;
            }

            List<TerminalFooterLine> footerLines = footerBlock.getLines();
            if (footerLines == null || footerLines.isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [footerBlock] has no footer lines.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating transient progress footer block input arguments.", e);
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

            // a single footer line is rendered as a one-row block so the
            // single-bar byte output stays identical to the legacy path
            return renderFooterBlock(new TerminalFooterBlock(List.of(footerLine)));
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing transient progress footer rendering.", e);
        }
    }

    // the frame body is a list of ordered root->leaf lines: each line is padded
    // to the block width and joined with carriage-return/line-feed pairs, so a
    // one-row block produces exactly the legacy single-line frame bytes
    public ProcessingResult<Boolean> renderFooterBlock(
        TerminalFooterBlock footerBlock
    ) {
        try {
            if (!validateInputArgs(footerBlock))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            if (this.sessionCommitted)
                return ProcessingResult.success(LogStatus.INFO, "Transient progress footer session is already committed.", false);

            // the interactive console stream controller owns the physical
            // cursor once installed: the transient \r-frame protocol has no
            // honest cursor truth anymore (the line editor repaints through
            // ORIGINAL_OUT and bypasses this wrapper's bookkeeping), so the
            // frame is handed to the console footer machinery which tracks
            // the cursor itself and never paints on the input row
            ConsoleControllerModule consoleFooterDelegate = fetchConsoleFooterDelegate();
            if (consoleFooterDelegate != null)
                return renderThroughConsoleFooter(consoleFooterDelegate, footerBlock);

            ProcessingResult<Boolean> installResult = ensureInstalled();
            if (!installResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot render transient progress footer because the output stream wrapper could not be installed.");

            Exception caughtException = null;
            boolean frameWasRendered = false;
            boolean sessionCommittedInsideLock = false;
            boolean frameSkippedMidLine = false;

            synchronized (WRITE_LOCK) {
                try {
                    // a commit that landed while the frame was queued must win:
                    // no footer may be drawn after the session is deactivated;
                    // the outcome is computed under WRITE_LOCK but every
                    // ProcessingResult is constructed only after the lock is
                    // released: result construction prints through
                    // LogOutput/OUTPUT_LOCK and WRITE_LOCK is reachable from
                    // the output path (FooterAwareOutputStream -> writeAppChunk)
                    if (this.sessionCommitted)
                        sessionCommittedInsideLock = true;

                    // a frame is never drawn in the middle of an application
                    // output line: an injected newline plus frame would strand
                    // the partial line and land the frame in the scrollback.
                    // the frame is skipped instead, the last footer body is
                    // kept intact and is repainted by the application newline
                    // write that completes the line
                    else if (!this.cursorAtLineStart)
                        frameSkippedMidLine = true;
                    else {

                        int newRowCount = footerBlock.getLines().size();
                        int newBlockWidth = footerBlock.getVisibleWidth();

                        // a frame that changes the footer height or width cannot be
                        // painted in place: stale rows or columns would stay on the
                        // screen, so the old footer is erased first and the cursor
                        // lands on the first footer row for the new frame
                        boolean footerGeometryChanged = this.footerVisible
                            && (this.footerRowCount != newRowCount || this.footerWidth != newBlockWidth);

                        if (footerGeometryChanged) {
                            writeRaw(this.ORIGINAL_STREAM, fetchFooterEraseSequence());
                            this.footerVisible = false;
                        }

                        String footerBody = buildFooterBodyUnsafe(footerBlock);

                        // after a multi-row frame the cursor rests on the last
                        // footer row, so a same-geometry repaint must climb back to
                        // the first row before the body is painted; without the
                        // climb the first row would overwrite the last row and the
                        // block would visually shift on every frame
                        String framePrefix = "\r";
                        if (this.footerVisible && newRowCount > 1)
                            framePrefix = framePrefix + String.format("\u001B[%dA", newRowCount - 1);

                        writeRaw(this.ORIGINAL_STREAM, framePrefix + footerBody + "\r");

                        this.footerBody = footerBody;
                        this.footerRowCount = newRowCount;
                        this.footerWidth = newBlockWidth;
                        this.footerVisible = true;
                        this.cursorAtLineStart = true;
                        frameWasRendered = true;
                    }
                }
                catch (Exception e) {
                    caughtException = e;
                }
            }

            if (caughtException != null)
                return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while rendering transient progress footer.", caughtException);

            if (sessionCommittedInsideLock)
                return ProcessingResult.success(LogStatus.INFO, "Transient progress footer session is already committed.", false);

            if (frameSkippedMidLine)
                return ProcessingResult.success(LogStatus.INFO, "Transient progress footer frame was skipped because application output is mid-line.", false);

            if (frameWasRendered)
                return ProcessingResult.success(LogStatus.INFO, "Transient progress footer frame was rendered.", true);

            return ProcessingResult.success(LogStatus.INFO, "Transient progress footer frame was not rendered.", false);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing transient progress footer rendering.", e);
        }
    }

    // hides the live footer frame without ending the session; used by the
    // composite display when the remaining sessions have no frame to show yet.
    // the output wrapper stays installed and the stored body is dropped so an
    // application write cannot repaint a stale frame; the next renderFooterBlock
    // rebuilds and repaints the footer normally
    public ProcessingResult<Boolean> hideFooter() {
        try {
            if (this.sessionCommitted)
                return ProcessingResult.success(LogStatus.INFO, "Transient progress footer session is already committed.", false);

            // while the console footer owns the display the hide maps to a
            // console footer lease release; the local wrapper check below
            // only applies to the pre-terminal path
            ConsoleControllerModule consoleFooterDelegate = fetchConsoleFooterDelegate();
            if (consoleFooterDelegate != null)
                return hideThroughConsoleFooter(consoleFooterDelegate);

            if (!this.wrapperInstalled)
                return ProcessingResult.success(LogStatus.INFO, "Transient progress footer wrapper is not installed.", false);

            Exception caughtException = null;
            boolean footerWasHidden = false;

            synchronized (WRITE_LOCK) {
                try {
                    if (this.footerVisible) {
                        writeRaw(this.ORIGINAL_STREAM, fetchFooterEraseSequence());
                        this.footerVisible = false;

                        this.footerBody = null;
                        this.footerRowCount = 0;
                        this.footerWidth = 0;
                        this.cursorAtLineStart = true;
                        footerWasHidden = true;
                    }
                }
                catch (Exception e) {
                    caughtException = e;
                }
            }

            if (caughtException != null)
                return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while hiding transient progress footer.", caughtException);

            return ProcessingResult.success(LogStatus.INFO, "Transient progress footer was hidden.", footerWasHidden);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing transient progress footer hiding.", e);
        }
    }

    public ProcessingResult<Boolean> commit() {
        try {
            // a session whose frames were delegated to the console footer
            // may never have installed the local wrapper, so the console
            // check runs BEFORE the wrapperInstalled early-return: the
            // console lease commit is what deactivates the live frame
            ConsoleControllerModule consoleFooterDelegate = fetchConsoleFooterDelegate();
            if (consoleFooterDelegate != null && !this.sessionCommitted)
                return commitThroughConsoleFooter(consoleFooterDelegate);

            if (!this.wrapperInstalled || this.sessionCommitted)
                return ProcessingResult.success(LogStatus.INFO, "Transient progress footer session is already inactive.", false);

            Exception caughtException = null;
            boolean footerWasDeactivated = false;

            synchronized (WRITE_LOCK) {
                try {
                    if (this.footerVisible) {
                        writeRaw(this.ORIGINAL_STREAM, fetchFooterEraseSequence());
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
                    this.footerRowCount = 0;
                    this.footerWidth = 0;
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
            // output wrapper, no second footer controller may install at all; the
            // rejection outcome is computed under INSTALL_LOCK but the
            // ProcessingResult is constructed only after the lock is released:
            // result construction prints through LogOutput/OUTPUT_LOCK and
            // INSTALL_LOCK is reachable from the output path through the
            // wrapper install/restore sequence (ABBA deadlock)
            boolean installRejectedByPeer = false;
            synchronized (INSTALL_LOCK) {
                if (INSTALLED_WRAPPER != null)
                    installRejectedByPeer = true;
                else {
                    this.wrappedStream = new PrintStream(new FooterAwareOutputStream(this.ORIGINAL_STREAM), true);
                    this.wrappedErrStream = new PrintStream(new FooterAwareOutputStream(this.originalErrStream), true);

                    if (wrapsConsoleOut) {
                        System.setOut(this.wrappedStream);

                        if (wrapsConsoleErr)
                            System.setErr(this.wrappedErrStream);

                        INSTALLED_WRAPPER = this.wrappedStream;
                    }
                }
            }

            if (installRejectedByPeer)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot install transient progress footer because the console output stream is already wrapped by another footer session.");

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

    // CONSOLE FOOTER DELEGATION — once ConsoleControllerModule has installed
    // its streams the line editor owns the physical cursor and repaints the
    // prompt through ORIGINAL_OUT, bypassing this wrapper's cursor bookkeeping;
    // the transient \r-frame protocol would then paint over the live input
    // row, so render/hide/commit are routed to the console footer machinery,
    // which tracks the cursor truth itself (same path the interactive
    // progress renderer uses)
    private ConsoleControllerModule fetchConsoleFooterDelegate() {
        try {
            TerminalModule terminal = ModuleManager.fetchTerminal();
            if (terminal == null)
                return null;

            ConsoleControllerModule consoleController = terminal.fetchConsoleController();
            if (consoleController == null || !consoleController.fetchConsoleStreamsInstalled())
                return null;

            return consoleController;
        }
        catch (Exception e) {
            // quiet by contract: this runs inside WRITE_LOCK-reachable paths
            // (writeAppChunk) where ProcessingResult construction would
            // re-enter OUTPUT_LOCK; a resolution failure degrades to the
            // legacy local-footer path rather than dropping the frame
            return null;
        }
    }

    private ProcessingResult<Boolean> renderThroughConsoleFooter(
        ConsoleControllerModule consoleController,
        TerminalFooterBlock footerBlock
    ) {
        try {
            // the local footer bookkeeping is retired BEFORE the console
            // render so a concurrent application write through the
            // still-installed wrapper can never erase/repaint a stale
            // transient frame against the console-owned cursor. No erase
            // sequence is emitted here on purpose: the cursor row belongs
            // to the line editor and a \r-write could land on the input
            // row, so the last transient frame simply stays in scrollback
            synchronized (WRITE_LOCK) {
                clearLocalFooterStateUnderLock();
            }

            return consoleController.renderFooterBlock(footerBlock, this);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while delegating transient progress footer frame to the console footer.", e);
        }
    }

    private ProcessingResult<Boolean> hideThroughConsoleFooter(
        ConsoleControllerModule consoleController
    ) {
        try {
            synchronized (WRITE_LOCK) {
                clearLocalFooterStateUnderLock();
            }

            // releasing the console footer lease erases the drawn block and
            // frees the console footer slot without ending this session;
            // the next delegated render re-acquires the lease
            return consoleController.releaseFooterLease(this);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while hiding transient progress footer through the console footer.", e);
        }
    }

    private ProcessingResult<Boolean> commitThroughConsoleFooter(
        ConsoleControllerModule consoleController
    ) {
        try {
            // same no-erase retirement as the render path: the console owns
            // the cursor, so only the bookkeeping is dropped locally
            synchronized (WRITE_LOCK) {
                clearLocalFooterStateUnderLock();
            }

            // the console footer commit deactivates the block this session
            // rendered through the delegate and releases the console footer
            // slot; its result propagates honestly to the caller
            ProcessingResult<Boolean> consoleCommitResult = consoleController.commitFooterBlock(this);

            synchronized (WRITE_LOCK) {
                this.sessionCommitted = true;
            }

            // restoreInstalledStreams only unwinds a wrapper this session
            // actually installed; a fully delegated session never ran
            // ensureInstalled so there is nothing to restore (and
            // originalErrStream may still be null)
            if (this.wrapperInstalled)
                restoreInstalledStreams();

            if (consoleCommitResult == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot commit transient progress footer through the console footer.");

            return consoleCommitResult;
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while committing transient progress footer through the console footer.", e);
        }
    }

    // must be called only under WRITE_LOCK; drops the local footer
    // bookkeeping without emitting any bytes — after the console takes
    // over the cursor every local \r-sequence is unsafe, so the last
    // transient frame is left behind as ordinary scrollback content
    private void clearLocalFooterStateUnderLock() {
        this.footerVisible = false;
        this.footerBody = null;
        this.footerRowCount = 0;
        this.footerWidth = 0;
        this.cursorAtLineStart = true;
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

                // the console may have taken over the cursor since the
                // last frame (the wrapper survives into interactive
                // terminal lifetime): retire the local footer bookkeeping
                // before any erase/repaint so this write stays transparent
                // and can never wipe or repaint over the live input row
                if ((this.footerVisible || this.footerBody != null)
                    && fetchConsoleFooterDelegate() != null)
                    clearLocalFooterStateUnderLock();

                if (this.footerVisible) {
                    writeRaw(targetStream, fetchFooterEraseSequence());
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
            // direct console warning without ProcessingResult/LogOutput:
            // this runs inside a stream write call whose callers may hold
            // WRITE_LOCK, the console controller lock or OUTPUT_LOCK itself
            // (ABBA deadlock)
            LogOutputModule.getInstance().printStreamFailure("Exception while writing application output into transient progress footer stream: " + caughtException.getClass().getSimpleName() + ": " + caughtException.getMessage());
    }

    void flushAppStream(
        PrintStream targetStream
    ) {
        try {
            if (targetStream != null)
                targetStream.flush();
        }
        catch (Exception e) {
            // direct console warning without ProcessingResult/LogOutput for
            // the same lock-ordering reason as writeAppChunk
            LogOutputModule.getInstance().printStreamFailure("Exception while flushing transient progress footer stream: " + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    // TOOLS
    // must be called only under WRITE_LOCK; every footer line is padded to the
    // block width so stale wide remnants are always overwritten, and rows are
    // joined root->leaf with carriage-return/line-feed pairs
    private String buildFooterBodyUnsafe(
        TerminalFooterBlock footerBlock
    ) {
        int blockWidth = footerBlock.getVisibleWidth();
        List<TerminalFooterLine> footerLines = footerBlock.getLines();
        StringBuilder footerBodyBuilder = new StringBuilder();

        for (int i = 0; i < footerLines.size(); i++) {
            TerminalFooterLine footerLine = footerLines.get(i);
            if (footerLine == null)
                continue;

            if (i > 0)
                footerBodyBuilder.append("\r\n");

            int paddingWidth = Math.max(0, blockWidth - footerLine.getVisibleWidth());
            footerBodyBuilder.append(footerLine.getColoredText());
            footerBodyBuilder.append(AnsiText.repeatChars(' ', paddingWidth));
        }

        return footerBodyBuilder.toString();
    }

    // must be called only under WRITE_LOCK; the cursor rests on the last footer
    // row, so a multi-row footer climbs to its first row and clears everything
    // below it; a single-row footer keeps the legacy erase-to-end-of-line
    // sequence so single-bar byte output is unchanged
    private String fetchFooterEraseSequence() {
        if (this.footerRowCount <= 1)
            return FOOTER_ERASE_SEQUENCE;

        return "\r" + String.format("\u001B[%dA", this.footerRowCount - 1) + "\u001B[J";
    }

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

        // the quiet variant returns the write outcome without constructing a
        // ProcessingResult: this runs under WRITE_LOCK and result construction
        // would re-enter OUTPUT_LOCK (ABBA deadlock)
        TerminalSessionCaptureControllerModule.captureDirectWriteQuietly(targetStream, rawString, false);

        // same quiet discipline for the session output tap: footer-internal
        // writes (erase sequences, frame bodies, injected newlines) bypass
        // the installed System streams, so the hook is their only tap
        // coverage; it self-skips inside a tap forward or on a tap target
        TerminalSessionTapModule.emitDirectWriteQuietly(targetStream, rawString, false);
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

        // session output tap hook (same quiet discipline as writeRaw):
        // application bytes that entered through a wrapped System stream
        // already flowed through the tap and the hook self-skips via
        // TAP_FORWARD_GUARD / the active-tap-target check; bytes pushed
        // through a saved stream reference directly are covered here
        TerminalSessionTapModule.emitDirectWriteQuietly(targetStream, outputBytes, offset, length, false);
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
