package io.github.dp3510.core.terminal.tools;
// java
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class TerminalInputStream extends InputStream {

    // VARIABLES
    private static final int HISTORY_MAX_SIZE = 100;

    private final ConsoleController CONSOLE_CONTROLLER;
    private final InterruptibleInputStream INPUT_STREAM;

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
    private boolean captionLineDrawn;
    private boolean cursorAtLineStart;
    private boolean skipNextLineFeed;
    private int pushedBackByte;

    // CONSTRUCTORS
    public TerminalInputStream(
        ConsoleController consoleController,
        InputStream inputStream
    ) {
        this.CONSOLE_CONTROLLER = consoleController;
        this.INPUT_STREAM = new InterruptibleInputStream(inputStream);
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
        this.captionLineDrawn = false;
        this.cursorAtLineStart = true;
        this.skipNextLineFeed = false;
        this.pushedBackByte = -1;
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
            return this.inputLineDrawn || this.progressRowsDrawn > 0 || this.metricsLineDrawn || this.captionLineDrawn;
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
                    submitLine();
                    lineSubmitted = true;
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

    private boolean processEscapeSequence() throws IOException {
        if (INPUT_STREAM.available() < 1)
            return false;

        int secondByte = INPUT_STREAM.read();
        if (secondByte != '[')
            return false;

        if (INPUT_STREAM.available() < 1)
            return false;

        int thirdByte = INPUT_STREAM.read();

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
        if (thirdByte == '1' || thirdByte == '7') { skipSequenceTail(); moveCursorHome(); return false; }
        // end
        if (thirdByte == 'F') { moveCursorEnd(); return false; }
        if (thirdByte == '4' || thirdByte == '8') { skipSequenceTail(); moveCursorEnd(); return false; }
        // delete
        if (thirdByte == '3') { skipSequenceTail(); deleteAtCursor(); return false; }

        skipSequenceTail();
        return false;
    }

    private void skipSequenceTail() throws IOException {
        while (INPUT_STREAM.available() > 0) {
            int tailByte = INPUT_STREAM.read();
            if (tailByte == '~')
                return;
        }
    }

    private String readMultiByteChar(
        int leadByte
    ) throws IOException {
        ByteArrayOutputStream charBytesCollector = new ByteArrayOutputStream();
        charBytesCollector.write(leadByte);

        while (INPUT_STREAM.available() > 0) {
            int nextByte = INPUT_STREAM.read();

            if ((nextByte & 0xC0) != 0x80) {
                this.pushedBackByte = nextByte;
                break;
            }

            charBytesCollector.write(nextByte);
        }

        return new String(charBytesCollector.toByteArray(), StandardCharsets.UTF_8);
    }

    private void insertChars(
        String chars
    ) {
        if (chars == null || chars.isEmpty())
            return;

        BUFFER.insert(this.cursorPosition, chars);
        this.cursorPosition = this.cursorPosition + chars.length();

        if (this.inputLineDrawn && this.cursorPosition == BUFFER.length())
            CONSOLE_CONTROLLER.writeRawString(chars);
        else
            drawInputLine();
    }

    private void backspace() {
        if (this.cursorPosition < 1)
            return;

        BUFFER.deleteCharAt(this.cursorPosition - 1);
        this.cursorPosition = this.cursorPosition - 1;

        drawInputLine();
    }

    private void deleteAtCursor() {
        if (this.cursorPosition >= BUFFER.length())
            return;

        BUFFER.deleteCharAt(this.cursorPosition);

        drawInputLine();
    }

    private void clearLine() {
        BUFFER.setLength(0);
        this.cursorPosition = 0;

        drawInputLine();
    }

    private void clearLineBeforeCursor() {
        BUFFER.delete(0, this.cursorPosition);
        this.cursorPosition = 0;

        drawInputLine();
    }

    private void moveCursorLeft() {
        if (this.cursorPosition < 1)
            return;

        this.cursorPosition = this.cursorPosition - 1;
        positionCursor();
    }

    private void moveCursorRight() {
        if (this.cursorPosition >= BUFFER.length())
            return;

        this.cursorPosition = this.cursorPosition + 1;
        positionCursor();
    }

    private void moveCursorHome() {
        this.cursorPosition = 0;
        positionCursor();
    }

    private void moveCursorEnd() {
        this.cursorPosition = BUFFER.length();
        positionCursor();
    }

    private void loadHistoryEntry(
        int direction
    ) {
        if (HISTORY.isEmpty())
            return;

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

        drawInputLine();
    }

    private void submitLine() {
        String line = BUFFER.toString();
        boolean wasPromptDrawn = this.promptDrawn;

        // erase, submitted line echo and footer repaint are emitted as one write
        StringBuilder submittedLineOutput = new StringBuilder();
        if (this.inputLineDrawn || hasDrawnFooterRowUnsafe()) {
            appendEraseSequenceUnsafe(submittedLineOutput);
            markFooterRowsErasedUnsafe();
        }

        if (wasPromptDrawn)
            submittedLineOutput.append(CONSOLE_CONTROLLER.fetchInputPrompt());
        submittedLineOutput.append(line).append("\n");

        // history
        if (line.trim().startsWith("$") && (HISTORY.isEmpty() || !HISTORY.get(HISTORY.size() - 1).equals(line))) {
            HISTORY.add(line);

            if (HISTORY.size() > HISTORY_MAX_SIZE)
                HISTORY.remove(0);
        }
        this.historyPosition = -1;

        // pending line
        this.pendingLine = (line + "\n").getBytes(StandardCharsets.UTF_8);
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
        return this.progressRowsDrawn > 0 || this.metricsLineDrawn || this.captionLineDrawn;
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
        // metrics, caption and progress rows sit above the input row
        int drawnFooterRowCount = 0;
        if (this.metricsLineDrawn)
            drawnFooterRowCount++;
        if (this.captionLineDrawn)
            drawnFooterRowCount++;
        drawnFooterRowCount = drawnFooterRowCount + this.progressRowsDrawn;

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
        this.captionLineDrawn = false;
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

        // the caption row renders directly above the progress bar row
        if (CONSOLE_CONTROLLER.fetchCaptionLineActive() && CONSOLE_CONTROLLER.fetchCaptionLineColoredText() != null) {
            if (this.metricsLineDrawn)
                redrawSequence.append("\n");

            redrawSequence.append(CONSOLE_CONTROLLER.fetchCaptionLineColoredText());
            this.captionLineDrawn = true;
            this.cursorAtLineStart = false;
        }

        appendProgressRowsUnsafe(redrawSequence);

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
            boolean lineBreakNeeded = this.metricsLineDrawn || this.captionLineDrawn;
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
            if (this.metricsLineDrawn || this.captionLineDrawn)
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
            redrawSequence.append(CONSOLE_CONTROLLER.fetchInputPrompt());

        redrawSequence.append(BUFFER);

        this.lineActive = true;
        this.inputLineDrawn = true;
        this.cursorAtLineStart = false;

        // cursor is already at the end of drawn buffer, only editing position needs a move
        if (this.cursorPosition < BUFFER.length())
            redrawSequence.append(buildCursorMoveSequenceUnsafe());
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

    private int fetchPromptLength() {
        if (this.promptDrawn)
            return CONSOLE_CONTROLLER.fetchInputPrompt().length();
        return 0;
    }
}
