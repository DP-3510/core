package io.github.dp3510.core.terminal.tools;
// java
import java.io.InputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.util.Collections;
import java.util.List;
// mvn
// own
import io.github.dp3510.core.interfaces.terminal.LxTerminalLeaseOwnerInt;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.debugging.TerminalSessionCaptureControllerModule;

public class ConsoleControllerModule {

    // VARIABLES
    private static final String INPUT_PROMPT = "> ";

    // PS2 parity with INPUT_PROMPT (line-editor.md §2.4 / assumption
    // A-editor-3): same glyph by default, exposed as a separate method
    // so the continuation echo and the live input row can be told apart
    private static final String CONTINUATION_PROMPT = "> ";

    // the live footer lease is shared by all console controller instances because
    // the underlying console is process-wide; only the owning session may render
    // or commit the footer, and the lease is held until the final commit finishes
    private static final Object FOOTER_LEASE_LOCK = new Object();
    private static final Object UNSCOPED_FOOTER_OWNER = new Object();
    private static Object ACTIVE_FOOTER_OWNER = null;

    // the metrics row keeps an independent owner under the same lease lock so
    // progress sessions can never steal it
    private static final Object UNSCOPED_METRICS_OWNER = new Object();
    private static Object ACTIVE_METRICS_OWNER = null;

    private final PrintStream ORIGINAL_OUT;
    private final PrintStream ORIGINAL_ERR;
    private final InputStream ORIGINAL_IN;

    private final TerminalInputStreamModule TERMINAL_INPUT_STREAM;
    private final SttyCommandExecutorModule STTY_COMMAND_EXECUTOR;
    private final TerminalWidthProbeModule TERMINAL_WIDTH_PROBE;

    private String savedConsoleMode;
    // volatile: refreshTerminalWidth() may be invoked on demand from any
    // thread while fetchTerminalWidth() readers run under the console lock
    private volatile int terminalWidth;
    private boolean rawModeEnabled;
    private volatile boolean consoleStreamsInstalled;
    private volatile boolean waitingForCommand;
    private volatile Thread consoleRestoreHook;

    private String footerLineColoredText;
    private boolean footerLineActive;

    private String metricsLineColoredText;
    private boolean metricsLineActive;

    // CONSTRUCTORS
    @SuppressWarnings("this-escape")
    public ConsoleControllerModule(
        PrintStream originalOut,
        PrintStream originalErr,
        InputStream originalIn
    ) {
        this(originalOut, originalErr, originalIn, 80);
    }

    @SuppressWarnings("this-escape")
    ConsoleControllerModule(
        PrintStream originalOut,
        PrintStream originalErr,
        InputStream originalIn,
        int terminalWidth
    ) {
        this(originalOut, originalErr, originalIn, terminalWidth, null);
    }

    // package-private probe seam: tests inject a stubbed
    // TerminalWidthProbeModule so refreshTerminalWidth() is deterministic
    // without a real TTY; null keeps the executor-backed default
    @SuppressWarnings("this-escape")
    ConsoleControllerModule(
        PrintStream originalOut,
        PrintStream originalErr,
        InputStream originalIn,
        int terminalWidth,
        TerminalWidthProbeModule terminalWidthProbe
    ) {
        this.ORIGINAL_OUT = originalOut;
        this.ORIGINAL_ERR = originalErr;
        this.ORIGINAL_IN = originalIn;

        this.TERMINAL_INPUT_STREAM = new TerminalInputStreamModule(this, originalIn);
        this.STTY_COMMAND_EXECUTOR = new SttyCommandExecutorModule();
        this.TERMINAL_WIDTH_PROBE = terminalWidthProbe != null
            ? terminalWidthProbe
            : new TerminalWidthProbeModule(this.STTY_COMMAND_EXECUTOR);

        this.savedConsoleMode = "not-set";
        this.terminalWidth = terminalWidth < 1 ? 80 : terminalWidth;
        this.rawModeEnabled = false;
        this.consoleStreamsInstalled = false;
        this.waitingForCommand = true;
        this.consoleRestoreHook = null;

        this.footerLineColoredText = null;
        this.footerLineActive = false;

        this.metricsLineColoredText = null;
        this.metricsLineActive = false;
    }

    public ConsoleControllerModule(

    ) {
        this(System.out, System.err, System.in);
    }

    // GETTERS
    public TerminalInputStreamModule fetchTerminalInputStream() { return this.TERMINAL_INPUT_STREAM; }
    public String fetchInputPrompt() { return INPUT_PROMPT; }
    public String fetchContinuationPrompt() { return CONTINUATION_PROMPT; }
    public int fetchTerminalWidth() { return this.terminalWidth; }
    public boolean fetchWaitingForCommand() { return this.waitingForCommand; }
    public boolean fetchConsoleStreamsInstalled() { return this.consoleStreamsInstalled; }

    public synchronized boolean fetchFooterLineActive() { return this.footerLineActive; }
    public synchronized String fetchFooterLineColoredText() { return this.footerLineColoredText; }

    public synchronized boolean fetchMetricsLineActive() { return this.metricsLineActive; }
    public synchronized String fetchMetricsLineColoredText() { return this.metricsLineColoredText; }

    // VALIDATORS
    private boolean validateInputArgs(
        TerminalFooterLine footerLine
    ) {
        try {
            if (!TerminalFooterLineValidator.validateStructure(footerLine))
                return false;

            if (!TerminalFooterLineValidator.validateWidth(footerLine, this.terminalWidth))
                return false;

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating console footer input arguments.", e);
            return false;
        }
    }

    private boolean validateFooterBlock(
        TerminalFooterBlock footerBlock
    ) {
        try {
            if (footerBlock == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [footerBlock] is null.");
                return false;
            }

            List<TerminalFooterLine> footerLines = footerBlock.getLines();

            if (footerLines.isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [footerBlock lines] is empty.");
                return false;
            }

            for (int i = 0; i < footerLines.size(); i++) {
                TerminalFooterLine footerLine = footerLines.get(i);

                if (!TerminalFooterLineValidator.validateStructure(footerLine))
                    return false;

                if (!TerminalFooterLineValidator.validateWidth(footerLine, this.terminalWidth))
                    return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating console footer block input arguments.", e);
            return false;
        }
    }

    // OTHER
    public ProcessingResult<ConsoleControllerModule> processing() {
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

            Thread consoleRestoreHook = new Thread(new Runnable() {
                @Override
                public void run() {
                    ConsoleControllerModule.this.restoreConsole();
                }
            });
            consoleRestoreHook.setName("console-restore-hook");
            Runtime.getRuntime().addShutdownHook(consoleRestoreHook);
            this.consoleRestoreHook = consoleRestoreHook;

            this.consoleStreamsInstalled = true;

            return ProcessingResult.success(LogStatus.MESSAGE, "The console stream controller was installed; application output will no longer break terminal input.", this);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while installing console stream controller.", e);
        }
    }

    public void restoreConsole() {
        boolean rawModeShouldBeDisabled = false;
        Exception caughtException = null;

        synchronized (this) {
            try {
                if (!this.consoleStreamsInstalled)
                    return;

                removeConsoleRestoreHook();

                TERMINAL_INPUT_STREAM.eraseFooterUnderLock();

                System.setOut(ORIGINAL_OUT);
                System.setErr(ORIGINAL_ERR);

                ORIGINAL_OUT.println();

                this.footerLineColoredText = null;
                this.footerLineActive = false;
                TERMINAL_INPUT_STREAM.setFooterBlock(null);

                this.metricsLineColoredText = null;
                this.metricsLineActive = false;

                synchronized (FOOTER_LEASE_LOCK) {
                    ACTIVE_FOOTER_OWNER = null;
                    ACTIVE_METRICS_OWNER = null;
                }

                this.consoleStreamsInstalled = false;
                rawModeShouldBeDisabled = true;
            }
            catch (Exception e) {
                caughtException = e;
            }
        }

        if (rawModeShouldBeDisabled)
            disableRawMode();

        if (caughtException != null)
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while restoring console stream.", caughtException);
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
        Exception caughtException = null;

        synchronized (this) {
            try {
                if (outputBytes == null || length < 1 || offset < 0 || offset + length > outputBytes.length)
                    return;

                boolean endsWithNewLine = outputBytes[offset + length - 1] == '\n';

                TERMINAL_INPUT_STREAM.eraseFooterUnderLock();

                targetStream.write(outputBytes, offset, length);
                targetStream.flush();

                TERMINAL_INPUT_STREAM.markCursorAtLineStart(endsWithNewLine);

                if (endsWithNewLine)
                    TERMINAL_INPUT_STREAM.redrawFooterUnderLock();
            }
            catch (Exception e) {
                caughtException = e;
            }
        }

        if (caughtException != null)
            // direct console warning without ProcessingResult/LogOutput:
            // this runs inside a stream write call whose callers may hold the
            // console controller lock, the footer WRITE_LOCK or OUTPUT_LOCK
            // itself (ABBA deadlock)
            LogOutputModule.getInstance().printStreamFailure("Exception while writing application output into console stream: " + caughtException.getClass().getSimpleName() + ": " + caughtException.getMessage());
    }

    public ProcessingResult<Boolean> renderFooterLine(
        TerminalFooterLine footerLine
    ) {
        return renderFooterLine(footerLine, UNSCOPED_FOOTER_OWNER);
    }

    public ProcessingResult<Boolean> renderFooterLine(
        TerminalFooterLine footerLine,
        Object footerOwner
    ) {
        // the single footer line is rendered as a one-row footer block so both
        // paths share the same lease, validation and draw/erase machinery
        return renderFooterBlock(toFooterBlock(footerLine), footerOwner);
    }

    public ProcessingResult<Boolean> renderFooterBlock(
        TerminalFooterBlock footerBlock
    ) {
        return renderFooterBlock(footerBlock, UNSCOPED_FOOTER_OWNER);
    }

    public ProcessingResult<Boolean> renderFooterBlock(
        TerminalFooterBlock footerBlock,
        Object footerOwner
    ) {
        try {
            if (!validateFooterBlock(footerBlock))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            Object resolvedFooterOwner = resolveFooterOwner(footerOwner);
            Exception caughtException = null;
            boolean frameWasRendered = false;
            boolean footerIsOwnedByAnotherSession = false;
            Object staleFooterOwner = null;

            synchronized (this) {
                synchronized (FOOTER_LEASE_LOCK) {
                    try {
                        if (ACTIVE_FOOTER_OWNER != null && ACTIVE_FOOTER_OWNER != resolvedFooterOwner && fetchLeaseOwnerAlive(ACTIVE_FOOTER_OWNER)) {
                            footerIsOwnedByAnotherSession = true;
                        }
                        else {
                            // a recorded owner that is already dead can never release
                            // its lease; the stale lease is reclaimed so the console
                            // footer cannot stay wedged for the process lifetime
                            if (ACTIVE_FOOTER_OWNER != null && ACTIVE_FOOTER_OWNER != resolvedFooterOwner) {
                                staleFooterOwner = ACTIVE_FOOTER_OWNER;
                                ACTIVE_FOOTER_OWNER = null;

                                this.footerLineColoredText = null;
                                this.footerLineActive = false;
                                TERMINAL_INPUT_STREAM.setFooterBlock(null);
                            }

                            ACTIVE_FOOTER_OWNER = resolvedFooterOwner;

                            // the leaf line is the innermost progress row and stays
                            // visible through the single-line getters for compatibility
                            List<TerminalFooterLine> footerLines = footerBlock.getLines();
                            this.footerLineColoredText = footerLines.get(footerLines.size() - 1).getColoredText();
                            this.footerLineActive = true;

                            TERMINAL_INPUT_STREAM.setFooterBlock(footerBlock);

                            if (TERMINAL_INPUT_STREAM.fetchFooterBlockDrawn()) {
                                TERMINAL_INPUT_STREAM.repaintFooterUnderLock();
                                frameWasRendered = true;
                            }
                            else if (TERMINAL_INPUT_STREAM.fetchCursorAtLineStart()) {
                                TERMINAL_INPUT_STREAM.redrawFooterUnderLock();
                                frameWasRendered = true;
                            }
                        }
                    }
                    catch (Exception e) {
                        caughtException = e;
                    }
                }
            }

            if (caughtException != null)
                return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while rendering terminal footer block.", caughtException);

            if (footerIsOwnedByAnotherSession)
                return ProcessingResult.error(LogStatus.WARNING, "Cannot render terminal footer block because the live footer is owned by another progress session.");

            if (staleFooterOwner != null)
                ProcessingResult.error(LogStatus.WARNING, "Cleared a stale terminal footer lease owned by [" + fetchLeaseOwnerName(staleFooterOwner) + "].");

            if (frameWasRendered)
                return ProcessingResult.success(LogStatus.INFO, "Terminal footer block was rendered.", true);

            return ProcessingResult.success(LogStatus.INFO, "Terminal footer block was stored until the current output line is completed.", false);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing terminal footer block rendering.", e);
        }
    }

    public ProcessingResult<Boolean> commitFooterLine(
        TerminalFooterLine footerLine
    ) {
        return commitFooterLine(footerLine, UNSCOPED_FOOTER_OWNER);
    }

    public ProcessingResult<Boolean> commitFooterLine(
        TerminalFooterLine footerLine,
        Object footerOwner
    ) {
        // the single footer line commits as a one-row footer block so both
        // paths share the same lease, validation and erase machinery
        return commitFooterBlock(toFooterBlock(footerLine), footerOwner);
    }

    public ProcessingResult<Boolean> commitFooterBlock(
        TerminalFooterBlock footerBlock
    ) {
        return commitFooterBlock(footerBlock, UNSCOPED_FOOTER_OWNER);
    }

    public ProcessingResult<Boolean> commitFooterBlock(
        TerminalFooterBlock footerBlock,
        Object footerOwner
    ) {
        try {
            Object resolvedFooterOwner = resolveFooterOwner(footerOwner);

            if (!validateFooterBlock(footerBlock)) {
                // a final commit without a usable block must still deactivate the live frame
                // and release the lease so the console footer is never wedged
                releaseFooterLease(resolvedFooterOwner);
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");
            }

            return commitFooterBlockInternal(resolvedFooterOwner);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing terminal footer block commit.", e);
        }
    }

    public ProcessingResult<Boolean> commitFooterBlock(
        Object footerOwner
    ) {
        try {
            // a commit by owner alone deactivates whatever footer block the owning
            // session stored; there is no payload to validate
            return commitFooterBlockInternal(resolveFooterOwner(footerOwner));
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing terminal footer block commit.", e);
        }
    }

    public ProcessingResult<Boolean> releaseFooterLease(
        Object footerOwner
    ) {
        try {
            Object resolvedFooterOwner = resolveFooterOwner(footerOwner);
            boolean leaseWasReleased = false;

            synchronized (this) {
                synchronized (FOOTER_LEASE_LOCK) {
                    if (ACTIVE_FOOTER_OWNER == resolvedFooterOwner) {
                        ACTIVE_FOOTER_OWNER = null;
                        leaseWasReleased = true;

                        TERMINAL_INPUT_STREAM.eraseFooterUnderLock();

                        this.footerLineColoredText = null;
                        this.footerLineActive = false;
                        TERMINAL_INPUT_STREAM.setFooterBlock(null);

                        if (TERMINAL_INPUT_STREAM.isInputLineActive())
                            TERMINAL_INPUT_STREAM.redrawFooterUnderLock();
                    }
                }
            }

            if (leaseWasReleased)
                return ProcessingResult.success(LogStatus.INFO, "Terminal footer lease was released.", true);

            return ProcessingResult.success(LogStatus.INFO, "Terminal footer lease is not owned by the requested session.", false);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while releasing terminal footer lease.", e);
        }
    }

    public ProcessingResult<Boolean> renderMetricsLine(
        TerminalFooterLine metricsLine
    ) {
        return renderMetricsLine(metricsLine, UNSCOPED_METRICS_OWNER);
    }

    public ProcessingResult<Boolean> renderMetricsLine(
        TerminalFooterLine metricsLine,
        Object metricsOwner
    ) {
        try {
            if (!validateInputArgs(metricsLine))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            Object resolvedMetricsOwner = resolveMetricsOwner(metricsOwner);
            Exception caughtException = null;
            boolean frameWasRendered = false;
            boolean metricsIsOwnedByAnotherSession = false;
            boolean consoleStreamsNotInstalled = false;
            Object staleMetricsOwner = null;

            synchronized (this) {
                synchronized (FOOTER_LEASE_LOCK) {
                    try {
                        // the metrics row is never written into a cooked console
                        if (!this.consoleStreamsInstalled) {
                            consoleStreamsNotInstalled = true;
                        }
                        else if (ACTIVE_METRICS_OWNER != null && ACTIVE_METRICS_OWNER != resolvedMetricsOwner && fetchLeaseOwnerAlive(ACTIVE_METRICS_OWNER)) {
                            metricsIsOwnedByAnotherSession = true;
                        }
                        else {
                            // a recorded owner that is already dead can never release
                            // its lease; the stale lease is reclaimed so the console
                            // metrics row cannot stay wedged for the process lifetime
                            if (ACTIVE_METRICS_OWNER != null && ACTIVE_METRICS_OWNER != resolvedMetricsOwner) {
                                staleMetricsOwner = ACTIVE_METRICS_OWNER;
                                ACTIVE_METRICS_OWNER = null;

                                this.metricsLineColoredText = null;
                                this.metricsLineActive = false;
                            }

                            ACTIVE_METRICS_OWNER = resolvedMetricsOwner;

                            this.metricsLineColoredText = metricsLine.getColoredText();
                            this.metricsLineActive = true;

                            if (TERMINAL_INPUT_STREAM.fetchFooterBlockDrawn()) {
                                TERMINAL_INPUT_STREAM.repaintFooterUnderLock();
                                frameWasRendered = true;
                            }
                            else if (TERMINAL_INPUT_STREAM.fetchCursorAtLineStart()) {
                                TERMINAL_INPUT_STREAM.redrawFooterUnderLock();
                                frameWasRendered = true;
                            }
                        }
                    }
                    catch (Exception e) {
                        caughtException = e;
                    }
                }
            }

            if (caughtException != null)
                return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while rendering terminal metrics line.", caughtException);

            if (consoleStreamsNotInstalled)
                return ProcessingResult.error(LogStatus.WARNING, "Cannot render terminal metrics line because the console stream controller is not installed.");

            if (metricsIsOwnedByAnotherSession)
                return ProcessingResult.error(LogStatus.WARNING, "Cannot render terminal metrics line because the live metrics line is owned by another metrics session.");

            if (staleMetricsOwner != null)
                ProcessingResult.error(LogStatus.WARNING, "Cleared a stale terminal metrics lease owned by [" + fetchLeaseOwnerName(staleMetricsOwner) + "].");

            if (frameWasRendered)
                return ProcessingResult.success(LogStatus.INFO, "Terminal metrics line was rendered.", true);

            return ProcessingResult.success(LogStatus.INFO, "Terminal metrics line was stored until the current output line is completed.", false);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing terminal metrics line rendering.", e);
        }
    }

    public ProcessingResult<Boolean> commitMetricsLine(
        TerminalFooterLine metricsLine
    ) {
        return commitMetricsLine(metricsLine, UNSCOPED_METRICS_OWNER);
    }

    public ProcessingResult<Boolean> commitMetricsLine(
        TerminalFooterLine metricsLine,
        Object metricsOwner
    ) {
        try {
            Object resolvedMetricsOwner = resolveMetricsOwner(metricsOwner);

            if (!validateInputArgs(metricsLine)) {
                // a final commit without a usable line must still deactivate the live frame
                // and release the lease so the console metrics row is never wedged
                releaseMetricsLease(resolvedMetricsOwner);
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");
            }

            Exception caughtException = null;
            boolean metricsWasDeactivated = false;
            boolean metricsIsOwnedByAnotherSession = false;
            boolean consoleStreamsNotInstalled = false;
            Object staleMetricsOwner = null;

            synchronized (this) {
                synchronized (FOOTER_LEASE_LOCK) {
                    try {
                        // the metrics row is never written into a cooked console
                        if (!this.consoleStreamsInstalled) {
                            consoleStreamsNotInstalled = true;
                        }
                        else if (ACTIVE_METRICS_OWNER != null && ACTIVE_METRICS_OWNER != resolvedMetricsOwner && fetchLeaseOwnerAlive(ACTIVE_METRICS_OWNER)) {
                            metricsIsOwnedByAnotherSession = true;
                        }
                        else {
                            // a recorded owner that is already dead can never release
                            // its lease; the stale lease is reclaimed so the console
                            // metrics row cannot stay wedged for the process lifetime
                            if (ACTIVE_METRICS_OWNER != null && ACTIVE_METRICS_OWNER != resolvedMetricsOwner) {
                                staleMetricsOwner = ACTIVE_METRICS_OWNER;
                                ACTIVE_METRICS_OWNER = null;
                            }

                            metricsWasDeactivated = this.metricsLineActive;

                            if (TERMINAL_INPUT_STREAM.fetchFooterBlockDrawn()) {
                                TERMINAL_INPUT_STREAM.eraseFooterUnderLock();
                                metricsWasDeactivated = true;
                            }
                            else if (!TERMINAL_INPUT_STREAM.fetchCursorAtLineStart()) {
                                writeRawString("\n");
                                TERMINAL_INPUT_STREAM.markCursorAtLineStart(true);
                            }

                            this.metricsLineColoredText = null;
                            this.metricsLineActive = false;

                            if (ACTIVE_METRICS_OWNER == resolvedMetricsOwner)
                                ACTIVE_METRICS_OWNER = null;

                            if (TERMINAL_INPUT_STREAM.isInputLineActive())
                                TERMINAL_INPUT_STREAM.redrawFooterUnderLock();
                        }
                    }
                    catch (Exception e) {
                        caughtException = e;
                    }
                }
            }

            if (caughtException != null)
                return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while committing terminal metrics line.", caughtException);

            if (consoleStreamsNotInstalled)
                return ProcessingResult.error(LogStatus.WARNING, "Cannot commit terminal metrics line because the console stream controller is not installed.");

            if (metricsIsOwnedByAnotherSession)
                return ProcessingResult.error(LogStatus.WARNING, "Cannot commit terminal metrics line because the live metrics line is owned by another metrics session.");

            if (staleMetricsOwner != null)
                ProcessingResult.error(LogStatus.WARNING, "Cleared a stale terminal metrics lease owned by [" + fetchLeaseOwnerName(staleMetricsOwner) + "].");

            return ProcessingResult.success(LogStatus.INFO, "Terminal metrics line was deactivated.", metricsWasDeactivated);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing terminal metrics line commit.", e);
        }
    }

    public ProcessingResult<Boolean> releaseMetricsLease(
        Object metricsOwner
    ) {
        try {
            Object resolvedMetricsOwner = resolveMetricsOwner(metricsOwner);
            boolean leaseWasReleased = false;

            synchronized (this) {
                synchronized (FOOTER_LEASE_LOCK) {
                    if (ACTIVE_METRICS_OWNER == resolvedMetricsOwner) {
                        ACTIVE_METRICS_OWNER = null;
                        leaseWasReleased = true;

                        TERMINAL_INPUT_STREAM.eraseFooterUnderLock();

                        this.metricsLineColoredText = null;
                        this.metricsLineActive = false;

                        if (TERMINAL_INPUT_STREAM.isInputLineActive())
                            TERMINAL_INPUT_STREAM.redrawFooterUnderLock();
                    }
                }
            }

            if (leaseWasReleased)
                return ProcessingResult.success(LogStatus.INFO, "Terminal metrics lease was released.", true);

            return ProcessingResult.success(LogStatus.INFO, "Terminal metrics lease is not owned by the requested session.", false);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while releasing terminal metrics lease.", e);
        }
    }

    public ProcessingResult<Boolean> clearConsole() {
        Exception caughtException = null;

        synchronized (this) {
            try {
                if (TERMINAL_INPUT_STREAM.fetchFooterBlockDrawn())
                    TERMINAL_INPUT_STREAM.eraseFooterUnderLock();

                writeRawString("\u001B[H\u001B[2J\u001B[3J");
                TERMINAL_INPUT_STREAM.markCursorAtLineStart(true);
                TERMINAL_INPUT_STREAM.redrawFooterUnderLock();
            }
            catch (Exception e) {
                caughtException = e;
            }
        }

        if (caughtException != null)
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while clearing enhanced console.", caughtException);

        return ProcessingResult.success(LogStatus.INFO, "Enhanced console was cleared.", true);
    }

    public void writeRawString(
        String rawString
    ) {
        // writes directly into original console, must be called only under console controller lock
        ORIGINAL_OUT.print(rawString);
        ORIGINAL_OUT.flush();

        // the quiet variant returns the write outcome without constructing a
        // ProcessingResult: this runs under the console controller lock and
        // result construction would re-enter OUTPUT_LOCK (ABBA deadlock)
        TerminalSessionCaptureControllerModule.captureDirectWriteQuietly(ORIGINAL_OUT, rawString, false);

        // same quiet discipline for the session output tap: when the tap was
        // installed before this controller, ORIGINAL_OUT IS the tap stream
        // and the hook self-skips (the bytes already flowed through the
        // wrapper); when the tap wraps the console from outside, this raw
        // write bypasses System.out and the hook is the only coverage
        TerminalSessionTapModule.emitDirectWriteQuietly(ORIGINAL_OUT, rawString, false);
    }

    // TOOLS
    private boolean fetchLeaseOwnerAlive(
        Object leaseOwner
    ) {
        try {
            // only owners that implement the liveness contract can be proven stale;
            // every other owner is treated as alive and is never reclaimed
            if (leaseOwner instanceof LxTerminalLeaseOwnerInt)
                return ((LxTerminalLeaseOwnerInt) leaseOwner).isLeaseOwnerAlive();

            return true;
        }
        catch (Exception e) {
            // direct console warning without ProcessingResult/LogOutput:
            // callers hold the console controller lock and FOOTER_LEASE_LOCK,
            // which are reachable from the output path, and result construction
            // would re-enter OUTPUT_LOCK (ABBA deadlock)
            LogOutputModule.getInstance().printStreamFailure("Exception while checking terminal lease owner liveness: " + e.getClass().getSimpleName() + ": " + e.getMessage());
            return true;
        }
    }

    private String fetchLeaseOwnerName(
        Object leaseOwner
    ) {
        if (leaseOwner == null)
            return "unknown";

        return leaseOwner.getClass().getSimpleName();
    }

    private Object resolveFooterOwner(
        Object footerOwner
    ) {
        if (footerOwner == null)
            return UNSCOPED_FOOTER_OWNER;

        return footerOwner;
    }

    private Object resolveMetricsOwner(
        Object metricsOwner
    ) {
        if (metricsOwner == null)
            return UNSCOPED_METRICS_OWNER;

        return metricsOwner;
    }

    private TerminalFooterBlock toFooterBlock(
        TerminalFooterLine footerLine
    ) {
        // a single footer line is wrapped into a one-row block so the block
        // path renders byte-identical output for the legacy single-bar case
        return new TerminalFooterBlock(Collections.singletonList(footerLine));
    }

    private ProcessingResult<Boolean> commitFooterBlockInternal(
        Object resolvedFooterOwner
    ) {
        try {
            Exception caughtException = null;
            boolean footerWasDeactivated = false;
            boolean footerIsOwnedByAnotherSession = false;
            Object staleFooterOwner = null;

            synchronized (this) {
                synchronized (FOOTER_LEASE_LOCK) {
                    try {
                        if (ACTIVE_FOOTER_OWNER != null && ACTIVE_FOOTER_OWNER != resolvedFooterOwner && fetchLeaseOwnerAlive(ACTIVE_FOOTER_OWNER)) {
                            footerIsOwnedByAnotherSession = true;
                        }
                        else {
                            // a recorded owner that is already dead can never release
                            // its lease; the stale lease is reclaimed so the console
                            // footer cannot stay wedged for the process lifetime
                            if (ACTIVE_FOOTER_OWNER != null && ACTIVE_FOOTER_OWNER != resolvedFooterOwner) {
                                staleFooterOwner = ACTIVE_FOOTER_OWNER;
                                ACTIVE_FOOTER_OWNER = null;
                            }

                            footerWasDeactivated = this.footerLineActive || TERMINAL_INPUT_STREAM.fetchFooterBlock() != null;

                            if (TERMINAL_INPUT_STREAM.fetchFooterBlockDrawn()) {
                                TERMINAL_INPUT_STREAM.eraseFooterUnderLock();
                                footerWasDeactivated = true;
                            }
                            else if (!TERMINAL_INPUT_STREAM.fetchCursorAtLineStart()) {
                                writeRawString("\n");
                                TERMINAL_INPUT_STREAM.markCursorAtLineStart(true);
                            }

                            this.footerLineColoredText = null;
                            this.footerLineActive = false;
                            TERMINAL_INPUT_STREAM.setFooterBlock(null);

                            if (ACTIVE_FOOTER_OWNER == resolvedFooterOwner)
                                ACTIVE_FOOTER_OWNER = null;

                            if (TERMINAL_INPUT_STREAM.isInputLineActive())
                                TERMINAL_INPUT_STREAM.redrawFooterUnderLock();
                        }
                    }
                    catch (Exception e) {
                        caughtException = e;
                    }
                }
            }

            if (caughtException != null)
                return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while committing terminal footer block.", caughtException);

            if (footerIsOwnedByAnotherSession)
                return ProcessingResult.error(LogStatus.WARNING, "Cannot commit terminal footer block because the live footer is owned by another progress session.");

            if (staleFooterOwner != null)
                ProcessingResult.error(LogStatus.WARNING, "Cleared a stale terminal footer lease owned by [" + fetchLeaseOwnerName(staleFooterOwner) + "].");

            return ProcessingResult.success(LogStatus.INFO, "Terminal footer block was deactivated.", footerWasDeactivated);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing terminal footer block commit.", e);
        }
    }

    private ProcessingResult<String> enableRawMode() {
        ProcessingResult<String> savedConsoleModeResult = STTY_COMMAND_EXECUTOR.processing("-g");
        if (!savedConsoleModeResult.getSuccess())
            return ProcessingResult.error(LogStatus.ERROR, "Cannot proceed because the current console mode could not be saved.");

        ProcessingResult<String> rawModeEnableResult = STTY_COMMAND_EXECUTOR.processing("-icanon -echo");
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
                rawModeDisableResult = STTY_COMMAND_EXECUTOR.processing(this.savedConsoleMode);
            else
                rawModeDisableResult = STTY_COMMAND_EXECUTOR.processing("sane");

            if (!rawModeDisableResult.getSuccess())
                ProcessingResult.error(LogStatus.ERROR, "The console mode could not be restored; run command [stty sane] manually if the console looks broken.");

            this.rawModeEnabled = false;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while disabling raw console mode.", e);
        }
    }

    private ProcessingResult<Integer> readTerminalWidth() {
        return TERMINAL_WIDTH_PROBE.processing();
    }

    // on-demand terminal width re-probe (`stty size`): there is no SIGWINCH
    // hook — hosts that detect a resize (or poll on a timer) call this so
    // erase geometry, footer-line width validation and progress layout track
    // the new width. A failure keeps the previous width untouched. When the
    // width actually changes and a footer is drawn, the footer is repainted
    // under the console lock so stale row counts never survive a resize
    public ProcessingResult<Integer> refreshTerminalWidth() {
        ProcessingResult<Integer> widthResult = TERMINAL_WIDTH_PROBE.processing();
        if (!widthResult.getSuccess() || widthResult.getData() == null)
            return widthResult;

        int refreshedWidth = widthResult.getData();

        synchronized (this) {
            boolean widthChanged = this.terminalWidth != refreshedWidth;
            this.terminalWidth = refreshedWidth;

            if (widthChanged && TERMINAL_INPUT_STREAM.fetchFooterBlockDrawn())
                TERMINAL_INPUT_STREAM.repaintFooterUnderLock();
        }

        return ProcessingResult.success(LogStatus.INFO, "The terminal width was refreshed.", refreshedWidth);
    }

    // EMBEDDED-SURFACE WIDTH — an in-process UI terminal (ui-sdk's
    // UiCoreTerminal) renders core output on its own cell grid while
    // the stty probe keeps measuring the LAUNCHING terminal, so
    // width-sensitive output (tables, progress bars, footer
    // validation) would size to a surface the operator never sees.
    // The embedder reports its visible column count here — latest
    // report wins and values < 1 are ignored honestly. NOTE: with
    // TERMINAL_WIDTH_WATCH_ENABLED the watcher keeps polling real
    // stdout and may override this; embedders leave the watcher off
    // (the default). There is no "unreport" — an embedder that goes
    // away simply stops reporting and the last width stays latched,
    // same as a real terminal that never resizes again.
    public void noteExternalTerminalWidth(
        int width
    ) {
        if (width > 0)
            this.terminalWidth = width;
    }

    private void removeConsoleRestoreHook() {
        try {
            Thread consoleRestoreHook = this.consoleRestoreHook;
            if (consoleRestoreHook == null)
                return;

            Runtime.getRuntime().removeShutdownHook(consoleRestoreHook);
            this.consoleRestoreHook = null;
        }
        catch (IllegalStateException e) {
            // the JVM is already shutting down; a running hook cannot be unregistered
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while removing console restore shutdown hook.", e);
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
