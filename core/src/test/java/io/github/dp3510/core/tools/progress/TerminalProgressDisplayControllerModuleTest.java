package io.github.dp3510.core.tools.progress;
// java
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.RecordingTerminalProgressBlockRenderer;
import io.github.dp3510.core.interfaces.terminal.LxTerminalProgressBlockRendererInt;
import io.github.dp3510.core.terminal.tools.TerminalFooterBlock;
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class TerminalProgressDisplayControllerModuleTest {

    // SUPPORT
    private TerminalFooterLine buildLine(
        String text
    ) {
        return new TerminalFooterLine(text, text, text.length(), 80);
    }

    private TerminalProgressDisplayControllerModule newDisplayController(
        RecordingTerminalProgressBlockRenderer backendRenderer
    ) {
        return new TerminalProgressDisplayControllerModule(backendRenderer);
    }

    // TESTS
    @Test
    public void testSingleSessionRendersOneRowBlockIdenticalToLine() {
        RecordingTerminalProgressBlockRenderer backendRenderer = new RecordingTerminalProgressBlockRenderer(80);
        TerminalProgressDisplayControllerModule displayController = newDisplayController(backendRenderer);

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
        TerminalProgressDisplayControllerModule displayController = newDisplayController(backendRenderer);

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
        TerminalProgressDisplayControllerModule displayController = newDisplayController(backendRenderer);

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
        TerminalProgressDisplayControllerModule displayController = newDisplayController(backendRenderer);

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
        TerminalProgressDisplayControllerModule displayController = newDisplayController(backendRenderer);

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
        TerminalProgressDisplayControllerModule displayController = newDisplayController(backendRenderer);

        displayController.renderSessionFrame("root", buildLine("root-row"));

        ProcessingResult<Boolean> commitResult = displayController.commitSessionFinal("root", null);

        assertTrue(commitResult.getSuccess());
        assertEquals(1, backendRenderer.fetchCommitInvocationCount());
        assertNull(backendRenderer.fetchCommittedLines().get(0));
    }

    @Test
    public void testVisibleRowCapCollapsesAncestorsIntoSummaryRow() {
        RecordingTerminalProgressBlockRenderer backendRenderer = new RecordingTerminalProgressBlockRenderer(80);
        TerminalProgressDisplayControllerModule displayController = newDisplayController(backendRenderer);

        for (int i = 1; i <= 10; i++)
            displayController.renderSessionFrame("session-" + i, buildLine("row-" + i));

        TerminalFooterBlock renderedBlock = backendRenderer.fetchLastRenderedBlock();
        assertNotNull(renderedBlock);
        assertEquals(TerminalProgressDisplayControllerModule.MAX_VISIBLE_PROGRESS_ROWS, renderedBlock.getLines().size());

        List<TerminalFooterLine> blockLines = renderedBlock.getLines();

        // the collapsed ancestors render as a strict zero-percent progress row
        // named "… +N more"
        assertTrue(blockLines.get(0).getPlainText().startsWith("… +3 more"));
        assertTrue(blockLines.get(0).getPlainText().contains("0.000000000%"));
        assertTrue(blockLines.get(0).getPlainText().contains("~--:--:--"));
        assertEquals("row-4", blockLines.get(1).getPlainText());
        assertEquals("row-10", blockLines.get(blockLines.size() - 1).getPlainText());

        // the model keeps every session even though the display is capped
        assertEquals(10, displayController.fetchSessionCount());
    }

    @Test
    public void testExactlyCappedSessionsRenderWithoutSummaryRow() {
        RecordingTerminalProgressBlockRenderer backendRenderer = new RecordingTerminalProgressBlockRenderer(80);
        TerminalProgressDisplayControllerModule displayController = newDisplayController(backendRenderer);

        for (int i = 1; i <= TerminalProgressDisplayControllerModule.MAX_VISIBLE_PROGRESS_ROWS; i++)
            displayController.renderSessionFrame("session-" + i, buildLine("row-" + i));

        TerminalFooterBlock renderedBlock = backendRenderer.fetchLastRenderedBlock();
        assertNotNull(renderedBlock);
        assertEquals(TerminalProgressDisplayControllerModule.MAX_VISIBLE_PROGRESS_ROWS, renderedBlock.getLines().size());
        assertEquals("row-1", renderedBlock.getLines().get(0).getPlainText());
        assertEquals("row-8", renderedBlock.getLines().get(7).getPlainText());
    }

    @Test
    public void testCommitOfLineSessionWithFramelessSiblingClearsFooterBlock() {
        RecordingTerminalProgressBlockRenderer backendRenderer = new RecordingTerminalProgressBlockRenderer(80);
        TerminalProgressDisplayControllerModule displayController = newDisplayController(backendRenderer);

        displayController.renderSessionFrame("root", buildLine("root-row"));
        // the leaf session is registered but rendered no frame yet: it owns no
        // live row
        displayController.registerSession("leaf");

        displayController.commitSessionFinal("root", buildLine("root-final"));

        // no live row remains but a session is still registered, so the footer
        // is hidden without committing the backend session
        assertEquals(1, backendRenderer.fetchClearBlockInvocationCount());
        assertEquals(0, backendRenderer.fetchCommitInvocationCount());
        assertEquals(1, displayController.fetchSessionCount());
    }

    @Test
    public void testNoClearFooterBlockAfterTeardownCommit() {
        RecordingTerminalProgressBlockRenderer backendRenderer = new RecordingTerminalProgressBlockRenderer(80);
        TerminalProgressDisplayControllerModule displayController = newDisplayController(backendRenderer);

        displayController.renderSessionFrame("root", buildLine("root-row"));
        assertTrue(displayController.commitSessionFinal("root", buildLine("root-final")).getSuccess());
        assertEquals(1, backendRenderer.fetchCommitInvocationCount());

        // a new session generation registers after the teardown commit
        // released the footer lease; it owns no live row yet
        assertTrue(displayController.registerSession("next").getSuccess());

        // unregisterSession pushes unconditionally even when the id is
        // already finalized and nothing changed: the drain snapshots a
        // session map with no live rows AFTER the commit was consumed.
        // Before the footer-visibility guard this emitted a stale
        // clearFooterBlock() on the released lease (jcstress
        // RenderVsCommitFinal outcome 4); it must now be a no-op
        assertTrue(displayController.unregisterSession("root").getSuccess());

        assertEquals(0, backendRenderer.fetchClearBlockInvocationCount());
        assertEquals(1, backendRenderer.fetchCommitInvocationCount());

        // the new generation still works: its first frame renders a
        // block and its teardown commits the backend again
        assertTrue(displayController.renderSessionFrame("next", buildLine("next-row")).getSuccess());
        assertTrue(displayController.commitSessionFinal("next", null).getSuccess());

        assertEquals(2, backendRenderer.fetchCommitInvocationCount());
        assertEquals(0, backendRenderer.fetchClearBlockInvocationCount());
        assertEquals(0, displayController.fetchSessionCount());
    }

    @Test
    public void testUnregisterRemovesRowAndLastUnregisterCommits() {
        RecordingTerminalProgressBlockRenderer backendRenderer = new RecordingTerminalProgressBlockRenderer(80);
        TerminalProgressDisplayControllerModule displayController = newDisplayController(backendRenderer);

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
        TerminalProgressDisplayControllerModule displayController = newDisplayController(backendRenderer);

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
        TerminalProgressDisplayControllerModule displayController = newDisplayController(backendRenderer);

        displayController.renderSessionFrame("root", buildLine("root-row"));
        displayController.commitSessionFinal("root", buildLine("root-final"));

        ProcessingResult<Boolean> registerResult = displayController.registerSession("root");

        assertFalse(registerResult.getSuccess());
        assertEquals(0, displayController.fetchSessionCount());
    }

    @Test
    public void testInvalidInputArgsAreRejected() {
        RecordingTerminalProgressBlockRenderer backendRenderer = new RecordingTerminalProgressBlockRenderer(80);
        TerminalProgressDisplayControllerModule displayController = newDisplayController(backendRenderer);

        assertFalse(displayController.renderSessionFrame(null, buildLine("row")).getSuccess());
        assertFalse(displayController.renderSessionFrame("", buildLine("row")).getSuccess());
        assertFalse(displayController.renderSessionFrame("session", null).getSuccess());
        assertFalse(displayController.commitSessionFinal(null, buildLine("final")).getSuccess());
        assertFalse(displayController.unregisterSession(null).getSuccess());
        assertFalse(displayController.registerSession(null).getSuccess());

        assertEquals(0, backendRenderer.fetchRenderBlockInvocationCount());
        assertEquals(0, backendRenderer.fetchCommitInvocationCount());
    }

    @Test
    public void testFinalizedSessionIdGuardStaysBounded() {
        RecordingTerminalProgressBlockRenderer backendRenderer = new RecordingTerminalProgressBlockRenderer(80);
        TerminalProgressDisplayControllerModule displayController = newDisplayController(backendRenderer);

        int totalSessions = TerminalProgressDisplayControllerModule.MAX_FINALIZED_SESSION_IDS + 100;

        for (int i = 0; i < totalSessions; i++) {
            String sessionId = "bounded-" + i;
            assertTrue(displayController.registerSession(sessionId).getSuccess());
            assertTrue(displayController.commitSessionFinal(sessionId, null).getSuccess());
        }

        // the guard is capped: it never grows past MAX_FINALIZED_SESSION_IDS
        // no matter how many sessions finalize over the process lifetime
        assertEquals(TerminalProgressDisplayControllerModule.MAX_FINALIZED_SESSION_IDS, displayController.fetchFinalizedSessionIdCount());

        // the most recently finalized id is still inside the window and
        // keeps its rejection semantics
        String recentSessionId = "bounded-" + (totalSessions - 1);
        assertFalse(displayController.registerSession(recentSessionId).getSuccess());
        assertFalse(displayController.renderSessionFrame(recentSessionId, buildLine("stray")).getSuccess());
        assertEquals(0, displayController.fetchSessionCount());
    }

    @Test
    public void testBlockingBackendRendererDoesNotStallSessionStateMutation() throws Exception {
        BlockingBackendRenderer backendRenderer = new BlockingBackendRenderer();
        TerminalProgressDisplayControllerModule displayController = new TerminalProgressDisplayControllerModule(backendRenderer);

        CountDownLatch renderEntered = new CountDownLatch(1);
        CountDownLatch releaseRender = new CountDownLatch(1);
        backendRenderer.armBlock(renderEntered, releaseRender);

        final AtomicBoolean firstRenderDone = new AtomicBoolean(false);
        Thread firstRenderThread = new Thread(new Runnable() {
            @Override
            public void run() {
                ProcessingResult<Boolean> renderResult = displayController.renderSessionFrame("session-1", buildLine("row-1"));
                firstRenderDone.set(renderResult.getSuccess());
            }
        }, "progress-render-1");
        firstRenderThread.start();

        // the first push is now blocked inside the consumer renderer
        // callback; the session state mutation on another thread must still
        // complete — DISPLAY_LOCK is never held across the callback
        assertTrue(renderEntered.await(15, TimeUnit.SECONDS));

        long mutationStartNanos = System.nanoTime();
        ProcessingResult<Boolean> secondRenderResult = displayController.renderSessionFrame("session-2", buildLine("row-2"));
        long mutationElapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - mutationStartNanos);

        assertTrue(secondRenderResult.getSuccess());
        assertTrue(mutationElapsedMillis < 5000, "A blocked backend renderer must not stall a concurrent session frame update; took [" + mutationElapsedMillis + "] ms.");
        assertEquals(2, displayController.fetchSessionCount());

        // releasing the renderer lets the drain finish; the coalesced
        // second frame is pushed by the drain's follow-up iteration, so the
        // final block contains both rows in root->leaf order
        releaseRender.countDown();
        firstRenderThread.join(15000);
        assertFalse(firstRenderThread.isAlive());
        assertTrue(firstRenderDone.get());

        TerminalFooterBlock lastBlock = backendRenderer.fetchLastRenderedBlock();
        assertNotNull(lastBlock);
        assertEquals(2, lastBlock.getLines().size());
        assertEquals("row-1", lastBlock.getLines().get(0).getPlainText());
        assertEquals("row-2", lastBlock.getLines().get(1).getPlainText());
    }

    // SUPPORT — backend renderer whose first renderFooterBlock invocation
    // blocks on a latch, proving consumer callbacks run outside DISPLAY_LOCK
    private static final class BlockingBackendRenderer implements LxTerminalProgressBlockRendererInt {

        private final Object STATE_LOCK;
        private final List<TerminalFooterBlock> renderedBlocks;
        private CountDownLatch blockEntered;
        private CountDownLatch blockRelease;
        private boolean blockArmed;

        private BlockingBackendRenderer() {
            this.STATE_LOCK = new Object();
            this.renderedBlocks = new java.util.ArrayList<>();
            this.blockArmed = false;
        }

        private void armBlock(
            CountDownLatch blockEntered,
            CountDownLatch blockRelease
        ) {
            synchronized (this.STATE_LOCK) {
                this.blockEntered = blockEntered;
                this.blockRelease = blockRelease;
                this.blockArmed = true;
            }
        }

        @Override
        public boolean isLive() { return true; }

        @Override
        public int fetchTerminalWidth() { return 80; }

        @Override
        public String fetchRendererName() { return "blocking-backend-renderer"; }

        @Override
        public ProcessingResult<Boolean> render(
            TerminalFooterLine footerLine
        ) {
            return renderFooterBlock(new TerminalFooterBlock(List.of(footerLine)));
        }

        @Override
        public ProcessingResult<Boolean> renderFooterBlock(
            TerminalFooterBlock footerBlock
        ) {
            CountDownLatch entered = null;
            CountDownLatch release = null;

            synchronized (this.STATE_LOCK) {
                if (this.blockArmed) {
                    this.blockArmed = false;
                    entered = this.blockEntered;
                    release = this.blockRelease;
                }

                this.renderedBlocks.add(footerBlock);
            }

            if (entered != null) {
                entered.countDown();

                try {
                    release.await(10, TimeUnit.SECONDS);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }

            return ProcessingResult.success(LogStatus.INFO, "Blocking backend renderer captured a footer block.", true);
        }

        @Override
        public ProcessingResult<Boolean> clearFooterBlock() {
            return ProcessingResult.success(LogStatus.INFO, "Blocking backend renderer cleared the footer block.", true);
        }

        @Override
        public ProcessingResult<Boolean> commitFinal(
            TerminalFooterLine footerLine
        ) {
            return ProcessingResult.success(LogStatus.INFO, "Blocking backend renderer captured a final commit.", true);
        }

        private TerminalFooterBlock fetchLastRenderedBlock() {
            synchronized (this.STATE_LOCK) {
                if (this.renderedBlocks.isEmpty())
                    return null;

                return this.renderedBlocks.get(this.renderedBlocks.size() - 1);
            }
        }
    }
}
