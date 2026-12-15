package io.github.dp3510.core.tools.progress;
// java
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.terminal.tools.ConsoleControllerModule;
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

        ProcessingResult<TerminalFooterLine> lineResult = new TerminalProgressLineBuilderModule().processing(state, 80);
        assertTrue(lineResult.getSuccess());
        return lineResult.getData();
    }

    // TESTS
    @Test
    public void testSimpleRendererNeverWritesAndReportsNotLive() {
        SimpleTerminalProgressRendererModule renderer = new SimpleTerminalProgressRendererModule(80);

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
        SimpleTerminalProgressRendererModule renderer = new SimpleTerminalProgressRendererModule(80);

        assertFalse(renderer.render(null).getSuccess());
        assertFalse(renderer.commitFinal(null).getSuccess());
    }

    @Test
    public void testInteractiveRendererDelegatesToConsoleController() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream originalOut = new PrintStream(outputCapture);

        ConsoleControllerModule consoleController = new ConsoleControllerModule(originalOut, new PrintStream(new ByteArrayOutputStream()), new ByteArrayInputStream(new byte[0]));

        InteractiveTerminalProgressRendererModule renderer = new InteractiveTerminalProgressRendererModule(consoleController);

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
    public void testInteractiveRendererRejectsNullConsoleController() {
        InteractiveTerminalProgressRendererModule renderer = new InteractiveTerminalProgressRendererModule(null);

        TerminalFooterLine footerLine = buildPercentLine(38, TerminalProgressStatus.RUNNING, false);

        assertFalse(renderer.isLive());
        assertFalse(renderer.render(footerLine).getSuccess());
        assertFalse(renderer.commitFinal(footerLine).getSuccess());
    }

    @Test
    public void testRendererFailureDoesNotFailProgressUpdates() {
        io.github.dp3510.core.RecordingTerminalProgressRenderer recordingRenderer = new io.github.dp3510.core.RecordingTerminalProgressRenderer(80);
        recordingRenderer.failOnRender(true);

        TerminalProgressModule progress = new TerminalProgressModule("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, 0, recordingRenderer, new TerminalProgressLineBuilderModule(), null);

        ProcessingResult<TerminalProgressState> updateResult = progress.updatePercent(38);

        assertTrue(updateResult.getSuccess());
        assertEquals(38, updateResult.getData().getPercent());

        ProcessingResult<TerminalProgressState> finalResult = progress.complete();
        assertTrue(finalResult.getSuccess());
        assertEquals(TerminalProgressStatus.COMPLETED, finalResult.getData().getStatus());
    }
}
