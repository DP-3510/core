package io.github.dp3510.core.terminal.tools;
// java
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class TerminalInputStream extends InputStream {

    // VARIABLES
    private static final int HISTORY_MAX_SIZE = 100;

    private final ConsoleController CONSOLE_CONTROLLER;
    private final InputStream INPUT_STREAM;

    private final ArrayList<String> HISTORY;

    private byte[] pendingLine;
    private int pendingLinePosition;

    private final StringBuilder BUFFER;
    private int cursorPosition;
    private int historyPosition;

    private boolean promptDrawn;
    private boolean lineActive;
    private boolean inputLineDrawn;
    private boolean cursorAtLineStart;
    private boolean skipNextLineFeed;
    private int pushedBackByte;

    // CONSTRUCTORS
    public TerminalInputStream(
        ConsoleController consoleController,
        InputStream inputStream
    ) {
        this.CONSOLE_CONTROLLER = consoleController;
        this.INPUT_STREAM = inputStream;
        this.HISTORY = new ArrayList<>();

        this.pendingLine = new byte[0];
        this.pendingLinePosition = 0;

        this.BUFFER = new StringBuilder();
        this.cursorPosition = 0;
        this.historyPosition = -1;

        this.promptDrawn = false;
        this.lineActive = false;
        this.inputLineDrawn = false;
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

    // OTHER
    public boolean isInputLineActive() {
        synchronized (CONSOLE_CONTROLLER) {
            return this.lineActive;
        }
    }

    public void eraseInputLine() {
        synchronized (CONSOLE_CONTROLLER) {
            try {
                if (!this.inputLineDrawn)
                    return;

                writeEraseSequence();

                this.inputLineDrawn = false;
                this.cursorAtLineStart = true;
            }
            catch (Exception e) {
                ProcessingResult.error(LogStatus.EXCEPTION, "Exception while erasing terminal input line.", e);
            }
        }
    }

    public void redrawInputLine() {
        synchronized (CONSOLE_CONTROLLER) {
            try {
                if (!this.lineActive)
                    return;

                drawPromptAndBuffer();
            }
            catch (Exception e) {
                ProcessingResult.error(LogStatus.EXCEPTION, "Exception while redrawing terminal input line.", e);
            }
        }
    }

    public void markCursorAtLineStart(
        boolean cursorAtLineStart
    ) {
        synchronized (CONSOLE_CONTROLLER) {
            this.cursorAtLineStart = cursorAtLineStart;
        }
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
        synchronized (CONSOLE_CONTROLLER) {
            try {
                if (this.inputLineDrawn)
                    return;

                if (!this.cursorAtLineStart) {
                    CONSOLE_CONTROLLER.writeRawString("\n");
                    this.cursorAtLineStart = true;
                }

                if (CONSOLE_CONTROLLER.fetchWaitingForCommand()) {
                    CONSOLE_CONTROLLER.writeRawString(CONSOLE_CONTROLLER.fetchInputPrompt());
                    this.promptDrawn = true;
                    this.lineActive = true;
                    this.inputLineDrawn = true;
                    this.cursorAtLineStart = false;
                }
            }
            catch (Exception e) {
                ProcessingResult.error(LogStatus.EXCEPTION, "Exception while starting terminal input line session.", e);
            }
        }
    }

    private boolean processKey(
        int inputByte
    ) {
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
                    return true;
                }

                // escape sequences
                if (inputByte == 27)
                    return processEscapeSequence();

                // control keys
                if (inputByte == 1) { moveCursorHome(); return false; }
                if (inputByte == 3) { clearLine(); return false; }
                if (inputByte == 5) { moveCursorEnd(); return false; }
                if (inputByte == 21) { clearLineBeforeCursor(); return false; }
                if (inputByte == 8 || inputByte == 127) { backspace(); return false; }

                // printable
                if (inputByte >= 32 && inputByte < 127) {
                    insertChars(String.valueOf((char) inputByte));
                    return false;
                }

                // utf-8 multi byte characters
                if (inputByte >= 128) {
                    insertChars(readMultiByteChar(inputByte));
                    return false;
                }

                return false;
            }
            catch (Exception e) {
                ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing terminal input key [" + inputByte + "].", e);
                return false;
            }
        }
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

        // echo new line
        CONSOLE_CONTROLLER.writeRawString("\n");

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
    }

    private void drawInputLine() {
        if (this.inputLineDrawn)
            writeEraseSequence();
        else if (!this.cursorAtLineStart)
            CONSOLE_CONTROLLER.writeRawString("\n");

        drawPromptAndBuffer();
    }

    private void drawPromptAndBuffer() {
        if (this.promptDrawn)
            CONSOLE_CONTROLLER.writeRawString(CONSOLE_CONTROLLER.fetchInputPrompt());

        CONSOLE_CONTROLLER.writeRawString(BUFFER.toString());

        this.lineActive = true;
        this.inputLineDrawn = true;
        this.cursorAtLineStart = false;

        // cursor is already at the end of drawn buffer, only editing position needs a move
        if (this.cursorPosition < BUFFER.length())
            positionCursor();
    }

    private void writeEraseSequence() {
        int terminalWidth = CONSOLE_CONTROLLER.fetchTerminalWidth();
        int cursorColumn = fetchCursorColumn();

        int cursorRow = cursorColumn / terminalWidth;

        StringBuilder eraseSequence = new StringBuilder("\r");
        if (cursorRow > 0)
            eraseSequence.append(String.format("\u001B[%dA", cursorRow));
        eraseSequence.append("\u001B[J");

        CONSOLE_CONTROLLER.writeRawString(eraseSequence.toString());
    }

    private void positionCursor() {
        int terminalWidth = CONSOLE_CONTROLLER.fetchTerminalWidth();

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

        CONSOLE_CONTROLLER.writeRawString(moveSequence.toString());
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
