package io.github.dp3510.core.tools.progress;
// java
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.tools.debugging.LogOutput;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class TransientProgressFooterControllerTest {

    private static final String FOOTER_ERASE_SEQUENCE = "\r\u001B[K";

    // SUPPORT
    private TerminalFooterLine buildPercentLine(
        int percent,
        TerminalProgressStatus status,
        boolean interrupted
    ) {
        TerminalProgressState state = new TerminalProgressState("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, percent, 0, 0, 0, status, interrupted, 1, System.nanoTime(), null, -1, 0, System.nanoTime());

        ProcessingResult<TerminalFooterLine> lineResult = new TerminalProgressLineBuilder().processing(state, 80);
        assertTrue(lineResult.getSuccess());
        return lineResult.getData();
    }

    private String buildExpectedFrame(
        TerminalFooterLine footerLine
    ) {
        int paddingWidth = footerLine.getAllocatedVisibleWidth() - footerLine.getVisibleWidth();
        return "\r" + footerLine.getColoredText() + io.github.dp3510.core.TestSupport.repeatChars(' ', paddingWidth) + "\r";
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

        TransientProgressFooterController controller = new TransientProgressFooterController(consoleStream);

        TerminalFooterLine footerLine = buildPercentLine(38, TerminalProgressStatus.RUNNING, false);
        assertEquals(26, footerLine.getAllocatedVisibleWidth());
        assertEquals(26, footerLine.getPlainText().length());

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

        TransientProgressFooterController controller = new TransientProgressFooterController(consoleStream);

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

        TransientProgressFooterController controller = new TransientProgressFooterController(consoleStream);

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

        TransientProgressFooterController controller = new TransientProgressFooterController(consoleStream);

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

        TransientProgressFooterController controller = new TransientProgressFooterController(consoleStream);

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

        TransientProgressFooterController controller = new TransientProgressFooterController(consoleOut, consoleErr);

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

        TransientProgressFooterController controller = new TransientProgressFooterController(consoleOut, consoleErr);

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

        LogOutput.setSink(new LogOutput.Sink() {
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

        System.setOut(consoleStream);

        TransientProgressFooterController controller = new TransientProgressFooterController(consoleStream);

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
            LogOutput.resetSink();
        }
    }

    @Test
    public void testCommitTerminatesPartialAppLineBeforeRestoring() {
        PrintStream previousOut = System.out;
        PrintStream previousErr = System.err;
        ByteArrayOutputStream capturedBytes = new ByteArrayOutputStream();
        PrintStream consoleStream = new PrintStream(capturedBytes);
        StringBuilder logCapture = new StringBuilder();

        LogOutput.setSink(new LogOutput.Sink() {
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

        System.setOut(consoleStream);

        TransientProgressFooterController controller = new TransientProgressFooterController(consoleStream);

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
            LogOutput.resetSink();
        }
    }

    @Test
    public void testSecondSystemOutInstallIsRejectedWhileSessionIsActive() {
        PrintStream previousOut = System.out;
        PrintStream previousErr = System.err;
        ByteArrayOutputStream capturedBytes = new ByteArrayOutputStream();
        PrintStream consoleStream = new PrintStream(capturedBytes);
        StringBuilder logCapture = new StringBuilder();

        LogOutput.setSink(new LogOutput.Sink() {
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

        System.setOut(consoleStream);

        TransientProgressFooterController firstController = new TransientProgressFooterController(consoleStream);
        TransientProgressFooterController secondController = new TransientProgressFooterController(consoleStream);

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
            LogOutput.resetSink();
        }
    }

    @Test
    public void testCommitWithoutRenderIsInactiveAndWritesNothing() {
        ByteArrayOutputStream capturedBytes = new ByteArrayOutputStream();
        PrintStream consoleStream = new PrintStream(capturedBytes);

        TransientProgressFooterController controller = new TransientProgressFooterController(consoleStream);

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

        TransientProgressFooterController controller = new TransientProgressFooterController(consoleStream);

        assertFalse(controller.render(null).getSuccess());
        assertEquals(0, capturedBytes.toByteArray().length);
    }

    @Test
    public void testFramesBypassTheAppWriteWrapper() {
        ByteArrayOutputStream capturedBytes = new ByteArrayOutputStream();
        PrintStream consoleStream = new PrintStream(capturedBytes);

        TransientProgressFooterController controller = new TransientProgressFooterController(consoleStream);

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
}
