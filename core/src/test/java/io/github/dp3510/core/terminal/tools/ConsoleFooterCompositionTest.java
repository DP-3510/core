package io.github.dp3510.core.terminal.tools;
// java
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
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
import io.github.dp3510.core.tools.debugging.LogOutput;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.performance.PerformanceLineBuilder;
import io.github.dp3510.core.tools.performance.PerformanceMetrics;
import io.github.dp3510.core.tools.performance.PerformanceMonitor;
import io.github.dp3510.core.tools.progress.InteractiveTerminalProgressRenderer;
import io.github.dp3510.core.tools.progress.TerminalProgressLineBuilder;
import io.github.dp3510.core.tools.progress.TerminalProgressMode;
import io.github.dp3510.core.tools.progress.TerminalProgressState;
import io.github.dp3510.core.tools.progress.TerminalProgressStatus;

public class ConsoleFooterCompositionTest {

    private static final String GREEN = "\u001B[32m";

    private Object scopedFooterOwner;
    private Object scopedFooterOwnerAlternate;
    private Object scopedMetricsOwner;
    private Object scopedMetricsOwnerAlternate;
    private Object scopedCaptionOwner;
    private Object scopedCaptionOwnerAlternate;

    // counts explicit flush calls: every writeRawString ends in one flush, so
    // the counter observes how many writes a repaint was batched into
    private static class FlushCountingPrintStream extends PrintStream {

        private int flushCount;

        FlushCountingPrintStream(
            ByteArrayOutputStream outputCapture
        ) {
            super(outputCapture);
            this.flushCount = 0;
        }

        @Override
        public void flush() {
            this.flushCount++;
            super.flush();
        }

        int fetchFlushCount() { return this.flushCount; }
    }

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

        // the metrics lease is static too; release the unscoped owner and any
        // scoped owners a test may have leaked
        cleanupController.releaseMetricsLease(null);

        if (this.scopedMetricsOwner != null) {
            cleanupController.releaseMetricsLease(this.scopedMetricsOwner);
            this.scopedMetricsOwner = null;
        }

        if (this.scopedMetricsOwnerAlternate != null) {
            cleanupController.releaseMetricsLease(this.scopedMetricsOwnerAlternate);
            this.scopedMetricsOwnerAlternate = null;
        }

        // the caption lease is static too; release the unscoped owner and any
        // scoped owners a test may have leaked
        cleanupController.releaseCaptionLease(null);

        if (this.scopedCaptionOwner != null) {
            cleanupController.releaseCaptionLease(this.scopedCaptionOwner);
            this.scopedCaptionOwner = null;
        }

        if (this.scopedCaptionOwnerAlternate != null) {
            cleanupController.releaseCaptionLease(this.scopedCaptionOwnerAlternate);
            this.scopedCaptionOwnerAlternate = null;
        }
    }

    // SUPPORT
    private TerminalFooterLine buildFooterLine(
        int percent
    ) {
        TerminalProgressState state = new TerminalProgressState("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, percent, 0, 0, 0, TerminalProgressStatus.RUNNING, false, 1, System.nanoTime(), null, -1, 0, System.nanoTime());

        ProcessingResult<TerminalFooterLine> lineResult = new TerminalProgressLineBuilder().processing(state, 80);
        assertTrue(lineResult.getSuccess());
        return lineResult.getData();
    }

    private TerminalFooterLine buildCaptionLine(
        String captionText
    ) {
        return new TerminalFooterLine(captionText, captionText, captionText.length(), 80);
    }

    private TerminalFooterLine buildMetricsLine(
    ) {
        ProcessingResult<TerminalFooterLine> lineResult = new PerformanceLineBuilder().processing(PerformanceMetrics.capture(), 80);
        assertTrue(lineResult.getSuccess());
        return lineResult.getData();
    }

    private ConsoleController installedConsoleController(
        PrintStream originalOut,
        InputStream originalIn,
        int terminalWidth
    ) {
        // the metrics slot is guarded by the consoleStreamsInstalled field, so
        // the test flips it reflectively instead of installing real raw streams
        ConsoleController consoleController = new ConsoleController(originalOut, new PrintStream(new ByteArrayOutputStream()), originalIn, terminalWidth);
        TestSupport.markConsoleStreamsInstalled(consoleController);
        return consoleController;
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
    public void testCappedFooterLineIsAcceptedAndDrawn() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture);

        ConsoleController consoleController = new ConsoleController(originalOut, new PrintStream(new ByteArrayOutputStream()), new ByteArrayInputStream(new byte[0]), 80);

        // the progress line is capped at one third of the console width
        TerminalFooterLine footerLine = buildFooterLine(38);
        assertEquals(26, footerLine.getAllocatedVisibleWidth());

        ProcessingResult<Boolean> renderResult = consoleController.renderFooterLine(footerLine);

        assertTrue(renderResult.getSuccess());
        assertTrue(renderResult.getData());
        assertTrue(consoleController.fetchFooterLineActive());

        String output = new String(outputCapture.toByteArray(), StandardCharsets.UTF_8);
        assertEquals(footerLine.getColoredText(), output);
        assertEquals(26, TestSupport.stripAnsiSequences(output).length());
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
    public void testFooterRepaintBatchesEraseAndRedrawIntoOneFlush() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        FlushCountingPrintStream originalOut = new FlushCountingPrintStream(outputCapture);

        ConsoleController consoleController = new ConsoleController(originalOut, new PrintStream(new ByteArrayOutputStream()), new ByteArrayInputStream(new byte[0]), 80);

        TerminalFooterLine firstFooterLine = buildFooterLine(38);
        consoleController.renderFooterLine(firstFooterLine);

        int flushesAfterFirstRender = originalOut.fetchFlushCount();

        TerminalFooterLine secondFooterLine = buildFooterLine(76);
        consoleController.renderFooterLine(secondFooterLine);

        // the erase+redraw repaint is emitted as one batched write: one flush
        assertEquals(1, originalOut.fetchFlushCount() - flushesAfterFirstRender);

        // the emitted byte sequence is unchanged by the batching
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
        assertTrue(output.contains("\u001B[" + "H" + "\u001B[" + "2J" + "\u001B[" + "3J"));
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

    @Test
    public void testMetricsLineDrawsAboveProgressFooter() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture);

        ConsoleController consoleController = installedConsoleController(originalOut, new ByteArrayInputStream(new byte[0]), 80);

        Object metricsOwner = new Object();
        Object footerOwner = new Object();
        this.scopedMetricsOwner = metricsOwner;
        this.scopedFooterOwner = footerOwner;

        TerminalFooterLine metricsLine = buildMetricsLine();
        ProcessingResult<Boolean> metricsRenderResult = consoleController.renderMetricsLine(metricsLine, metricsOwner);

        assertTrue(metricsRenderResult.getSuccess());
        assertTrue(metricsRenderResult.getData());
        assertTrue(consoleController.fetchMetricsLineActive());
        assertFalse(consoleController.fetchFooterLineActive());

        TerminalFooterLine footerLine = buildFooterLine(38);
        assertTrue(consoleController.renderFooterLine(footerLine, footerOwner).getSuccess());

        String output = new String(outputCapture.toByteArray(), StandardCharsets.UTF_8);

        // every composite redraw puts the metrics row on top of the progress row
        assertTrue(output.endsWith(metricsLine.getColoredText() + "\n" + footerLine.getColoredText()));
        assertEquals(2, TestSupport.countOccurrences(output, metricsLine.getColoredText()));
        assertEquals(1, TestSupport.countOccurrences(output, footerLine.getColoredText()));
    }

    @Test
    public void testMetricsOnlyFooterKeepsLogLinesAboveIt() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture);

        ConsoleController consoleController = installedConsoleController(originalOut, new ByteArrayInputStream(new byte[0]), 80);

        Object metricsOwner = new Object();
        this.scopedMetricsOwner = metricsOwner;

        TerminalFooterLine metricsLine = buildMetricsLine();
        assertTrue(consoleController.renderMetricsLine(metricsLine, metricsOwner).getSuccess());
        assertTrue(consoleController.fetchMetricsLineActive());
        assertFalse(consoleController.fetchFooterLineActive());

        writeChunkString(consoleController, "log line\n", originalOut);

        // a single drawn footer row is erased without any cursor-up move
        String output = new String(outputCapture.toByteArray(), StandardCharsets.UTF_8);
        String expectedOutput = metricsLine.getColoredText() + "\r" + "\u001B[" + "J" + "log line\n" + metricsLine.getColoredText();

        assertEquals(expectedOutput, output);
    }

    @Test
    public void testTwoFooterRowsWithoutInputEraseMovesOneRowUp() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture);

        ConsoleController consoleController = installedConsoleController(originalOut, new ByteArrayInputStream(new byte[0]), 80);

        Object metricsOwner = new Object();
        Object footerOwner = new Object();
        this.scopedMetricsOwner = metricsOwner;
        this.scopedFooterOwner = footerOwner;

        TerminalFooterLine metricsLine = buildMetricsLine();
        TerminalFooterLine footerLine = buildFooterLine(38);
        consoleController.renderMetricsLine(metricsLine, metricsOwner);
        consoleController.renderFooterLine(footerLine, footerOwner);

        writeChunkString(consoleController, "log line\n", originalOut);

        String output = new String(outputCapture.toByteArray(), StandardCharsets.UTF_8);

        // the cursor rests on the last footer row, so two drawn rows erase one row up
        assertTrue(output.contains("\r" + "\u001B[" + "1A" + "\u001B[" + "J" + "log line\n" + metricsLine.getColoredText() + "\n" + footerLine.getColoredText()));
    }

    @Test
    public void testMetricsProgressAndInputEraseMovesTwoRowsUp() throws Exception {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture, true, "UTF-8");

        PipedInputStream pipedInput = new PipedInputStream();
        PipedOutputStream pipedOutput = new PipedOutputStream(pipedInput);

        ConsoleController consoleController = installedConsoleController(originalOut, pipedInput, 80);

        Object metricsOwner = new Object();
        Object footerOwner = new Object();
        this.scopedMetricsOwner = metricsOwner;
        this.scopedFooterOwner = footerOwner;

        TerminalFooterLine metricsLine = buildMetricsLine();
        TerminalFooterLine footerLine = buildFooterLine(38);
        consoleController.renderMetricsLine(metricsLine, metricsOwner);
        consoleController.renderFooterLine(footerLine, footerOwner);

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

        // the composite footer stacks metrics above progress above the input row
        assertTrue(awaitOutput(outputCapture, metricsLine.getColoredText() + "\n" + footerLine.getColoredText() + "\n> ", 2000));

        pipedOutput.write("\n".getBytes(StandardCharsets.UTF_8));
        pipedOutput.flush();

        assertTrue(awaitOutput(outputCapture, "> \n", 2000));
        readerThread.join(2000);

        String output;
        synchronized (outputCapture) {
            output = new String(outputCapture.toByteArray(), StandardCharsets.UTF_8);
        }

        // submitting from the input row erases the two footer rows above it
        assertTrue(output.contains("\r" + "\u001B[" + "2A" + "\u001B[" + "J"));

        pipedOutput.close();
        pipedInput.close();
    }

    @Test
    public void testMetricsLeaseIsIndependentFromProgressLease() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture);

        ConsoleController consoleController = installedConsoleController(originalOut, new ByteArrayInputStream(new byte[0]), 80);

        Object footerOwner = new Object();
        Object metricsOwner = new Object();
        Object foreignMetricsOwner = new Object();
        this.scopedFooterOwner = footerOwner;
        this.scopedMetricsOwner = metricsOwner;
        this.scopedMetricsOwnerAlternate = foreignMetricsOwner;

        // the progress session takes its lease first; the metrics row must still render
        TerminalFooterLine footerLine = buildFooterLine(38);
        assertTrue(consoleController.renderFooterLine(footerLine, footerOwner).getSuccess());

        TerminalFooterLine metricsLine = buildMetricsLine();
        assertTrue(consoleController.renderMetricsLine(metricsLine, metricsOwner).getSuccess());
        assertTrue(consoleController.fetchMetricsLineActive());
        assertTrue(consoleController.fetchFooterLineActive());

        // a foreign metrics owner cannot steal the metrics slot
        assertFalse(consoleController.renderMetricsLine(buildMetricsLine(), foreignMetricsOwner).getSuccess());
        assertEquals(metricsLine.getColoredText(), consoleController.fetchMetricsLineColoredText());

        // releasing the metrics lease clears only the metrics row
        ProcessingResult<Boolean> releaseResult = consoleController.releaseMetricsLease(metricsOwner);
        assertTrue(releaseResult.getSuccess());
        assertTrue(releaseResult.getData());
        assertFalse(consoleController.fetchMetricsLineActive());
        assertNull(consoleController.fetchMetricsLineColoredText());
        this.scopedMetricsOwner = null;

        // the progress lease and its row are untouched by the metrics release
        assertTrue(consoleController.fetchFooterLineActive());
        assertEquals(footerLine.getColoredText(), consoleController.fetchFooterLineColoredText());
        assertFalse(consoleController.renderFooterLine(buildFooterLine(76), new Object()).getSuccess());

        assertTrue(consoleController.commitFooterLine(footerLine, footerOwner).getSuccess());
        this.scopedFooterOwner = null;
    }

    @Test
    public void testMetricsRenderAndCommitWarnWithoutInstalledStreams() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture);

        // a plain controller without installed streams is the simple-mode console
        ConsoleController consoleController = new ConsoleController(originalOut, new PrintStream(new ByteArrayOutputStream()), new ByteArrayInputStream(new byte[0]), 80);

        TerminalFooterLine metricsLine = buildMetricsLine();

        ProcessingResult<Boolean> renderResult = consoleController.renderMetricsLine(metricsLine);
        assertFalse(renderResult.getSuccess());

        ProcessingResult<Boolean> commitResult = consoleController.commitMetricsLine(metricsLine);
        assertFalse(commitResult.getSuccess());

        // nothing was written and no metrics state was stored
        assertEquals(0, outputCapture.toByteArray().length);
        assertFalse(consoleController.fetchMetricsLineActive());
        assertNull(consoleController.fetchMetricsLineColoredText());
    }

    @Test
    public void testRestoreConsoleClearsMetricsSlotAndOwner() {
        PrintStream realOut = System.out;
        PrintStream realErr = System.err;

        try {
            ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
            ConsoleController consoleController = installedConsoleController(new PrintStream(outputCapture), new ByteArrayInputStream(new byte[0]), 80);

            Object metricsOwner = new Object();
            this.scopedMetricsOwner = metricsOwner;

            TerminalFooterLine metricsLine = buildMetricsLine();
            assertTrue(consoleController.renderMetricsLine(metricsLine, metricsOwner).getSuccess());
            assertTrue(consoleController.fetchMetricsLineActive());

            // restoreConsole replaces System streams with its originals, so the
            // test owns the swap and puts them back in finally
            consoleController.restoreConsole();

            assertFalse(consoleController.fetchMetricsLineActive());
            assertNull(consoleController.fetchMetricsLineColoredText());
            this.scopedMetricsOwner = null;

            // the static metrics lease was cleared as well: a different owner on
            // a fresh installed controller can take it
            ConsoleController otherConsoleController = installedConsoleController(new PrintStream(new ByteArrayOutputStream()), new ByteArrayInputStream(new byte[0]), 80);
            Object nextMetricsOwner = new Object();
            this.scopedMetricsOwner = nextMetricsOwner;
            assertTrue(otherConsoleController.renderMetricsLine(metricsLine, nextMetricsOwner).getSuccess());
            assertTrue(otherConsoleController.releaseMetricsLease(nextMetricsOwner).getData());
            this.scopedMetricsOwner = null;
        }
        finally {
            System.setOut(realOut);
            System.setErr(realErr);
        }
    }

    @Test
    public void testStaleFooterLeaseIsReclaimedAfterOwnerSessionEnds() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture);

        ConsoleController consoleController = new ConsoleController(originalOut, new PrintStream(new ByteArrayOutputStream()), new ByteArrayInputStream(new byte[0]), 80);

        StringBuilder logCapture = new StringBuilder();
        TestSupport.installCaptureSink(logCapture);

        try {
            InteractiveTerminalProgressRenderer staleRenderer = new InteractiveTerminalProgressRenderer(consoleController);
            Object foreignOwner = new Object();
            this.scopedFooterOwner = staleRenderer;
            this.scopedFooterOwnerAlternate = foreignOwner;

            TerminalFooterLine firstFooterLine = buildFooterLine(38);
            assertTrue(staleRenderer.render(firstFooterLine).getSuccess());
            assertTrue(consoleController.fetchFooterLineActive());

            // a live lease owner still rejects a foreign render
            assertFalse(consoleController.renderFooterLine(buildFooterLine(76), foreignOwner).getSuccess());
            assertEquals(firstFooterLine.getColoredText(), consoleController.fetchFooterLineColoredText());

            // the owner session ends without committing the footer lease
            TestSupport.terminateInteractiveRendererSession(staleRenderer);

            TerminalFooterLine secondFooterLine = buildFooterLine(76);
            ProcessingResult<Boolean> reclaimRenderResult = consoleController.renderFooterLine(secondFooterLine, foreignOwner);

            assertTrue(reclaimRenderResult.getSuccess());
            assertTrue(consoleController.fetchFooterLineActive());
            assertEquals(secondFooterLine.getColoredText(), consoleController.fetchFooterLineColoredText());
            assertTrue(TestSupport.fetchCapturedText(logCapture).contains("stale terminal footer lease"));
        }
        finally {
            LogOutput.resetSink();
        }
    }

    @Test
    public void testStaleFooterLeaseIsReclaimedByForeignCommit() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture);

        ConsoleController consoleController = new ConsoleController(originalOut, new PrintStream(new ByteArrayOutputStream()), new ByteArrayInputStream(new byte[0]), 80);

        StringBuilder logCapture = new StringBuilder();
        TestSupport.installCaptureSink(logCapture);

        try {
            InteractiveTerminalProgressRenderer staleRenderer = new InteractiveTerminalProgressRenderer(consoleController);
            Object foreignOwner = new Object();
            Object nextOwner = new Object();
            this.scopedFooterOwner = staleRenderer;
            this.scopedFooterOwnerAlternate = foreignOwner;

            TerminalFooterLine footerLine = buildFooterLine(38);
            assertTrue(staleRenderer.render(footerLine).getSuccess());
            assertTrue(consoleController.fetchFooterLineActive());

            // the owner session ends without committing the footer lease
            TestSupport.terminateInteractiveRendererSession(staleRenderer);

            // a foreign final commit reclaims the stale lease and deactivates the frame
            ProcessingResult<Boolean> commitResult = consoleController.commitFooterLine(footerLine, foreignOwner);
            assertTrue(commitResult.getSuccess());
            assertFalse(consoleController.fetchFooterLineActive());
            assertNull(consoleController.fetchFooterLineColoredText());
            assertTrue(TestSupport.fetchCapturedText(logCapture).contains("stale terminal footer lease"));

            // the reclaimed lease is free for the next session
            assertTrue(consoleController.renderFooterLine(buildFooterLine(76), nextOwner).getSuccess());
            this.scopedFooterOwner = nextOwner;
        }
        finally {
            LogOutput.resetSink();
        }
    }

    @Test
    public void testStaleMetricsLeaseIsReclaimedAfterMonitorOwnerStops() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture);

        ConsoleController consoleController = installedConsoleController(originalOut, new ByteArrayInputStream(new byte[0]), 80);

        StringBuilder logCapture = new StringBuilder();
        TestSupport.installCaptureSink(logCapture);

        try {
            PerformanceMonitor staleMonitor = new PerformanceMonitor();
            Object foreignMetricsOwner = new Object();
            this.scopedMetricsOwner = staleMonitor;
            this.scopedMetricsOwnerAlternate = foreignMetricsOwner;

            TerminalFooterLine metricsLine = buildMetricsLine();
            assertTrue(consoleController.renderMetricsLine(metricsLine, staleMonitor).getSuccess());
            assertTrue(consoleController.fetchMetricsLineActive());

            // an inactive monitor can never release its lease, so the recorded
            // metrics owner is stale and the next session reclaims it
            ProcessingResult<Boolean> reclaimRenderResult = consoleController.renderMetricsLine(buildMetricsLine(), foreignMetricsOwner);
            assertTrue(reclaimRenderResult.getSuccess());
            assertTrue(consoleController.fetchMetricsLineActive());
            assertTrue(TestSupport.fetchCapturedText(logCapture).contains("stale terminal metrics lease"));

            // the footer lease stays independent from the reclaimed metrics lease
            Object footerOwner = new Object();
            this.scopedFooterOwner = footerOwner;
            assertTrue(consoleController.renderFooterLine(buildFooterLine(38), footerOwner).getSuccess());
        }
        finally {
            LogOutput.resetSink();
        }
    }

    @Test
    public void testCaptionLineDrawsDirectlyAboveProgressFooter() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture);

        ConsoleController consoleController = new ConsoleController(originalOut, new PrintStream(new ByteArrayOutputStream()), new ByteArrayInputStream(new byte[0]), 80);

        Object captionOwner = new Object();
        Object footerOwner = new Object();
        this.scopedCaptionOwner = captionOwner;
        this.scopedFooterOwner = footerOwner;

        TerminalFooterLine captionLine = buildCaptionLine("loading market data");
        assertTrue(consoleController.renderCaptionLine(captionLine, captionOwner).getSuccess());
        assertTrue(consoleController.fetchCaptionLineActive());
        assertFalse(consoleController.fetchFooterLineActive());

        TerminalFooterLine footerLine = buildFooterLine(38);
        assertTrue(consoleController.renderFooterLine(footerLine, footerOwner).getSuccess());

        String output = new String(outputCapture.toByteArray(), StandardCharsets.UTF_8);

        // every composite redraw puts the caption row directly above the progress bar row
        assertTrue(output.endsWith(captionLine.getColoredText() + "\n" + footerLine.getColoredText()));
        assertEquals(2, TestSupport.countOccurrences(output, captionLine.getColoredText()));
        assertEquals(1, TestSupport.countOccurrences(output, footerLine.getColoredText()));
    }

    @Test
    public void testCaptionAndFooterWithoutInputEraseMovesOneRowUp() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture);

        ConsoleController consoleController = new ConsoleController(originalOut, new PrintStream(new ByteArrayOutputStream()), new ByteArrayInputStream(new byte[0]), 80);

        Object captionOwner = new Object();
        Object footerOwner = new Object();
        this.scopedCaptionOwner = captionOwner;
        this.scopedFooterOwner = footerOwner;

        TerminalFooterLine captionLine = buildCaptionLine("loading market data");
        TerminalFooterLine footerLine = buildFooterLine(38);
        consoleController.renderCaptionLine(captionLine, captionOwner);
        consoleController.renderFooterLine(footerLine, footerOwner);

        writeChunkString(consoleController, "log line\n", originalOut);

        String output = new String(outputCapture.toByteArray(), StandardCharsets.UTF_8);

        // the cursor rests on the last footer row, so two drawn rows erase one row up
        assertTrue(output.contains("\r" + "\u001B[" + "1A" + "\u001B[" + "J" + "log line\n" + captionLine.getColoredText() + "\n" + footerLine.getColoredText()));
    }

    @Test
    public void testCaptionFooterAndInputEraseMovesTwoRowsUp() throws Exception {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture, true, "UTF-8");

        PipedInputStream pipedInput = new PipedInputStream();
        PipedOutputStream pipedOutput = new PipedOutputStream(pipedInput);

        ConsoleController consoleController = new ConsoleController(originalOut, new PrintStream(new ByteArrayOutputStream()), pipedInput, 80);

        Object captionOwner = new Object();
        Object footerOwner = new Object();
        this.scopedCaptionOwner = captionOwner;
        this.scopedFooterOwner = footerOwner;

        TerminalFooterLine captionLine = buildCaptionLine("loading market data");
        TerminalFooterLine footerLine = buildFooterLine(38);
        consoleController.renderCaptionLine(captionLine, captionOwner);
        consoleController.renderFooterLine(footerLine, footerOwner);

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

        // the composite footer stacks caption above progress above the input row
        assertTrue(awaitOutput(outputCapture, captionLine.getColoredText() + "\n" + footerLine.getColoredText() + "\n> ", 2000));

        pipedOutput.write("\n".getBytes(StandardCharsets.UTF_8));
        pipedOutput.flush();

        assertTrue(awaitOutput(outputCapture, "> \n", 2000));
        readerThread.join(2000);

        String output;
        synchronized (outputCapture) {
            output = new String(outputCapture.toByteArray(), StandardCharsets.UTF_8);
        }

        // submitting from the input row erases the two footer rows above it
        assertTrue(output.contains("\r" + "\u001B[" + "2A" + "\u001B[" + "J"));

        pipedOutput.close();
        pipedInput.close();
    }

    @Test
    public void testCaptionLeaseRejectsForeignOwnerAndReleasesIndependently() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture);

        ConsoleController consoleController = new ConsoleController(originalOut, new PrintStream(new ByteArrayOutputStream()), new ByteArrayInputStream(new byte[0]), 80);

        Object captionOwner = new Object();
        Object foreignCaptionOwner = new Object();
        Object footerOwner = new Object();
        this.scopedCaptionOwner = captionOwner;
        this.scopedCaptionOwnerAlternate = foreignCaptionOwner;
        this.scopedFooterOwner = footerOwner;

        TerminalFooterLine captionLine = buildCaptionLine("loading market data");
        assertTrue(consoleController.renderCaptionLine(captionLine, captionOwner).getSuccess());
        assertTrue(consoleController.fetchCaptionLineActive());

        // a foreign caption owner cannot steal the caption slot
        assertFalse(consoleController.renderCaptionLine(buildCaptionLine("other caption"), foreignCaptionOwner).getSuccess());
        assertEquals(captionLine.getColoredText(), consoleController.fetchCaptionLineColoredText());

        // the progress footer lease stays independent from the caption lease
        TerminalFooterLine footerLine = buildFooterLine(38);
        assertTrue(consoleController.renderFooterLine(footerLine, footerOwner).getSuccess());
        assertTrue(consoleController.fetchFooterLineActive());

        // releasing the caption lease clears only the caption row
        ProcessingResult<Boolean> releaseResult = consoleController.releaseCaptionLease(captionOwner);
        assertTrue(releaseResult.getSuccess());
        assertTrue(releaseResult.getData());
        assertFalse(consoleController.fetchCaptionLineActive());
        assertNull(consoleController.fetchCaptionLineColoredText());
        this.scopedCaptionOwner = null;

        assertTrue(consoleController.fetchFooterLineActive());
        assertEquals(footerLine.getColoredText(), consoleController.fetchFooterLineColoredText());

        assertTrue(consoleController.commitFooterLine(footerLine, footerOwner).getSuccess());
        this.scopedFooterOwner = null;
    }

    @Test
    public void testCommitCaptionLineDeactivatesOnlyTheCaptionRow() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture);

        ConsoleController consoleController = new ConsoleController(originalOut, new PrintStream(new ByteArrayOutputStream()), new ByteArrayInputStream(new byte[0]), 80);

        Object captionOwner = new Object();
        Object footerOwner = new Object();
        this.scopedCaptionOwner = captionOwner;
        this.scopedFooterOwner = footerOwner;

        TerminalFooterLine captionLine = buildCaptionLine("loading market data");
        TerminalFooterLine footerLine = buildFooterLine(38);
        consoleController.renderCaptionLine(captionLine, captionOwner);
        consoleController.renderFooterLine(footerLine, footerOwner);

        ProcessingResult<Boolean> commitResult = consoleController.commitCaptionLine(captionLine, captionOwner);

        assertTrue(commitResult.getSuccess());
        assertFalse(consoleController.fetchCaptionLineActive());
        assertNull(consoleController.fetchCaptionLineColoredText());
        this.scopedCaptionOwner = null;

        // the footer row survives the caption commit and is redrawn without the caption
        assertTrue(consoleController.fetchFooterLineActive());

        writeChunkString(consoleController, "log line\n", originalOut);

        String output = new String(outputCapture.toByteArray(), StandardCharsets.UTF_8);
        assertTrue(output.endsWith("log line\n" + footerLine.getColoredText()));
        assertFalse(output.endsWith(captionLine.getColoredText() + "\n" + footerLine.getColoredText()));

        assertTrue(consoleController.commitFooterLine(footerLine, footerOwner).getSuccess());
        this.scopedFooterOwner = null;
    }

    @Test
    public void testStaleCaptionLeaseIsReclaimedAfterOwnerSessionEnds() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture);

        ConsoleController consoleController = new ConsoleController(originalOut, new PrintStream(new ByteArrayOutputStream()), new ByteArrayInputStream(new byte[0]), 80);

        StringBuilder logCapture = new StringBuilder();
        TestSupport.installCaptureSink(logCapture);

        try {
            InteractiveTerminalProgressRenderer staleRenderer = new InteractiveTerminalProgressRenderer(consoleController);
            Object foreignCaptionOwner = new Object();
            this.scopedCaptionOwner = staleRenderer;
            this.scopedCaptionOwnerAlternate = foreignCaptionOwner;

            TerminalFooterLine captionLine = buildCaptionLine("loading market data");
            assertTrue(staleRenderer.renderCaption(captionLine).getSuccess());
            assertTrue(consoleController.fetchCaptionLineActive());

            // a live lease owner still rejects a foreign render
            assertFalse(consoleController.renderCaptionLine(buildCaptionLine("other caption"), foreignCaptionOwner).getSuccess());
            assertEquals(captionLine.getColoredText(), consoleController.fetchCaptionLineColoredText());

            // the owner session ends without committing the caption lease
            TestSupport.terminateInteractiveRendererSession(staleRenderer);

            ProcessingResult<Boolean> reclaimRenderResult = consoleController.renderCaptionLine(buildCaptionLine("next caption"), foreignCaptionOwner);

            assertTrue(reclaimRenderResult.getSuccess());
            assertTrue(consoleController.fetchCaptionLineActive());
            assertTrue(TestSupport.fetchCapturedText(logCapture).contains("stale terminal caption lease"));
            this.scopedCaptionOwner = null;
        }
        finally {
            LogOutput.resetSink();
        }
    }
}
