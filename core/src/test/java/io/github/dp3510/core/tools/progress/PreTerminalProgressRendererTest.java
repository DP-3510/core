package io.github.dp3510.core.tools.progress;
// java
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class PreTerminalProgressRendererTest {

    // SUPPORT
    private TerminalFooterLine buildPercentLine(
        int percent,
        TerminalProgressStatus status,
        boolean interrupted,
        int terminalWidth
    ) {
        TerminalProgressState state = new TerminalProgressState("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, percent, 0, 0, 0, status, interrupted, 1, System.nanoTime(), null, -1, 0, System.nanoTime());

        ProcessingResult<TerminalFooterLine> lineResult = new TerminalProgressLineBuilder().processing(state, terminalWidth);
        assertTrue(lineResult.getSuccess());
        return lineResult.getData();
    }

    // TESTS
    @Test
    public void testDetachedConsoleWritesNothing() {
        ByteArrayOutputStream capturedBytes = new ByteArrayOutputStream();
        PrintStream targetStream = new PrintStream(capturedBytes);

        PreTerminalProgressRenderer renderer = new PreTerminalProgressRenderer(targetStream, false, 80);

        TerminalFooterLine footerLine = buildPercentLine(38, TerminalProgressStatus.RUNNING, false, 80);

        ProcessingResult<Boolean> renderResult = renderer.render(footerLine);
        assertTrue(renderResult.getSuccess());
        assertFalse(renderResult.getData());

        ProcessingResult<Boolean> commitResult = renderer.commitFinal(footerLine);
        assertTrue(commitResult.getSuccess());
        assertFalse(commitResult.getData());

        assertEquals(0, capturedBytes.toByteArray().length);
        assertFalse(renderer.isLive());
    }

    @Test
    public void testLiveRenderWritesCarriageReturnFrameWithoutNewline() {
        ByteArrayOutputStream capturedBytes = new ByteArrayOutputStream();
        PrintStream targetStream = new PrintStream(capturedBytes);

        PreTerminalProgressRenderer renderer = new PreTerminalProgressRenderer(targetStream, true, 80);

        TerminalFooterLine footerLine = buildPercentLine(38, TerminalProgressStatus.RUNNING, false, 80);

        ProcessingResult<Boolean> renderResult = renderer.render(footerLine);
        assertTrue(renderResult.getSuccess());
        assertTrue(renderResult.getData());

        String frame = new String(capturedBytes.toByteArray());
        assertTrue(frame.startsWith("\r"));
        assertTrue(frame.endsWith("\r"));
        assertFalse(frame.contains("\n"));
        assertTrue(frame.contains(footerLine.getColoredText()));
    }

    @Test
    public void testLiveRenderAcceptsCappedWidthLine() {
        ByteArrayOutputStream capturedBytes = new ByteArrayOutputStream();
        PrintStream targetStream = new PrintStream(capturedBytes);

        PreTerminalProgressRenderer renderer = new PreTerminalProgressRenderer(targetStream, true, 80);

        // the progress line is capped at one third of the renderer width
        TerminalFooterLine footerLine = buildPercentLine(38, TerminalProgressStatus.RUNNING, false, 80);
        assertEquals(26, footerLine.getAllocatedVisibleWidth());

        ProcessingResult<Boolean> renderResult = renderer.render(footerLine);
        assertTrue(renderResult.getSuccess());
        assertTrue(renderResult.getData());

        String frame = new String(capturedBytes.toByteArray());
        assertEquals("\r" + footerLine.getColoredText() + "\r", frame);
        assertEquals(26, io.github.dp3510.core.TestSupport.stripAnsiSequences(footerLine.getColoredText()).length());
    }

    @Test
    public void testLiveRenderPadsToAllocatedWidth() {
        ByteArrayOutputStream capturedBytes = new ByteArrayOutputStream();
        PrintStream targetStream = new PrintStream(capturedBytes);

        PreTerminalProgressRenderer renderer = new PreTerminalProgressRenderer(targetStream, true, 80);

        TerminalFooterLine footerLine = buildPercentLine(38, TerminalProgressStatus.RUNNING, false, 80);
        renderer.render(footerLine);

        String frame = new String(capturedBytes.toByteArray());

        int expectedPadding = footerLine.getAllocatedVisibleWidth() - footerLine.getVisibleWidth();
        String expectedFrame = "\r" + footerLine.getColoredText() + io.github.dp3510.core.TestSupport.repeatChars(' ', expectedPadding) + "\r";

        assertEquals(expectedFrame, frame);
    }

    @Test
    public void testLiveFramesContainNoCursorOrEraseSequences() {
        ByteArrayOutputStream capturedBytes = new ByteArrayOutputStream();
        PrintStream targetStream = new PrintStream(capturedBytes);

        PreTerminalProgressRenderer renderer = new PreTerminalProgressRenderer(targetStream, true, 80);

        TerminalFooterLine footerLine = buildPercentLine(38, TerminalProgressStatus.RUNNING, false, 80);
        renderer.render(footerLine);

        String frame = new String(capturedBytes.toByteArray());
        assertFalse(frame.matches("(?s).*\u001B\\[[0-9;]*[A-Z].*"), "pre-terminal frame must not contain cursor or erase sequences: " + frame);
    }

    @Test
    public void testCommitClearsTransientLineWithoutDuplicateFinalBar() {
        ByteArrayOutputStream capturedBytes = new ByteArrayOutputStream();
        PrintStream targetStream = new PrintStream(capturedBytes);

        PreTerminalProgressRenderer renderer = new PreTerminalProgressRenderer(targetStream, true, 80);

        TerminalFooterLine runningLine = buildPercentLine(38, TerminalProgressStatus.RUNNING, false, 80);
        renderer.render(runningLine);

        int bytesBeforeCommit = capturedBytes.toByteArray().length;

        TerminalFooterLine finalLine = buildPercentLine(100, TerminalProgressStatus.COMPLETED, false, 80);
        ProcessingResult<Boolean> commitResult = renderer.commitFinal(finalLine);

        assertTrue(commitResult.getSuccess());

        String commitOutput = new String(capturedBytes.toByteArray(), bytesBeforeCommit, capturedBytes.toByteArray().length - bytesBeforeCommit);
        assertEquals("\r\u001B[K", commitOutput);

        assertFalse(commitOutput.contains("#"));
        assertFalse(commitOutput.contains("%"));
        assertFalse(commitOutput.contains("\n"));
        assertFalse(commitOutput.contains(finalLine.getColoredText()));
    }

    @Test
    public void testRendererIsClosedAfterCommit() {
        ByteArrayOutputStream capturedBytes = new ByteArrayOutputStream();
        PrintStream targetStream = new PrintStream(capturedBytes);

        PreTerminalProgressRenderer renderer = new PreTerminalProgressRenderer(targetStream, true, 80);

        TerminalFooterLine footerLine = buildPercentLine(38, TerminalProgressStatus.RUNNING, false, 80);
        renderer.render(footerLine);
        renderer.commitFinal(footerLine);

        int bytesAfterCommit = capturedBytes.toByteArray().length;

        ProcessingResult<Boolean> renderAfterCommitResult = renderer.render(footerLine);
        assertTrue(renderAfterCommitResult.getSuccess());
        assertFalse(renderAfterCommitResult.getData());

        assertEquals(bytesAfterCommit, capturedBytes.toByteArray().length);
    }

    @Test
    public void testOversizedFooterLineIsRejectedWithoutWriting() {
        ByteArrayOutputStream capturedBytes = new ByteArrayOutputStream();
        PrintStream targetStream = new PrintStream(capturedBytes);

        PreTerminalProgressRenderer renderer = new PreTerminalProgressRenderer(targetStream, true, 40);

        TerminalFooterLine oversizedLine = buildPercentLine(38, TerminalProgressStatus.RUNNING, false, 200);

        ProcessingResult<Boolean> renderResult = renderer.render(oversizedLine);
        assertFalse(renderResult.getSuccess());
        assertEquals(0, capturedBytes.toByteArray().length);
    }

    @Test
    public void testInvalidFooterLineIsRejected() {
        ByteArrayOutputStream capturedBytes = new ByteArrayOutputStream();
        PrintStream targetStream = new PrintStream(capturedBytes);

        PreTerminalProgressRenderer renderer = new PreTerminalProgressRenderer(targetStream, true, 80);

        assertFalse(renderer.render(null).getSuccess());
        assertFalse(renderer.commitFinal(null).getSuccess());
        assertEquals(0, capturedBytes.toByteArray().length);
    }

    @Test
    public void testLiveCaptionIsEmittedAsPermanentScrollbackLine() {
        ByteArrayOutputStream capturedBytes = new ByteArrayOutputStream();
        PrintStream targetStream = new PrintStream(capturedBytes);

        PreTerminalProgressRenderer renderer = new PreTerminalProgressRenderer(targetStream, true, 80);

        String captionText = "loading market data";
        TerminalFooterLine captionLine = new TerminalFooterLine(captionText, captionText, captionText.length(), 80);

        ProcessingResult<Boolean> captionResult = renderer.renderCaption(captionLine);
        assertTrue(captionResult.getSuccess());
        assertTrue(captionResult.getData());

        // the caption becomes a permanent scrollback line above the transient footer
        String emitted = new String(capturedBytes.toByteArray());
        assertEquals(captionText + "\n", emitted);

        // the transient footer still renders below the caption
        TerminalFooterLine footerLine = buildPercentLine(38, TerminalProgressStatus.RUNNING, false, 80);
        assertTrue(renderer.render(footerLine).getSuccess());

        String frame = new String(capturedBytes.toByteArray());
        assertTrue(frame.contains(captionText + "\n"));
        assertTrue(frame.contains(footerLine.getColoredText()));

        // the caption has no live row to clear
        ProcessingResult<Boolean> clearResult = renderer.clearCaption();
        assertTrue(clearResult.getSuccess());
        assertFalse(clearResult.getData());
    }

    @Test
    public void testDetachedConsoleCaptionWritesNothing() {
        ByteArrayOutputStream capturedBytes = new ByteArrayOutputStream();
        PrintStream targetStream = new PrintStream(capturedBytes);

        PreTerminalProgressRenderer renderer = new PreTerminalProgressRenderer(targetStream, false, 80);

        String captionText = "loading market data";
        TerminalFooterLine captionLine = new TerminalFooterLine(captionText, captionText, captionText.length(), 80);

        ProcessingResult<Boolean> captionResult = renderer.renderCaption(captionLine);
        assertTrue(captionResult.getSuccess());
        assertFalse(captionResult.getData());
        assertEquals(0, capturedBytes.toByteArray().length);
    }

    @Test
    public void testWidthAndNameAccessors() {
        PreTerminalProgressRenderer renderer = new PreTerminalProgressRenderer(new PrintStream(new ByteArrayOutputStream()), true, 96);

        assertEquals(96, renderer.fetchTerminalWidth());
        assertEquals("pre-terminal-transient", renderer.fetchRendererName());
        assertTrue(renderer.isLive());
    }
}
