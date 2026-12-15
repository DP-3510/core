package io.github.dp3510.core.terminal.tools;
// java
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
// own

public class TerminalInputStreamModuleTest {

    @AfterEach
    public void releaseLeakedFooterLease() {
        // the footer lease is static, so every test must leave it free for the next one
        ConsoleControllerModule cleanupController = new ConsoleControllerModule(
            new PrintStream(new ByteArrayOutputStream()),
            new PrintStream(new ByteArrayOutputStream()),
            new ByteArrayInputStream(new byte[0]),
            80
        );

        // a legacy unscoped commit releases a leaked unscoped lease
        cleanupController.commitFooterLine(new TerminalFooterLine("cleanup", "cleanup", 7, 80));
    }

    // SUPPORT
    private TerminalFooterLine buildFooterLine(
        String text
    ) {
        return new TerminalFooterLine(text, text, text.length(), 80);
    }

    private TerminalFooterBlock buildFooterBlock(
        int rowCount
    ) {
        List<TerminalFooterLine> lines = new ArrayList<>();

        for (int i = 0; i < rowCount; i++)
            lines.add(buildFooterLine("progress-row-" + (i + 1)));

        return new TerminalFooterBlock(lines);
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
    public void testFooterBlockRejectsInvalidLineLists() {
        TerminalFooterBlock nullBlock = new TerminalFooterBlock(null);
        assertTrue(nullBlock.getLines().isEmpty());
        assertEquals(0, nullBlock.getVisibleWidth());

        TerminalFooterBlock emptyBlock = new TerminalFooterBlock(new ArrayList<>());
        assertTrue(emptyBlock.getLines().isEmpty());

        List<TerminalFooterLine> linesWithNull = new ArrayList<>();
        linesWithNull.add(buildFooterLine("row"));
        linesWithNull.add(null);

        TerminalFooterBlock nullElementBlock = new TerminalFooterBlock(linesWithNull);
        assertTrue(nullElementBlock.getLines().isEmpty());
    }

    @Test
    public void testFooterBlockExposesOrderedUnmodifiableLinesAndMaxWidth() {
        TerminalFooterBlock footerBlock = buildFooterBlock(3);

        assertEquals(3, footerBlock.getLines().size());
        assertEquals("progress-row-1", footerBlock.getLines().get(0).getColoredText());
        assertEquals("progress-row-3", footerBlock.getLines().get(2).getColoredText());
        assertEquals(80, footerBlock.getVisibleWidth());

        assertThrows(UnsupportedOperationException.class, new Executable() {
            @Override
            public void execute() {
                footerBlock.getLines().add(buildFooterLine("extra"));
            }
        });
    }

    @Test
    public void testFooterBlockDrawsRowsRootToLeafAndEraseCountsAllRows() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture);

        ConsoleControllerModule consoleController = new ConsoleControllerModule(originalOut, new PrintStream(new ByteArrayOutputStream()), new ByteArrayInputStream(new byte[0]), 80);

        TerminalInputStreamModule terminalInputStream = consoleController.fetchTerminalInputStream();
        terminalInputStream.setFooterBlock(buildFooterBlock(3));

        terminalInputStream.repaintFooterUnderLock();

        String output = new String(outputCapture.toByteArray(), StandardCharsets.UTF_8);
        assertEquals("progress-row-1\nprogress-row-2\nprogress-row-3", output);
        assertTrue(terminalInputStream.fetchFooterBlockDrawn());

        outputCapture.reset();
        terminalInputStream.eraseFooter();

        // the cursor rests on the last of three progress rows, so the erase
        // moves two rows up and clears downward
        String eraseOutput = new String(outputCapture.toByteArray(), StandardCharsets.UTF_8);
        assertEquals("\r" + "\u001B[" + "2A" + "\u001B[" + "J", eraseOutput);
        assertFalse(terminalInputStream.fetchFooterBlockDrawn());
    }

    @Test
    public void testSingleRowBlockKeepsSingleLineEraseGeometry() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture);

        ConsoleControllerModule consoleController = new ConsoleControllerModule(originalOut, new PrintStream(new ByteArrayOutputStream()), new ByteArrayInputStream(new byte[0]), 80);

        TerminalInputStreamModule terminalInputStream = consoleController.fetchTerminalInputStream();
        terminalInputStream.setFooterBlock(buildFooterBlock(1));

        terminalInputStream.repaintFooterUnderLock();

        String output = new String(outputCapture.toByteArray(), StandardCharsets.UTF_8);
        assertEquals("progress-row-1", output);

        outputCapture.reset();
        terminalInputStream.eraseFooter();

        // one progress row: the cursor already rests on it, no row-up move
        String eraseOutput = new String(outputCapture.toByteArray(), StandardCharsets.UTF_8);
        assertEquals("\r" + "\u001B[" + "J", eraseOutput);
    }

    @Test
    public void testNullBlockFallsBackToSingleConsoleFooterLine() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture);

        ConsoleControllerModule consoleController = new ConsoleControllerModule(originalOut, new PrintStream(new ByteArrayOutputStream()), new ByteArrayInputStream(new byte[0]), 80);

        TerminalFooterLine footerLine = buildFooterLine("single-progress-row");
        consoleController.renderFooterLine(footerLine);

        TerminalInputStreamModule terminalInputStream = consoleController.fetchTerminalInputStream();
        outputCapture.reset();

        terminalInputStream.repaintFooterUnderLock();

        String output = new String(outputCapture.toByteArray(), StandardCharsets.UTF_8);
        assertTrue(output.endsWith("single-progress-row"));
        assertFalse(output.contains("\n"));
    }

    @Test
    public void testInputSubmissionEraseMovesUpAcrossAllProgressRows() throws Exception {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture, true, "UTF-8");

        PipedInputStream pipedInput = new PipedInputStream();
        PipedOutputStream pipedOutput = new PipedOutputStream(pipedInput);

        ConsoleControllerModule consoleController = new ConsoleControllerModule(originalOut, new PrintStream(new ByteArrayOutputStream()), pipedInput, 80);

        TerminalInputStreamModule terminalInputStream = consoleController.fetchTerminalInputStream();
        terminalInputStream.setFooterBlock(buildFooterBlock(3));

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

        // the composite frame draws three progress rows above the input row
        assertTrue(awaitOutput(outputCapture, "progress-row-3\n> ", 2000));

        pipedOutput.write("\n".getBytes(StandardCharsets.UTF_8));
        pipedOutput.flush();

        assertTrue(awaitOutput(outputCapture, "> \n", 2000));
        readerThread.join(2000);

        String output;
        synchronized (outputCapture) {
            output = new String(outputCapture.toByteArray(), StandardCharsets.UTF_8);
        }

        // the input row sits below three progress rows, so the erase moves
        // three rows up from the cursor before clearing downward
        assertTrue(output.contains("\r" + "\u001B[" + "3A" + "\u001B[" + "J"));

        pipedOutput.close();
        pipedInput.close();
    }
}
