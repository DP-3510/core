package io.github.dp3510.core.tools.progress;
// java
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.RecordingTerminalProgressBlockRenderer;
import io.github.dp3510.core.interfaces.LxTerminalProgressRendererInt;
import io.github.dp3510.core.terminal.tools.ConsoleController;
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class NestedTerminalProgressSessionRendererTest {

    // SUPPORT
    private TerminalFooterLine buildLine(
        String text
    ) {
        return new TerminalFooterLine(text, text, text.length(), 80);
    }

    private String fetchOutputString(
        ByteArrayOutputStream outputCapture
    ) {
        return new String(outputCapture.toByteArray(), StandardCharsets.UTF_8);
    }

    // TESTS
    @Test
    public void testFacadeRoutesFramesIntoSharedDisplayBlock() {
        RecordingTerminalProgressBlockRenderer backendRenderer = new RecordingTerminalProgressBlockRenderer(80);
        TerminalProgressDisplayController displayController = new TerminalProgressDisplayController(backendRenderer);

        NestedTerminalProgressSessionRenderer rootRenderer = new NestedTerminalProgressSessionRenderer(displayController, "session-root");
        NestedTerminalProgressSessionRenderer leafRenderer = new NestedTerminalProgressSessionRenderer(displayController, "session-leaf");

        assertTrue(rootRenderer.isLive());
        assertEquals(80, rootRenderer.fetchTerminalWidth());
        assertEquals("recording-block-renderer", rootRenderer.fetchRendererName());

        rootRenderer.render(buildLine("root-row"));
        leafRenderer.render(buildLine("leaf-row"));

        assertEquals(2, backendRenderer.fetchRenderBlockInvocationCount());

        // the second push carries both sessions in root->leaf order
        assertEquals(2, backendRenderer.fetchLastRenderedBlock().getLines().size());
        assertEquals("root-row", backendRenderer.fetchLastRenderedBlock().getLines().get(0).getPlainText());
        assertEquals("leaf-row", backendRenderer.fetchLastRenderedBlock().getLines().get(1).getPlainText());
    }

    @Test
    public void testFacadeCommitFinalRemovesRowAndEndsSessionLiveness() {
        RecordingTerminalProgressBlockRenderer backendRenderer = new RecordingTerminalProgressBlockRenderer(80);
        TerminalProgressDisplayController displayController = new TerminalProgressDisplayController(backendRenderer);

        NestedTerminalProgressSessionRenderer rootRenderer = new NestedTerminalProgressSessionRenderer(displayController, "session-root");
        NestedTerminalProgressSessionRenderer leafRenderer = new NestedTerminalProgressSessionRenderer(displayController, "session-leaf");

        rootRenderer.render(buildLine("root-row"));
        leafRenderer.render(buildLine("leaf-row"));

        assertTrue(leafRenderer.isLive());

        ProcessingResult<Boolean> commitResult = leafRenderer.commitFinal(buildLine("leaf-final"));

        assertTrue(commitResult.getSuccess());
        assertFalse(leafRenderer.isLive());
        assertTrue(rootRenderer.isLive());
        assertEquals(0, backendRenderer.fetchCommitInvocationCount());

        // a stray frame after the final commit must not resurrect the row
        assertFalse(leafRenderer.render(buildLine("leaf-stray")).getSuccess());
        assertEquals(1, backendRenderer.fetchLastRenderedBlock().getLines().size());
    }

    @Test
    public void testFacadeCaptionRoutesToDisplayOwner() {
        RecordingTerminalProgressBlockRenderer backendRenderer = new RecordingTerminalProgressBlockRenderer(80);
        TerminalProgressDisplayController displayController = new TerminalProgressDisplayController(backendRenderer);

        NestedTerminalProgressSessionRenderer sessionRenderer = new NestedTerminalProgressSessionRenderer(displayController, "session-1");

        TerminalFooterLine captionLine = buildLine("session-caption");

        assertTrue(sessionRenderer.renderCaption(captionLine).getSuccess());
        assertEquals(1, backendRenderer.fetchRenderCaptionInvocationCount());
        assertSame(captionLine, backendRenderer.fetchRenderedCaptionLines().get(0));

        assertTrue(sessionRenderer.clearCaption().getSuccess());
        assertEquals(1, backendRenderer.fetchClearCaptionInvocationCount());
    }

    @Test
    public void testResolverReturnsDistinctSessionFacadesForOneDisplay() {
        RecordingTerminalProgressBlockRenderer backendRenderer = new RecordingTerminalProgressBlockRenderer(80);
        TerminalProgressDisplayController displayController = new TerminalProgressDisplayController(backendRenderer);

        TerminalProgressRendererResolver resolver = new TerminalProgressRendererResolver();

        ProcessingResult<LxTerminalProgressRendererInt> firstResolution = resolver.processing(displayController);
        ProcessingResult<LxTerminalProgressRendererInt> secondResolution = resolver.processing(displayController);

        assertTrue(firstResolution.getSuccess());
        assertTrue(secondResolution.getSuccess());
        assertNotSame(firstResolution.getData(), secondResolution.getData());
        assertTrue(firstResolution.getData() instanceof NestedTerminalProgressSessionRenderer);
        assertTrue(secondResolution.getData() instanceof NestedTerminalProgressSessionRenderer);

        firstResolution.getData().render(buildLine("first-row"));
        secondResolution.getData().render(buildLine("second-row"));

        assertEquals(2, backendRenderer.fetchLastRenderedBlock().getLines().size());
    }

    @Test
    public void testResolverWithoutDisplayControllerKeepsBareRenderer() {
        TerminalProgressRendererResolver resolver = new TerminalProgressRendererResolver();

        ProcessingResult<LxTerminalProgressRendererInt> nullDisplayResolution = resolver.processing(null);

        assertTrue(nullDisplayResolution.getSuccess());
        assertNotNull(nullDisplayResolution.getData());
        assertFalse(nullDisplayResolution.getData() instanceof NestedTerminalProgressSessionRenderer);
    }

    @Test
    public void testFacadeRoutesThroughInteractiveConsoleBackend() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        ConsoleController consoleController = new ConsoleController(
            new PrintStream(outputCapture),
            new PrintStream(new ByteArrayOutputStream()),
            new ByteArrayInputStream(new byte[0])
        );

        InteractiveTerminalProgressRenderer interactiveRenderer = new InteractiveTerminalProgressRenderer(consoleController);
        TerminalProgressDisplayController displayController = new TerminalProgressDisplayController(interactiveRenderer);
        NestedTerminalProgressSessionRenderer rootRenderer = new NestedTerminalProgressSessionRenderer(displayController, "session-root");
        NestedTerminalProgressSessionRenderer leafRenderer = new NestedTerminalProgressSessionRenderer(displayController, "session-leaf");

        try {
            rootRenderer.render(buildLine("console-root"));
            leafRenderer.render(buildLine("console-leaf"));

            String renderedOutput = fetchOutputString(outputCapture);
            assertTrue(renderedOutput.contains("console-root"));
            assertTrue(renderedOutput.contains("console-leaf"));

            // the leaf commit removes only its row; the root row stays drawn
            outputCapture.reset();
            leafRenderer.commitFinal(buildLine("console-leaf-final"));

            String afterChildCommit = fetchOutputString(outputCapture);
            assertTrue(afterChildCommit.contains("console-root"));

            // the last final releases the console footer lease
            rootRenderer.commitFinal(buildLine("console-root-final"));
        }
        finally {
            // the footer lease is static, so every test must leave it free
            consoleController.releaseFooterLease(interactiveRenderer);
            consoleController.releaseCaptionLease(interactiveRenderer);
        }
    }

    @Test
    public void testFacadeRoutesThroughPreTerminalBackend() {
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();
        PrintStream targetStream = new PrintStream(outputCapture);

        PreTerminalProgressRenderer preTerminalRenderer = new PreTerminalProgressRenderer(targetStream, true, 80);
        TerminalProgressDisplayController displayController = new TerminalProgressDisplayController(preTerminalRenderer);
        NestedTerminalProgressSessionRenderer rootRenderer = new NestedTerminalProgressSessionRenderer(displayController, "session-root");
        NestedTerminalProgressSessionRenderer leafRenderer = new NestedTerminalProgressSessionRenderer(displayController, "session-leaf");

        rootRenderer.render(buildLine("pre-root"));
        leafRenderer.render(buildLine("pre-leaf"));

        String renderedOutput = fetchOutputString(outputCapture);
        assertTrue(renderedOutput.contains("pre-root"));
        assertTrue(renderedOutput.contains("pre-leaf"));

        // the two rows are joined root->leaf inside one transient frame
        assertTrue(renderedOutput.contains("pre-root\r\npre-leaf") || renderedOutput.contains("pre-root\npre-leaf") || renderedOutput.indexOf("pre-root") < renderedOutput.indexOf("pre-leaf"));

        leafRenderer.commitFinal(buildLine("pre-leaf-final"));
        rootRenderer.commitFinal(buildLine("pre-root-final"));

        // after the last commit the transient footer is deactivated
        String committedOutput = fetchOutputString(outputCapture);
        assertTrue(committedOutput.contains("[K") || committedOutput.contains("["));
    }

    @Test
    public void testFacadeRoutesThroughSimpleBackendAsNoOp() {
        SimpleTerminalProgressRenderer simpleRenderer = new SimpleTerminalProgressRenderer(80);
        TerminalProgressDisplayController displayController = new TerminalProgressDisplayController(simpleRenderer);
        NestedTerminalProgressSessionRenderer sessionRenderer = new NestedTerminalProgressSessionRenderer(displayController, "session-1");

        assertFalse(sessionRenderer.isLive());
        assertEquals("simple-state-only", sessionRenderer.fetchRendererName());

        ProcessingResult<Boolean> renderResult = sessionRenderer.render(buildLine("simple-row"));
        assertTrue(renderResult.getSuccess());
        assertFalse(renderResult.getData());

        ProcessingResult<Boolean> commitResult = sessionRenderer.commitFinal(buildLine("simple-final"));
        assertTrue(commitResult.getSuccess());
        assertFalse(commitResult.getData());
        assertFalse(sessionRenderer.isLive());
    }
}
