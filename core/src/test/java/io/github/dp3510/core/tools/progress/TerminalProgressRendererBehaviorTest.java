package io.github.dp3510.core.tools.progress;
// java
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.terminal.tools.ConsoleController;
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class TerminalProgressRendererBehaviorTest {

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

    // TESTS
    @Test
    public void testSimpleRendererNeverWritesAndReportsNotLive() {
        SimpleTerminalProgressRenderer renderer = new SimpleTerminalProgressRenderer(80);

        TerminalFooterLine footerLine = buildPercentLine(38, TerminalProgressStatus.RUNNING, false);

        ProcessingResult<Boolean> renderResult = renderer.render(footerLine);
        assertTrue(renderResult.getSuccess());
        assertFalse(renderResult.getData());

        ProcessingResult<Boolean> commitResult = renderer.commitFinal(footerLine);
        assertTrue(commitResult.getSuccess());
        assertFalse(commitResult.getData());

        assertFalse(renderer.isLive());
        assertEquals("simple-state-only", renderer.fetchRendererName());
        assertEquals(80, renderer.fetchTerminalWidth());
    }

    @Test
    public void testSimpleRendererRejectsInvalidInput() {
        SimpleTerminalProgressRenderer renderer = new SimpleTerminalProgressRenderer(80);

        assertFalse(renderer.render(null).getSuccess());
        assertFalse(renderer.commitFinal(null).getSuccess());
    }

    @Test
    public void testInteractiveRendererDelegatesToConsoleController() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture);

        ConsoleController consoleController = new ConsoleController(originalOut, new PrintStream(new ByteArrayOutputStream()), new ByteArrayInputStream(new byte[0]));

        InteractiveTerminalProgressRenderer renderer = new InteractiveTerminalProgressRenderer(consoleController);

        assertTrue(renderer.isLive());
        assertEquals("interactive-footer", renderer.fetchRendererName());
        assertEquals(consoleController.fetchTerminalWidth(), renderer.fetchTerminalWidth());

        TerminalFooterLine footerLine = buildPercentLine(38, TerminalProgressStatus.RUNNING, false);

        ProcessingResult<Boolean> renderResult = renderer.render(footerLine);
        assertTrue(renderResult.getSuccess());
        assertTrue(consoleController.fetchFooterLineActive());

        ProcessingResult<Boolean> commitResult = renderer.commitFinal(footerLine);
        assertTrue(commitResult.getSuccess());
        assertFalse(consoleController.fetchFooterLineActive());
    }

    @Test
    public void testInteractiveRendererDelegatesCaptionToConsoleController() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture);

        ConsoleController consoleController = new ConsoleController(originalOut, new PrintStream(new ByteArrayOutputStream()), new ByteArrayInputStream(new byte[0]));

        InteractiveTerminalProgressRenderer renderer = new InteractiveTerminalProgressRenderer(consoleController);

        String captionText = "loading market data";
        TerminalFooterLine captionLine = new TerminalFooterLine(captionText, captionText, captionText.length(), consoleController.fetchTerminalWidth());

        ProcessingResult<Boolean> captionRenderResult = renderer.renderCaption(captionLine);
        assertTrue(captionRenderResult.getSuccess());
        assertTrue(consoleController.fetchCaptionLineActive());
        assertEquals(captionText, consoleController.fetchCaptionLineColoredText());

        // the final commit releases the caption lease together with the footer lease
        TerminalFooterLine footerLine = buildPercentLine(100, TerminalProgressStatus.COMPLETED, false);
        assertTrue(renderer.commitFinal(footerLine).getSuccess());
        assertFalse(consoleController.fetchCaptionLineActive());
        assertNull(consoleController.fetchCaptionLineColoredText());
    }

    @Test
    public void testInteractiveRendererClearCaptionReleasesCaptionLease() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture);

        ConsoleController consoleController = new ConsoleController(originalOut, new PrintStream(new ByteArrayOutputStream()), new ByteArrayInputStream(new byte[0]));

        InteractiveTerminalProgressRenderer renderer = new InteractiveTerminalProgressRenderer(consoleController);

        String captionText = "loading market data";
        TerminalFooterLine captionLine = new TerminalFooterLine(captionText, captionText, captionText.length(), consoleController.fetchTerminalWidth());

        assertTrue(renderer.renderCaption(captionLine).getSuccess());
        assertTrue(consoleController.fetchCaptionLineActive());

        ProcessingResult<Boolean> clearResult = renderer.clearCaption();
        assertTrue(clearResult.getSuccess());
        assertFalse(consoleController.fetchCaptionLineActive());
        assertNull(consoleController.fetchCaptionLineColoredText());
    }

    @Test
    public void testInteractiveRendererRejectsInvalidCaption() {
        InteractiveTerminalProgressRenderer renderer = new InteractiveTerminalProgressRenderer(null);

        String captionText = "loading market data";
        TerminalFooterLine captionLine = new TerminalFooterLine(captionText, captionText, captionText.length(), 80);

        assertFalse(renderer.renderCaption(captionLine).getSuccess());
        assertFalse(renderer.renderCaption(null).getSuccess());
    }

    @Test
    public void testInteractiveRendererRejectsNullConsoleController() {
        InteractiveTerminalProgressRenderer renderer = new InteractiveTerminalProgressRenderer(null);

        TerminalFooterLine footerLine = buildPercentLine(38, TerminalProgressStatus.RUNNING, false);

        assertFalse(renderer.isLive());
        assertFalse(renderer.render(footerLine).getSuccess());
        assertFalse(renderer.commitFinal(footerLine).getSuccess());
    }

    @Test
    public void testRendererFailureDoesNotFailProgressUpdates() {
        io.github.dp3510.core.RecordingTerminalProgressRenderer recordingRenderer = new io.github.dp3510.core.RecordingTerminalProgressRenderer(80);
        recordingRenderer.failOnRender(true);

        TerminalProgress progress = new TerminalProgress("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, 0, recordingRenderer, new TerminalProgressLineBuilder(), null);

        ProcessingResult<TerminalProgressState> updateResult = progress.updatePercent(38);

        assertTrue(updateResult.getSuccess());
        assertEquals(38, updateResult.getData().getPercent());

        ProcessingResult<TerminalProgressState> finalResult = progress.complete();
        assertTrue(finalResult.getSuccess());
        assertEquals(TerminalProgressStatus.COMPLETED, finalResult.getData().getStatus());
    }
}
