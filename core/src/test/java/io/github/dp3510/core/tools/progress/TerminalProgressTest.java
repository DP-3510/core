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
import io.github.dp3510.core.configs.DebuggingConfigurations;
import io.github.dp3510.core.interfaces.LxTerminalProgressRendererInt;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.tools.debugging.LogOutput;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class TerminalProgressTest {

    private static final String GREEN = "\u001B[32m";
    private static final String RED = "\u001B[31m";

    private final DebuggingConfigurations originalDebuggingConfigurations = ModuleManager.getDebuggingConfigurations();

    private final StringBuilder captured = new StringBuilder();

    @BeforeEach
    public void installOutputCapture() {
        ModuleManager.setDebuggingConfigurations(TestSupport.allOutputEnabledConfigurations());
        TestSupport.installCaptureSink(captured);
    }

    @AfterEach
    public void restoreRuntimeState() {
        LogOutput.resetSink();
        ModuleManager.setDebuggingConfigurations(originalDebuggingConfigurations);
    }

    // SUPPORT
    private TerminalProgress buildPercentProgress(
        RecordingTerminalProgressRenderer renderer
    ) {
        return new TerminalProgress("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, 0, renderer, new TerminalProgressLineBuilder(), null);
    }

    private TerminalProgress buildStepProgress(
        long totalSteps,
        RecordingTerminalProgressRenderer renderer
    ) {
        return new TerminalProgress("terminal-progress-1", "test-progress", TerminalProgressMode.STEPS, totalSteps, renderer, new TerminalProgressLineBuilder(), null);
    }

    // TESTS
    @Test
    public void testInitialStateIsZeroPercentRunning() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgress progress = buildPercentProgress(renderer);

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
        TerminalProgress progress = buildPercentProgress(renderer);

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
        TerminalProgress progress = buildPercentProgress(renderer);

        ProcessingResult<TerminalProgressState> updateResult = progress.updatePercent(38);

        assertTrue(updateResult.getSuccess());
        assertEquals(38, updateResult.getData().getPercent());
        assertEquals(1, updateResult.getData().getUpdateSequence());
        assertEquals(1, renderer.fetchRenderInvocationCount());
    }

    @Test
    public void testPercentUpdateIsRejectedInStepsMode() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgress progress = buildStepProgress(13, renderer);

        assertFalse(progress.updatePercent(38).getSuccess());
        assertEquals(0, progress.fetchState().getUpdateSequence());
    }

    @Test
    public void testStepUpdateIsRejectedInPercentMode() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgress progress = buildPercentProgress(renderer);

        assertFalse(progress.updateSteps(1).getSuccess());
        assertFalse(progress.advanceStep().getSuccess());
        assertFalse(progress.advanceSkippedSteps(1).getSuccess());
        assertEquals(0, progress.fetchState().getUpdateSequence());
    }

    @Test
    public void testStepPercentUsesFloorRounding() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgress progress = buildStepProgress(13, renderer);

        ProcessingResult<TerminalProgressState> updateResult = progress.updateSteps(5);

        assertTrue(updateResult.getSuccess());
        assertEquals(38, updateResult.getData().getPercent());
    }

    @Test
    public void testStepUpdateBeyondTotalIsRejected() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgress progress = buildStepProgress(13, renderer);

        assertFalse(progress.updateSteps(14).getSuccess());
        assertEquals(0, progress.fetchState().getCompletedSteps());
    }

    @Test
    public void testAdvanceStepsRejectsZeroNegativeAndOverflow() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgress progress = buildStepProgress(3, renderer);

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
        TerminalProgress progress = buildStepProgress(13, renderer);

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
        TerminalProgress progress = buildStepProgress(13, renderer);

        assertTrue(progress.advanceSteps(6).getSuccess());
        assertFalse(progress.advanceSkippedSteps(8).getSuccess());

        assertEquals(0, progress.fetchState().getSkippedSteps());
    }

    @Test
    public void testUnchangedContentFrameIsCoalesced() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgress progress = buildPercentProgress(renderer);

        assertTrue(progress.updatePercent(38).getSuccess());
        assertTrue(progress.updatePercent(38).getSuccess());

        assertEquals(1, renderer.fetchRenderInvocationCount());
        assertEquals(2, progress.fetchState().getUpdateSequence());
    }

    @Test
    public void testCompleteForcesHundredPercentAndCompletedSteps() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgress progress = buildStepProgress(5, renderer);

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
        assertTrue(renderer.fetchCommittedLines().get(0).getPlainText().contains("] 100 %"));
    }

    @Test
    public void testFinalTransitionHappensExactlyOnce() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgress progress = buildPercentProgress(renderer);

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
        TerminalProgress progress = buildPercentProgress(renderer);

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
        TerminalProgress progress = buildPercentProgress(renderer);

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
        TerminalProgress progress = buildPercentProgress(renderer);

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
        TerminalProgress progress = buildPercentProgress(renderer);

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
        TerminalProgress progress = buildPercentProgress(renderer);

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
        TerminalProgress progress = buildPercentProgress(renderer);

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
        TerminalProgress progress = buildPercentProgress(renderer);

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
        TerminalProgress progress = buildPercentProgress(renderer);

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
            assertEquals(80 / TerminalProgressLineBuilder.MAX_WIDTH_DIVISOR, TestSupport.stripAnsiSequences(barLine).length());
            assertEquals(1, TestSupport.countOccurrences(TestSupport.stripAnsiSequences(stdoutText), "] 100 %"));
        }
        finally {
            System.setOut(previousOut);
        }
    }

    @Test
    public void testRendererCommitFailureDoesNotSuppressFinalEmission() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        renderer.failOnCommit(true);
        TerminalProgress progress = buildPercentProgress(renderer);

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
        TerminalProgress progress = buildPercentProgress(renderer);

        try {
            assertTrue(progress.updatePercent(38).getSuccess());

            ProcessingResult<TerminalProgressState> finalResult = progress.completeInterrupted();

            // the final message stays stats-only; the red bar goes to stdout directly
            assertTrue(finalResult.getMessage().startsWith("Final state:"));
            assertFalse(finalResult.getMessage().contains(RED));

            String stdoutText = new String(stdoutCapture.toByteArray(), StandardCharsets.UTF_8);
            assertTrue(stdoutText.contains(RED));
            assertTrue(TestSupport.stripAnsiSequences(stdoutText).contains("] 38 %"));
        }
        finally {
            System.setOut(previousOut);
        }
    }

    @Test
    public void testFinalCommentIsEmittedSeparatelyWithoutBarContent() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgress progress = buildPercentProgress(renderer);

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
        TerminalProgress progress = buildPercentProgress(renderer);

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
        TerminalProgress progress = new TerminalProgress("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, 0, renderer, new TerminalProgressLineBuilder(), "loading market data");

        assertEquals("loading market data", progress.fetchState().getProgressDescription());

        ProcessingResult<TerminalProgressState> finalResult = progress.complete();

        assertTrue(finalResult.getSuccess());

        String capturedOutput = TestSupport.fetchCapturedText(captured);
        assertEquals(1, TestSupport.countOccurrences(capturedOutput, "Terminal progress [test-progress] [loading market data] completed in"));
    }

    @Test
    public void testInterruptedFinalCommentContainsElapsedDuration() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgress progress = buildPercentProgress(renderer);

        ProcessingResult<TerminalProgressState> finalResult = progress.completeInterrupted();

        assertFalse(finalResult.getSuccess());

        String capturedOutput = TestSupport.fetchCapturedText(captured);
        assertEquals(1, TestSupport.countOccurrences(capturedOutput, "Terminal progress [test-progress] interrupted after"));
    }

    @Test
    public void testInterruptedAndFailedFinalCommentsUseMatchingLevels() {
        RecordingTerminalProgressRenderer interruptedRenderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgress interruptedProgress = buildPercentProgress(interruptedRenderer);

        ProcessingResult<TerminalProgressState> interruptedResult = interruptedProgress.completeInterrupted();

        assertFalse(interruptedResult.getSuccess());
        assertEquals(ProcessingResult.LogStatus.WARNING, interruptedResult.getLogStatus());
        assertTrue(interruptedResult.getMessage().startsWith("Final state:"));

        String interruptedOutput = TestSupport.fetchCapturedText(captured);
        assertEquals(1, TestSupport.countOccurrences(interruptedOutput, "Terminal progress [test-progress] interrupted after"));
        assertEquals(1, TestSupport.countOccurrences(interruptedOutput, "Final state:"));

        captured.setLength(0);

        RecordingTerminalProgressRenderer failedRenderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgress failedProgress = buildPercentProgress(failedRenderer);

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
        final TerminalProgress progress = buildPercentProgress(renderer);

        final CountDownLatch startGate = new CountDownLatch(1);
        final AtomicInteger successfulFinalCount = new AtomicInteger(0);
        final ArrayList<Thread> threads = new ArrayList<>();

        for (int i = 0; i < 6; i++) {
            final int racerIndex = i;

            Thread racerThread = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        startGate.await(5, TimeUnit.SECONDS);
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
            threads.get(i).join(5000);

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
                        releaseRender.await(5, TimeUnit.SECONDS);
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
            public ProcessingResult<Boolean> renderCaption(
                TerminalFooterLine captionLine
            ) {
                return ProcessingResult.success(ProcessingResult.LogStatus.INFO, "Blocking test renderer captured a caption.", true);
            }

            @Override
            public ProcessingResult<Boolean> clearCaption() {
                return ProcessingResult.success(ProcessingResult.LogStatus.INFO, "Blocking test renderer cleared the caption.", true);
            }

            @Override
            public boolean isLive() { return true; }

            @Override
            public int fetchTerminalWidth() { return 80; }

            @Override
            public String fetchRendererName() { return "blocking-test-renderer"; }
        };

        final TerminalProgress progress = new TerminalProgress("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, 0, blockingRenderer, new TerminalProgressLineBuilder(), null);

        Thread olderUpdateThread = new Thread(new Runnable() {
            @Override
            public void run() {
                progress.updatePercent(10);
            }
        });

        olderUpdateThread.start();
        assertTrue(renderEntered.await(5, TimeUnit.SECONDS));

        Thread newerUpdateThread = new Thread(new Runnable() {
            @Override
            public void run() {
                progress.updatePercent(90);
            }
        });

        newerUpdateThread.start();
        newerUpdateThread.join(5000);

        releaseRender.countDown();
        olderUpdateThread.join(5000);

        assertFalse(olderUpdateThread.isAlive());
        assertEquals(90, progress.fetchState().getPercent());

        assertFalse(renderedColoredLines.isEmpty());

        ProcessingResult<TerminalFooterLine> expectedLineResult = new TerminalProgressLineBuilder().processing(
            new TerminalProgressState("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, 90, 0, 0, 0, TerminalProgressStatus.RUNNING, false, 2, System.nanoTime(), null, -1, 0, System.nanoTime()),
            80
        );
        assertTrue(expectedLineResult.getSuccess());

        String lastRenderedColored = renderedColoredLines.get(renderedColoredLines.size() - 1);
        assertEquals(expectedLineResult.getData().getColoredText(), lastRenderedColored);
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
            public ProcessingResult<Boolean> renderCaption(
                TerminalFooterLine captionLine
            ) {
                return null;
            }

            @Override
            public ProcessingResult<Boolean> clearCaption() {
                return null;
            }

            @Override
            public boolean isLive() { return true; }

            @Override
            public int fetchTerminalWidth() { return 80; }

            @Override
            public String fetchRendererName() { return "null-result-renderer"; }
        };

        TerminalProgress progress = new TerminalProgress("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, 0, nullRenderer, new TerminalProgressLineBuilder(), null);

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
            public ProcessingResult<Boolean> renderCaption(
                TerminalFooterLine captionLine
            ) {
                return ProcessingResult.success(ProcessingResult.LogStatus.INFO, "Throwing test renderer captured a caption.", true);
            }

            @Override
            public ProcessingResult<Boolean> clearCaption() {
                return ProcessingResult.success(ProcessingResult.LogStatus.INFO, "Throwing test renderer cleared the caption.", true);
            }

            @Override
            public boolean isLive() { return true; }

            @Override
            public int fetchTerminalWidth() { return 80; }

            @Override
            public String fetchRendererName() { return "throwing-test-renderer"; }
        };

        TerminalProgress progress = new TerminalProgress("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, 0, throwingRenderer, new TerminalProgressLineBuilder(), null);

        ProcessingResult<TerminalProgressState> finalResult = progress.complete();

        assertTrue(finalResult.getSuccess());
        assertEquals(TerminalProgressStatus.COMPLETED, finalResult.getData().getStatus());
        assertEquals(100, finalResult.getData().getPercent());
        assertTrue(finalResult.getMessage().startsWith("Final state:"));
    }

    @Test
    public void testFinalMessagePrefixWithControlCharactersIsRejected() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgress progress = buildPercentProgress(renderer);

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
        TerminalProgress progress = new TerminalProgress("terminal-progress-9", "bad\u001B[2Jname", TerminalProgressMode.PERCENT, 0, renderer, new TerminalProgressLineBuilder(), null);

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

        TerminalProgressLineBuilder failingLineBuilder = new TerminalProgressLineBuilder() {
            @Override
            public ProcessingResult<TerminalFooterLine> processing(
                TerminalProgressState state,
                int terminalWidth,
                boolean frontierCellFilled
            ) {
                return ProcessingResult.error(ProcessingResult.LogStatus.ERROR, "Intentional line builder failure.");
            }
        };

        TerminalProgress progress = new TerminalProgress("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, 0, renderer, failingLineBuilder, null);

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
        assertTrue(TestSupport.stripAnsiSequences(stdoutText).matches("(?s).*\\[\\.+\\] 100 %.*"), "emergency final line must be well formed: " + stdoutText);
        assertFalse(stdoutText.contains("<"));
        assertFalse(stdoutText.contains(">"));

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
                    releaseCommit.await(5, TimeUnit.SECONDS);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }

                return ProcessingResult.success(ProcessingResult.LogStatus.INFO, "Blocking commit test renderer captured a commit.", true);
            }

            @Override
            public ProcessingResult<Boolean> renderCaption(
                TerminalFooterLine captionLine
            ) {
                return ProcessingResult.success(ProcessingResult.LogStatus.INFO, "Blocking commit test renderer captured a caption.", true);
            }

            @Override
            public ProcessingResult<Boolean> clearCaption() {
                return ProcessingResult.success(ProcessingResult.LogStatus.INFO, "Blocking commit test renderer cleared the caption.", true);
            }

            @Override
            public boolean isLive() { return true; }

            @Override
            public int fetchTerminalWidth() { return 80; }

            @Override
            public String fetchRendererName() { return "blocking-commit-test-renderer"; }
        };

        final TerminalProgress progress = new TerminalProgress("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, 0, blockingCommitRenderer, new TerminalProgressLineBuilder(), null);
        final java.util.concurrent.atomic.AtomicReference<ProcessingResult<TerminalProgressState>> finalResultCapture = new java.util.concurrent.atomic.AtomicReference<>();

        Thread completionThread = new Thread(new Runnable() {
            @Override
            public void run() {
                finalResultCapture.set(progress.complete());
            }
        });

        completionThread.start();

        assertTrue(commitStarted.await(5, TimeUnit.SECONDS));
        Thread.sleep(150);
        assertTrue(completionThread.isAlive(), "final result must not be emitted before the live frame deactivation finishes");

        releaseCommit.countDown();
        completionThread.join(5000);

        assertFalse(completionThread.isAlive());
        assertNotNull(finalResultCapture.get());
        assertTrue(finalResultCapture.get().getSuccess());
        assertEquals(TerminalProgressStatus.COMPLETED, finalResultCapture.get().getData().getStatus());
    }

    @Test
    public void testDescriptionRendersCaptionRowOnceAndClearsItOnCompletion() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgress progress = new TerminalProgress("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, 0, renderer, new TerminalProgressLineBuilder(), "loading market data");

        assertTrue(progress.updatePercent(38).getSuccess());
        assertTrue(progress.updatePercent(76).getSuccess());

        // the caption is rendered exactly once even across many bar frames
        assertEquals(1, renderer.fetchRenderCaptionInvocationCount());
        assertEquals(1, renderer.fetchRenderedCaptionLines().size());

        TerminalFooterLine captionLine = renderer.fetchRenderedCaptionLines().get(0);
        assertEquals("loading market data", captionLine.getPlainText());
        assertEquals(captionLine.getPlainText(), captionLine.getColoredText());
        assertEquals("loading market data".length(), captionLine.getVisibleWidth());
        assertEquals(80, captionLine.getAllocatedVisibleWidth());

        // the bar line never carries the description
        for (int i = 0; i < renderer.fetchRenderedLines().size(); i++)
            assertFalse(renderer.fetchRenderedLines().get(i).getPlainText().contains("loading market data"));

        assertEquals(0, renderer.fetchClearCaptionInvocationCount());

        assertTrue(progress.complete().getSuccess());

        assertEquals(1, renderer.fetchClearCaptionInvocationCount());
        assertEquals(1, renderer.fetchCommitInvocationCount());
    }

    @Test
    public void testMissingDescriptionRendersNoCaptionButStillClearsOnFinal() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgress progress = buildPercentProgress(renderer);

        assertTrue(progress.updatePercent(38).getSuccess());
        assertTrue(progress.complete().getSuccess());

        assertEquals(0, renderer.fetchRenderCaptionInvocationCount());
        assertEquals(0, renderer.fetchRenderedCaptionLines().size());
        // the caption clear is still invoked on the final path; the renderer
        // treats it as a no-op when no caption was ever rendered
        assertEquals(1, renderer.fetchClearCaptionInvocationCount());
    }

    @Test
    public void testCaptionLineIsTruncatedToTerminalWidth() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(40);
        String oversizedDescription = io.github.dp3510.core.TestSupport.repeatChars('d', 100);
        TerminalProgress progress = new TerminalProgress("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, 0, renderer, new TerminalProgressLineBuilder(), oversizedDescription);

        assertTrue(progress.updatePercent(38).getSuccess());

        assertEquals(1, renderer.fetchRenderedCaptionLines().size());

        TerminalFooterLine captionLine = renderer.fetchRenderedCaptionLines().get(0);
        assertEquals(40, captionLine.getPlainText().length());
        assertEquals(40, captionLine.getVisibleWidth());
        assertEquals(40, captionLine.getAllocatedVisibleWidth());

        assertTrue(progress.complete().getSuccess());
    }

    @Test
    public void testDirectCompletionWithoutUpdatesNeverRendersCaption() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgress progress = new TerminalProgress("terminal-progress-1", "test-progress", TerminalProgressMode.PERCENT, 0, renderer, new TerminalProgressLineBuilder(), "loading market data");

        // a session that goes straight to final never shows the caption row
        assertTrue(progress.complete().getSuccess());

        assertEquals(0, renderer.fetchRenderCaptionInvocationCount());
        assertEquals(0, renderer.fetchRenderedCaptionLines().size());
        assertEquals(1, renderer.fetchClearCaptionInvocationCount());
        assertEquals(1, renderer.fetchCommitInvocationCount());
    }

    @Test
    public void testFinalInterruptedCommitPinsFrontierCellToHash() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgress progress = buildPercentProgress(renderer);

        assertTrue(progress.updatePercent(38).getSuccess());

        ProcessingResult<TerminalProgressState> finalResult = progress.completeInterrupted();

        assertFalse(finalResult.getSuccess());
        assertEquals(TerminalProgressStatus.INTERRUPTED, finalResult.getData().getStatus());
        assertEquals(1, renderer.fetchCommitInvocationCount());

        // the committed scrollback line keeps a steady '#' frontier cell: 5
        // filled cells plus the frontier make 6 '#' cells on a 15-cell bar
        TerminalFooterLine committedLine = renderer.fetchCommittedLines().get(0);
        assertTrue(committedLine.getPlainText().contains("[" + TestSupport.repeatChars('#', 6)));
        assertTrue(committedLine.getColoredText().contains(RED + TestSupport.repeatChars('#', 6)));
    }

    @Test
    public void testRenderInitialStartsLiveSessionThatStillCompletes() {
        RecordingTerminalProgressRenderer renderer = new RecordingTerminalProgressRenderer(80);
        TerminalProgress progress = buildPercentProgress(renderer);

        // renderInitial is the canonical session entry point; it renders the
        // first live frame and starts the blink driver without breaking updates
        ProcessingResult<TerminalProgressState> initialResult = progress.renderInitial();
        assertTrue(initialResult.getSuccess());
        assertEquals(0, initialResult.getData().getPercent());

        assertTrue(progress.updatePercent(38).getSuccess());

        ProcessingResult<TerminalProgressState> finalResult = progress.complete();

        assertTrue(finalResult.getSuccess());
        assertEquals(TerminalProgressStatus.COMPLETED, finalResult.getData().getStatus());
        assertEquals(1, renderer.fetchCommitInvocationCount());
    }
}
