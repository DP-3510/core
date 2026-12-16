package io.github.dp3510.core.tools.progress;
// java
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
// own
import io.github.dp3510.core.RecordingTerminalProgressBlockRenderer;
import io.github.dp3510.core.TestSupport;
import io.github.dp3510.core.interfaces.terminal.LxTerminalProgressBlockRendererInt;
import io.github.dp3510.core.interfaces.progress.LxProgressSessionInt;
import io.github.dp3510.core.interfaces.terminal.LxTerminalProgressRendererInt;
import io.github.dp3510.core.interfaces.terminal.LxTerminalProgressRendererResolverInt;
import io.github.dp3510.core.terminal.tools.TerminalFooterBlock;
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.TerminalSessionCaptureControllerModule;

// lifecycle, logging and regression coverage for nested terminal progress
// sessions: every test drives real TerminalProgressModule sessions through the
// composite display wiring (per-session facades over one
// TerminalProgressDisplayControllerModule) so the assertions observe the same code
// path production uses; the only injected doubles are the backend block
// renderer and the facade resolver
public class TerminalProgressNestingTest {

    private static final String BLINK_THREAD_NAME_PREFIX = "terminal-progress-blink-";

    @TempDir
    Path tempDir;

    private PrintStream realOutStream;
    private PrintStream realErrStream;

    // CONSTRUCTORS
    public TerminalProgressNestingTest() {

    }

    // SUPPORT
    @BeforeEach
    public void saveConsoleStreams() {
        this.realOutStream = System.out;
        this.realErrStream = System.err;
    }

    @AfterEach
    public void restoreConsoleStreams() {
        // a failed assertion must never leave a wrapped System stream or an
        // installed footer wrapper behind for the next test class
        System.setOut(this.realOutStream);
        System.setErr(this.realErrStream);
    }

    // every session this controller spawns gets its own facade bound to the
    // one shared display controller, exactly like the production resolver does
    private static final class FacadeResolver implements LxTerminalProgressRendererResolverInt {

        // VARIABLES
        private final AtomicInteger sessionCounter;

        // CONSTRUCTORS
        private FacadeResolver() {
            this.sessionCounter = new AtomicInteger(0);
        }

        // IMPL
        @Override
        public ProcessingResult<LxTerminalProgressRendererInt> processing() {
            return ProcessingResult.error(ProcessingResult.LogStatus.ERROR, "Bare renderer resolution is not used by nested facade tests.");
        }

        @Override
        public ProcessingResult<LxTerminalProgressRendererInt> processing(
            TerminalProgressDisplayControllerModule displayController
        ) {
            if (displayController == null)
                return processing();

            int sessionNumber = this.sessionCounter.incrementAndGet();

            return ProcessingResult.success(ProcessingResult.LogStatus.INFO, "Nested facade test renderer was resolved.", new NestedTerminalProgressSessionRendererModule(displayController, "nesting-session-" + sessionNumber));
        }
    }

    private TerminalProgressControllerModule buildNestedController(
        LxTerminalProgressBlockRendererInt backendRenderer
    ) {
        TerminalProgressDisplayControllerModule displayController = new TerminalProgressDisplayControllerModule(backendRenderer);

        return new TerminalProgressControllerModule(new FacadeResolver(), new TerminalProgressLineBuilderModule(), displayController);
    }

    private ArrayList<String> fetchBlockPlainTexts(
        RecordingTerminalProgressBlockRenderer blockRenderer
    ) {
        ArrayList<String> plainTexts = new ArrayList<>();
        TerminalFooterBlock lastBlock = blockRenderer.fetchLastRenderedBlock();

        if (lastBlock == null)
            return plainTexts;

        List<TerminalFooterLine> blockLines = lastBlock.getLines();
        for (int i = 0; i < blockLines.size(); i++)
            plainTexts.add(blockLines.get(i).getPlainText());

        return plainTexts;
    }

    private void finalizeSessionSafely(
        LxProgressSessionInt progress
    ) {
        try {
            if (progress != null && progress.fetchState() != null && !progress.fetchState().isFinal())
                progress.complete();
        }
        catch (Exception ignored) {

        }
    }

    private ArrayList<Thread> fetchBlinkThreads() {
        ArrayList<Thread> blinkThreads = new ArrayList<>();
        Set<Thread> liveThreads = Thread.getAllStackTraces().keySet();

        for (Thread thread : liveThreads) {
            if (thread.getName() != null && thread.getName().startsWith(BLINK_THREAD_NAME_PREFIX))
                blinkThreads.add(thread);
        }

        return blinkThreads;
    }

    // TESTS
    @Test
    public void testParentAndChildRowsRenderRootToLeafWhileChildRuns() {
        RecordingTerminalProgressBlockRenderer blockRenderer = new RecordingTerminalProgressBlockRenderer(80);
        TerminalProgressControllerModule controller = buildNestedController(blockRenderer);

        LxProgressSessionInt parentProgress = null;
        LxProgressSessionInt childProgress = null;

        try {
            parentProgress = controller.startProgress("nest-parent").getData();
            childProgress = controller.startStepProgress("nest-child", 4).getData();

            assertNotNull(parentProgress);
            assertNotNull(childProgress);

            assertTrue(parentProgress.updatePercent(42).getSuccess());
            assertTrue(childProgress.advanceSteps(2).getSuccess());

            // the registry keeps the root->leaf stack order and the innermost
            // session answers the singular state query
            List<TerminalProgressState> activeStates = controller.fetchActiveStates();
            assertEquals(2, activeStates.size());
            assertEquals("nest-parent", activeStates.get(0).getProgressName());
            assertEquals("nest-child", activeStates.get(1).getProgressName());
            assertEquals("nest-child", controller.fetchActiveState().getProgressName());

            // one composite block carries both live rows, parent first
            TerminalFooterBlock lastBlock = blockRenderer.fetchLastRenderedBlock();
            assertNotNull(lastBlock);
            assertEquals(2, lastBlock.getLines().size());
            assertTrue(lastBlock.getLines().get(0).getPlainText().contains("42.000000000%"));
            assertTrue(lastBlock.getLines().get(1).getPlainText().contains("50.000000000%"));
        }
        finally {
            finalizeSessionSafely(childProgress);
            finalizeSessionSafely(parentProgress);
        }
    }

    @Test
    public void testChildCompletionRemovesItsRowAndParentKeepsRendering() {
        RecordingTerminalProgressBlockRenderer blockRenderer = new RecordingTerminalProgressBlockRenderer(80);
        TerminalProgressControllerModule controller = buildNestedController(blockRenderer);

        LxProgressSessionInt parentProgress = null;
        LxProgressSessionInt childProgress = null;

        try {
            parentProgress = controller.startProgress("nest-parent").getData();
            childProgress = controller.startStepProgress("nest-child", 4).getData();

            assertTrue(parentProgress.updatePercent(42).getSuccess());
            assertTrue(childProgress.advanceSteps(1).getSuccess());

            assertTrue(childProgress.complete().getSuccess());
            assertEquals(TerminalProgressStatus.COMPLETED, childProgress.fetchState().getStatus());

            // the child row left the block but the backend footer is not
            // committed: the parent session still owns live rows
            assertEquals(0, blockRenderer.fetchCommitInvocationCount());
            assertTrue(controller.hasActiveProgress());

            ArrayList<String> blockTexts = fetchBlockPlainTexts(blockRenderer);
            assertEquals(1, blockTexts.size());
            assertTrue(blockTexts.get(0).contains("42.000000000%"));

            // the surviving parent keeps rendering its own row
            assertTrue(parentProgress.updatePercent(55).getSuccess());

            blockTexts = fetchBlockPlainTexts(blockRenderer);
            assertEquals(1, blockTexts.size());
            assertTrue(blockTexts.get(0).contains("55.000000000%"));

            List<TerminalProgressState> activeStates = controller.fetchActiveStates();
            assertEquals(1, activeStates.size());
            assertEquals("nest-parent", activeStates.get(0).getProgressName());

            assertTrue(parentProgress.complete().getSuccess());
            assertEquals(1, blockRenderer.fetchCommitInvocationCount());
            assertEquals(1, blockRenderer.fetchCommittedLines().size());
            assertNotNull(blockRenderer.fetchCommittedLines().get(0));
            assertFalse(controller.hasActiveProgress());
        }
        finally {
            finalizeSessionSafely(childProgress);
            finalizeSessionSafely(parentProgress);
        }
    }

    @Test
    public void testParentCompletionLeavesOrphanedChildRenderingItsOwnRow() {
        RecordingTerminalProgressBlockRenderer blockRenderer = new RecordingTerminalProgressBlockRenderer(80);
        TerminalProgressControllerModule controller = buildNestedController(blockRenderer);

        LxProgressSessionInt parentProgress = null;
        LxProgressSessionInt childProgress = null;

        try {
            parentProgress = controller.startProgress("nest-parent").getData();
            childProgress = controller.startStepProgress("nest-child", 4).getData();

            assertTrue(parentProgress.updatePercent(42).getSuccess());
            assertTrue(childProgress.advanceSteps(1).getSuccess());

            // approved default: no parent->child cascade; the child outlives
            // its completed parent and keeps its own live row
            assertTrue(parentProgress.complete().getSuccess());

            assertTrue(controller.hasActiveProgress());

            List<TerminalProgressState> activeStates = controller.fetchActiveStates();
            assertEquals(1, activeStates.size());
            assertEquals("nest-child", activeStates.get(0).getProgressName());
            assertEquals("nest-child", controller.fetchActiveState().getProgressName());

            assertEquals(0, blockRenderer.fetchCommitInvocationCount());

            ArrayList<String> blockTexts = fetchBlockPlainTexts(blockRenderer);
            assertEquals(1, blockTexts.size());
            assertTrue(blockTexts.get(0).contains("25.000000000%"));

            // the orphan keeps rendering and finalizing independently
            assertTrue(childProgress.advanceSteps(1).getSuccess());

            blockTexts = fetchBlockPlainTexts(blockRenderer);
            assertEquals(1, blockTexts.size());
            assertTrue(blockTexts.get(0).contains("50.000000000%"));
            assertFalse(childProgress.fetchState().getInterrupted());

            assertTrue(childProgress.complete().getSuccess());
            assertEquals(1, blockRenderer.fetchCommitInvocationCount());
            assertFalse(controller.hasActiveProgress());
        }
        finally {
            finalizeSessionSafely(childProgress);
            finalizeSessionSafely(parentProgress);
        }
    }

    @Test
    public void testParentCompleteFailedDoesNotCascadeToLiveChild() {
        RecordingTerminalProgressBlockRenderer blockRenderer = new RecordingTerminalProgressBlockRenderer(80);
        TerminalProgressControllerModule controller = buildNestedController(blockRenderer);

        LxProgressSessionInt parentProgress = null;
        LxProgressSessionInt childProgress = null;

        try {
            parentProgress = controller.startProgress("nest-parent").getData();
            childProgress = controller.startStepProgress("nest-child", 4).getData();

            assertTrue(parentProgress.updatePercent(42).getSuccess());
            assertTrue(childProgress.advanceSteps(1).getSuccess());

            ProcessingResult<TerminalProgressState> parentFinalResult = parentProgress.completeFailed();

            assertFalse(parentFinalResult.getSuccess());
            assertEquals(TerminalProgressStatus.FAILED, parentProgress.fetchState().getStatus());

            // no cascade: the child stays a live RUNNING session with its own row
            assertEquals(TerminalProgressStatus.RUNNING, childProgress.fetchState().getStatus());
            assertFalse(childProgress.fetchState().getInterrupted());
            assertTrue(controller.hasActiveProgress());

            ArrayList<String> blockTexts = fetchBlockPlainTexts(blockRenderer);
            assertEquals(1, blockTexts.size());
            assertTrue(blockTexts.get(0).contains("25.000000000%"));

            assertTrue(childProgress.complete().getSuccess());
            assertEquals(TerminalProgressStatus.COMPLETED, childProgress.fetchState().getStatus());
            assertEquals(1, blockRenderer.fetchCommitInvocationCount());
        }
        finally {
            finalizeSessionSafely(childProgress);
            finalizeSessionSafely(parentProgress);
        }
    }

    @Test
    public void testParentInterruptedCompletionDoesNotCascadeToChild() {
        RecordingTerminalProgressBlockRenderer blockRenderer = new RecordingTerminalProgressBlockRenderer(80);
        TerminalProgressControllerModule controller = buildNestedController(blockRenderer);

        LxProgressSessionInt parentProgress = null;
        LxProgressSessionInt childProgress = null;

        try {
            parentProgress = controller.startProgress("nest-parent").getData();
            childProgress = controller.startStepProgress("nest-child", 4).getData();

            assertTrue(parentProgress.updatePercent(42).getSuccess());
            assertTrue(childProgress.advanceSteps(1).getSuccess());

            // marking an interruption does not finalize the session: both rows
            // stay live until an explicit final call
            assertTrue(parentProgress.markInterrupted().getSuccess());
            assertEquals(TerminalProgressStatus.RUNNING, parentProgress.fetchState().getStatus());
            assertTrue(parentProgress.fetchState().getInterrupted());
            assertTrue(controller.hasActiveProgress());

            assertEquals(2, controller.fetchActiveStates().size());

            ProcessingResult<TerminalProgressState> parentFinalResult = parentProgress.completeInterrupted();

            assertFalse(parentFinalResult.getSuccess());
            assertEquals(TerminalProgressStatus.INTERRUPTED, parentProgress.fetchState().getStatus());

            // the child was never marked and completes normally afterwards
            assertEquals(TerminalProgressStatus.RUNNING, childProgress.fetchState().getStatus());
            assertFalse(childProgress.fetchState().getInterrupted());

            assertTrue(childProgress.complete().getSuccess());
            assertEquals(TerminalProgressStatus.COMPLETED, childProgress.fetchState().getStatus());
            assertEquals(1, blockRenderer.fetchCommitInvocationCount());
        }
        finally {
            finalizeSessionSafely(childProgress);
            finalizeSessionSafely(parentProgress);
        }
    }

    @Test
    public void testSiblingSessionsUnderOneParentKeepStartOrder() {
        RecordingTerminalProgressBlockRenderer blockRenderer = new RecordingTerminalProgressBlockRenderer(80);
        TerminalProgressControllerModule controller = buildNestedController(blockRenderer);

        LxProgressSessionInt parentProgress = null;
        LxProgressSessionInt firstChildProgress = null;
        LxProgressSessionInt secondChildProgress = null;

        try {
            parentProgress = controller.startProgress("nest-parent").getData();

            // implicit parent = innermost live session, so the first child
            // nests under the parent
            firstChildProgress = controller.startStepProgress("nest-child-a", 4).getData();

            // an explicit parent makes a true sibling of the first child
            secondChildProgress = controller.startProgress("nest-child-b", null, parentProgress).getData();

            assertNotNull(firstChildProgress);
            assertNotNull(secondChildProgress);

            assertTrue(parentProgress.updatePercent(10).getSuccess());
            assertTrue(firstChildProgress.advanceSteps(1).getSuccess());
            assertTrue(secondChildProgress.updatePercent(70).getSuccess());

            // start order is the stack order even for same-depth siblings, and
            // the latest sibling answers the innermost query
            List<TerminalProgressState> activeStates = controller.fetchActiveStates();
            assertEquals(3, activeStates.size());
            assertEquals("nest-parent", activeStates.get(0).getProgressName());
            assertEquals("nest-child-a", activeStates.get(1).getProgressName());
            assertEquals("nest-child-b", activeStates.get(2).getProgressName());
            assertEquals("nest-child-b", controller.fetchActiveState().getProgressName());

            TerminalFooterBlock lastBlock = blockRenderer.fetchLastRenderedBlock();
            assertNotNull(lastBlock);
            assertEquals(3, lastBlock.getLines().size());
            assertTrue(lastBlock.getLines().get(0).getPlainText().contains("10.000000000%"));
            assertTrue(lastBlock.getLines().get(1).getPlainText().contains("25.000000000%"));
            assertTrue(lastBlock.getLines().get(2).getPlainText().contains("70.000000000%"));

            // completing one sibling removes only its row; the other sibling
            // keeps its position under the parent
            assertTrue(firstChildProgress.complete().getSuccess());

            lastBlock = blockRenderer.fetchLastRenderedBlock();
            assertNotNull(lastBlock);
            assertEquals(2, lastBlock.getLines().size());
            assertTrue(lastBlock.getLines().get(0).getPlainText().contains("10.000000000%"));
            assertTrue(lastBlock.getLines().get(1).getPlainText().contains("70.000000000%"));
            assertEquals(0, blockRenderer.fetchCommitInvocationCount());

            assertTrue(secondChildProgress.complete().getSuccess());
            assertTrue(parentProgress.complete().getSuccess());
            assertEquals(1, blockRenderer.fetchCommitInvocationCount());
        }
        finally {
            finalizeSessionSafely(secondChildProgress);
            finalizeSessionSafely(firstChildProgress);
            finalizeSessionSafely(parentProgress);
        }
    }

    @Test
    public void testPerSessionAdvanceInterruptAndFailureStayIndependent() {
        RecordingTerminalProgressBlockRenderer blockRenderer = new RecordingTerminalProgressBlockRenderer(80);
        TerminalProgressControllerModule controller = buildNestedController(blockRenderer);

        LxProgressSessionInt parentProgress = null;
        LxProgressSessionInt childProgress = null;

        try {
            parentProgress = controller.startStepProgress("nest-parent-steps", 4).getData();
            childProgress = controller.startProgress("nest-child-percent").getData();

            assertNotNull(parentProgress);
            assertNotNull(childProgress);

            assertTrue(parentProgress.advanceSteps(2).getSuccess());
            assertEquals(2, parentProgress.fetchState().getCompletedSteps());
            assertEquals(50, parentProgress.fetchState().getPercent());

            assertTrue(childProgress.updatePercent(30).getSuccess());

            // interruption is per session: marking the parent leaves the
            // child state untouched and both sessions stay live
            assertTrue(parentProgress.markInterrupted().getSuccess());
            assertTrue(parentProgress.fetchState().getInterrupted());
            assertEquals(TerminalProgressStatus.RUNNING, parentProgress.fetchState().getStatus());
            assertFalse(childProgress.fetchState().getInterrupted());
            assertEquals(TerminalProgressStatus.RUNNING, childProgress.fetchState().getStatus());
            assertEquals(2, controller.fetchActiveStates().size());

            // step accounting continues independently on the interrupted
            // parent while it is still non-final
            assertTrue(parentProgress.advanceSteps(2).getSuccess());
            assertEquals(4, parentProgress.fetchState().getCompletedSteps());
            assertEquals(100, parentProgress.fetchState().getPercent());

            // a failed child finalizes only itself; the parent is still live
            ProcessingResult<TerminalProgressState> childFinalResult = childProgress.completeFailed();
            assertFalse(childFinalResult.getSuccess());
            assertEquals(TerminalProgressStatus.FAILED, childProgress.fetchState().getStatus());
            assertEquals(30, childProgress.fetchState().getPercent());

            assertTrue(controller.hasActiveProgress());
            assertEquals("nest-parent-steps", controller.fetchActiveState().getProgressName());

            ProcessingResult<TerminalProgressState> parentFinalResult = parentProgress.completeInterrupted();
            assertFalse(parentFinalResult.getSuccess());
            assertEquals(TerminalProgressStatus.INTERRUPTED, parentProgress.fetchState().getStatus());
            assertFalse(controller.hasActiveProgress());
            assertEquals(1, blockRenderer.fetchCommitInvocationCount());
        }
        finally {
            finalizeSessionSafely(childProgress);
            finalizeSessionSafely(parentProgress);
        }
    }

    @Test
    public void testSingleSessionRendersOneRowBlocksAndCommitsOnce() {
        RecordingTerminalProgressBlockRenderer blockRenderer = new RecordingTerminalProgressBlockRenderer(80);
        TerminalProgressControllerModule controller = buildNestedController(blockRenderer);

        LxProgressSessionInt progress = null;

        try {
            progress = controller.startStepProgress("single-bar", 3).getData();
            assertNotNull(progress);

            assertTrue(progress.advanceSteps(1).getSuccess());
            assertTrue(progress.advanceSteps(2).getSuccess());

            // backward compatibility: a lone session produces exactly the
            // same one-row block stream the single-bar renderer contract had
            ArrayList<TerminalFooterBlock> renderedBlocks = blockRenderer.fetchRenderedBlocks();
            assertFalse(renderedBlocks.isEmpty());

            for (int i = 0; i < renderedBlocks.size(); i++)
                assertEquals(1, renderedBlocks.get(i).getLines().size());

            List<TerminalProgressState> activeStates = controller.fetchActiveStates();
            assertEquals(1, activeStates.size());
            assertEquals("single-bar", activeStates.get(0).getProgressName());
            assertEquals("single-bar", controller.fetchActiveState().getProgressName());

            assertTrue(progress.complete().getSuccess());

            assertEquals(1, blockRenderer.fetchCommitInvocationCount());
            assertEquals(1, blockRenderer.fetchCommittedLines().size());
            assertNotNull(blockRenderer.fetchCommittedLines().get(0));
            assertTrue(controller.fetchActiveStates().isEmpty());
        }
        finally {
            finalizeSessionSafely(progress);
        }
    }

    @Test
    public void testHeadlessSimpleBackendKeepsStateWithoutVisibleFrames() {
        SimpleTerminalProgressRendererModule simpleBackend = new SimpleTerminalProgressRendererModule(80);

        runDetachedBackendScenario(simpleBackend);
    }

    @Test
    public void testDetachedPreTerminalBackendKeepsStateWithoutVisibleFrames() {
        ByteArrayOutputStream backendBytes = new ByteArrayOutputStream();
        PreTerminalProgressRendererModule detachedBackend = new PreTerminalProgressRendererModule(new PrintStream(backendBytes), false, 80);

        runDetachedBackendScenario(detachedBackend);
    }

    // shared scenario for the degraded backends: sessions still track their
    // full state machine and finalize cleanly while no live frame is ever
    // emitted; only the final lines reach the console stream
    private void runDetachedBackendScenario(
        LxTerminalProgressBlockRendererInt backendRenderer
    ) {
        ByteArrayOutputStream capturedBytes = new ByteArrayOutputStream();
        PrintStream capturedOutStream = new PrintStream(capturedBytes);
        PrintStream previousOutStream = System.out;

        System.setOut(capturedOutStream);

        TerminalProgressControllerModule controller = buildNestedController(backendRenderer);

        LxProgressSessionInt parentProgress = null;
        LxProgressSessionInt childProgress = null;

        try {
            parentProgress = controller.startProgress("detached-parent").getData();
            childProgress = controller.startStepProgress("detached-child", 4).getData();

            assertNotNull(parentProgress);
            assertNotNull(childProgress);
            assertEquals(2, controller.fetchActiveStates().size());
            assertEquals("detached-child", controller.fetchActiveState().getProgressName());

            assertTrue(parentProgress.updatePercent(40).getSuccess());
            assertTrue(childProgress.advanceSteps(1).getSuccess());

            assertTrue(childProgress.complete().getSuccess());
            assertTrue(parentProgress.complete().getSuccess());

            assertFalse(controller.hasActiveProgress());
            assertTrue(controller.fetchActiveStates().isEmpty());
        }
        finally {
            finalizeSessionSafely(childProgress);
            finalizeSessionSafely(parentProgress);
            System.setOut(previousOutStream);
        }

        // no live frame bytes were ever written: the only console output is
        // the two final lines, so the captured stream holds no carriage-return
        // frame protocol at all
        String capturedOutput = TestSupport.stripAnsiSequences(new String(capturedBytes.toByteArray(), StandardCharsets.UTF_8));
        assertFalse(capturedOutput.contains("\r"));
        assertEquals(2, TestSupport.countOccurrences(capturedOutput, "100.000000000%"));
    }

    @Test
    public void testAppConsoleWriteBetweenNestedFramesKeepsScrollbackAndRedraws() {
        ByteArrayOutputStream outBytes = new ByteArrayOutputStream();
        ByteArrayOutputStream errBytes = new ByteArrayOutputStream();
        PrintStream testOutStream = new PrintStream(outBytes, true);
        PrintStream testErrStream = new PrintStream(errBytes, true);

        System.setOut(testOutStream);
        System.setErr(testErrStream);

        // the pre-terminal backend wraps the console streams exactly like the
        // production pre-terminal path does
        PreTerminalProgressRendererModule preTerminalBackend = new PreTerminalProgressRendererModule(System.out, true, 80);
        TerminalProgressDisplayControllerModule displayController = new TerminalProgressDisplayControllerModule(preTerminalBackend);
        TerminalProgressControllerModule controller = new TerminalProgressControllerModule(new FacadeResolver(), new TerminalProgressLineBuilderModule(), displayController);

        LxProgressSessionInt parentProgress = null;
        LxProgressSessionInt childProgress = null;

        try {
            parentProgress = controller.startProgress("nest-e2e-parent", "parent-caption").getData();
            childProgress = controller.startStepProgress("nest-e2e-child", 4, "child-caption").getData();

            assertNotNull(parentProgress);
            assertNotNull(childProgress);

            assertTrue(parentProgress.updatePercent(42).getSuccess());
            assertTrue(childProgress.advanceSteps(1).getSuccess());

            // an application write between frames must erase the whole block,
            // land as one readable scrollback line and redraw the remaining rows
            System.out.println("nest-e2e-app-marker");

            assertFalse(childProgress.completeFailed().getSuccess());
            assertTrue(parentProgress.complete().getSuccess());

            // the last final commit released the footer wrapper and restored
            // the original console streams
            assertSame(testOutStream, System.out);
            assertSame(testErrStream, System.err);
        }
        finally {
            finalizeSessionSafely(childProgress);
            finalizeSessionSafely(parentProgress);
            System.setOut(this.realOutStream);
            System.setErr(this.realErrStream);
        }

        String rawOutput = new String(outBytes.toByteArray(), StandardCharsets.UTF_8);
        String plainOutput = TestSupport.stripAnsiSequences(rawOutput);

        assertEquals(1, TestSupport.countOccurrences(plainOutput, "nest-e2e-app-marker"));

        // the descriptions appear inside the strict line description column of
        // the live frames and the committed final lines, so presence is
        // asserted instead of an exact count
        assertTrue(plainOutput.contains("parent-caption"));
        assertTrue(plainOutput.contains("child-caption"));

        // the two-row block was live, the app line was written once and every
        // session produced its final line
        assertTrue(plainOutput.contains("42.000000000%"));
        assertTrue(plainOutput.contains("25.000000000%"));
        assertTrue(plainOutput.contains("100.000000000%"));

        // the child final line landed in scrollback and the surviving parent
        // row was repainted after it
        assertTrue(plainOutput.lastIndexOf("42.000000000%") > plainOutput.lastIndexOf("25.000000000%"));

        // the app write erased the whole two-row footer before printing
        assertTrue(rawOutput.contains("\u001B[1A\u001B[J"));
    }

    @Test
    public void testSessionCaptureReceivesNestedLiveFramesAndFinalLines() throws Exception {
        ByteArrayOutputStream downstreamBytes = new ByteArrayOutputStream();
        PrintStream testOutStream = new PrintStream(downstreamBytes, true);
        PrintStream testErrStream = new PrintStream(new ByteArrayOutputStream(), true);

        System.setOut(testOutStream);
        System.setErr(testErrStream);

        // production ordering: the session capture wraps the console streams
        // first, then the pre-terminal footer wraps on top of it
        TerminalSessionCaptureControllerModule captureController = new TerminalSessionCaptureControllerModule();

        LxProgressSessionInt parentProgress = null;
        LxProgressSessionInt childProgress = null;

        try {
            ProcessingResult<Boolean> captureStartResult = captureController.start(tempDir, "nested-session.log");
            assertTrue(captureStartResult.getSuccess());
            assertTrue(captureStartResult.getData());

            PreTerminalProgressRendererModule preTerminalBackend = new PreTerminalProgressRendererModule(System.out, true, 80);
            TerminalProgressDisplayControllerModule displayController = new TerminalProgressDisplayControllerModule(preTerminalBackend);
            TerminalProgressControllerModule controller = new TerminalProgressControllerModule(new FacadeResolver(), new TerminalProgressLineBuilderModule(), displayController);

            parentProgress = controller.startProgress("nest-capture-parent", "capture-parent-caption").getData();
            childProgress = controller.startStepProgress("nest-capture-child", 4, "capture-child-caption").getData();

            assertNotNull(parentProgress);
            assertNotNull(childProgress);

            assertTrue(parentProgress.updatePercent(42).getSuccess());
            assertTrue(childProgress.advanceSteps(1).getSuccess());

            System.out.println("nested-capture-app-line");

            assertTrue(childProgress.complete().getSuccess());
            assertTrue(parentProgress.complete().getSuccess());

            assertTrue(captureController.stop().getSuccess());
        }
        finally {
            finalizeSessionSafely(childProgress);
            finalizeSessionSafely(parentProgress);

            if (captureController.isCaptureActive())
                captureController.stop();

            System.setOut(this.realOutStream);
            System.setErr(this.realErrStream);
        }

        Path sessionFile = tempDir.resolve("nested-session.log");
        assertTrue(Files.exists(sessionFile));

        String sessionContent = new String(Files.readAllBytes(sessionFile), StandardCharsets.UTF_8);

        // application bytes, sanitized live frames and the final lines all
        // reached the session file exactly through the capture paths
        assertEquals(1, TestSupport.countOccurrences(sessionContent, "nested-capture-app-line"));
        assertTrue(sessionContent.contains("42.000000000%"));
        assertTrue(sessionContent.contains("25.000000000%"));
        assertTrue(sessionContent.contains("100.000000000%"));
        assertTrue(sessionContent.contains("capture-parent-caption"));
        assertTrue(sessionContent.contains("capture-child-caption"));
        assertFalse(sessionContent.contains("\u001B"));
    }

    @Test
    public void testBlinkThreadsExitWhenTheirSessionFinalizes() {
        RecordingTerminalProgressBlockRenderer blockRenderer = new RecordingTerminalProgressBlockRenderer(80);
        TerminalProgressControllerModule controller = buildNestedController(blockRenderer);

        // identity-based tracking: other test classes may leave their own
        // blink threads alive in this shared JVM, so only the threads spawned
        // by this test's sessions are observed
        ArrayList<Thread> blinkThreadsBefore = fetchBlinkThreads();
        Set<Thread> knownBlinkThreads = new HashSet<Thread>(blinkThreadsBefore);

        LxProgressSessionInt parentProgress = null;
        LxProgressSessionInt childProgress = null;

        try {
            parentProgress = controller.startProgress("nest-blink-parent").getData();
            childProgress = controller.startStepProgress("nest-blink-child", 4).getData();

            assertNotNull(parentProgress);
            assertNotNull(childProgress);

            ArrayList<Thread> blinkThreadsAfter = fetchBlinkThreads();
            ArrayList<Thread> spawnedBlinkThreads = new ArrayList<>();

            for (int i = 0; i < blinkThreadsAfter.size(); i++) {
                Thread blinkThread = blinkThreadsAfter.get(i);
                if (!knownBlinkThreads.contains(blinkThread))
                    spawnedBlinkThreads.add(blinkThread);
            }

            // one daemon blink driver per live session, started synchronously
            // with the first frame render
            assertEquals(2, spawnedBlinkThreads.size());

            for (int i = 0; i < spawnedBlinkThreads.size(); i++) {
                assertTrue(spawnedBlinkThreads.get(i).getName().startsWith(BLINK_THREAD_NAME_PREFIX));
                assertTrue(spawnedBlinkThreads.get(i).isAlive());
            }

            assertTrue(childProgress.complete().getSuccess());
            assertTrue(parentProgress.complete().getSuccess());

            // a blink thread observes its final state on the next tick, so the
            // exit is polled with a bounded deadline instead of a fixed sleep
            long deadlineNanos = System.nanoTime() + 10000000000L;
            boolean allBlinkThreadsExited = false;

            while (System.nanoTime() < deadlineNanos) {
                allBlinkThreadsExited = true;

                for (int i = 0; i < spawnedBlinkThreads.size(); i++) {
                    if (spawnedBlinkThreads.get(i).isAlive()) {
                        allBlinkThreadsExited = false;
                        break;
                    }
                }

                if (allBlinkThreadsExited)
                    break;

                try {
                    Thread.sleep(50);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }

            assertTrue(allBlinkThreadsExited, "Blink threads are still alive after every session finalized.");
        }
        finally {
            finalizeSessionSafely(childProgress);
            finalizeSessionSafely(parentProgress);
        }
    }

    @Test
    public void testVisibleRowCapCollapsesAncestorsWithSummaryRow() {
        RecordingTerminalProgressBlockRenderer blockRenderer = new RecordingTerminalProgressBlockRenderer(80);
        TerminalProgressControllerModule controller = buildNestedController(blockRenderer);

        ArrayList<LxProgressSessionInt> startedProgresses = new ArrayList<>();

        try {
            int sessionCount = TerminalProgressDisplayControllerModule.MAX_VISIBLE_PROGRESS_ROWS + 2;

            for (int i = 0; i < sessionCount; i++) {
                ProcessingResult<LxProgressSessionInt> startResult = controller.startProgress("cap-session-" + (i + 1));
                assertTrue(startResult.getSuccess());
                startedProgresses.add(startResult.getData());
            }

            // the model keeps every session even though the display is capped
            assertEquals(sessionCount, controller.fetchActiveStates().size());
            assertEquals("cap-session-" + sessionCount, controller.fetchActiveState().getProgressName());

            TerminalFooterBlock lastBlock = blockRenderer.fetchLastRenderedBlock();
            assertNotNull(lastBlock);
            assertEquals(TerminalProgressDisplayControllerModule.MAX_VISIBLE_PROGRESS_ROWS, lastBlock.getLines().size());
            // the collapsed ancestors render as a strict zero-percent progress
            // row named "… +N more"
            assertTrue(lastBlock.getLines().get(0).getPlainText().startsWith("… +3 more"));
            assertTrue(lastBlock.getLines().get(0).getPlainText().contains("0.000000000%"));
            assertTrue(lastBlock.getLines().get(0).getPlainText().contains("~--:--:--"));

            // leaf-most rows always stay visible behind the summary row
            assertTrue(lastBlock.getLines().get(lastBlock.getLines().size() - 1).getPlainText().contains("0.000000000%"));

            // every session still finalizes independently and the backend
            // footer commits exactly once when the last one ends
            for (int i = startedProgresses.size() - 1; i >= 0; i--)
                assertTrue(startedProgresses.get(i).complete().getSuccess());

            assertEquals(1, blockRenderer.fetchCommitInvocationCount());
            assertFalse(controller.hasActiveProgress());
        }
        finally {
            for (int i = startedProgresses.size() - 1; i >= 0; i--)
                finalizeSessionSafely(startedProgresses.get(i));
        }
    }
}
