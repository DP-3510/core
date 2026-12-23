package io.github.dp3510.core.tools.progress;
// java
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.RecordingTerminalProgressRenderer;
import io.github.dp3510.core.TestSupport;
import io.github.dp3510.core.modules.DebuggingModule;
import io.github.dp3510.core.interfaces.terminal.LxTerminalProgressRendererInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class TerminalProgressModuleTest {

    private static final String GREEN = "\u001B[32m";
    private static final String RED = "\u001B[31m";

    private final DebuggingModule originalDebuggingModule = ModuleManager.getDebuggingModule();

    private final StringBuilder captured = new StringBuilder();

    @BeforeEach
    public void installOutputCapture() {
        ModuleManager.setDebuggingModule(TestSupport.allOutputEnabledModule());
        TestSupport.installCaptureSink(captured);
    }

    @AfterEach
    public void restoreRuntimeState() {
        LogOutputModule.getInstance().resetSink();
        ModuleManager.setDebuggingModule(originalDebuggingModule);
    }

    // SUPPORT
    private TerminalProgressModule buildPercentProgress(
        RecordingTerminalProgressRenderer renderer
    ) {
        return new TerminalProgressModule("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, 0, renderer, new TerminalProgressLineBuilderModule(), null);
    }

    private TerminalProgressModule buildStepProgress(
        long totalSteps,
        RecordingTerminalProgressRenderer renderer
    ) {
        return new TerminalProgressModule("terminal-progress-1", "test-progress", TerminalProgressMode.STEPS, totalSteps, renderer, new TerminalProgressLineBuilderModule(), null);
    }

    // TESTS
    @Test
    public void testInitialStateIsZeroPercentRunning() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgressModule progress = buildPercentProgress(renderer);

        TerminalProgressState state = progress.fetchState();
        assertEquals(0, state.getPercent());
        assertEquals(TerminalProgressStatus.RUNNING, state.getStatus());
        assertFalse(state.getInterrupted());
        assertEquals(0, state.getUpdateSequence());
        assertFalse(state.isFinal());
    }

    @Test
    public void testInvalidPercentInputDoesNotMutateOrRender() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgressModule progress = buildPercentProgress(renderer);

        assertFalse(progress.updatePercent(-1).getSuccess());
        assertFalse(progress.updatePercent(101).getSuccess());

        TerminalProgressState state = progress.fetchState();
        assertEquals(0, state.getPercent());
        assertEquals(0, state.getUpdateSequence());
        assertEquals(0, renderer.fetchRenderInvocationCount());
    }

    @Test
    public void testAcceptedPercentUpdateMutatesAndRenders() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgressModule progress = buildPercentProgress(renderer);

        ProcessingResult<TerminalProgressState> updateResult = progress.updatePercent(38);

        assertTrue(updateResult.getSuccess());
        assertEquals(38, updateResult.getData().getPercent());
        assertEquals(1, updateResult.getData().getUpdateSequence());
        assertEquals(1, renderer.fetchRenderInvocationCount());
    }

    @Test
    public void testPercentUpdateIsRejectedInStepsMode() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgressModule progress = buildStepProgress(13, renderer);

        assertFalse(progress.updatePercent(38).getSuccess());
        assertEquals(0, progress.fetchState().getUpdateSequence());
    }

    @Test
    public void testStepUpdateIsRejectedInPercentMode() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgressModule progress = buildPercentProgress(renderer);

        assertFalse(progress.updateSteps(1).getSuccess());
        assertFalse(progress.advanceStep().getSuccess());
        assertFalse(progress.advanceSkippedSteps(1).getSuccess());
        assertEquals(0, progress.fetchState().getUpdateSequence());
    }

    @Test
    public void testStepPercentUsesFloorRounding() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgressModule progress = buildStepProgress(13, renderer);

        ProcessingResult<TerminalProgressState> updateResult = progress.updateSteps(5);

        assertTrue(updateResult.getSuccess());
        assertEquals(38, updateResult.getData().getPercent());
    }

    @Test
    public void testStepUpdateBeyondTotalIsRejected() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgressModule progress = buildStepProgress(13, renderer);

        assertFalse(progress.updateSteps(14).getSuccess());
        assertEquals(0, progress.fetchState().getCompletedSteps());
    }

    @Test
    public void testAdvanceStepsRejectsZeroNegativeAndOverflow() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgressModule progress = buildStepProgress(3, renderer);

        assertFalse(progress.advanceSteps(0).getSuccess());
        assertFalse(progress.advanceSteps(-1).getSuccess());
        assertFalse(progress.advanceSteps(4).getSuccess());

        assertTrue(progress.advanceSteps(2).getSuccess());
        assertFalse(progress.advanceSteps(2).getSuccess());

        assertEquals(2, progress.fetchState().getCompletedSteps());
    }

    @Test
    public void testAdvanceSkippedStepsCountsTowardsPercent() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgressModule progress = buildStepProgress(13, renderer);

        assertTrue(progress.advanceStep().getSuccess());
        assertTrue(progress.advanceSkippedSteps(6).getSuccess());

        TerminalProgressState state = progress.fetchState();
        assertEquals(1, state.getCompletedSteps());
        assertEquals(6, state.getSkippedSteps());
        assertEquals(53, state.getPercent());
    }

    @Test
    public void testAdvanceSkippedStepsOverflowIsRejected() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgressModule progress = buildStepProgress(13, renderer);

        assertTrue(progress.advanceSteps(6).getSuccess());
        assertFalse(progress.advanceSkippedSteps(8).getSuccess());

        assertEquals(0, progress.fetchState().getSkippedSteps());
    }

    @Test
    public void testUnchangedContentFrameIsCoalesced() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgressModule progress = buildPercentProgress(renderer);

        assertTrue(progress.updatePercent(38).getSuccess());
        assertTrue(progress.updatePercent(38).getSuccess());

        assertEquals(1, renderer.fetchRenderInvocationCount());
        assertEquals(2, progress.fetchState().getUpdateSequence());
    }

    @Test
    public void testCompleteForcesHundredPercentAndCompletedSteps() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgressModule progress = buildStepProgress(5, renderer);

        assertTrue(progress.advanceSteps(2).getSuccess());

        ProcessingResult<TerminalProgressState> finalResult = progress.complete();

        assertTrue(finalResult.getSuccess());
        assertEquals(ProcessingResult.LogStatus.MESSAGE, finalResult.getLogStatus());

        TerminalProgressState finalState = finalResult.getData();
        assertEquals(TerminalProgressStatus.COMPLETED, finalState.getStatus());
        assertEquals(100, finalState.getPercent());
        assertEquals(5, finalState.getCompletedSteps());
        assertTrue(finalState.isFinal());

        assertEquals(1, renderer.fetchCommitInvocationCount());
        assertTrue(renderer.fetchCommittedLines().get(0).getPlainText().contains("100.000000000%"));
    }

    @Test
    public void testFinalTransitionHappensExactlyOnce() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgressModule progress = buildPercentProgress(renderer);

        assertTrue(progress.complete().getSuccess());

        assertFalse(progress.complete().getSuccess());
        assertFalse(progress.completeInterrupted().getSuccess());
        assertFalse(progress.completeFailed().getSuccess());

        assertEquals(1, renderer.fetchCommitInvocationCount());
        assertEquals(TerminalProgressStatus.COMPLETED, progress.fetchState().getStatus());
    }

    @Test
    public void testUpdatesAfterFinalAreRejectedWithoutRendering() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgressModule progress = buildPercentProgress(renderer);

        assertTrue(progress.complete().getSuccess());

        int renderCountAfterFinal = renderer.fetchRenderInvocationCount();

        assertFalse(progress.updatePercent(38).getSuccess());
        assertFalse(progress.markInterrupted().getSuccess());

        assertEquals(renderCountAfterFinal, renderer.fetchRenderInvocationCount());
        assertEquals(1, renderer.fetchCommitInvocationCount());
    }

    @Test
    public void testMarkInterruptedIsStickyAndIdempotent() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgressModule progress = buildPercentProgress(renderer);

        ProcessingResult<TerminalProgressState> markResult = progress.markInterrupted();

        assertTrue(markResult.getSuccess());
        assertTrue(markResult.getData().getInterrupted());
        assertEquals(TerminalProgressStatus.RUNNING, markResult.getData().getStatus());

        long sequenceAfterMark = progress.fetchState().getUpdateSequence();

        ProcessingResult<TerminalProgressState> repeatMarkResult = progress.markInterrupted();
        assertTrue(repeatMarkResult.getSuccess());
        assertEquals(sequenceAfterMark, progress.fetchState().getUpdateSequence());
    }

    @Test
    public void testCleanupUpdatesAfterInterruptionRenderRed() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgressModule progress = buildPercentProgress(renderer);

        assertTrue(progress.updatePercent(30).getSuccess());
        assertTrue(progress.markInterrupted().getSuccess());
        assertTrue(progress.updatePercent(40).getSuccess());

        TerminalFooterLine lastRenderedLine = renderer.fetchLastRenderedLine();
        assertNotNull(lastRenderedLine);
        assertTrue(lastRenderedLine.getColoredText().contains(RED));
        assertFalse(lastRenderedLine.getColoredText().contains(GREEN));
    }

    @Test
    public void testStickyInterruptedCompleteFinalizesInterruptedNeverGreen() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgressModule progress = buildPercentProgress(renderer);

        assertTrue(progress.updatePercent(38).getSuccess());
        assertTrue(progress.markInterrupted().getSuccess());

        ProcessingResult<TerminalProgressState> finalResult = progress.complete();

        assertFalse(finalResult.getSuccess());
        assertEquals(ProcessingResult.LogStatus.WARNING, finalResult.getLogStatus());
        assertEquals(TerminalProgressStatus.INTERRUPTED, finalResult.getData().getStatus());
        assertEquals(38, finalResult.getData().getPercent());

        TerminalFooterLine committedLine = renderer.fetchCommittedLines().get(0);
        assertTrue(committedLine.getColoredText().contains(RED));
        assertFalse(committedLine.getColoredText().contains(GREEN));
    }

    @Test
    public void testCompleteInterruptedPreservesLatestPercent() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgressModule progress = buildPercentProgress(renderer);

        assertTrue(progress.updatePercent(38).getSuccess());

        ProcessingResult<TerminalProgressState> finalResult = progress.completeInterrupted();

        assertFalse(finalResult.getSuccess());
        assertEquals(ProcessingResult.LogStatus.WARNING, finalResult.getLogStatus());
        assertEquals(TerminalProgressStatus.INTERRUPTED, finalResult.getData().getStatus());
        assertEquals(38, finalResult.getData().getPercent());
        assertTrue(finalResult.getData().getInterrupted());
    }

    @Test
    public void testCompleteFailedProducesDistinctFailedState() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgressModule progress = buildPercentProgress(renderer);

        assertTrue(progress.updatePercent(38).getSuccess());

        ProcessingResult<TerminalProgressState> finalResult = progress.completeFailed();

        assertFalse(finalResult.getSuccess());
        assertEquals(ProcessingResult.LogStatus.ERROR, finalResult.getLogStatus());
        assertEquals(TerminalProgressStatus.FAILED, finalResult.getData().getStatus());
        assertEquals(38, finalResult.getData().getPercent());
        assertFalse(finalResult.getData().getInterrupted());
    }

    @Test
    public void testStickyInterruptionDominatesFailure() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgressModule progress = buildPercentProgress(renderer);

        assertTrue(progress.markInterrupted().getSuccess());

        ProcessingResult<TerminalProgressState> finalResult = progress.completeFailed();

        assertEquals(TerminalProgressStatus.INTERRUPTED, finalResult.getData().getStatus());
        assertEquals(ProcessingResult.LogStatus.WARNING, finalResult.getLogStatus());
    }

    @Test
    public void testFinalBarIsPrintedToStdoutAndFinalMessageIsStatsOnly() {
        PrintStream previousOut = System.out;
        ByteArrayOutputStream stdoutCapture = new ByteArrayOutputStream();
        System.setOut(new PrintStream(stdoutCapture, true, StandardCharsets.UTF_8));

        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgressModule progress = buildPercentProgress(renderer);

        try {
            ProcessingResult<TerminalProgressState> finalResult = progress.complete();

            // the second ProcessingResult message carries stats only, no colored bar
            String message = finalResult.getMessage();
            assertEquals("Final state: completed [0], skipped [0], total [0].", message);
            assertFalse(message.contains("\u001B"));
            assertFalse(message.contains("\r"));
            assertFalse(message.contains("\n"));
            assertFalse(message.matches("(?s).*\u001B\\[[0-9;]*[A-Z].*"), "final message must not contain cursor or erase sequences: " + message);

            // the colored bar line itself was printed directly to stdout
            String stdoutText = new String(stdoutCapture.toByteArray(), StandardCharsets.UTF_8);
            String[] stdoutLines = stdoutText.split("\n");

            String barLine = null;
            for (int i = 0; i < stdoutLines.length; i++) {
                if (stdoutLines[i].contains("%"))
                    barLine = stdoutLines[i];
            }

            assertNotNull(barLine, "stdout must contain the printed progress bar line");
            assertTrue(barLine.contains(GREEN));
            assertTrue(barLine.contains("100"));
            assertFalse(barLine.contains("\r"));
            assertEquals(80 - TerminalProgressLineBuilderModule.WRAP_SAFETY_MARGIN, TestSupport.stripAnsiSequences(barLine).length());
            assertEquals(1, TestSupport.countOccurrences(TestSupport.stripAnsiSequences(stdoutText), "100.000000000%"));
        }
        finally {
            System.setOut(previousOut);
        }
    }

    @Test
    public void testRendererCommitFailureDoesNotSuppressFinalEmission() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        renderer.failOnCommit(true);
        TerminalProgressModule progress = buildPercentProgress(renderer);

        ProcessingResult<TerminalProgressState> finalResult = progress.complete();

        assertTrue(finalResult.getSuccess());
        assertEquals(TerminalProgressStatus.COMPLETED, finalResult.getData().getStatus());
        assertEquals(100, finalResult.getData().getPercent());
    }

    @Test
    public void testInterruptedFinalBarIsPrintedToStdoutInRed() {
        PrintStream previousOut = System.out;
        ByteArrayOutputStream stdoutCapture = new ByteArrayOutputStream();
        System.setOut(new PrintStream(stdoutCapture, true, StandardCharsets.UTF_8));

        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgressModule progress = buildPercentProgress(renderer);

        try {
            assertTrue(progress.updatePercent(38).getSuccess());

            ProcessingResult<TerminalProgressState> finalResult = progress.completeInterrupted();

            // the final message stays stats-only; the red bar goes to stdout directly
            assertTrue(finalResult.getMessage().startsWith("Final state:"));
            assertFalse(finalResult.getMessage().contains(RED));

            String stdoutText = new String(stdoutCapture.toByteArray(), StandardCharsets.UTF_8);
            assertTrue(stdoutText.contains(RED));
            assertTrue(TestSupport.stripAnsiSequences(stdoutText).contains("38.000000000%"));
        }
        finally {
            System.setOut(previousOut);
        }
    }

    @Test
    public void testFinalCommentIsEmittedSeparatelyWithoutBarContent() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgressModule progress = buildPercentProgress(renderer);

        ProcessingResult<TerminalProgressState> finalResult = progress.complete();

        assertTrue(finalResult.getSuccess());
        assertEquals(ProcessingResult.LogStatus.MESSAGE, finalResult.getLogStatus());

        String capturedOutput = TestSupport.fetchCapturedText(captured);
        assertEquals(1, TestSupport.countOccurrences(capturedOutput, "Terminal progress [test-progress] completed in"));
        assertEquals(1, TestSupport.countOccurrences(capturedOutput, "Final state:"));
        assertTrue(capturedOutput.contains("completed [0], skipped [0], total [0]."));

        // the comment line carries no progress bar content
        String[] outputLines = capturedOutput.split("\n");
        for (int i = 0; i < outputLines.length; i++) {
            if (outputLines[i].contains("Terminal progress [test-progress] completed in"))
                assertFalse(outputLines[i].contains("Final state:"));
        }
    }

    @Test
    public void testFinalCommentUsesContextPrefixVerbatim() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgressModule progress = buildPercentProgress(renderer);

        TerminalProgressFinalMessageContext context = new TerminalProgressFinalMessageContext(
            "Bootstrap finished ok.",
            "Bootstrap was stopped.",
            "Bootstrap broke."
        );

        ProcessingResult<TerminalProgressState> finalResult = progress.complete(context);

        assertTrue(finalResult.getSuccess());
        assertTrue(finalResult.getMessage().startsWith("Final state:"));

        String capturedOutput = TestSupport.fetchCapturedText(captured);
        assertEquals(1, TestSupport.countOccurrences(capturedOutput, "Bootstrap finished ok."));
        assertEquals(1, TestSupport.countOccurrences(capturedOutput, "Final state:"));
    }

    @Test
    public void testFinalCommentContainsDescriptionAndElapsedDuration() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgressModule progress = new TerminalProgressModule("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, 0, renderer, new TerminalProgressLineBuilderModule(), "loading market data");

        assertEquals("loading market data", progress.fetchState().getProgressDescription());

        ProcessingResult<TerminalProgressState> finalResult = progress.complete();

        assertTrue(finalResult.getSuccess());

        String capturedOutput = TestSupport.fetchCapturedText(captured);
        assertEquals(1, TestSupport.countOccurrences(capturedOutput, "Terminal progress [test-progress] [loading market data] completed in"));
    }

    @Test
    public void testInterruptedFinalCommentContainsElapsedDuration() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgressModule progress = buildPercentProgress(renderer);

        ProcessingResult<TerminalProgressState> finalResult = progress.completeInterrupted();

        assertFalse(finalResult.getSuccess());

        String capturedOutput = TestSupport.fetchCapturedText(captured);
        assertEquals(1, TestSupport.countOccurrences(capturedOutput, "Terminal progress [test-progress] interrupted after"));
    }

    @Test
    public void testInterruptedAndFailedFinalCommentsUseMatchingLevels() {
        RecordingTerminalProgressRenderer interruptedRenderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgressModule interruptedProgress = buildPercentProgress(interruptedRenderer);

        ProcessingResult<TerminalProgressState> interruptedResult = interruptedProgress.completeInterrupted();

        assertFalse(interruptedResult.getSuccess());
        assertEquals(ProcessingResult.LogStatus.WARNING, interruptedResult.getLogStatus());
        assertTrue(interruptedResult.getMessage().startsWith("Final state:"));

        String interruptedOutput = TestSupport.fetchCapturedText(captured);
        assertEquals(1, TestSupport.countOccurrences(interruptedOutput, "Terminal progress [test-progress] interrupted after"));
        assertEquals(1, TestSupport.countOccurrences(interruptedOutput, "Final state:"));

        captured.setLength(0);

        RecordingTerminalProgressRenderer failedRenderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgressModule failedProgress = buildPercentProgress(failedRenderer);

        ProcessingResult<TerminalProgressState> failedResult = failedProgress.completeFailed();

        assertFalse(failedResult.getSuccess());
        assertEquals(ProcessingResult.LogStatus.ERROR, failedResult.getLogStatus());
        assertTrue(failedResult.getMessage().startsWith("Final state:"));

        String failedOutput = TestSupport.fetchCapturedText(captured);
        assertEquals(1, TestSupport.countOccurrences(failedOutput, "Terminal progress [test-progress] failed after"));
        assertEquals(1, TestSupport.countOccurrences(failedOutput, "Final state:"));
    }

    @Test
    public void testConcurrentFinalRacersFinalizeExactlyOnce() throws Exception {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        final TerminalProgressModule progress = buildPercentProgress(renderer);

        final CountDownLatch startGate = new CountDownLatch(1);
        final AtomicInteger successfulFinalCount = new AtomicInteger(0);
        final ArrayList<Thread> threads = new ArrayList<>();

        for (int i = 0; i < 6; i++) {
            final int racerIndex = i;

            Thread racerThread = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        startGate.await(15, TimeUnit.SECONDS);
                    }
                    catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return;
                    }

                    ProcessingResult<TerminalProgressState> finalResult;
                    if (racerIndex % 3 == 0)
                        finalResult = progress.complete();
                    else if (racerIndex % 3 == 1)
                        finalResult = progress.completeInterrupted();
                    else
                        finalResult = progress.completeFailed();

                    boolean winningFinalEmission = finalResult.getData() != null && finalResult.getData().isFinal() &&
                        (finalResult.getSuccess() || finalResult.getLogStatus() == ProcessingResult.LogStatus.WARNING || finalResult.getLogStatus() == ProcessingResult.LogStatus.ERROR);

                    if (winningFinalEmission && !finalResult.getMessage().contains("already final"))
                        successfulFinalCount.incrementAndGet();
                }
            });

            threads.add(racerThread);
            racerThread.start();
        }

        startGate.countDown();

        for (int i = 0; i < threads.size(); i++)
            threads.get(i).join(15000);

        assertEquals(1, successfulFinalCount.get());
        assertEquals(1, renderer.fetchCommitInvocationCount());
        assertTrue(progress.fetchState().isFinal());
    }

    @Test
    public void testStaleFrameNeverOverwritesNewerFrame() throws Exception {
        final CountDownLatch renderEntered = new CountDownLatch(1);
        final CountDownLatch releaseRender = new CountDownLatch(1);
        final AtomicInteger renderCalls = new AtomicInteger(0);
        final List<String> renderedColoredLines = Collections.synchronizedList(new ArrayList<String>());

        LxTerminalProgressRendererInt blockingRenderer = new LxTerminalProgressRendererInt() {
            @Override
            public ProcessingResult<Boolean> render(
                TerminalFooterLine footerLine
            ) {
                int callNumber = renderCalls.incrementAndGet();
                renderedColoredLines.add(footerLine.getColoredText());

                if (callNumber == 1) {
                    renderEntered.countDown();
                    try {
                        releaseRender.await(15, TimeUnit.SECONDS);
                    }
                    catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }

                return ProcessingResult.success(ProcessingResult.LogStatus.INFO, "Blocking test renderer captured a frame.", true);
            }

            @Override
            public ProcessingResult<Boolean> commitFinal(
                TerminalFooterLine footerLine
            ) {
                return ProcessingResult.success(ProcessingResult.LogStatus.INFO, "Blocking test renderer captured a commit.", true);
            }

            @Override
            public boolean isLive() { return true; }

            @Override
            public int fetchTerminalWidth() { return 80; }

            @Override
            public String fetchRendererName() { return "blocking-test-renderer"; }
        };

        final TerminalProgressModule progress = new TerminalProgressModule("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, 0, blockingRenderer, new TerminalProgressLineBuilderModule(), null);

        Thread olderUpdateThread = new Thread(new Runnable() {
            @Override
            public void run() {
                progress.updatePercent(10);
            }
        });

        olderUpdateThread.start();
        assertTrue(renderEntered.await(15, TimeUnit.SECONDS));

        Thread newerUpdateThread = new Thread(new Runnable() {
            @Override
            public void run() {
                progress.updatePercent(90);
            }
        });

        newerUpdateThread.start();
        newerUpdateThread.join(15000);

        releaseRender.countDown();
        olderUpdateThread.join(15000);

        assertFalse(olderUpdateThread.isAlive());
        assertEquals(90, progress.fetchState().getPercent());

        assertFalse(renderedColoredLines.isEmpty());

        // the live frame samples the shared blink clock phase at build time,
        // so the frontier cell legitimately renders as '#' or '.'; both
        // variants are accepted as long as the newest state won the race
        TerminalProgressState expectedState = new TerminalProgressState("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, 90, 0, 0, 0, TerminalProgressStatus.RUNNING, false, 2, System.nanoTime(), null, -1, 0, System.nanoTime());
        ProcessingResult<TerminalFooterLine> expectedLineResultPhaseOff = new TerminalProgressLineBuilderModule().processing(expectedState, 80, false);
        ProcessingResult<TerminalFooterLine> expectedLineResultPhaseOn = new TerminalProgressLineBuilderModule().processing(expectedState, 80, true);
        assertTrue(expectedLineResultPhaseOff.getSuccess());
        assertTrue(expectedLineResultPhaseOn.getSuccess());

        String lastRenderedColored = renderedColoredLines.get(renderedColoredLines.size() - 1);
        assertTrue(
            lastRenderedColored.equals(expectedLineResultPhaseOff.getData().getColoredText()) ||
            lastRenderedColored.equals(expectedLineResultPhaseOn.getData().getColoredText()),
            "The newest frame must match the 90% line under either shared blink phase. Actual: [" + lastRenderedColored + "]"
        );
    }

    @Test
    public void testNullRendererResultsDoNotWedgeRenderDriver() {
        LxTerminalProgressRendererInt nullRenderer = new LxTerminalProgressRendererInt() {
            @Override
            public ProcessingResult<Boolean> render(
                TerminalFooterLine footerLine
            ) {
                return null;
            }

            @Override
            public ProcessingResult<Boolean> commitFinal(
                TerminalFooterLine footerLine
            ) {
                return null;
            }

            @Override
            public boolean isLive() { return true; }

            @Override
            public int fetchTerminalWidth() { return 80; }

            @Override
            public String fetchRendererName() { return "null-result-renderer"; }
        };

        TerminalProgressModule progress = new TerminalProgressModule("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, 0, nullRenderer, new TerminalProgressLineBuilderModule(), null);

        assertTrue(progress.updatePercent(38).getSuccess());

        ProcessingResult<TerminalProgressState> finalResult = progress.complete();
        assertTrue(finalResult.getSuccess());
        assertEquals(TerminalProgressStatus.COMPLETED, finalResult.getData().getStatus());

        // the render driver is not wedged: a repeated completion is rejected immediately
        assertFalse(progress.complete().getSuccess());
    }

    @Test
    public void testRendererErrorDoesNotSuppressFinalEmission() {
        LxTerminalProgressRendererInt throwingRenderer = new LxTerminalProgressRendererInt() {
            @Override
            public ProcessingResult<Boolean> render(
                TerminalFooterLine footerLine
            ) {
                return ProcessingResult.success(ProcessingResult.LogStatus.INFO, "Throwing test renderer captured a frame.", true);
            }

            @Override
            public ProcessingResult<Boolean> commitFinal(
                TerminalFooterLine footerLine
            ) {
                throw new Error("Intentional renderer failure.");
            }

            @Override
            public boolean isLive() { return true; }

            @Override
            public int fetchTerminalWidth() { return 80; }

            @Override
            public String fetchRendererName() { return "throwing-test-renderer"; }
        };

        TerminalProgressModule progress = new TerminalProgressModule("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, 0, throwingRenderer, new TerminalProgressLineBuilderModule(), null);

        ProcessingResult<TerminalProgressState> finalResult = progress.complete();

        assertTrue(finalResult.getSuccess());
        assertEquals(TerminalProgressStatus.COMPLETED, finalResult.getData().getStatus());
        assertEquals(100, finalResult.getData().getPercent());
        assertTrue(finalResult.getMessage().startsWith("Final state:"));
    }

    @Test
    public void testFinalMessagePrefixWithControlCharactersIsRejected() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgressModule progress = buildPercentProgress(renderer);

        ProcessingResult<TerminalProgressState> finalResult = progress.complete(
            new TerminalProgressFinalMessageContext("bad\nprefix", "bad\nprefix", "bad\nprefix")
        );

        assertTrue(finalResult.getSuccess());
        assertFalse(finalResult.getMessage().contains("\n"));
        assertFalse(finalResult.getMessage().contains("\r"));
        assertFalse(finalResult.getMessage().contains("bad"));
        assertTrue(finalResult.getMessage().startsWith("Final state:"));

        // the rejected prefix never reaches the emitted comment line either
        String capturedOutput = TestSupport.fetchCapturedText(captured);
        assertEquals(1, TestSupport.countOccurrences(capturedOutput, "Terminal progress [test-progress] completed in"));
        assertFalse(capturedOutput.contains("bad"));
    }

    @Test
    public void testUnsafeProgressNameNeverReachesFinalMessage() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgressModule progress = new TerminalProgressModule("terminal-progress-9", "bad\u001B[2Jname", TerminalProgressMode.PERCENT, 0, renderer, new TerminalProgressLineBuilderModule(), null);

        ProcessingResult<TerminalProgressState> finalResult = progress.complete();

        assertTrue(finalResult.getSuccess());
        assertTrue(finalResult.getMessage().startsWith("Final state:"));

        // the unsafe progress name is replaced by the progress id in the comment line
        String capturedOutput = TestSupport.fetchCapturedText(captured);
        assertEquals(1, TestSupport.countOccurrences(capturedOutput, "Terminal progress [terminal-progress-9] completed in"));
        assertFalse(capturedOutput.contains("2J"));
        assertFalse(capturedOutput.contains("\n\tTerminal progress"));
    }

    @Test
    public void testEmergencyFinalLineIsWellFormedWhenLineBuildingFails() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);

        TerminalProgressLineBuilderModule failingLineBuilder = new TerminalProgressLineBuilderModule() {
            @Override
            public ProcessingResult<TerminalFooterLine> processing(
                TerminalProgressState state,
                int terminalWidth,
                boolean frontierCellFilled
            ) {
                return ProcessingResult.error(ProcessingResult.LogStatus.ERROR, "Intentional line builder failure.");
            }
        };

        TerminalProgressModule progress = new TerminalProgressModule("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, 0, renderer, failingLineBuilder, null);

        PrintStream previousOut = System.out;
        ByteArrayOutputStream stdoutCapture = new ByteArrayOutputStream();
        System.setOut(new PrintStream(stdoutCapture, true, StandardCharsets.UTF_8));

        ProcessingResult<TerminalProgressState> finalResult;

        try {
            finalResult = progress.complete();
        }
        finally {
            System.setOut(previousOut);
        }

        assertTrue(finalResult.getSuccess());
        assertEquals(TerminalProgressStatus.COMPLETED, finalResult.getData().getStatus());

        // the final message is stats-only; the emergency bar line went to stdout directly
        String message = finalResult.getMessage();
        assertEquals("Final state: completed [0], skipped [0], total [0].", message);
        assertFalse(message.contains("<"));
        assertFalse(message.contains(">"));

        String stdoutText = new String(stdoutCapture.toByteArray(), StandardCharsets.UTF_8);

        // the shared async console sink legitimately interleaves unrelated
        // log lines into stdout while the test runs (a line enqueued before
        // System.setOut can drain at any later moment), so the whole-stream
        // regex cannot be used; the emergency bar line is identified by its
        // percent payload and must itself be well formed. ANSI is stripped
        // BEFORE the line scan because the percent digits are wrapped in
        // color sequences inside the raw bytes
        String strippedStdout = TestSupport.stripAnsiSequences(stdoutText);
        String barLine = null;
        String[] stdoutLines = strippedStdout.split("\n");

        for (int i = 0; i < stdoutLines.length; i++) {
            if (stdoutLines[i].contains("100.000000000%")) {
                barLine = stdoutLines[i];
                break;
            }
        }

        assertNotNull(barLine, "stdout must contain the emergency final bar line: " + stdoutText);

        assertTrue(barLine.matches(".{24} \\[#[.#]*\\] +100\\.000000000% ~[\\d:-]{8} .{16}.*"), "emergency final line must be well formed: " + stdoutText);
        assertFalse(barLine.contains("<"));
        assertFalse(barLine.contains(">"));

        // the live frame was still deactivated through a commit without a usable line
        assertEquals(1, renderer.fetchCommitInvocationCount());
    }

    @Test
    public void testFinalResultWaitsForLiveFrameDeactivation() throws Exception {
        final CountDownLatch commitStarted = new CountDownLatch(1);
        final CountDownLatch releaseCommit = new CountDownLatch(1);

        LxTerminalProgressRendererInt blockingCommitRenderer = new LxTerminalProgressRendererInt() {
            @Override
            public ProcessingResult<Boolean> render(
                TerminalFooterLine footerLine
            ) {
                return ProcessingResult.success(ProcessingResult.LogStatus.INFO, "Blocking commit test renderer captured a frame.", true);
            }

            @Override
            public ProcessingResult<Boolean> commitFinal(
                TerminalFooterLine footerLine
            ) {
                commitStarted.countDown();
                try {
                    releaseCommit.await(15, TimeUnit.SECONDS);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }

                return ProcessingResult.success(ProcessingResult.LogStatus.INFO, "Blocking commit test renderer captured a commit.", true);
            }

            @Override
            public boolean isLive() { return true; }

            @Override
            public int fetchTerminalWidth() { return 80; }

            @Override
            public String fetchRendererName() { return "blocking-commit-test-renderer"; }
        };

        final TerminalProgressModule progress = new TerminalProgressModule("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, 0, blockingCommitRenderer, new TerminalProgressLineBuilderModule(), null);
        final java.util.concurrent.atomic.AtomicReference<ProcessingResult<TerminalProgressState>> finalResultCapture = new java.util.concurrent.atomic.AtomicReference<>();

        Thread completionThread = new Thread(new Runnable() {
            @Override
            public void run() {
                finalResultCapture.set(progress.complete());
            }
        });

        completionThread.start();

        assertTrue(commitStarted.await(15, TimeUnit.SECONDS));
        Thread.sleep(150);
        assertTrue(completionThread.isAlive(), "final result must not be emitted before the live frame deactivation finishes");

        releaseCommit.countDown();
        completionThread.join(15000);

        assertFalse(completionThread.isAlive());
        assertNotNull(finalResultCapture.get());
        assertTrue(finalResultCapture.get().getSuccess());
        assertEquals(TerminalProgressStatus.COMPLETED, finalResultCapture.get().getData().getStatus());
    }

    @Test
    public void testDescriptionRendersInsideProgressLineAndFinalLine() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgressModule progress = new TerminalProgressModule("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, 0, renderer, new TerminalProgressLineBuilderModule(), "loading market data");

        assertTrue(progress.updatePercent(38).getSuccess());
        assertTrue(progress.updatePercent(76).getSuccess());

        // the description lives inside the strict line's description column of
        // every live frame; it is truncated to the column width
        ArrayList<TerminalFooterLine> renderedLines = renderer.fetchRenderedLines();
        assertFalse(renderedLines.isEmpty());
        for (int i = 0; i < renderedLines.size(); i++)
            assertTrue(renderedLines.get(i).getPlainText().contains("loading market"));

        assertTrue(progress.complete().getSuccess());

        // the committed final line carries the same description column
        assertFalse(renderer.fetchCommittedLines().isEmpty());
        assertTrue(renderer.fetchCommittedLines().get(0).getPlainText().contains("loading market"));
    }

    @Test
    public void testMissingDescriptionLeavesDescriptionColumnEmpty() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgressModule progress = buildPercentProgress(renderer);

        assertTrue(progress.updatePercent(38).getSuccess());
        assertTrue(progress.complete().getSuccess());

        // without a description the description column stays blank
        assertFalse(renderer.fetchCommittedLines().isEmpty());
        assertTrue(renderer.fetchCommittedLines().get(0).getPlainText().endsWith(TestSupport.repeatChars(' ', 16)));
    }

    @Test
    public void testDescriptionColumnIsTruncatedToDescriptionWidth() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(40);
        String oversizedDescription = io.github.dp3510.core.TestSupport.repeatChars('d', 100);
        TerminalProgressModule progress = new TerminalProgressModule("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, 0, renderer, new TerminalProgressLineBuilderModule(), oversizedDescription);

        assertTrue(progress.updatePercent(38).getSuccess());

        assertFalse(renderer.fetchRenderedLines().isEmpty());

        TerminalFooterLine barLine = renderer.fetchRenderedLines().get(renderer.fetchRenderedLines().size() - 1);

        // a 40-column terminal still renders the minimal 71-column line; the
        // description column is 8 cells wide at that width
        assertEquals(71, barLine.getPlainText().length());
        assertTrue(barLine.getPlainText().endsWith("ddddddd~"));

        assertTrue(progress.complete().getSuccess());
    }

    @Test
    public void testDirectCompletionWithoutUpdatesStillEmitsFinalLine() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgressModule progress = new TerminalProgressModule("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, 0, renderer, new TerminalProgressLineBuilderModule(), "loading market data");

        // a session that goes straight to final emits only the committed line
        assertTrue(progress.complete().getSuccess());

        assertEquals(0, renderer.fetchRenderInvocationCount());
        assertEquals(1, renderer.fetchCommitInvocationCount());
        assertTrue(renderer.fetchCommittedLines().get(0).getPlainText().contains("loading market"));
    }

    @Test
    public void testFinalInterruptedCommitPinsFrontierCellToHash() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgressModule progress = buildPercentProgress(renderer);

        assertTrue(progress.updatePercent(38).getSuccess());

        ProcessingResult<TerminalProgressState> finalResult = progress.completeInterrupted();

        assertFalse(finalResult.getSuccess());
        assertEquals(TerminalProgressStatus.INTERRUPTED, finalResult.getData().getStatus());
        assertEquals(1, renderer.fetchCommitInvocationCount());

        // the committed scrollback line keeps a steady '#' frontier cell: 3
        // filled cells plus the frontier make 4 '#' cells on a 10-cell bar
        TerminalFooterLine committedLine = renderer.fetchCommittedLines().get(0);
        assertTrue(committedLine.getPlainText().contains("[" + TestSupport.repeatChars('#', 4)));
        assertTrue(committedLine.getColoredText().contains(RED + TestSupport.repeatChars('#', 4)));
    }

    @Test
    public void testRenderInitialStartsLiveSessionThatStillCompletes() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgressModule progress = buildPercentProgress(renderer);

        // renderInitial is the canonical session entry point; it renders the
        // first live frame and subscribes the session to the shared blink
        // clock without breaking updates
        ProcessingResult<TerminalProgressState> initialResult = progress.renderInitial();
        assertTrue(initialResult.getSuccess());
        assertEquals(0, initialResult.getData().getPercent());

        assertTrue(progress.updatePercent(38).getSuccess());

        ProcessingResult<TerminalProgressState> finalResult = progress.complete();

        assertTrue(finalResult.getSuccess());
        assertEquals(TerminalProgressStatus.COMPLETED, finalResult.getData().getStatus());
        assertEquals(1, renderer.fetchCommitInvocationCount());
    }

    @Test
    public void testSharedBlinkClockTickRerendersLiveSessionWithoutUpdates() throws Exception {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgressModule progress = buildPercentProgress(renderer);

        assertTrue(progress.renderInitial().getSuccess());
        assertTrue(progress.updatePercent(38).getSuccess());

        int renderCountBeforeTick = renderer.fetchRenderInvocationCount();
        int renderedLineCountBeforeTick = renderer.fetchRenderedLines().size();

        // the shared clock ticks every TERMINAL_PROGRESS_BLINK_PERIOD_MS
        // (500 ms built-in default); a live session with a frontier cell
        // must repaint on each tick even though no update ever arrives
        long deadlineMillis = System.currentTimeMillis() + 10000;

        while (renderer.fetchRenderInvocationCount() <= renderCountBeforeTick && System.currentTimeMillis() < deadlineMillis)
            Thread.sleep(50);

        assertTrue(renderer.fetchRenderInvocationCount() > renderCountBeforeTick,
            "A shared blink clock tick must re-render the live session.");
        assertTrue(renderer.fetchRenderedLines().size() > renderedLineCountBeforeTick,
            "A shared blink clock tick must produce a new rendered frame.");

        // consecutive tick frames differ because the shared phase flips the
        // frontier cell on every tick
        ArrayList<TerminalFooterLine> renderedLines = renderer.fetchRenderedLines();
        assertTrue(renderedLines.size() >= 2);
        assertNotEquals(
            renderedLines.get(renderedLines.size() - 2).getPlainText(),
            renderedLines.get(renderedLines.size() - 1).getPlainText(),
            "Consecutive blink frames must flip the frontier cell."
        );

        assertTrue(progress.complete().getSuccess());
    }

    @Test
    public void testCompletedSessionStopsReceivingBlinkTicks() throws Exception {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgressModule progress = buildPercentProgress(renderer);

        assertTrue(progress.renderInitial().getSuccess());
        assertTrue(progress.updatePercent(38).getSuccess());
        assertTrue(progress.complete().getSuccess());

        // settle any blink tick that was already in-flight inside complete()
        // before taking the baseline
        Thread.sleep(300);
        int renderCountAfterFinalize = renderer.fetchRenderInvocationCount();

        // unsubscribe happens synchronously inside complete(); no tick may
        // reach the session afterwards, so waiting beyond two default
        // 500 ms periods must show a frozen render count
        Thread.sleep(1300);

        assertEquals(renderCountAfterFinalize, renderer.fetchRenderInvocationCount(),
            "A finalized session must be unsubscribed from the shared blink clock.");
    }
}
