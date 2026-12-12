package io.github.dp3510.core.terminal.tools;
// java
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.nio.charset.StandardCharsets;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.TestSupport;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.progress.TerminalProgressLineBuilder;
import io.github.dp3510.core.tools.progress.TerminalProgressMode;
import io.github.dp3510.core.tools.progress.TerminalProgressState;
import io.github.dp3510.core.tools.progress.TerminalProgressStatus;

public class ConsoleFooterCompositionTest {

    private static final String GREEN = "\u001B[32m";

    private Object scopedFooterOwner;
    private Object scopedFooterOwnerAlternate;

    @AfterEach
    public void releaseLeakedFooterLease() {
        // the footer lease is static, so every test must leave it free for the next one
        ConsoleController cleanupController = new ConsoleController(
            new PrintStream(new ByteArrayOutputStream()),
            new PrintStream(new ByteArrayOutputStream()),
            new ByteArrayInputStream(new byte[0]),
            80
        );

        // a legacy unscoped commit releases a leaked unscoped lease
        cleanupController.commitFooterLine(buildFooterLine(0));

        if (this.scopedFooterOwner != null) {
            cleanupController.releaseFooterLease(this.scopedFooterOwner);
            this.scopedFooterOwner = null;
        }

        if (this.scopedFooterOwnerAlternate != null) {
            cleanupController.releaseFooterLease(this.scopedFooterOwnerAlternate);
            this.scopedFooterOwnerAlternate = null;
        }
    }

    // SUPPORT
    private TerminalFooterLine buildFooterLine(
        int percent
    ) {
        TerminalProgressState state = new TerminalProgressState("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, percent, 0, 0, 0, TerminalProgressStatus.RUNNING, false, 1);

        ProcessingResult<TerminalFooterLine> lineResult = new TerminalProgressLineBuilder().processing(state, 80);
        assertTrue(lineResult.getSuccess());
        return lineResult.getData();
    }

    private void writeChunkString(
        ConsoleController consoleController,
        String chunk,
        PrintStream targetStream
    ) {
        byte[] chunkBytes = chunk.getBytes(StandardCharsets.UTF_8);
        consoleController.writeChunk(chunkBytes, 0, chunkBytes.length, targetStream);
    }

    private boolean awaitOutput(
        ByteArrayOutputStream capturedBytes,
        String expectedContent,
        long timeoutMillis
    ) {
        long deadline = System.currentTimeMillis() + timeoutMillis;

        while (System.currentTimeMillis() < deadline) {
            synchronized (capturedBytes) {
                if (new String(capturedBytes.toByteArray(), StandardCharsets.UTF_8).contains(expectedContent))
                    return true;
            }

            try {
                Thread.sleep(10);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }

        return false;
    }

    // TESTS
    @Test
    public void testFooterLineIsDrawnAtLineStart() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture);

        ConsoleController consoleController = new ConsoleController(originalOut, new PrintStream(new ByteArrayOutputStream()), new ByteArrayInputStream(new byte[0]), 80);

        TerminalFooterLine footerLine = buildFooterLine(38);
        ProcessingResult<Boolean> renderResult = consoleController.renderFooterLine(footerLine);

        assertTrue(renderResult.getSuccess());
        assertTrue(renderResult.getData());
        assertTrue(consoleController.fetchFooterLineActive());

        String output = new String(outputCapture.toByteArray(), StandardCharsets.UTF_8);
        assertEquals(footerLine.getColoredText(), output);
    }

    @Test
    public void testExactFitFooterLineIsAcceptedAndDrawnFullWidth() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture);

        ConsoleController consoleController = new ConsoleController(originalOut, new PrintStream(new ByteArrayOutputStream()), new ByteArrayInputStream(new byte[0]), 80);

        // the line is built for exactly the console width: allocated == terminal width
        TerminalFooterLine footerLine = buildFooterLine(38);
        assertEquals(80, footerLine.getAllocatedVisibleWidth());

        ProcessingResult<Boolean> renderResult = consoleController.renderFooterLine(footerLine);

        assertTrue(renderResult.getSuccess());
        assertTrue(renderResult.getData());
        assertTrue(consoleController.fetchFooterLineActive());

        String output = new String(outputCapture.toByteArray(), StandardCharsets.UTF_8);
        assertEquals(footerLine.getColoredText(), output);
        assertEquals(80, TestSupport.stripAnsiSequences(output).length());
    }

    @Test
    public void testNewlineOutputErasesFooterWritesLogAndRedrawsFooter() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture);

        ConsoleController consoleController = new ConsoleController(originalOut, new PrintStream(new ByteArrayOutputStream()), new ByteArrayInputStream(new byte[0]), 80);

        TerminalFooterLine footerLine = buildFooterLine(38);
        consoleController.renderFooterLine(footerLine);

        writeChunkString(consoleController, "log line\n", originalOut);

        String output = new String(outputCapture.toByteArray(), StandardCharsets.UTF_8);
        String expectedOutput = footerLine.getColoredText() + "\r" + "\u001B[" + "J" + "log line\n" + footerLine.getColoredText();

        assertEquals(expectedOutput, output);
    }

    @Test
    public void testPartialOutputDoesNotRedrawFooterUntilNewline() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture);

        ConsoleController consoleController = new ConsoleController(originalOut, new PrintStream(new ByteArrayOutputStream()), new ByteArrayInputStream(new byte[0]), 80);

        TerminalFooterLine footerLine = buildFooterLine(38);
        consoleController.renderFooterLine(footerLine);

        writeChunkString(consoleController, "partial", originalOut);

        String outputAfterPartial = new String(outputCapture.toByteArray(), StandardCharsets.UTF_8);
        String expectedAfterPartial = footerLine.getColoredText() + "\r" + "\u001B[" + "J" + "partial";
        assertEquals(expectedAfterPartial, outputAfterPartial);

        TerminalFooterLine updatedFooterLine = buildFooterLine(76);
        ProcessingResult<Boolean> storedRenderResult = consoleController.renderFooterLine(updatedFooterLine);

        assertTrue(storedRenderResult.getSuccess());
        assertFalse(storedRenderResult.getData());
        assertEquals(expectedAfterPartial, new String(outputCapture.toByteArray(), StandardCharsets.UTF_8));

        writeChunkString(consoleController, "rest\n", originalOut);

        String outputAfterNewline = new String(outputCapture.toByteArray(), StandardCharsets.UTF_8);
        assertEquals(expectedAfterPartial + "rest\n" + updatedFooterLine.getColoredText(), outputAfterNewline);
    }

    @Test
    public void testFooterLineUpdateRedrawsDrawnFooterInPlace() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture);

        ConsoleController consoleController = new ConsoleController(originalOut, new PrintStream(new ByteArrayOutputStream()), new ByteArrayInputStream(new byte[0]), 80);

        TerminalFooterLine firstFooterLine = buildFooterLine(38);
        consoleController.renderFooterLine(firstFooterLine);

        TerminalFooterLine secondFooterLine = buildFooterLine(76);
        ProcessingResult<Boolean> renderResult = consoleController.renderFooterLine(secondFooterLine);

        assertTrue(renderResult.getSuccess());
        assertTrue(renderResult.getData());

        String output = new String(outputCapture.toByteArray(), StandardCharsets.UTF_8);
        String expectedOutput = firstFooterLine.getColoredText() + "\r" + "\u001B[" + "J" + secondFooterLine.getColoredText();

        assertEquals(expectedOutput, output);
    }

    @Test
    public void testCommitFooterLineRemovesFooterWithoutDuplicateFinalBar() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture);

        ConsoleController consoleController = new ConsoleController(originalOut, new PrintStream(new ByteArrayOutputStream()), new ByteArrayInputStream(new byte[0]), 80);

        TerminalFooterLine footerLine = buildFooterLine(38);
        consoleController.renderFooterLine(footerLine);

        ProcessingResult<Boolean> commitResult = consoleController.commitFooterLine(footerLine);

        assertTrue(commitResult.getSuccess());
        assertFalse(consoleController.fetchFooterLineActive());
        assertNull(consoleController.fetchFooterLineColoredText());

        writeChunkString(consoleController, GREEN + "final line\n", originalOut);

        String output = new String(outputCapture.toByteArray(), StandardCharsets.UTF_8);
        assertEquals(1, TestSupport.countOccurrences(output, footerLine.getColoredText()));
        assertTrue(output.endsWith(GREEN + "final line\n"));
    }

    @Test
    public void testCommitFooterLineTerminatesPartialOutputFirst() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture);

        ConsoleController consoleController = new ConsoleController(originalOut, new PrintStream(new ByteArrayOutputStream()), new ByteArrayInputStream(new byte[0]), 80);

        TerminalFooterLine footerLine = buildFooterLine(38);
        consoleController.renderFooterLine(footerLine);

        writeChunkString(consoleController, "partial", originalOut);

        ProcessingResult<Boolean> commitResult = consoleController.commitFooterLine(footerLine);
        assertTrue(commitResult.getSuccess());

        String output = new String(outputCapture.toByteArray(), StandardCharsets.UTF_8);
        assertTrue(output.endsWith("partial\n"));
        assertEquals(1, TestSupport.countOccurrences(output, footerLine.getColoredText()));
    }

    @Test
    public void testClearConsoleWritesClearSequenceAndRedrawsFooter() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture);

        ConsoleController consoleController = new ConsoleController(originalOut, new PrintStream(new ByteArrayOutputStream()), new ByteArrayInputStream(new byte[0]), 80);

        TerminalFooterLine footerLine = buildFooterLine(38);
        consoleController.renderFooterLine(footerLine);

        ProcessingResult<Boolean> clearResult = consoleController.clearConsole();

        assertTrue(clearResult.getSuccess());

        String output = new String(outputCapture.toByteArray(), StandardCharsets.UTF_8);
        assertTrue(output.contains("\u001B[" + "H" + "\u001B[" + "2J"));
        assertTrue(output.endsWith(footerLine.getColoredText()));
    }

    @Test
    public void testOversizedFooterLineIsRejectedWithoutWriting() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture);

        ConsoleController consoleController = new ConsoleController(originalOut, new PrintStream(new ByteArrayOutputStream()), new ByteArrayInputStream(new byte[0]), 20);

        TerminalFooterLine oversizedFooterLine = buildFooterLine(38);

        ProcessingResult<Boolean> renderResult = consoleController.renderFooterLine(oversizedFooterLine);

        assertFalse(renderResult.getSuccess());
        assertEquals(0, outputCapture.toByteArray().length);
        assertFalse(consoleController.fetchFooterLineActive());
    }

    @Test
    public void testInputSubmissionReemitsStaticLineAndRedrawsProgressRow() throws Exception {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture, true, "UTF-8");

        PipedInputStream pipedInput = new PipedInputStream();
        PipedOutputStream pipedOutput = new PipedOutputStream(pipedInput);

        ConsoleController consoleController = new ConsoleController(originalOut, new PrintStream(new ByteArrayOutputStream()), pipedInput, 80);

        TerminalFooterLine footerLine = buildFooterLine(38);
        consoleController.renderFooterLine(footerLine);

        final TerminalInputStream terminalInputStream = consoleController.fetchTerminalInputStream();
        final int[] firstReadByte = new int[1];
        firstReadByte[0] = -2;

        Thread readerThread = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    firstReadByte[0] = terminalInputStream.read();
                }
                catch (Exception e) {
                    firstReadByte[0] = -3;
                }
            }
        });

        readerThread.start();

        assertTrue(awaitOutput(outputCapture, "> ", 2000));

        pipedOutput.write("ab\n".getBytes(StandardCharsets.UTF_8));
        pipedOutput.flush();

        assertTrue(awaitOutput(outputCapture, "> ab\n", 2000));
        readerThread.join(2000);

        String output;
        synchronized (outputCapture) {
            output = new String(outputCapture.toByteArray(), StandardCharsets.UTF_8);
        }

        // the composite footer draws the progress row first and the editable input row beneath it
        assertTrue(output.contains(footerLine.getColoredText() + "\n> "));

        // submission re-emits one static submitted line after the erase sequence
        int submittedLinePosition = output.indexOf("> ab\n");
        assertTrue(submittedLinePosition >= 0);
        assertTrue(output.lastIndexOf(footerLine.getColoredText()) > submittedLinePosition);

        // exactly three live progress row draws: initial, composite with input, progress-only after submission
        assertEquals(3, TestSupport.countOccurrences(output, footerLine.getColoredText()));

        assertEquals('a', firstReadByte[0]);

        pipedOutput.close();
        pipedInput.close();
    }

    @Test
    public void testEraseGeometryMovesOneRowUpWhenFooterAndInputAreDrawn() throws Exception {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture, true, "UTF-8");

        PipedInputStream pipedInput = new PipedInputStream();
        PipedOutputStream pipedOutput = new PipedOutputStream(pipedInput);

        ConsoleController consoleController = new ConsoleController(originalOut, new PrintStream(new ByteArrayOutputStream()), pipedInput, 80);

        TerminalFooterLine footerLine = buildFooterLine(38);
        consoleController.renderFooterLine(footerLine);

        final TerminalInputStream terminalInputStream = consoleController.fetchTerminalInputStream();

        Thread readerThread = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    terminalInputStream.read();
                }
                catch (Exception e) {

                }
            }
        });

        readerThread.start();

        assertTrue(awaitOutput(outputCapture, footerLine.getColoredText() + "\n> ", 2000));

        pipedOutput.write("\n".getBytes(StandardCharsets.UTF_8));
        pipedOutput.flush();

        assertTrue(awaitOutput(outputCapture, "> \n", 2000));
        readerThread.join(2000);

        String output;
        synchronized (outputCapture) {
            output = new String(outputCapture.toByteArray(), StandardCharsets.UTF_8);
        }

        // with both rows drawn the erase moves one row up from the input row and erases downward
        assertTrue(output.contains("\r" + "\u001B[" + "1A" + "\u001B[" + "J"));

        pipedOutput.close();
        pipedInput.close();
    }

    @Test
    public void testFooterLeaseRejectsForeignOwnerUntilOwnerCommits() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture);

        ConsoleController consoleController = new ConsoleController(originalOut, new PrintStream(new ByteArrayOutputStream()), new ByteArrayInputStream(new byte[0]), 80);

        Object firstOwner = new Object();
        Object secondOwner = new Object();
        this.scopedFooterOwner = firstOwner;
        this.scopedFooterOwnerAlternate = secondOwner;

        TerminalFooterLine firstFooterLine = buildFooterLine(38);
        assertTrue(consoleController.renderFooterLine(firstFooterLine, firstOwner).getSuccess());
        assertTrue(consoleController.fetchFooterLineActive());

        TerminalFooterLine secondFooterLine = buildFooterLine(76);
        ProcessingResult<Boolean> foreignRenderResult = consoleController.renderFooterLine(secondFooterLine, secondOwner);
        assertFalse(foreignRenderResult.getSuccess());
        assertEquals(firstFooterLine.getColoredText(), consoleController.fetchFooterLineColoredText());

        // a foreign final commit must never clear the owning session's footer
        ProcessingResult<Boolean> foreignCommitResult = consoleController.commitFooterLine(secondFooterLine, secondOwner);
        assertFalse(foreignCommitResult.getSuccess());
        assertTrue(consoleController.fetchFooterLineActive());
        assertEquals(firstFooterLine.getColoredText(), consoleController.fetchFooterLineColoredText());

        assertTrue(consoleController.commitFooterLine(firstFooterLine, firstOwner).getSuccess());
        assertFalse(consoleController.fetchFooterLineActive());
        assertNull(consoleController.fetchFooterLineColoredText());

        // the lease is released by the final commit, so the next session can take it
        assertTrue(consoleController.renderFooterLine(secondFooterLine, secondOwner).getSuccess());
        assertTrue(consoleController.commitFooterLine(secondFooterLine, secondOwner).getSuccess());
        this.scopedFooterOwner = null;
        this.scopedFooterOwnerAlternate = null;
    }

    @Test
    public void testFooterLeaseIsSharedAcrossConsoleControllerInstances() {
        ConsoleController firstConsoleController = new ConsoleController(
            new PrintStream(new ByteArrayOutputStream()),
            new PrintStream(new ByteArrayOutputStream()),
            new ByteArrayInputStream(new byte[0]),
            80
        );
        ConsoleController secondConsoleController = new ConsoleController(
            new PrintStream(new ByteArrayOutputStream()),
            new PrintStream(new ByteArrayOutputStream()),
            new ByteArrayInputStream(new byte[0]),
            80
        );

        Object firstOwner = new Object();
        Object secondOwner = new Object();
        this.scopedFooterOwner = firstOwner;
        this.scopedFooterOwnerAlternate = secondOwner;

        TerminalFooterLine firstFooterLine = buildFooterLine(38);
        TerminalFooterLine secondFooterLine = buildFooterLine(76);

        assertTrue(firstConsoleController.renderFooterLine(firstFooterLine, firstOwner).getSuccess());

        // a different controller instance must see the same global lease
        assertFalse(secondConsoleController.renderFooterLine(secondFooterLine, secondOwner).getSuccess());
        assertFalse(secondConsoleController.commitFooterLine(secondFooterLine, secondOwner).getSuccess());

        assertTrue(firstConsoleController.commitFooterLine(firstFooterLine, firstOwner).getSuccess());

        assertTrue(secondConsoleController.renderFooterLine(secondFooterLine, secondOwner).getSuccess());
        assertTrue(secondConsoleController.commitFooterLine(secondFooterLine, secondOwner).getSuccess());
        this.scopedFooterOwner = null;
        this.scopedFooterOwnerAlternate = null;
    }

    @Test
    public void testReleaseFooterLeaseOnlyReleasesForTheOwningSession() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture);

        ConsoleController consoleController = new ConsoleController(originalOut, new PrintStream(new ByteArrayOutputStream()), new ByteArrayInputStream(new byte[0]), 80);

        Object footerOwner = new Object();
        Object foreignOwner = new Object();
        this.scopedFooterOwner = footerOwner;

        TerminalFooterLine footerLine = buildFooterLine(38);
        assertTrue(consoleController.renderFooterLine(footerLine, footerOwner).getSuccess());

        ProcessingResult<Boolean> foreignReleaseResult = consoleController.releaseFooterLease(foreignOwner);
        assertTrue(foreignReleaseResult.getSuccess());
        assertFalse(foreignReleaseResult.getData());
        assertTrue(consoleController.fetchFooterLineActive());

        ProcessingResult<Boolean> ownerReleaseResult = consoleController.releaseFooterLease(footerOwner);
        assertTrue(ownerReleaseResult.getSuccess());
        assertTrue(ownerReleaseResult.getData());
        assertFalse(consoleController.fetchFooterLineActive());
        assertNull(consoleController.fetchFooterLineColoredText());
        this.scopedFooterOwner = null;
    }

    @Test
    public void testProgressFooterStaysOneRowAboveInputPrompt() throws Exception {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture, true, "UTF-8");

        PipedInputStream pipedInput = new PipedInputStream();
        PipedOutputStream pipedOutput = new PipedOutputStream(pipedInput);

        ConsoleController consoleController = new ConsoleController(originalOut, new PrintStream(new ByteArrayOutputStream()), pipedInput, 80);

        TerminalFooterLine footerLine = buildFooterLine(38);
        consoleController.renderFooterLine(footerLine);

        final TerminalInputStream terminalInputStream = consoleController.fetchTerminalInputStream();

        Thread readerThread = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    terminalInputStream.read();
                }
                catch (Exception e) {

                }
            }
        });

        readerThread.start();

        assertTrue(awaitOutput(outputCapture, footerLine.getColoredText() + "\n> ", 2000));

        String output;
        synchronized (outputCapture) {
            output = new String(outputCapture.toByteArray(), StandardCharsets.UTF_8);
        }

        // the progress footer is drawn on the row directly above the lowest "> " input row
        int footerPosition = output.lastIndexOf(footerLine.getColoredText());
        int promptPosition = output.indexOf("> ", footerPosition);
        assertTrue(footerPosition >= 0);
        assertTrue(promptPosition > footerPosition);
        assertEquals(footerLine.getColoredText() + "\n> ", output.substring(footerPosition, promptPosition + 2));

        pipedOutput.write("\n".getBytes(StandardCharsets.UTF_8));
        pipedOutput.flush();

        assertTrue(awaitOutput(outputCapture, "> \n", 2000));
        readerThread.join(2000);

        pipedOutput.close();
        pipedInput.close();
    }
}
