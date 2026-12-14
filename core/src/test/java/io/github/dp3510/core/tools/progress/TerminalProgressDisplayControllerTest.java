package io.github.dp3510.core.tools.progress;
// java
import java.util.List;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.RecordingTerminalProgressBlockRenderer;
import io.github.dp3510.core.terminal.tools.TerminalFooterBlock;
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class TerminalProgressDisplayControllerTest {

    // SUPPORT
    private TerminalFooterLine buildLine(
        String text
    ) {
        return new TerminalFooterLine(text, text, text.length(), 80);
    }

    private TerminalProgressDisplayController newDisplayController(
        RecordingTerminalProgressBlockRenderer backendRenderer
    ) {
        return new TerminalProgressDisplayController(backendRenderer);
    }

    // TESTS
    @Test
    public void testSingleSessionRendersOneRowBlockIdenticalToLine() {
        RecordingTerminalProgressBlockRenderer backendRenderer = new RecordingTerminalProgressBlockRenderer(80);
        TerminalProgressDisplayController displayController = newDisplayController(backendRenderer);

        TerminalFooterLine footerLine = buildLine("single-row");

        ProcessingResult<Boolean> renderResult = displayController.renderSessionFrame("session-1", footerLine);

        assertTrue(renderResult.getSuccess());
        assertEquals(1, backendRenderer.fetchRenderBlockInvocationCount());

        TerminalFooterBlock renderedBlock = backendRenderer.fetchLastRenderedBlock();
        assertNotNull(renderedBlock);
        assertEquals(1, renderedBlock.getLines().size());
        assertSame(footerLine, renderedBlock.getLines().get(0));
        assertEquals(0, backendRenderer.fetchCommitInvocationCount());
    }

    @Test
    public void testTwoSessionsRenderRootToLeafOrder() {
        RecordingTerminalProgressBlockRenderer backendRenderer = new RecordingTerminalProgressBlockRenderer(80);
        TerminalProgressDisplayController displayController = newDisplayController(backendRenderer);

        TerminalFooterLine rootLine = buildLine("root-row");
        TerminalFooterLine leafLine = buildLine("leaf-row");

        assertTrue(displayController.renderSessionFrame("root", rootLine).getSuccess());
        assertTrue(displayController.renderSessionFrame("leaf", leafLine).getSuccess());

        TerminalFooterBlock renderedBlock = backendRenderer.fetchLastRenderedBlock();
        assertNotNull(renderedBlock);
        assertEquals(2, renderedBlock.getLines().size());
        assertSame(rootLine, renderedBlock.getLines().get(0));
        assertSame(leafLine, renderedBlock.getLines().get(1));
    }

    @Test
    public void testSessionFrameUpdateReplacesOnlyItsRow() {
        RecordingTerminalProgressBlockRenderer backendRenderer = new RecordingTerminalProgressBlockRenderer(80);
        TerminalProgressDisplayController displayController = newDisplayController(backendRenderer);

        TerminalFooterLine rootLineV1 = buildLine("root-v1");
        TerminalFooterLine leafLine = buildLine("leaf-row");
        TerminalFooterLine rootLineV2 = buildLine("root-v2");

        displayController.renderSessionFrame("root", rootLineV1);
        displayController.renderSessionFrame("leaf", leafLine);
        displayController.renderSessionFrame("root", rootLineV2);

        TerminalFooterBlock renderedBlock = backendRenderer.fetchLastRenderedBlock();
        assertNotNull(renderedBlock);
        assertEquals(2, renderedBlock.getLines().size());
        assertSame(rootLineV2, renderedBlock.getLines().get(0));
        assertSame(leafLine, renderedBlock.getLines().get(1));
    }

    @Test
    public void testChildFinalRemovesItsRowAndKeepsParent() {
        RecordingTerminalProgressBlockRenderer backendRenderer = new RecordingTerminalProgressBlockRenderer(80);
        TerminalProgressDisplayController displayController = newDisplayController(backendRenderer);

        TerminalFooterLine rootLine = buildLine("root-row");
        TerminalFooterLine leafLine = buildLine("leaf-row");
        TerminalFooterLine leafFinalLine = buildLine("leaf-final");

        displayController.renderSessionFrame("root", rootLine);
        displayController.renderSessionFrame("leaf", leafLine);

        ProcessingResult<Boolean> commitResult = displayController.commitSessionFinal("leaf", leafFinalLine);

        assertTrue(commitResult.getSuccess());
        assertEquals(0, backendRenderer.fetchCommitInvocationCount());

        TerminalFooterBlock renderedBlock = backendRenderer.fetchLastRenderedBlock();
        assertNotNull(renderedBlock);
        assertEquals(1, renderedBlock.getLines().size());
        assertSame(rootLine, renderedBlock.getLines().get(0));
        assertEquals(1, displayController.fetchSessionCount());
    }

    @Test
    public void testLastFinalCommitsBackendAndEmptiesDisplay() {
        RecordingTerminalProgressBlockRenderer backendRenderer = new RecordingTerminalProgressBlockRenderer(80);
        TerminalProgressDisplayController displayController = newDisplayController(backendRenderer);

        TerminalFooterLine rootLine = buildLine("root-row");
        TerminalFooterLine rootFinalLine = buildLine("root-final");

        displayController.renderSessionFrame("root", rootLine);

        ProcessingResult<Boolean> commitResult = displayController.commitSessionFinal("root", rootFinalLine);

        assertTrue(commitResult.getSuccess());
        assertEquals(1, backendRenderer.fetchCommitInvocationCount());
        assertSame(rootFinalLine, backendRenderer.fetchCommittedLines().get(0));
        assertEquals(0, displayController.fetchSessionCount());
    }

    @Test
    public void testNullFinalLineStillCommitsLastSession() {
        RecordingTerminalProgressBlockRenderer backendRenderer = new RecordingTerminalProgressBlockRenderer(80);
        TerminalProgressDisplayController displayController = newDisplayController(backendRenderer);

        displayController.renderSessionFrame("root", buildLine("root-row"));

        ProcessingResult<Boolean> commitResult = displayController.commitSessionFinal("root", null);

        assertTrue(commitResult.getSuccess());
        assertEquals(1, backendRenderer.fetchCommitInvocationCount());
        assertNull(backendRenderer.fetchCommittedLines().get(0));
    }

    @Test
    public void testVisibleRowCapCollapsesAncestorsIntoSummaryRow() {
        RecordingTerminalProgressBlockRenderer backendRenderer = new RecordingTerminalProgressBlockRenderer(80);
        TerminalProgressDisplayController displayController = newDisplayController(backendRenderer);

        for (int i = 1; i <= 10; i++)
            displayController.renderSessionFrame("session-" + i, buildLine("row-" + i));

        TerminalFooterBlock renderedBlock = backendRenderer.fetchLastRenderedBlock();
        assertNotNull(renderedBlock);
        assertEquals(TerminalProgressDisplayController.MAX_VISIBLE_PROGRESS_ROWS, renderedBlock.getLines().size());

        List<TerminalFooterLine> blockLines = renderedBlock.getLines();
        assertEquals("… +3 more", blockLines.get(0).getPlainText());
        assertEquals("row-4", blockLines.get(1).getPlainText());
        assertEquals("row-10", blockLines.get(blockLines.size() - 1).getPlainText());

        // the model keeps every session even though the display is capped
        assertEquals(10, displayController.fetchSessionCount());
    }

    @Test
    public void testExactlyCappedSessionsRenderWithoutSummaryRow() {
        RecordingTerminalProgressBlockRenderer backendRenderer = new RecordingTerminalProgressBlockRenderer(80);
        TerminalProgressDisplayController displayController = newDisplayController(backendRenderer);

        for (int i = 1; i <= TerminalProgressDisplayController.MAX_VISIBLE_PROGRESS_ROWS; i++)
            displayController.renderSessionFrame("session-" + i, buildLine("row-" + i));

        TerminalFooterBlock renderedBlock = backendRenderer.fetchLastRenderedBlock();
        assertNotNull(renderedBlock);
        assertEquals(TerminalProgressDisplayController.MAX_VISIBLE_PROGRESS_ROWS, renderedBlock.getLines().size());
        assertEquals("row-1", renderedBlock.getLines().get(0).getPlainText());
        assertEquals("row-8", renderedBlock.getLines().get(7).getPlainText());
    }

    @Test
    public void testLatestSessionCaptionOwnsCaptionRow() {
        RecordingTerminalProgressBlockRenderer backendRenderer = new RecordingTerminalProgressBlockRenderer(80);
        TerminalProgressDisplayController displayController = newDisplayController(backendRenderer);

        TerminalFooterLine rootCaption = buildLine("root-caption");
        TerminalFooterLine leafCaption = buildLine("leaf-caption");

        displayController.renderSessionFrame("root", buildLine("root-row"));
        displayController.renderSessionCaption("root", rootCaption);
        displayController.renderSessionFrame("leaf", buildLine("leaf-row"));
        displayController.renderSessionCaption("leaf", leafCaption);

        // both captions reached the backend in render order; the leaf caption
        // is the one that owns the live caption row
        assertEquals(2, backendRenderer.fetchRenderCaptionInvocationCount());
        assertSame(rootCaption, backendRenderer.fetchRenderedCaptionLines().get(0));
        assertSame(leafCaption, backendRenderer.fetchRenderedCaptionLines().get(1));
    }

    @Test
    public void testClearingCaptionOnlyAffectsItsOwner() {
        RecordingTerminalProgressBlockRenderer backendRenderer = new RecordingTerminalProgressBlockRenderer(80);
        TerminalProgressDisplayController displayController = newDisplayController(backendRenderer);

        displayController.renderSessionFrame("root", buildLine("root-row"));
        displayController.renderSessionCaption("root", buildLine("root-caption"));
        displayController.renderSessionFrame("leaf", buildLine("leaf-row"));
        displayController.renderSessionCaption("leaf", buildLine("leaf-caption"));

        // the root caption is suppressed, so clearing it must not touch the backend
        ProcessingResult<Boolean> rootClearResult = displayController.clearSessionCaption("root");
        assertTrue(rootClearResult.getSuccess());
        assertEquals(0, backendRenderer.fetchClearCaptionInvocationCount());

        ProcessingResult<Boolean> leafClearResult = displayController.clearSessionCaption("leaf");
        assertTrue(leafClearResult.getSuccess());
        assertEquals(1, backendRenderer.fetchClearCaptionInvocationCount());
    }

    @Test
    public void testCaptionOwnerFinalClearsBackendCaption() {
        RecordingTerminalProgressBlockRenderer backendRenderer = new RecordingTerminalProgressBlockRenderer(80);
        TerminalProgressDisplayController displayController = newDisplayController(backendRenderer);

        displayController.renderSessionFrame("root", buildLine("root-row"));
        displayController.renderSessionFrame("leaf", buildLine("leaf-row"));
        displayController.renderSessionCaption("leaf", buildLine("leaf-caption"));

        displayController.commitSessionFinal("leaf", buildLine("leaf-final"));

        assertEquals(1, backendRenderer.fetchClearCaptionInvocationCount());
        assertEquals(0, backendRenderer.fetchCommitInvocationCount());
    }

    @Test
    public void testCommitOfLineSessionWithCaptionOnlySiblingClearsFooterBlock() {
        RecordingTerminalProgressBlockRenderer backendRenderer = new RecordingTerminalProgressBlockRenderer(80);
        TerminalProgressDisplayController displayController = newDisplayController(backendRenderer);

        displayController.renderSessionFrame("root", buildLine("root-row"));
        // the leaf session rendered only a caption so far: it owns no live row
        displayController.renderSessionCaption("leaf", buildLine("leaf-caption"));

        displayController.commitSessionFinal("root", buildLine("root-final"));

        // no live row remains but a session is still registered, so the footer
        // is hidden without committing the backend session
        assertEquals(1, backendRenderer.fetchClearBlockInvocationCount());
        assertEquals(0, backendRenderer.fetchCommitInvocationCount());
        assertEquals(1, displayController.fetchSessionCount());
    }

    @Test
    public void testUnregisterRemovesRowAndLastUnregisterCommits() {
        RecordingTerminalProgressBlockRenderer backendRenderer = new RecordingTerminalProgressBlockRenderer(80);
        TerminalProgressDisplayController displayController = newDisplayController(backendRenderer);

        displayController.renderSessionFrame("root", buildLine("root-row"));
        displayController.renderSessionFrame("leaf", buildLine("leaf-row"));

        ProcessingResult<Boolean> unregisterResult = displayController.unregisterSession("leaf");

        assertTrue(unregisterResult.getSuccess());
        assertEquals(0, backendRenderer.fetchCommitInvocationCount());

        TerminalFooterBlock renderedBlock = backendRenderer.fetchLastRenderedBlock();
        assertNotNull(renderedBlock);
        assertEquals(1, renderedBlock.getLines().size());
        assertEquals("root-row", renderedBlock.getLines().get(0).getPlainText());

        ProcessingResult<Boolean> lastUnregisterResult = displayController.unregisterSession("root");

        assertTrue(lastUnregisterResult.getSuccess());
        assertEquals(1, backendRenderer.fetchCommitInvocationCount());
        assertNull(backendRenderer.fetchCommittedLines().get(0));
    }

    @Test
    public void testFinalizedSessionCannotRenderAgain() {
        RecordingTerminalProgressBlockRenderer backendRenderer = new RecordingTerminalProgressBlockRenderer(80);
        TerminalProgressDisplayController displayController = newDisplayController(backendRenderer);

        displayController.renderSessionFrame("root", buildLine("root-row"));
        displayController.commitSessionFinal("root", buildLine("root-final"));

        int blockCountBefore = backendRenderer.fetchRenderBlockInvocationCount();

        ProcessingResult<Boolean> strayRenderResult = displayController.renderSessionFrame("root", buildLine("stray-row"));

        assertFalse(strayRenderResult.getSuccess());
        assertEquals(blockCountBefore, backendRenderer.fetchRenderBlockInvocationCount());
        assertEquals(0, displayController.fetchSessionCount());
    }

    @Test
    public void testRegisterRejectsFinalizedSessionId() {
        RecordingTerminalProgressBlockRenderer backendRenderer = new RecordingTerminalProgressBlockRenderer(80);
        TerminalProgressDisplayController displayController = newDisplayController(backendRenderer);

        displayController.renderSessionFrame("root", buildLine("root-row"));
        displayController.commitSessionFinal("root", buildLine("root-final"));

        ProcessingResult<Boolean> registerResult = displayController.registerSession("root");

        assertFalse(registerResult.getSuccess());
        assertEquals(0, displayController.fetchSessionCount());
    }

    @Test
    public void testInvalidInputArgsAreRejected() {
        RecordingTerminalProgressBlockRenderer backendRenderer = new RecordingTerminalProgressBlockRenderer(80);
        TerminalProgressDisplayController displayController = newDisplayController(backendRenderer);

        assertFalse(displayController.renderSessionFrame(null, buildLine("row")).getSuccess());
        assertFalse(displayController.renderSessionFrame("", buildLine("row")).getSuccess());
        assertFalse(displayController.renderSessionFrame("session", null).getSuccess());
        assertFalse(displayController.renderSessionCaption(null, buildLine("caption")).getSuccess());
        assertFalse(displayController.clearSessionCaption(null).getSuccess());
        assertFalse(displayController.commitSessionFinal(null, buildLine("final")).getSuccess());
        assertFalse(displayController.unregisterSession(null).getSuccess());
        assertFalse(displayController.registerSession(null).getSuccess());

        assertEquals(0, backendRenderer.fetchRenderBlockInvocationCount());
        assertEquals(0, backendRenderer.fetchCommitInvocationCount());
    }
}
