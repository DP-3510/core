package io.github.dp3510.core.tools.progress;
// java
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.terminal.tools.TerminalFooterBlock;
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.interfaces.logging.LxLogSinkInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class TransientProgressFooterControllerModuleTest {

    private static final String FOOTER_ERASE_SEQUENCE = "\r\u001B[K";

    // SUPPORT
    private TerminalFooterLine buildPercentLine(
        int percent,
        TerminalProgressStatus status,
        boolean interrupted
    ) {
        TerminalProgressState state = new TerminalProgressState("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, percent, 0, 0, 0, status, interrupted, 1, System.nanoTime(), null, -1, 0, System.nanoTime());

        ProcessingResult<TerminalFooterLine> lineResult = new TerminalProgressLineBuilderModule().processing(state, 80);
        assertTrue(lineResult.getSuccess());
        return lineResult.getData();
    }

    private String buildExpectedFrame(
        TerminalFooterLine footerLine
    ) {
        int paddingWidth = footerLine.getAllocatedVisibleWidth() - footerLine.getVisibleWidth();
        return "\r" + footerLine.getColoredText() + io.github.dp3510.core.TestSupport.repeatChars(' ', paddingWidth) + "\r";
    }

    private TerminalFooterBlock buildFooterBlock(
        TerminalFooterLine... footerLines
    ) {
        List<TerminalFooterLine> lines = new ArrayList<>();
        for (int i = 0; i < footerLines.length; i++)
            lines.add(footerLines[i]);

        return new TerminalFooterBlock(lines);
    }

    private String buildExpectedBlockBody(
        TerminalFooterBlock footerBlock
    ) {
        int blockWidth = footerBlock.getVisibleWidth();
        StringBuilder bodyBuilder = new StringBuilder();

        for (int i = 0; i < footerBlock.getLines().size(); i++) {
            if (i > 0)
                bodyBuilder.append("\r\n");

            TerminalFooterLine footerLine = footerBlock.getLines().get(i);
            int paddingWidth = Math.max(0, blockWidth - footerLine.getVisibleWidth());
            bodyBuilder.append(footerLine.getColoredText());
            bodyBuilder.append(io.github.dp3510.core.TestSupport.repeatChars(' ', paddingWidth));
        }

        return bodyBuilder.toString();
    }

    private String buildExpectedBlockFrame(
        TerminalFooterBlock footerBlock
    ) {
        return "\r" + buildExpectedBlockBody(footerBlock) + "\r";
    }

    // a same-geometry repaint of a multi-row footer climbs from the last
    // footer row back to the first one before the body is painted again
    private String buildExpectedBlockRepaintFrame(
        TerminalFooterBlock footerBlock
    ) {
        int rowCount = footerBlock.getLines().size();
        String climbSequence = rowCount > 1 ? String.format("\u001B[%dA", rowCount - 1) : "";

        return "\r" + climbSequence + buildExpectedBlockBody(footerBlock) + "\r";
    }

    private String buildExpectedBlockEraseSequence(
        int rowCount
    ) {
        if (rowCount <= 1)
            return FOOTER_ERASE_SEQUENCE;

        return "\r" + String.format("\u001B[%dA", rowCount - 1) + "\u001B[J";
    }

    private String fetchOutput(
        ByteArrayOutputStream capturedBytes
    ) {
        return new String(capturedBytes.toByteArray(), StandardCharsets.UTF_8);
    }

    // TESTS
    @Test
    public void testFooterFrameSpansAllocatedLineWidth() {
        ByteArrayOutputStream capturedBytes = new ByteArrayOutputStream();
        PrintStream consoleStream = new PrintStream(capturedBytes);

        TransientProgressFooterControllerModule controller = new TransientProgressFooterControllerModule(consoleStream);

        TerminalFooterLine footerLine = buildPercentLine(38, TerminalProgressStatus.RUNNING, false);
        assertEquals(79, footerLine.getAllocatedVisibleWidth());
        assertEquals(79, footerLine.getPlainText().length());

        assertTrue(controller.render(footerLine).getSuccess());

        String frame = fetchOutput(capturedBytes);
        String expectedFrame = "\r" + footerLine.getColoredText() + "\r";

        // the footer body is already padded to the allocated line width, so the
        // controller adds no extra padding
        assertEquals(expectedFrame, frame);
        assertEquals(footerLine.getPlainText(), io.github.dp3510.core.TestSupport.stripAnsiSequences(footerLine.getColoredText()));

        assertTrue(controller.commit().getSuccess());
    }

    @Test
    public void testNewlineAppWriteErasesFooterWritesLogAndRedrawsFooter() {
        ByteArrayOutputStream capturedBytes = new ByteArrayOutputStream();
        PrintStream consoleStream = new PrintStream(capturedBytes);

        TransientProgressFooterControllerModule controller = new TransientProgressFooterControllerModule(consoleStream);

        TerminalFooterLine footerLine = buildPercentLine(38, TerminalProgressStatus.RUNNING, false);
        assertTrue(controller.render(footerLine).getSuccess());
        assertTrue(controller.fetchFooterVisible());

        PrintStream appStream = controller.fetchWrappedStream();
        assertNotNull(appStream);
        appStream.println("log line");

        String expectedFrame = buildExpectedFrame(footerLine);
        String expectedOutput = expectedFrame + FOOTER_ERASE_SEQUENCE + "log line\n" + expectedFrame;

        assertEquals(expectedOutput, fetchOutput(capturedBytes));
        assertTrue(controller.fetchFooterVisible());
        assertTrue(controller.fetchCursorAtLineStart());

        assertTrue(controller.commit().getSuccess());
    }

    @Test
    public void testPartialAppWriteKeepsFooterHiddenUntilNewline() {
        ByteArrayOutputStream capturedBytes = new ByteArrayOutputStream();
        PrintStream consoleStream = new PrintStream(capturedBytes);

        TransientProgressFooterControllerModule controller = new TransientProgressFooterControllerModule(consoleStream);

        TerminalFooterLine footerLine = buildPercentLine(38, TerminalProgressStatus.RUNNING, false);
        controller.render(footerLine);

        PrintStream appStream = controller.fetchWrappedStream();
        appStream.print("partial");

        String expectedFrame = buildExpectedFrame(footerLine);
        assertEquals(expectedFrame + FOOTER_ERASE_SEQUENCE + "partial", fetchOutput(capturedBytes));
        assertFalse(controller.fetchFooterVisible());
        assertFalse(controller.fetchCursorAtLineStart());

        appStream.print("rest\n");

        assertEquals(expectedFrame + FOOTER_ERASE_SEQUENCE + "partial" + "rest\n" + expectedFrame, fetchOutput(capturedBytes));
        assertTrue(controller.fetchFooterVisible());

        assertTrue(controller.commit().getSuccess());
    }

    @Test
    public void testFrameRenderDuringPartialAppLineIsSkippedWithoutBytes() {
        ByteArrayOutputStream capturedBytes = new ByteArrayOutputStream();
        PrintStream consoleStream = new PrintStream(capturedBytes);

        TransientProgressFooterControllerModule controller = new TransientProgressFooterControllerModule(consoleStream);

        TerminalFooterLine firstLine = buildPercentLine(38, TerminalProgressStatus.RUNNING, false);
        controller.render(firstLine);

        PrintStream appStream = controller.fetchWrappedStream();
        appStream.print("partial");

        TerminalFooterLine secondLine = buildPercentLine(76, TerminalProgressStatus.RUNNING, false);
        ProcessingResult<Boolean> renderResult = controller.render(secondLine);

        // the frame is skipped: no newline and no frame are injected mid-line
        assertTrue(renderResult.getSuccess());
        assertFalse(renderResult.getData());
        assertFalse(controller.fetchFooterVisible());
        assertFalse(controller.fetchCursorAtLineStart());

        String firstFrame = buildExpectedFrame(firstLine);
        assertEquals(firstFrame + FOOTER_ERASE_SEQUENCE + "partial", fetchOutput(capturedBytes));

        // the app write newline repaints the last footer body
        appStream.print("rest\n");

        assertEquals(firstFrame + FOOTER_ERASE_SEQUENCE + "partial" + "rest\n" + firstFrame, fetchOutput(capturedBytes));
        assertTrue(controller.fetchFooterVisible());
        assertTrue(controller.fetchCursorAtLineStart());

        // a render at line start draws the new frame normally
        assertTrue(controller.render(secondLine).getSuccess());
        assertTrue(controller.fetchFooterVisible());
        assertEquals(firstFrame + FOOTER_ERASE_SEQUENCE + "partial" + "rest\n" + firstFrame + buildExpectedFrame(secondLine), fetchOutput(capturedBytes));

        assertTrue(controller.commit().getSuccess());
    }

    @Test
    public void testFooterBodyIsRedrawnOnEveryNewlineTerminatedWrite() {
        ByteArrayOutputStream capturedBytes = new ByteArrayOutputStream();
        PrintStream consoleStream = new PrintStream(capturedBytes);

        TransientProgressFooterControllerModule controller = new TransientProgressFooterControllerModule(consoleStream);

        TerminalFooterLine footerLine = buildPercentLine(38, TerminalProgressStatus.RUNNING, false);
        controller.render(footerLine);

        PrintStream appStream = controller.fetchWrappedStream();
        appStream.println("first");
        appStream.println("second");

        String expectedFrame = buildExpectedFrame(footerLine);
        String expectedOutput = expectedFrame
            + FOOTER_ERASE_SEQUENCE + "first\n" + expectedFrame
            + FOOTER_ERASE_SEQUENCE + "second\n" + expectedFrame;

        assertEquals(expectedOutput, fetchOutput(capturedBytes));

        assertTrue(controller.commit().getSuccess());
    }

    @Test
    public void testErrStreamWriteErasesFooterAndRedrawsLikeOutWrite() {
        ByteArrayOutputStream outCapture = new ByteArrayOutputStream();
        ByteArrayOutputStream errCapture = new ByteArrayOutputStream();
        PrintStream consoleOut = new PrintStream(outCapture);
        PrintStream consoleErr = new PrintStream(errCapture);

        TransientProgressFooterControllerModule controller = new TransientProgressFooterControllerModule(consoleOut, consoleErr);

        TerminalFooterLine footerLine = buildPercentLine(38, TerminalProgressStatus.RUNNING, false);
        assertTrue(controller.render(footerLine).getSuccess());

        PrintStream errStream = controller.fetchWrappedErrStream();
        assertNotNull(errStream);
        errStream.println("error line");

        String expectedFrame = buildExpectedFrame(footerLine);

        // the err write went through the same footer protocol on its own stream
        assertEquals(FOOTER_ERASE_SEQUENCE + "error line\n" + expectedFrame, new String(errCapture.toByteArray(), StandardCharsets.UTF_8));
        // the out stream only holds the original frame
        assertEquals(expectedFrame, new String(outCapture.toByteArray(), StandardCharsets.UTF_8));
        assertTrue(controller.fetchFooterVisible());

        assertTrue(controller.commit().getSuccess());
    }

    @Test
    public void testOutAndErrStreamsShareOneCursorState() {
        ByteArrayOutputStream outCapture = new ByteArrayOutputStream();
        ByteArrayOutputStream errCapture = new ByteArrayOutputStream();
        PrintStream consoleOut = new PrintStream(outCapture);
        PrintStream consoleErr = new PrintStream(errCapture);

        TransientProgressFooterControllerModule controller = new TransientProgressFooterControllerModule(consoleOut, consoleErr);

        TerminalFooterLine footerLine = buildPercentLine(38, TerminalProgressStatus.RUNNING, false);
        controller.render(footerLine);

        // a partial out write hides the footer; the err write continues the same
        // physical line and its newline redraws the footer for both streams
        controller.fetchWrappedStream().print("partial");
        controller.fetchWrappedErrStream().println("done");

        String expectedFrame = buildExpectedFrame(footerLine);

        assertEquals(expectedFrame + FOOTER_ERASE_SEQUENCE + "partial", new String(outCapture.toByteArray(), StandardCharsets.UTF_8));
        assertEquals("done\n" + expectedFrame, new String(errCapture.toByteArray(), StandardCharsets.UTF_8));
        assertTrue(controller.fetchFooterVisible());
        assertTrue(controller.fetchCursorAtLineStart());

        assertTrue(controller.commit().getSuccess());
    }

    @Test
    public void testCommitErasesFooterAndRestoresSystemOut() {
        PrintStream previousOut = System.out;
        PrintStream previousErr = System.err;
        ByteArrayOutputStream capturedBytes = new ByteArrayOutputStream();
        PrintStream consoleStream = new PrintStream(capturedBytes);
        StringBuilder logCapture = new StringBuilder();

        LogOutputModule.getInstance().setSink(new LxLogSinkInt() {
            @Override
            public void print(
                String output,
                boolean errorStream
            ) {
                synchronized (logCapture) {
                    logCapture.append(output);
                    logCapture.append('\n');
                }
            }
        });

        // quiesce the async console channel before swapping System.out —
        // a line enqueued by an earlier test must not flush into the
        // capture window (awaitConsoleAsyncDrained test seam)
        LogOutputModule.getInstance().awaitConsoleAsyncDrained();

        System.setOut(consoleStream);

        TransientProgressFooterControllerModule controller = new TransientProgressFooterControllerModule(consoleStream);

        try {
            TerminalFooterLine footerLine = buildPercentLine(38, TerminalProgressStatus.RUNNING, false);
            assertTrue(controller.render(footerLine).getSuccess());

            // the console output streams are wrapped for the session lifetime
            assertNotSame(consoleStream, System.out);
            assertNotSame(previousErr, System.err);

            System.out.println("app log");
            System.err.println("app error");

            ProcessingResult<Boolean> commitResult = controller.commit();
            assertTrue(commitResult.getSuccess());

            // the original streams are restored so the console controller never wraps a wrapper
            assertSame(consoleStream, System.out);
            assertSame(previousErr, System.err);
            assertTrue(controller.fetchSessionCommitted());
            assertFalse(controller.fetchFooterVisible());

            String expectedFrame = buildExpectedFrame(footerLine);
            String expectedOutput = expectedFrame
                + FOOTER_ERASE_SEQUENCE + "app log\n" + expectedFrame
                + FOOTER_ERASE_SEQUENCE;

            assertEquals(expectedOutput, fetchOutput(capturedBytes));
        }
        finally {
            controller.commit();
            System.setOut(previousOut);
            System.setErr(previousErr);
            LogOutputModule.getInstance().resetSink();
        }
    }

    @Test
    public void testCommitTerminatesPartialAppLineBeforeRestoring() {
        PrintStream previousOut = System.out;
        PrintStream previousErr = System.err;
        ByteArrayOutputStream capturedBytes = new ByteArrayOutputStream();
        PrintStream consoleStream = new PrintStream(capturedBytes);
        StringBuilder logCapture = new StringBuilder();

        LogOutputModule.getInstance().setSink(new LxLogSinkInt() {
            @Override
            public void print(
                String output,
                boolean errorStream
            ) {
                synchronized (logCapture) {
                    logCapture.append(output);
                    logCapture.append('\n');
                }
            }
        });

        // quiesce the async console channel before swapping System.out —
        // a line enqueued by an earlier test must not flush into the
        // capture window (awaitConsoleAsyncDrained test seam)
        LogOutputModule.getInstance().awaitConsoleAsyncDrained();

        System.setOut(consoleStream);

        TransientProgressFooterControllerModule controller = new TransientProgressFooterControllerModule(consoleStream);

        try {
            TerminalFooterLine footerLine = buildPercentLine(38, TerminalProgressStatus.RUNNING, false);
            controller.render(footerLine);

            System.out.print("partial");

            assertTrue(controller.commit().getSuccess());
            assertSame(consoleStream, System.out);

            String expectedFrame = buildExpectedFrame(footerLine);
            String expectedOutput = expectedFrame
                + FOOTER_ERASE_SEQUENCE + "partial" + "\n";

            assertEquals(expectedOutput, fetchOutput(capturedBytes));
        }
        finally {
            controller.commit();
            System.setOut(previousOut);
            System.setErr(previousErr);
            LogOutputModule.getInstance().resetSink();
        }
    }

    @Test
    public void testSecondSystemOutInstallIsRejectedWhileSessionIsActive() {
        PrintStream previousOut = System.out;
        PrintStream previousErr = System.err;
        ByteArrayOutputStream capturedBytes = new ByteArrayOutputStream();
        PrintStream consoleStream = new PrintStream(capturedBytes);
        StringBuilder logCapture = new StringBuilder();

        LogOutputModule.getInstance().setSink(new LxLogSinkInt() {
            @Override
            public void print(
                String output,
                boolean errorStream
            ) {
                synchronized (logCapture) {
                    logCapture.append(output);
                    logCapture.append('\n');
                }
            }
        });

        // quiesce the async console channel before swapping System.out —
        // a line enqueued by an earlier test must not flush into the
        // capture window (awaitConsoleAsyncDrained test seam)
        LogOutputModule.getInstance().awaitConsoleAsyncDrained();

        System.setOut(consoleStream);

        TransientProgressFooterControllerModule firstController = new TransientProgressFooterControllerModule(consoleStream);
        TransientProgressFooterControllerModule secondController = new TransientProgressFooterControllerModule(consoleStream);

        try {
            TerminalFooterLine footerLine = buildPercentLine(38, TerminalProgressStatus.RUNNING, false);
            assertTrue(firstController.render(footerLine).getSuccess());

            // a second controller that still sees the original stream must not
            // double-wrap the console output stream
            ProcessingResult<Boolean> secondRenderResult = secondController.render(footerLine);
            assertFalse(secondRenderResult.getSuccess());
            assertSame(firstController.fetchWrappedStream(), System.out);

            assertTrue(firstController.commit().getSuccess());
            assertSame(consoleStream, System.out);
        }
        finally {
            firstController.commit();
            secondController.commit();
            System.setOut(previousOut);
            System.setErr(previousErr);
            LogOutputModule.getInstance().resetSink();
        }
    }

    @Test
    public void testCommitWithoutRenderIsInactiveAndWritesNothing() {
        ByteArrayOutputStream capturedBytes = new ByteArrayOutputStream();
        PrintStream consoleStream = new PrintStream(capturedBytes);

        TransientProgressFooterControllerModule controller = new TransientProgressFooterControllerModule(consoleStream);

        ProcessingResult<Boolean> commitResult = controller.commit();

        assertTrue(commitResult.getSuccess());
        assertFalse(commitResult.getData());
        assertEquals(0, capturedBytes.toByteArray().length);
        assertFalse(controller.fetchSessionCommitted());
    }

    @Test
    public void testNullFooterLineIsRejected() {
        ByteArrayOutputStream capturedBytes = new ByteArrayOutputStream();
        PrintStream consoleStream = new PrintStream(capturedBytes);

        TransientProgressFooterControllerModule controller = new TransientProgressFooterControllerModule(consoleStream);

        assertFalse(controller.render(null).getSuccess());
        assertEquals(0, capturedBytes.toByteArray().length);
    }

    @Test
    public void testFramesBypassTheAppWriteWrapper() {
        ByteArrayOutputStream capturedBytes = new ByteArrayOutputStream();
        PrintStream consoleStream = new PrintStream(capturedBytes);

        TransientProgressFooterControllerModule controller = new TransientProgressFooterControllerModule(consoleStream);

        TerminalFooterLine footerLine = buildPercentLine(38, TerminalProgressStatus.RUNNING, false);
        controller.render(footerLine);
        controller.render(buildPercentLine(76, TerminalProgressStatus.RUNNING, false));

        String output = fetchOutput(capturedBytes);
        String expectedFrame = buildExpectedFrame(footerLine);

        // both frames were written in place without any app-write erase sequences
        assertEquals(expectedFrame + buildExpectedFrame(buildPercentLine(76, TerminalProgressStatus.RUNNING, false)), output);
        assertFalse(output.contains(FOOTER_ERASE_SEQUENCE));

        assertTrue(controller.commit().getSuccess());
    }

    @Test
    public void testFooterBlockRendersAllRowsRootToLeaf() {
        ByteArrayOutputStream capturedBytes = new ByteArrayOutputStream();
        PrintStream consoleStream = new PrintStream(capturedBytes);

        TransientProgressFooterControllerModule controller = new TransientProgressFooterControllerModule(consoleStream);

        TerminalFooterLine rootLine = buildPercentLine(38, TerminalProgressStatus.RUNNING, false);
        TerminalFooterLine middleLine = buildPercentLine(76, TerminalProgressStatus.RUNNING, false);
        TerminalFooterLine leafLine = buildPercentLine(12, TerminalProgressStatus.RUNNING, false);
        TerminalFooterBlock footerBlock = buildFooterBlock(rootLine, middleLine, leafLine);

        assertTrue(controller.renderFooterBlock(footerBlock).getSuccess());
        assertTrue(controller.fetchFooterVisible());

        // the frame is one write: carriage return, rows joined by CR/LF pairs,
        // trailing carriage return; every row is padded to the block width
        assertEquals(buildExpectedBlockFrame(footerBlock), fetchOutput(capturedBytes));

        assertTrue(controller.commit().getSuccess());
    }

    @Test
    public void testCommitErasesAllFooterBlockRows() {
        ByteArrayOutputStream capturedBytes = new ByteArrayOutputStream();
        PrintStream consoleStream = new PrintStream(capturedBytes);

        TransientProgressFooterControllerModule controller = new TransientProgressFooterControllerModule(consoleStream);

        TerminalFooterBlock footerBlock = buildFooterBlock(
            buildPercentLine(38, TerminalProgressStatus.RUNNING, false),
            buildPercentLine(76, TerminalProgressStatus.RUNNING, false),
            buildPercentLine(12, TerminalProgressStatus.RUNNING, false)
        );

        assertTrue(controller.renderFooterBlock(footerBlock).getSuccess());
        assertTrue(controller.commit().getSuccess());

        // the commit erase climbs from the last footer row to the first one and
        // clears everything below it
        String expectedOutput = buildExpectedBlockFrame(footerBlock) + buildExpectedBlockEraseSequence(3);
        assertEquals(expectedOutput, fetchOutput(capturedBytes));
        assertFalse(controller.fetchFooterVisible());
        assertTrue(controller.fetchSessionCommitted());
    }

    @Test
    public void testAppWriteWithFooterBlockErasesAndRedrawsAllRows() {
        ByteArrayOutputStream capturedBytes = new ByteArrayOutputStream();
        PrintStream consoleStream = new PrintStream(capturedBytes);

        TransientProgressFooterControllerModule controller = new TransientProgressFooterControllerModule(consoleStream);

        TerminalFooterBlock footerBlock = buildFooterBlock(
            buildPercentLine(38, TerminalProgressStatus.RUNNING, false),
            buildPercentLine(76, TerminalProgressStatus.RUNNING, false)
        );

        assertTrue(controller.renderFooterBlock(footerBlock).getSuccess());

        PrintStream appStream = controller.fetchWrappedStream();
        assertNotNull(appStream);
        appStream.println("log line");

        String expectedFrame = buildExpectedBlockFrame(footerBlock);
        String expectedErase = buildExpectedBlockEraseSequence(2);
        String expectedOutput = expectedFrame + expectedErase + "log line\n" + expectedFrame;

        assertEquals(expectedOutput, fetchOutput(capturedBytes));
        assertTrue(controller.fetchFooterVisible());
        assertTrue(controller.fetchCursorAtLineStart());

        assertTrue(controller.commit().getSuccess());
    }

    @Test
    public void testMidLineAppOutputSkipsFooterBlockFrameAndRedrawsLastBody() {
        ByteArrayOutputStream capturedBytes = new ByteArrayOutputStream();
        PrintStream consoleStream = new PrintStream(capturedBytes);

        TransientProgressFooterControllerModule controller = new TransientProgressFooterControllerModule(consoleStream);

        TerminalFooterBlock firstBlock = buildFooterBlock(
            buildPercentLine(38, TerminalProgressStatus.RUNNING, false),
            buildPercentLine(76, TerminalProgressStatus.RUNNING, false)
        );
        assertTrue(controller.renderFooterBlock(firstBlock).getSuccess());

        PrintStream appStream = controller.fetchWrappedStream();
        appStream.print("partial");

        TerminalFooterBlock secondBlock = buildFooterBlock(
            buildPercentLine(12, TerminalProgressStatus.RUNNING, false),
            buildPercentLine(64, TerminalProgressStatus.RUNNING, false),
            buildPercentLine(90, TerminalProgressStatus.RUNNING, false)
        );
        ProcessingResult<Boolean> renderResult = controller.renderFooterBlock(secondBlock);

        // the frame is skipped: no newline and no frame are injected mid-line,
        // and the last footer body is kept intact for the redraw
        assertTrue(renderResult.getSuccess());
        assertFalse(renderResult.getData());
        assertFalse(controller.fetchFooterVisible());
        assertFalse(controller.fetchCursorAtLineStart());

        String firstFrame = buildExpectedBlockFrame(firstBlock);
        assertEquals(firstFrame + buildExpectedBlockEraseSequence(2) + "partial", fetchOutput(capturedBytes));

        // the app write newline repaints the last footer body
        appStream.print("rest\n");

        assertEquals(firstFrame + buildExpectedBlockEraseSequence(2) + "partial" + "rest\n" + firstFrame, fetchOutput(capturedBytes));
        assertTrue(controller.fetchFooterVisible());
        assertTrue(controller.fetchCursorAtLineStart());

        assertTrue(controller.commit().getSuccess());
    }

    @Test
    public void testShrinkingFooterBlockErasesStaleRowsBeforeRedraw() {
        ByteArrayOutputStream capturedBytes = new ByteArrayOutputStream();
        PrintStream consoleStream = new PrintStream(capturedBytes);

        TransientProgressFooterControllerModule controller = new TransientProgressFooterControllerModule(consoleStream);

        TerminalFooterBlock threeRowBlock = buildFooterBlock(
            buildPercentLine(38, TerminalProgressStatus.RUNNING, false),
            buildPercentLine(76, TerminalProgressStatus.RUNNING, false),
            buildPercentLine(12, TerminalProgressStatus.RUNNING, false)
        );
        assertTrue(controller.renderFooterBlock(threeRowBlock).getSuccess());

        // a child session completed: the block shrinks root->leaf, the two stale
        // rows must be erased before the single remaining row is painted
        TerminalFooterBlock oneRowBlock = buildFooterBlock(
            buildPercentLine(38, TerminalProgressStatus.RUNNING, false)
        );
        assertTrue(controller.renderFooterBlock(oneRowBlock).getSuccess());

        String expectedOutput = buildExpectedBlockFrame(threeRowBlock)
            + buildExpectedBlockEraseSequence(3)
            + buildExpectedBlockFrame(oneRowBlock);

        assertEquals(expectedOutput, fetchOutput(capturedBytes));
        assertTrue(controller.fetchFooterVisible());

        assertTrue(controller.commit().getSuccess());
    }

    @Test
    public void testSameGeometryFooterBlockRepaintWritesInPlace() {
        ByteArrayOutputStream capturedBytes = new ByteArrayOutputStream();
        PrintStream consoleStream = new PrintStream(capturedBytes);

        TransientProgressFooterControllerModule controller = new TransientProgressFooterControllerModule(consoleStream);

        TerminalFooterBlock firstBlock = buildFooterBlock(
            buildPercentLine(38, TerminalProgressStatus.RUNNING, false),
            buildPercentLine(76, TerminalProgressStatus.RUNNING, false),
            buildPercentLine(12, TerminalProgressStatus.RUNNING, false)
        );
        TerminalFooterBlock secondBlock = buildFooterBlock(
            buildPercentLine(50, TerminalProgressStatus.RUNNING, false),
            buildPercentLine(90, TerminalProgressStatus.RUNNING, false),
            buildPercentLine(24, TerminalProgressStatus.RUNNING, false)
        );

        assertTrue(controller.renderFooterBlock(firstBlock).getSuccess());
        assertTrue(controller.renderFooterBlock(secondBlock).getSuccess());

        // same height and width: the repaint goes straight over the old rows
        // with no erase sequence, but it must climb from the last footer row
        // back to the first one before the body is painted again
        String expectedOutput = buildExpectedBlockFrame(firstBlock) + buildExpectedBlockRepaintFrame(secondBlock);
        String actualOutput = fetchOutput(capturedBytes);
        assertEquals(expectedOutput, actualOutput);
        assertTrue(actualOutput.contains("\r\u001B[2A"));
        assertFalse(actualOutput.contains("\u001B[J"));

        assertTrue(controller.commit().getSuccess());
    }

    @Test
    public void testSameGeometryTwoRowFooterBlockRepaintClimbsOneRow() {
        ByteArrayOutputStream capturedBytes = new ByteArrayOutputStream();
        PrintStream consoleStream = new PrintStream(capturedBytes);

        TransientProgressFooterControllerModule controller = new TransientProgressFooterControllerModule(consoleStream);

        TerminalFooterBlock firstBlock = buildFooterBlock(
            buildPercentLine(38, TerminalProgressStatus.RUNNING, false),
            buildPercentLine(76, TerminalProgressStatus.RUNNING, false)
        );
        TerminalFooterBlock secondBlock = buildFooterBlock(
            buildPercentLine(50, TerminalProgressStatus.RUNNING, false),
            buildPercentLine(90, TerminalProgressStatus.RUNNING, false)
        );

        assertTrue(controller.renderFooterBlock(firstBlock).getSuccess());
        assertTrue(controller.renderFooterBlock(secondBlock).getSuccess());

        // a two-row footer climbs exactly one row before the repaint
        String expectedOutput = buildExpectedBlockFrame(firstBlock) + buildExpectedBlockRepaintFrame(secondBlock);
        String actualOutput = fetchOutput(capturedBytes);
        assertEquals(expectedOutput, actualOutput);
        assertTrue(actualOutput.contains("\r\u001B[1A"));

        assertTrue(controller.commit().getSuccess());
    }

    @Test
    public void testSingleLineRenderMatchesSingleRowBlockBytes() {
        ByteArrayOutputStream capturedBytes = new ByteArrayOutputStream();
        PrintStream consoleStream = new PrintStream(capturedBytes);

        TransientProgressFooterControllerModule controller = new TransientProgressFooterControllerModule(consoleStream);

        TerminalFooterLine footerLine = buildPercentLine(38, TerminalProgressStatus.RUNNING, false);
        TerminalFooterBlock singleRowBlock = buildFooterBlock(footerLine);

        assertTrue(controller.render(footerLine).getSuccess());
        assertTrue(controller.renderFooterBlock(singleRowBlock).getSuccess());

        // the single-line entry point delegates to the one-row block path, so
        // both frames are byte-identical
        String expectedFrame = buildExpectedBlockFrame(singleRowBlock);
        assertEquals(expectedFrame + expectedFrame, fetchOutput(capturedBytes));

        assertTrue(controller.commit().getSuccess());
    }

    @Test
    public void testNullFooterBlockIsRejected() {
        ByteArrayOutputStream capturedBytes = new ByteArrayOutputStream();
        PrintStream consoleStream = new PrintStream(capturedBytes);

        TransientProgressFooterControllerModule controller = new TransientProgressFooterControllerModule(consoleStream);

        assertFalse(controller.renderFooterBlock(null).getSuccess());
        assertEquals(0, capturedBytes.toByteArray().length);
    }
}
