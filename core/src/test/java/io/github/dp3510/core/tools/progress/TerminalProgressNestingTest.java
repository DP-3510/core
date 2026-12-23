package io.github.dp3510.core.tools.progress;
// java
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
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
    private static final String BLINK_CLOCK_THREAD_NAME = "terminal-progress-blink-clock";
    private static final String BLINK_PHASE_PROBE_SESSION_ID = "nesting-blink-phase-probe";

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

    // blink-phase probe: subscribed to the shared clock AFTER the sessions
    // under test, so its tick callback runs last inside the same clock tick —
    // by then every session already re-rendered its row with the phase of
    // THIS tick and the composite block carries the synced frontier cells
    private static final class BlinkPhaseProbe implements TerminalProgressBlinkClockModule.BlinkSubscriber {

        // VARIABLES
        private final Object PROBE_LOCK;
        private final ArrayList<String> OBSERVATIONS;
        private final RecordingTerminalProgressBlockRenderer BLOCK_RENDERER;
        private volatile boolean alive;

        // CONSTRUCTORS
        private BlinkPhaseProbe(
            RecordingTerminalProgressBlockRenderer blockRenderer
        ) {
            this.PROBE_LOCK = new Object();
            this.OBSERVATIONS = new ArrayList<>();
            this.BLOCK_RENDERER = blockRenderer;
            this.alive = true;
        }

        // GETTERS
        ArrayList<String> fetchObservations() {
            synchronized (this.PROBE_LOCK) {
                return new ArrayList<>(this.OBSERVATIONS);
            }
        }

        // WRITE
        void setAlive(
            boolean alive
        ) {
            this.alive = alive;
        }

        // IMPL
        @Override
        public void onBlinkTick(
            boolean frontierCellFilled
        ) {
            // runs on the shared ticker thread after every session's tick
            // callback for this tick, so the last composite block already
            // carries this tick's phase on every row
            TerminalFooterBlock lastBlock = this.BLOCK_RENDERER.fetchLastRenderedBlock();

            if (lastBlock == null || lastBlock.getLines().size() < 2)
                return;

            String firstBarCells = extractBarCells(lastBlock.getLines().get(0).getPlainText());
            String secondBarCells = extractBarCells(lastBlock.getLines().get(1).getPlainText());

            synchronized (this.PROBE_LOCK) {
                this.OBSERVATIONS.add(frontierCellFilled + "|" + firstBarCells + "|" + secondBarCells);
            }
        }

        @Override
        public boolean isBlinkSubscriberAlive() {
            return this.alive;
        }
    }

    private static String extractBarCells(
        String plainText
    ) {
        int openBracket = plainText.indexOf('[');
        int closeBracket = openBracket < 0 ? -1 : plainText.indexOf(']', openBracket);

        if (openBracket < 0 || closeBracket < 0)
            return "";

        return plainText.substring(openBracket + 1, closeBracket);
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

    // collects every live thread whose name carries the blink prefix; the
    // shared ticker "terminal-progress-blink-clock" is included and the
    // caller separates it from any stale per-session driver
    private ArrayList<Thread> fetchBlinkThreads() {
        ArrayList<Thread> blinkThreads = new ArrayList<>();
        Set<Thread> liveThreads = Thread.getAllStackTraces().keySet();

        for (Thread thread : liveThreads) {
            if (thread.getName() != null && thread.getName().startsWith(BLINK_THREAD_NAME_PREFIX))
                blinkThreads.add(thread);
        }

        return blinkThreads;
    }

    private ArrayList<Thread> fetchBlinkClockThreads() {
        ArrayList<Thread> clockThreads = new ArrayList<>();
        ArrayList<Thread> blinkThreads = fetchBlinkThreads();

        for (int i = 0; i < blinkThreads.size(); i++) {
            if (BLINK_CLOCK_THREAD_NAME.equals(blinkThreads.get(i).getName()))
                clockThreads.add(blinkThreads.get(i));
        }

        return clockThreads;
    }

    private ArrayList<Thread> fetchPerSessionBlinkThreads() {
        ArrayList<Thread> perSessionBlinkThreads = new ArrayList<>();
        ArrayList<Thread> blinkThreads = fetchBlinkThreads();

        for (int i = 0; i < blinkThreads.size(); i++) {
            if (!BLINK_CLOCK_THREAD_NAME.equals(blinkThreads.get(i).getName()))
                perSessionBlinkThreads.add(blinkThreads.get(i));
        }

        return perSessionBlinkThreads;
    }

    private ArrayList<Thread> awaitBlinkClockThreads(
        long timeoutMillis
    ) {
        long deadlineMillis = System.currentTimeMillis() + timeoutMillis;
        ArrayList<Thread> clockThreads = fetchBlinkClockThreads();

        while (clockThreads.isEmpty() && System.currentTimeMillis() < deadlineMillis) {
            try {
                Thread.sleep(50);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }

            clockThreads = fetchBlinkClockThreads();
        }

        return clockThreads;
    }

    private boolean awaitRenderBlockCountAtLeast(
        RecordingTerminalProgressBlockRenderer blockRenderer,
        int minimumCount,
        long timeoutMillis
    ) {
        long deadlineMillis = System.currentTimeMillis() + timeoutMillis;

        while (System.currentTimeMillis() < deadlineMillis) {
            if (blockRenderer.fetchRenderBlockInvocationCount() >= minimumCount)
                return true;

            try {
                Thread.sleep(50);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }

        return blockRenderer.fetchRenderBlockInvocationCount() >= minimumCount;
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
        Path sessionFile = tempDir.resolve("nested-session.log");
        String sessionContent = "";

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

            // the final comment lines ("Terminal progress [..] [caption]
            // completed in ..") reach the console through the shared ASYNC
            // log sink, so they can still be queued when complete() returns;
            // the capture writer flushes every captured write, so poll the
            // session file until both captions have landed — stopping the
            // capture first would race the async writer and lose the lines
            long captureDeadlineMillis = System.currentTimeMillis() + 15000L;

            while (System.currentTimeMillis() < captureDeadlineMillis) {
                sessionContent = Files.exists(sessionFile)
                    ? new String(Files.readAllBytes(sessionFile), StandardCharsets.UTF_8)
                    : "";

                if (sessionContent.contains("capture-parent-caption") && sessionContent.contains("capture-child-caption"))
                    break;

                Thread.sleep(50);
            }

            assertTrue(sessionContent.contains("capture-parent-caption") && sessionContent.contains("capture-child-caption"),
                "Timed out waiting for the async console sink to deliver the final comment lines into the session capture.");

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

        assertTrue(Files.exists(sessionFile));

        sessionContent = new String(Files.readAllBytes(sessionFile), StandardCharsets.UTF_8);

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
    public void testNestedSessionsShareOneBlinkClockThreadAndStopBlinkingAfterFinalize() throws Exception {
        RecordingTerminalProgressBlockRenderer blockRenderer = new RecordingTerminalProgressBlockRenderer(80);
        TerminalProgressControllerModule controller = buildNestedController(blockRenderer);

        LxProgressSessionInt parentProgress = null;
        LxProgressSessionInt childProgress = null;

        try {
            parentProgress = controller.startProgress("nest-blink-parent").getData();
            childProgress = controller.startStepProgress("nest-blink-child", 4).getData();

            assertNotNull(parentProgress);
            assertNotNull(childProgress);

            // both sessions subscribed to the shared clock during
            // renderInitial; the lazily started ticker is the ONLY blink
            // thread allowed to exist, and it is a daemon
            ArrayList<Thread> clockThreads = awaitBlinkClockThreads(10000);
            assertEquals(1, clockThreads.size(), "Exactly one shared blink clock ticker thread may exist.");
            assertTrue(clockThreads.get(0).isDaemon());
            assertTrue(clockThreads.get(0).isAlive());

            // the former per-session "terminal-progress-blink-<id>" drivers
            // are gone for good: no thread may carry the blink prefix except
            // the shared clock ticker itself
            assertTrue(fetchPerSessionBlinkThreads().isEmpty(),
                "Per-session blink driver threads must not exist; only the shared clock ticker is allowed.");

            // live sessions report blink-subscriber liveness so the clock
            // keeps dispatching ticks to them
            assertTrue(((TerminalProgressModule) parentProgress).isBlinkSubscriberAlive());
            assertTrue(((TerminalProgressModule) childProgress).isBlinkSubscriberAlive());

            // without any further updates the shared clock keeps re-rendering
            // the composite block: each tick flips the frontier phase and
            // both live rows repaint together
            int renderCountBeforeBlink = blockRenderer.fetchRenderBlockInvocationCount();
            assertTrue(awaitRenderBlockCountAtLeast(blockRenderer, renderCountBeforeBlink + 1, 10000),
                "The shared blink clock must keep re-rendering live nested sessions.");

            assertTrue(childProgress.complete().getSuccess());
            assertTrue(parentProgress.complete().getSuccess());

            // finalized sessions are dead subscribers: they report not-alive
            // and were unsubscribed, so no tick can reach them anymore
            assertFalse(((TerminalProgressModule) parentProgress).isBlinkSubscriberAlive());
            assertFalse(((TerminalProgressModule) childProgress).isBlinkSubscriberAlive());

            // settle any in-flight tick, then prove the block stops
            // repainting: with both sessions unsubscribed no blink render
            // can reach the composite block anymore (two default 500 ms
            // periods plus margin)
            Thread.sleep(600);
            int settledRenderCount = blockRenderer.fetchRenderBlockInvocationCount();
            Thread.sleep(1300);
            assertEquals(settledRenderCount, blockRenderer.fetchRenderBlockInvocationCount(),
                "No blink-driven renders may reach the composite block after every session finalized.");
        }
        finally {
            finalizeSessionSafely(childProgress);
            finalizeSessionSafely(parentProgress);
        }
    }

    @Test
    public void testNestedSessionsFlipFrontierCellsInPhaseOnEverySharedTick() {
        RecordingTerminalProgressBlockRenderer blockRenderer = new RecordingTerminalProgressBlockRenderer(80);
        TerminalProgressControllerModule controller = buildNestedController(blockRenderer);

        TerminalProgressBlinkClockModule blinkClock = TerminalProgressBlinkClockModule.shared();
        BlinkPhaseProbe phaseProbe = new BlinkPhaseProbe(blockRenderer);

        LxProgressSessionInt parentProgress = null;
        LxProgressSessionInt childProgress = null;

        try {
            parentProgress = controller.startProgress("sync-blink-parent").getData();
            childProgress = controller.startProgress("sync-blink-child", null, parentProgress).getData();

            assertNotNull(parentProgress);
            assertNotNull(childProgress);

            // identical percent on both sessions gives identical bar
            // geometry, so only the shared frontier phase can differ between
            // the two rows of one composite block
            assertTrue(parentProgress.updatePercent(38).getSuccess());
            assertTrue(childProgress.updatePercent(38).getSuccess());

            // the probe subscribes AFTER both sessions, so inside every clock
            // tick it observes the composite block after both sessions
            // already re-rendered with this tick's phase
            blinkClock.subscribe(BLINK_PHASE_PROBE_SESSION_ID, phaseProbe);

            long deadlineMillis = System.currentTimeMillis() + 15000;
            ArrayList<String> observations = phaseProbe.fetchObservations();

            while (observations.size() < 2 && System.currentTimeMillis() < deadlineMillis) {
                try {
                    Thread.sleep(50);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }

                observations = phaseProbe.fetchObservations();
            }

            // at least two full ticks must have been observed through the
            // probe; consecutive ticks always alternate the shared phase
            assertTrue(observations.size() >= 2,
                "The blink phase probe did not observe two shared clock ticks. Observations: [" + observations.size() + "]");

            for (int i = 0; i < observations.size(); i++) {
                String[] observationParts = observations.get(i).split("\\|");
                assertEquals(3, observationParts.length, "Malformed blink phase observation: [" + observations.get(i) + "]");

                boolean phaseOn = Boolean.parseBoolean(observationParts[0]);
                String parentBarCells = observationParts[1];
                String childBarCells = observationParts[2];

                // both rows of the same composite block carry the SAME
                // frontier cell: nested bars can never drift out of phase
                assertEquals(parentBarCells, childBarCells,
                    "Nested progress rows must share one blink phase per tick. Observation: [" + observations.get(i) + "]");

                // 38% of the 10-cell bar fills 3 cells; the frontier cell adds
                // one '#' exactly while the shared phase is on
                int hashCount = 0;
                for (int c = 0; c < parentBarCells.length(); c++) {
                    if (parentBarCells.charAt(c) == '#')
                        hashCount++;
                }

                assertEquals(phaseOn ? 4 : 3, hashCount,
                    "The frontier cell must follow the shared tick phase. Observation: [" + observations.get(i) + "]");
            }

            // consecutive observations prove the phase really alternates tick
            // over tick instead of being stuck on one value
            String[] firstParts = observations.get(0).split("\\|");
            String[] secondParts = observations.get(1).split("\\|");
            assertNotEquals(firstParts[0], secondParts[0],
                "The shared blink phase must alternate between consecutive ticks.");
        }
        finally {
            phaseProbe.setAlive(false);
            blinkClock.unsubscribe(BLINK_PHASE_PROBE_SESSION_ID);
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
