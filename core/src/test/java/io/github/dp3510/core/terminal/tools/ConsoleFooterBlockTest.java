package io.github.dp3510.core.terminal.tools;
// java
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class ConsoleFooterBlockTest {

    private Object scopedFooterOwner;
    private Object scopedFooterOwnerAlternate;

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
        cleanupController.commitFooterLine(buildFooterLine("cleanup"));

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

    private TerminalFooterBlock buildFooterBlock(
        String firstRowText,
        String secondRowText,
        String thirdRowText
    ) {
        List<TerminalFooterLine> lines = new ArrayList<>();
        lines.add(buildFooterLine(firstRowText));
        lines.add(buildFooterLine(secondRowText));
        lines.add(buildFooterLine(thirdRowText));

        return new TerminalFooterBlock(lines);
    }

    private ConsoleControllerModule newConsoleController(
        ByteArrayOutputStream outputCapture
    ) {
        return new ConsoleControllerModule(
            new PrintStream(outputCapture),
            new PrintStream(new ByteArrayOutputStream()),
            new ByteArrayInputStream(new byte[0]),
            80
        );
    }

    private void writeChunkString(
        ConsoleControllerModule consoleController,
        String chunk,
        PrintStream targetStream
    ) {
        byte[] chunkBytes = chunk.getBytes(StandardCharsets.UTF_8);
        consoleController.writeChunk(chunkBytes, 0, chunkBytes.length, targetStream);
    }

    // TESTS
    @Test
    public void testRenderFooterBlockDrawsRowsRootToLeaf() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        ConsoleControllerModule consoleController = newConsoleController(outputCapture);

        TerminalFooterBlock footerBlock = buildFooterBlock(3);
        ProcessingResult<Boolean> renderResult = consoleController.renderFooterBlock(footerBlock);

        assertTrue(renderResult.getSuccess());
        assertTrue(renderResult.getData());
        assertTrue(consoleController.fetchFooterLineActive());

        // the leaf line stays visible through the single-line getters
        assertEquals("progress-row-3", consoleController.fetchFooterLineColoredText());

        // the block is stored on the input stream so N rows draw root->leaf
        assertSame(footerBlock, consoleController.fetchTerminalInputStream().fetchFooterBlock());

        String output = new String(outputCapture.toByteArray(), StandardCharsets.UTF_8);
        assertEquals("progress-row-1\nprogress-row-2\nprogress-row-3", output);
    }

    @Test
    public void testRenderFooterBlockRepaintCountsAllRowsOnLogWrite() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture);
        ConsoleControllerModule consoleController = newConsoleController(outputCapture);

        consoleController.renderFooterBlock(buildFooterBlock(3));

        writeChunkString(consoleController, "log line\n", originalOut);

        String output = new String(outputCapture.toByteArray(), StandardCharsets.UTF_8);

        // the cursor rests on the last of three progress rows, so the erase
        // moves two rows up, clears downward, writes the log and redraws all rows
        String expectedOutput = "progress-row-1\nprogress-row-2\nprogress-row-3"
            + "\r" + "\u001B[" + "2A" + "\u001B[" + "J"
            + "log line\n"
            + "progress-row-1\nprogress-row-2\nprogress-row-3";
        assertEquals(expectedOutput, output);
    }

    @Test
    public void testCommitFooterBlockErasesRowsAndReleasesLease() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        ConsoleControllerModule consoleController = newConsoleController(outputCapture);

        Object footerOwner = new Object();
        Object nextOwner = new Object();
        this.scopedFooterOwner = footerOwner;
        this.scopedFooterOwnerAlternate = nextOwner;

        TerminalFooterBlock footerBlock = buildFooterBlock(3);
        assertTrue(consoleController.renderFooterBlock(footerBlock, footerOwner).getSuccess());
        assertTrue(consoleController.fetchFooterLineActive());

        ProcessingResult<Boolean> commitResult = consoleController.commitFooterBlock(footerBlock, footerOwner);

        assertTrue(commitResult.getSuccess());
        assertTrue(commitResult.getData());
        assertFalse(consoleController.fetchFooterLineActive());
        assertNull(consoleController.fetchFooterLineColoredText());
        assertNull(consoleController.fetchTerminalInputStream().fetchFooterBlock());

        String output = new String(outputCapture.toByteArray(), StandardCharsets.UTF_8);
        // three drawn rows erase two rows up from the cursor resting on the last row
        assertTrue(output.endsWith("\r" + "\u001B[" + "2A" + "\u001B[" + "J"));

        // the lease was released by the final commit, so the next session can take it
        assertTrue(consoleController.renderFooterBlock(buildFooterBlock(1), nextOwner).getSuccess());
        assertTrue(consoleController.commitFooterBlock(nextOwner).getSuccess());
        this.scopedFooterOwner = null;
        this.scopedFooterOwnerAlternate = null;
    }

    @Test
    public void testFooterBlockLeaseRejectsForeignOwner() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        ConsoleControllerModule consoleController = newConsoleController(outputCapture);

        Object firstOwner = new Object();
        Object secondOwner = new Object();
        this.scopedFooterOwner = firstOwner;
        this.scopedFooterOwnerAlternate = secondOwner;

        TerminalFooterBlock firstBlock = buildFooterBlock("first-row", "second-row", "third-row");
        assertTrue(consoleController.renderFooterBlock(firstBlock, firstOwner).getSuccess());
        assertTrue(consoleController.fetchFooterLineActive());

        TerminalFooterBlock secondBlock = buildFooterBlock("foreign-row-1", "foreign-row-2", "foreign-row-3");
        ProcessingResult<Boolean> foreignRenderResult = consoleController.renderFooterBlock(secondBlock, secondOwner);
        assertFalse(foreignRenderResult.getSuccess());
        assertEquals("third-row", consoleController.fetchFooterLineColoredText());

        // a foreign final commit must never clear the owning session's block
        ProcessingResult<Boolean> foreignCommitResult = consoleController.commitFooterBlock(secondBlock, secondOwner);
        assertFalse(foreignCommitResult.getSuccess());
        assertTrue(consoleController.fetchFooterLineActive());
        assertSame(firstBlock, consoleController.fetchTerminalInputStream().fetchFooterBlock());

        assertTrue(consoleController.commitFooterBlock(firstBlock, firstOwner).getSuccess());
        assertFalse(consoleController.fetchFooterLineActive());
        assertNull(consoleController.fetchTerminalInputStream().fetchFooterBlock());

        // the lease is released by the final commit, so the next session can take it
        assertTrue(consoleController.renderFooterBlock(secondBlock, secondOwner).getSuccess());
        assertTrue(consoleController.commitFooterBlock(secondBlock, secondOwner).getSuccess());
        this.scopedFooterOwner = null;
        this.scopedFooterOwnerAlternate = null;
    }

    @Test
    public void testSingleLineRenderDelegatesAsOneRowBlock() {
        ByteArrayOutputStream lineCapture = new ByteArrayOutputStream();
        ConsoleControllerModule lineController = newConsoleController(lineCapture);

        ByteArrayOutputStream blockCapture = new ByteArrayOutputStream();
        ConsoleControllerModule blockController = newConsoleController(blockCapture);

        TerminalFooterLine footerLine = buildFooterLine("single-progress-row");
        assertTrue(lineController.renderFooterLine(footerLine).getSuccess());

        List<TerminalFooterLine> lines = new ArrayList<>();
        lines.add(footerLine);
        assertTrue(blockController.renderFooterBlock(new TerminalFooterBlock(lines)).getSuccess());

        // the legacy single-line path and the explicit one-row block path emit
        // byte-identical output
        String lineOutput = new String(lineCapture.toByteArray(), StandardCharsets.UTF_8);
        String blockOutput = new String(blockCapture.toByteArray(), StandardCharsets.UTF_8);
        assertEquals(blockOutput, lineOutput);
        assertEquals("single-progress-row", lineOutput);

        // the single-line render stores a one-row block on the input stream
        TerminalFooterBlock storedBlock = lineController.fetchTerminalInputStream().fetchFooterBlock();
        assertNotNull(storedBlock);
        assertEquals(1, storedBlock.getLines().size());
        assertSame(footerLine, storedBlock.getLines().get(0));

        assertTrue(lineController.commitFooterLine(footerLine).getSuccess());
        assertFalse(lineController.fetchFooterLineActive());
        assertNull(lineController.fetchTerminalInputStream().fetchFooterBlock());

        assertTrue(blockController.commitFooterBlock(new TerminalFooterBlock(lines)).getSuccess());
        assertFalse(blockController.fetchFooterLineActive());
    }

    @Test
    public void testInvalidFooterBlockIsRejectedWithoutWriting() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        ConsoleControllerModule consoleController = newConsoleController(outputCapture);

        ProcessingResult<Boolean> nullBlockResult = consoleController.renderFooterBlock(null);
        assertFalse(nullBlockResult.getSuccess());

        // a block built from an invalid line list exposes no lines and is rejected
        TerminalFooterBlock emptyBlock = new TerminalFooterBlock(new ArrayList<>());
        ProcessingResult<Boolean> emptyBlockResult = consoleController.renderFooterBlock(emptyBlock);
        assertFalse(emptyBlockResult.getSuccess());

        // a block holding an over-wide line is rejected like an over-wide single line
        List<TerminalFooterLine> wideLines = new ArrayList<>();
        wideLines.add(buildFooterLine("this-row-is-way-too-wide-for-an-eighty-column-terminal-window"));
        TerminalFooterBlock wideBlock = new TerminalFooterBlock(wideLines);
        ConsoleControllerModule narrowController = new ConsoleControllerModule(
            new PrintStream(new ByteArrayOutputStream()),
            new PrintStream(new ByteArrayOutputStream()),
            new ByteArrayInputStream(new byte[0]),
            40
        );
        ProcessingResult<Boolean> wideBlockResult = narrowController.renderFooterBlock(wideBlock);
        assertFalse(wideBlockResult.getSuccess());
        assertFalse(narrowController.fetchFooterLineActive());

        assertEquals(0, outputCapture.toByteArray().length);
        assertFalse(consoleController.fetchFooterLineActive());
        assertNull(consoleController.fetchTerminalInputStream().fetchFooterBlock());
    }

    @Test
    public void testCommitFooterBlockWithInvalidArgsStillReleasesLease() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        ConsoleControllerModule consoleController = newConsoleController(outputCapture);

        Object footerOwner = new Object();
        Object nextOwner = new Object();
        this.scopedFooterOwner = footerOwner;
        this.scopedFooterOwnerAlternate = nextOwner;

        TerminalFooterBlock footerBlock = buildFooterBlock(2);
        assertTrue(consoleController.renderFooterBlock(footerBlock, footerOwner).getSuccess());

        // a final commit without a usable block must still deactivate the live frame
        // and release the lease so the console footer is never wedged
        ProcessingResult<Boolean> commitResult = consoleController.commitFooterBlock(null, footerOwner);
        assertFalse(commitResult.getSuccess());
        assertFalse(consoleController.fetchFooterLineActive());
        assertNull(consoleController.fetchTerminalInputStream().fetchFooterBlock());

        assertTrue(consoleController.renderFooterBlock(buildFooterBlock(1), nextOwner).getSuccess());
        assertTrue(consoleController.commitFooterBlock(nextOwner).getSuccess());
        this.scopedFooterOwner = null;
        this.scopedFooterOwnerAlternate = null;
    }

    @Test
    public void testCommitFooterBlockByOwnerOnlyDeactivatesStoredBlock() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        ConsoleControllerModule consoleController = newConsoleController(outputCapture);

        Object footerOwner = new Object();
        this.scopedFooterOwner = footerOwner;

        TerminalFooterBlock footerBlock = buildFooterBlock(2);
        assertTrue(consoleController.renderFooterBlock(footerBlock, footerOwner).getSuccess());

        ProcessingResult<Boolean> commitResult = consoleController.commitFooterBlock(footerOwner);

        assertTrue(commitResult.getSuccess());
        assertTrue(commitResult.getData());
        assertFalse(consoleController.fetchFooterLineActive());
        assertNull(consoleController.fetchTerminalInputStream().fetchFooterBlock());
        this.scopedFooterOwner = null;
    }
}
