package io.github.dp3510.core.terminal.tools;
// java
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.PrintStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.TestSupport;
import io.github.dp3510.core.interfaces.terminal.LxTerminalCompletionProviderInt;
import io.github.dp3510.core.terminal.invocation.TerminalCompletionCandidate;
import io.github.dp3510.core.terminal.invocation.TerminalCompletionContext;
import io.github.dp3510.core.terminal.invocation.TerminalCompletionResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Byte-level codification of the live footer hierarchy invariant
 * (line-editor.md §2.3 / release-2.0.0 research-terminal-layout.md):
 * inside every recomposed footer the emitted row order is always
 *
 * <pre>
 *   metrics row
 *   progress rows (footer block, root-&gt;leaf)
 *   TAB-completion rows
 *   input row ({@code > } prompt + buffer)
 * </pre>
 *
 * <p>with the whole live region anchored at the bottom of the screen and
 * scrollback (log lines, committed final bars, submitted commands) always
 * above it. These tests drive {@link TerminalInputStreamModule} through a
 * piped input stream and assert on the exact byte sequence written to the
 * captured original output.
 */
public class ConsoleFooterHierarchyTest {

    private Object scopedFooterOwner;
    private Object scopedMetricsOwner;

    @AfterEach
    public void releaseLeakedFooterLease() {
        // both leases are static, so every test must leave them free
        ConsoleControllerModule cleanupController = new ConsoleControllerModule(
            new PrintStream(new ByteArrayOutputStream()),
            new PrintStream(new ByteArrayOutputStream()),
            new ByteArrayInputStream(new byte[0]),
            80
        );

        cleanupController.commitFooterLine(buildLine("cleanup"));
        cleanupController.releaseMetricsLease(null);

        if (this.scopedFooterOwner != null) {
            cleanupController.releaseFooterLease(this.scopedFooterOwner);
            this.scopedFooterOwner = null;
        }

        if (this.scopedMetricsOwner != null) {
            cleanupController.releaseMetricsLease(this.scopedMetricsOwner);
            this.scopedMetricsOwner = null;
        }
    }

    // SUPPORT
    private TerminalFooterLine buildLine(
        String text
    ) {
        return new TerminalFooterLine(text, text, text.length(), 80);
    }

    private TerminalFooterBlock buildBlock(
        String... rowTexts
    ) {
        List<TerminalFooterLine> lines = new ArrayList<>();

        for (int i = 0; i < rowTexts.length; i++)
            lines.add(buildLine(rowTexts[i]));

        return new TerminalFooterBlock(lines);
    }

    private ConsoleControllerModule installedConsoleController(
        PrintStream originalOut,
        InputStream originalIn,
        int terminalWidth
    ) {
        // the metrics slot is guarded by the consoleStreamsInstalled field, so
        // the test flips it reflectively instead of installing real raw streams
        ConsoleControllerModule consoleController = new ConsoleControllerModule(originalOut, new PrintStream(new ByteArrayOutputStream()), originalIn, terminalWidth);
        TestSupport.markConsoleStreamsInstalled(consoleController);
        return consoleController;
    }

    private void writeChunkString(
        ConsoleControllerModule consoleController,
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

    private String fetchOutput(
        ByteArrayOutputStream capturedBytes
    ) {
        synchronized (capturedBytes) {
            return new String(capturedBytes.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static class StubCompletionProvider
        implements LxTerminalCompletionProviderInt {

        private final TerminalCompletionResult RESULT;

        StubCompletionProvider(
            TerminalCompletionResult result
        ) {
            this.RESULT = result;
        }

        @Override
        public ProcessingResult<TerminalCompletionResult> fetchCandidates(
            String linePrefix,
            int cursorOffset
        ) {
            return ProcessingResult.success(this.RESULT);
        }
    }

    // starts a reader thread that consumes one submitted line so the
    // interactive input row is drawn and stays live
    private Thread startInputReader(
        TerminalInputStreamModule terminalInputStream
    ) {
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
        return readerThread;
    }

    // TESTS
    @Test
    public void testCompositeFooterEmitsMetricsProgressCompletionInputOrder() throws Exception {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture, true, "UTF-8");

        PipedInputStream pipedInput = new PipedInputStream();
        PipedOutputStream pipedOutput = new PipedOutputStream(pipedInput);

        ConsoleControllerModule consoleController = installedConsoleController(originalOut, pipedInput, 80);

        Object footerOwner = new Object();
        Object metricsOwner = new Object();
        this.scopedFooterOwner = footerOwner;
        this.scopedMetricsOwner = metricsOwner;

        TerminalFooterLine metricsLine = buildLine("METRICS-ROW");
        assertTrue(consoleController.renderMetricsLine(metricsLine, metricsOwner).getSuccess());

        TerminalFooterBlock footerBlock = buildBlock("PROGRESS-ROOT", "PROGRESS-MID", "PROGRESS-LEAF");
        assertTrue(consoleController.renderFooterBlock(footerBlock, footerOwner).getSuccess());

        final TerminalInputStreamModule terminalInputStream = consoleController.fetchTerminalInputStream();
        terminalInputStream.setCompletionProvider(new StubCompletionProvider(
            TerminalCompletionResult.of(
                TerminalCompletionContext.COMMAND_NAME,
                Arrays.asList(
                    TerminalCompletionCandidate.of("alpha"),
                    TerminalCompletionCandidate.of("avocado")))));

        Thread readerThread = startInputReader(terminalInputStream);

        // type the token "a" and request completion: the ambiguous pair
        // shares only the typed prefix, so the candidate rows are listed
        assertTrue(awaitOutput(outputCapture, "METRICS-ROW\nPROGRESS-ROOT\nPROGRESS-MID\nPROGRESS-LEAF\n> ", 2000));

        pipedOutput.write("a".getBytes(StandardCharsets.UTF_8));
        pipedOutput.write(9);
        pipedOutput.flush();

        // the full hierarchy in one emitted byte run: metrics row, then the
        // progress block root->leaf, then the completion rows, then the input row
        String expectedComposite = "METRICS-ROW\n"
            + "PROGRESS-ROOT\nPROGRESS-MID\nPROGRESS-LEAF\n"
            + "alpha\navocado\n"
            + "> a";
        assertTrue(awaitOutput(outputCapture, expectedComposite, 2000));

        String output = fetchOutput(outputCapture);
        assertTrue(output.contains(expectedComposite));

        pipedOutput.write("\n".getBytes(StandardCharsets.UTF_8));
        pipedOutput.flush();

        assertTrue(awaitOutput(outputCapture, "> a\n", 2000));
        readerThread.join(2000);

        pipedOutput.close();
        pipedInput.close();
    }

    @Test
    public void testHierarchyWithoutMetricsRowKeepsProgressAboveInput() throws Exception {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture, true, "UTF-8");

        PipedInputStream pipedInput = new PipedInputStream();
        PipedOutputStream pipedOutput = new PipedOutputStream(pipedInput);

        ConsoleControllerModule consoleController = installedConsoleController(originalOut, pipedInput, 80);

        Object footerOwner = new Object();
        this.scopedFooterOwner = footerOwner;

        TerminalFooterBlock footerBlock = buildBlock("PROGRESS-ROOT", "PROGRESS-LEAF");
        assertTrue(consoleController.renderFooterBlock(footerBlock, footerOwner).getSuccess());
        assertFalse(consoleController.fetchMetricsLineActive());

        final TerminalInputStreamModule terminalInputStream = consoleController.fetchTerminalInputStream();
        Thread readerThread = startInputReader(terminalInputStream);

        assertTrue(awaitOutput(outputCapture, "PROGRESS-ROOT\nPROGRESS-LEAF\n> ", 2000));

        pipedOutput.write("x".getBytes(StandardCharsets.UTF_8));
        pipedOutput.flush();

        // with no metrics row the progress block sits directly above input
        assertTrue(awaitOutput(outputCapture, "PROGRESS-ROOT\nPROGRESS-LEAF\n> x", 2000));

        pipedOutput.write("\n".getBytes(StandardCharsets.UTF_8));
        pipedOutput.flush();

        assertTrue(awaitOutput(outputCapture, "> x\n", 2000));
        readerThread.join(2000);

        pipedOutput.close();
        pipedInput.close();
    }

    @Test
    public void testHierarchyWithoutProgressBlockKeepsMetricsAboveInput() throws Exception {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture, true, "UTF-8");

        PipedInputStream pipedInput = new PipedInputStream();
        PipedOutputStream pipedOutput = new PipedOutputStream(pipedInput);

        ConsoleControllerModule consoleController = installedConsoleController(originalOut, pipedInput, 80);

        Object metricsOwner = new Object();
        this.scopedMetricsOwner = metricsOwner;

        TerminalFooterLine metricsLine = buildLine("METRICS-ROW");
        assertTrue(consoleController.renderMetricsLine(metricsLine, metricsOwner).getSuccess());
        assertTrue(consoleController.fetchMetricsLineActive());
        assertFalse(consoleController.fetchFooterLineActive());

        final TerminalInputStreamModule terminalInputStream = consoleController.fetchTerminalInputStream();
        Thread readerThread = startInputReader(terminalInputStream);

        // a lone metrics row still composes above the input row
        assertTrue(awaitOutput(outputCapture, "METRICS-ROW\n> ", 2000));

        pipedOutput.write("y".getBytes(StandardCharsets.UTF_8));
        pipedOutput.flush();

        assertTrue(awaitOutput(outputCapture, "METRICS-ROW\n> y", 2000));

        pipedOutput.write("\n".getBytes(StandardCharsets.UTF_8));
        pipedOutput.flush();

        assertTrue(awaitOutput(outputCapture, "> y\n", 2000));
        readerThread.join(2000);

        pipedOutput.close();
        pipedInput.close();
    }

    @Test
    public void testWrappedInputRowEraseCountsEveryFooterRowAbove() throws Exception {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture, true, "UTF-8");

        PipedInputStream pipedInput = new PipedInputStream();
        PipedOutputStream pipedOutput = new PipedOutputStream(pipedInput);

        ConsoleControllerModule consoleController = installedConsoleController(originalOut, pipedInput, 80);

        Object footerOwner = new Object();
        Object metricsOwner = new Object();
        this.scopedFooterOwner = footerOwner;
        this.scopedMetricsOwner = metricsOwner;

        TerminalFooterLine metricsLine = buildLine("METRICS-ROW");
        consoleController.renderMetricsLine(metricsLine, metricsOwner);

        TerminalFooterBlock footerBlock = buildBlock("PROGRESS-ROOT", "PROGRESS-MID", "PROGRESS-LEAF");
        consoleController.renderFooterBlock(footerBlock, footerOwner);

        final TerminalInputStreamModule terminalInputStream = consoleController.fetchTerminalInputStream();
        Thread readerThread = startInputReader(terminalInputStream);

        assertTrue(awaitOutput(outputCapture, "PROGRESS-LEAF\n> ", 2000));

        // 90 typed chars + the "> " prompt span two 80-column rows, so the
        // input cursor rests one row below the prompt row; the submit-time
        // erase must climb that extra row plus all four footer rows
        StringBuilder typedInput = new StringBuilder();
        for (int i = 0; i < 90; i++)
            typedInput.append('a');

        pipedOutput.write(typedInput.toString().getBytes(StandardCharsets.UTF_8));
        pipedOutput.write('\n');
        pipedOutput.flush();

        assertTrue(awaitOutput(outputCapture, "> " + typedInput.toString() + "\n", 2000));
        readerThread.join(2000);

        String output = fetchOutput(outputCapture);

        // cursor row 1 (92 columns / 80) + 4 footer rows (1 metrics + 3 progress)
        assertTrue(output.contains("\r" + "\u001B[" + "5A" + "\u001B[" + "J"));

        pipedOutput.close();
        pipedInput.close();
    }

    @Test
    public void testCommitFooterBlockLeavesScrollbackAboveLiveInput() throws Exception {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture, true, "UTF-8");

        PipedInputStream pipedInput = new PipedInputStream();
        PipedOutputStream pipedOutput = new PipedOutputStream(pipedInput);

        ConsoleControllerModule consoleController = installedConsoleController(originalOut, pipedInput, 80);

        Object footerOwner = new Object();
        Object metricsOwner = new Object();
        this.scopedFooterOwner = footerOwner;
        this.scopedMetricsOwner = metricsOwner;

        TerminalFooterLine metricsLine = buildLine("METRICS-ROW");
        consoleController.renderMetricsLine(metricsLine, metricsOwner);

        TerminalFooterBlock footerBlock = buildBlock("PROGRESS-ROOT", "PROGRESS-LEAF");
        consoleController.renderFooterBlock(footerBlock, footerOwner);

        final TerminalInputStreamModule terminalInputStream = consoleController.fetchTerminalInputStream();
        Thread readerThread = startInputReader(terminalInputStream);

        assertTrue(awaitOutput(outputCapture, "METRICS-ROW\nPROGRESS-ROOT\nPROGRESS-LEAF\n> ", 2000));

        pipedOutput.write("go".getBytes(StandardCharsets.UTF_8));
        pipedOutput.flush();

        assertTrue(awaitOutput(outputCapture, "PROGRESS-LEAF\n> go", 2000));

        // the final commit deactivates the progress rows; the metrics row and
        // the live input row are redrawn without them
        assertTrue(consoleController.commitFooterBlock(footerBlock, footerOwner).getSuccess());
        assertFalse(consoleController.fetchFooterLineActive());
        assertNull(terminalInputStream.fetchFooterBlock());
        this.scopedFooterOwner = null;

        assertTrue(awaitOutput(outputCapture, "METRICS-ROW\n> go", 2000));

        String outputAfterCommit = fetchOutput(outputCapture);
        assertTrue(outputAfterCommit.endsWith("METRICS-ROW\n> go"));

        // a final bar printed after the commit lands in scrollback ABOVE the
        // still-live metrics + input region: it is written between the erase
        // and the footer redraw, never inside the live rows
        writeChunkString(consoleController, "FINAL-BAR\n", originalOut);

        assertTrue(awaitOutput(outputCapture, "FINAL-BAR\nMETRICS-ROW\n> go", 2000));

        String output = fetchOutput(outputCapture);
        assertTrue(output.endsWith("FINAL-BAR\nMETRICS-ROW\n> go"));
        assertTrue(output.lastIndexOf("PROGRESS-LEAF") < output.indexOf("FINAL-BAR"));
        assertTrue(output.indexOf("FINAL-BAR") < output.lastIndexOf("METRICS-ROW"));

        // keep the reader thread and pipes tidy for the next test
        pipedOutput.write("\n".getBytes(StandardCharsets.UTF_8));
        pipedOutput.flush();
        assertTrue(awaitOutput(outputCapture, "> go\n", 2000));
        readerThread.join(2000);

        pipedOutput.close();
        pipedInput.close();
    }

    @Test
    public void testEmptyBufferInputRowStillSitsBelowEveryFooterRow() throws Exception {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture, true, "UTF-8");

        PipedInputStream pipedInput = new PipedInputStream();
        PipedOutputStream pipedOutput = new PipedOutputStream(pipedInput);

        ConsoleControllerModule consoleController = installedConsoleController(originalOut, pipedInput, 80);

        Object footerOwner = new Object();
        this.scopedFooterOwner = footerOwner;

        // no metrics row, no completion rows: the invariant degenerates to
        // progress rows -> input row and must still hold byte-exactly
        TerminalFooterBlock footerBlock = buildBlock("ONLY-PROGRESS-ROW");
        assertTrue(consoleController.renderFooterBlock(footerBlock, footerOwner).getSuccess());

        final TerminalInputStreamModule terminalInputStream = consoleController.fetchTerminalInputStream();
        Thread readerThread = startInputReader(terminalInputStream);

        assertTrue(awaitOutput(outputCapture, "ONLY-PROGRESS-ROW\n> ", 2000));

        pipedOutput.write("\n".getBytes(StandardCharsets.UTF_8));
        pipedOutput.flush();

        assertTrue(awaitOutput(outputCapture, "> \n", 2000));
        readerThread.join(2000);

        pipedOutput.close();
        pipedInput.close();
    }
}
