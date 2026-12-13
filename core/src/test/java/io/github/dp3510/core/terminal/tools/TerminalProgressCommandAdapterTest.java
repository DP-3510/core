package io.github.dp3510.core.terminal.tools;
// java
import java.util.Scanner;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.RecordingTerminalProgressRendererResolver;
import io.github.dp3510.core.TestSupport;
import io.github.dp3510.core.interfaces.LxTerminalProgressInt;
import io.github.dp3510.core.interfaces.LxTerminalProgressTaskInt;
import io.github.dp3510.core.main.ModuleManager;
import io.github.dp3510.core.terminal.TerminalCommandController;
import io.github.dp3510.core.configs.DebuggingConfigurations;
import io.github.dp3510.core.tools.debugging.LogOutput;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.progress.TerminalProgressController;
import io.github.dp3510.core.tools.progress.TerminalProgressLineBuilder;
import io.github.dp3510.core.tools.progress.TerminalProgressState;
import io.github.dp3510.core.tools.progress.TerminalProgressStatus;

public class TerminalProgressCommandAdapterTest {

    private final DebuggingConfigurations originalDebuggingConfigurations = ModuleManager.getDebuggingConfigurations();
    private final Scanner originalScanner = ModuleManager.getScanner();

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
        ModuleManager.setScanner(originalScanner == null ? new Scanner(System.in) : originalScanner);
        Thread.interrupted();
    }

    // SUPPORT
    private TerminalProgressController buildRecordingController(
        RecordingTerminalProgressRendererResolver resolver
    ) {
        return new TerminalProgressController(resolver, new TerminalProgressLineBuilder());
    }

    private ProcessingResult<Boolean> successfulTaskResult() {
        return ProcessingResult.success(ProcessingResult.LogStatus.INFO, "Test task succeeded.", true);
    }

    // TESTS
    @Test
    public void testNormalCompletionProducesExactlyOneCompletedFinalEmission() throws Exception {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressController progressController = buildRecordingController(resolver);

        final LxTerminalProgressInt[] progressCapture = new LxTerminalProgressInt[1];

        TerminalProgressCommandAdapter adapter = new TerminalProgressCommandAdapter("test-normal", progressController, new LxTerminalProgressTaskInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                LxTerminalProgressInt progress
            ) {
                progressCapture[0] = progress;
                return successfulTaskResult();
            }
        });

        TerminalCommandController commandController = new TerminalCommandController(true);
        assertTrue(commandController.startCommand("$ test-normal", adapter).getSuccess());
        assertTrue(commandController.waitForActiveCommand(3000));

        assertNotNull(progressCapture[0]);
        TerminalProgressState finalState = progressCapture[0].fetchState();
        assertEquals(TerminalProgressStatus.COMPLETED, finalState.getStatus());
        assertEquals(100, finalState.getPercent());

        String capturedOutput = TestSupport.fetchCapturedText(captured);
        assertEquals(1, TestSupport.countOccurrences(capturedOutput, "test-normal] completed in"));
        assertEquals(0, TestSupport.countOccurrences(capturedOutput, "test-normal] interrupted."));
        assertEquals(0, TestSupport.countOccurrences(capturedOutput, "test-normal] failed."));

        assertEquals(1, resolver.fetchTotalCommitInvocationCount());
    }

    @Test
    public void testTaskFailureProducesFailedFinalEmissionNotInterrupted() throws Exception {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressController progressController = buildRecordingController(resolver);

        final LxTerminalProgressInt[] progressCapture = new LxTerminalProgressInt[1];

        TerminalProgressCommandAdapter adapter = new TerminalProgressCommandAdapter("test-failure", progressController, new LxTerminalProgressTaskInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                LxTerminalProgressInt progress
            ) {
                progressCapture[0] = progress;
                return ProcessingResult.error(ProcessingResult.LogStatus.ERROR, "Intentional test task failure.");
            }
        });

        TerminalCommandController commandController = new TerminalCommandController(true);
        assertTrue(commandController.startCommand("$ test-failure", adapter).getSuccess());
        assertTrue(commandController.waitForActiveCommand(3000));

        assertNotNull(progressCapture[0]);
        assertEquals(TerminalProgressStatus.FAILED, progressCapture[0].fetchState().getStatus());

        String capturedOutput = TestSupport.fetchCapturedText(captured);
        assertEquals(1, TestSupport.countOccurrences(capturedOutput, "test-failure] failed after"));
        assertEquals(0, TestSupport.countOccurrences(capturedOutput, "test-failure] interrupted."));
        assertEquals(0, TestSupport.countOccurrences(capturedOutput, "test-failure] completed."));
    }

    @Test
    public void testInterruptThroughCommandControllerFinalizesInterruptedExactlyOnce() throws Exception {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressController progressController = buildRecordingController(resolver);

        final CountDownLatch taskStarted = new CountDownLatch(1);
        final LxTerminalProgressInt[] progressCapture = new LxTerminalProgressInt[1];

        TerminalProgressCommandAdapter adapter = new TerminalProgressCommandAdapter("test-interrupt", progressController, new LxTerminalProgressTaskInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                LxTerminalProgressInt progress
            ) {
                progressCapture[0] = progress;
                taskStarted.countDown();

                try {
                    Thread.sleep(10000);
                }
                catch (InterruptedException e) {
                    // the worker deliberately swallows its own interrupt status;
                    // the adapter join interruption must still be definitive
                }

                return successfulTaskResult();
            }
        });

        TerminalCommandController commandController = new TerminalCommandController(true);
        assertTrue(commandController.startCommand("$ test-interrupt", adapter).getSuccess());
        assertTrue(taskStarted.await(2, TimeUnit.SECONDS));

        assertTrue(commandController.interruptActiveCommand().getSuccess());
        assertTrue(commandController.waitForActiveCommand(3000));

        assertNotNull(progressCapture[0]);
        TerminalProgressState finalState = progressCapture[0].fetchState();
        assertEquals(TerminalProgressStatus.INTERRUPTED, finalState.getStatus());
        assertTrue(finalState.getInterrupted());

        String capturedOutput = TestSupport.fetchCapturedText(captured);
        assertEquals(1, TestSupport.countOccurrences(capturedOutput, "test-interrupt] interrupted after"));
        assertEquals(0, TestSupport.countOccurrences(capturedOutput, "test-interrupt] completed."));
        assertEquals(0, TestSupport.countOccurrences(capturedOutput, "test-interrupt] failed."));

        assertEquals(1, resolver.fetchTotalCommitInvocationCount());
    }

    @Test
    public void testStickyInterruptionTurnsLiveFrameRedBeforeFinalization() throws Exception {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressController progressController = buildRecordingController(resolver);

        final CountDownLatch taskStarted = new CountDownLatch(1);
        final LxTerminalProgressInt[] progressCapture = new LxTerminalProgressInt[1];

        TerminalProgressCommandAdapter adapter = new TerminalProgressCommandAdapter("test-red", progressController, new LxTerminalProgressTaskInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                LxTerminalProgressInt progress
            ) {
                progressCapture[0] = progress;
                progress.updatePercent(38);
                taskStarted.countDown();

                try {
                    Thread.sleep(10000);
                }
                catch (InterruptedException e) {

                }

                return successfulTaskResult();
            }
        });

        TerminalCommandController commandController = new TerminalCommandController(true);
        assertTrue(commandController.startCommand("$ test-red", adapter).getSuccess());
        assertTrue(taskStarted.await(2, TimeUnit.SECONDS));

        assertTrue(commandController.interruptActiveCommand().getSuccess());
        assertTrue(commandController.waitForActiveCommand(3000));

        assertNotNull(progressCapture[0]);
        assertEquals(TerminalProgressStatus.INTERRUPTED, progressCapture[0].fetchState().getStatus());
        assertEquals(38, progressCapture[0].fetchState().getPercent());

        // the final committed frame carries red progress cells, never green completion
        assertEquals(1, resolver.fetchTotalCommitInvocationCount());
        String committedColoredText = resolver.fetchAllCommittedLines().get(0).getColoredText();
        assertTrue(committedColoredText.contains("\u001B[" + "31m"));
        assertFalse(committedColoredText.contains("\u001B[" + "32m"));
    }

    @Test
    public void testHookBeforeStartRaceFinalizesInterrupted() throws Exception {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressController progressController = buildRecordingController(resolver);

        final LxTerminalProgressInt[] progressCapture = new LxTerminalProgressInt[1];

        TerminalProgressCommandAdapter adapter = new TerminalProgressCommandAdapter("test-race", progressController, new LxTerminalProgressTaskInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                LxTerminalProgressInt progress
            ) {
                progressCapture[0] = progress;
                return successfulTaskResult();
            }
        });

        // the hook fires before the command processing starts, as when interruption wins the startup race
        assertTrue(adapter.interrupt().getSuccess());

        TerminalCommandController commandController = new TerminalCommandController(true);
        assertTrue(commandController.startCommand("$ test-race", adapter).getSuccess());
        assertTrue(commandController.waitForActiveCommand(3000));

        assertNotNull(progressCapture[0]);
        assertEquals(TerminalProgressStatus.INTERRUPTED, progressCapture[0].fetchState().getStatus());

        String capturedOutput = TestSupport.fetchCapturedText(captured);
        assertEquals(1, TestSupport.countOccurrences(capturedOutput, "test-race] interrupted after"));
        assertEquals(0, TestSupport.countOccurrences(capturedOutput, "test-race] completed."));
    }

    @Test
    public void testWorkerTaskThatClearsInterruptStatusStillFinalizesInterrupted() throws Exception {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressController progressController = buildRecordingController(resolver);

        final CountDownLatch taskStarted = new CountDownLatch(1);
        final LxTerminalProgressInt[] progressCapture = new LxTerminalProgressInt[1];

        TerminalProgressCommandAdapter adapter = new TerminalProgressCommandAdapter("test-clearing", progressController, new LxTerminalProgressTaskInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                LxTerminalProgressInt progress
            ) {
                progressCapture[0] = progress;
                taskStarted.countDown();

                long waitDeadline = System.currentTimeMillis() + 5000;
                while (System.currentTimeMillis() < waitDeadline) {
                    try {
                        Thread.sleep(50);
                    }
                    catch (InterruptedException e) {
                        // interrupt status deliberately cleared and never reinstated
                        break;
                    }
                }

                return successfulTaskResult();
            }
        });

        TerminalCommandController commandController = new TerminalCommandController(true);
        assertTrue(commandController.startCommand("$ test-clearing", adapter).getSuccess());
        assertTrue(taskStarted.await(2, TimeUnit.SECONDS));

        assertTrue(commandController.interruptActiveCommand().getSuccess());
        assertTrue(commandController.waitForActiveCommand(6000));

        assertNotNull(progressCapture[0]);
        assertEquals(TerminalProgressStatus.INTERRUPTED, progressCapture[0].fetchState().getStatus());

        String capturedOutput = TestSupport.fetchCapturedText(captured);
        assertEquals(1, TestSupport.countOccurrences(capturedOutput, "test-clearing] interrupted after"));
        assertEquals(0, TestSupport.countOccurrences(capturedOutput, "test-clearing] completed."));
    }

    @Test
    public void testStepBasedAdapterCreatesStepModeSession() throws Exception {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressController progressController = buildRecordingController(resolver);

        final LxTerminalProgressInt[] progressCapture = new LxTerminalProgressInt[1];

        TerminalProgressCommandAdapter adapter = new TerminalProgressCommandAdapter("test-steps", 5, progressController, new LxTerminalProgressTaskInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                LxTerminalProgressInt progress
            ) {
                progressCapture[0] = progress;
                progress.advanceSteps(2);
                return successfulTaskResult();
            }
        });

        TerminalCommandController commandController = new TerminalCommandController(true);
        assertTrue(commandController.startCommand("$ test-steps", adapter).getSuccess());
        assertTrue(commandController.waitForActiveCommand(3000));

        assertNotNull(progressCapture[0]);
        TerminalProgressState finalState = progressCapture[0].fetchState();
        assertEquals(TerminalProgressStatus.COMPLETED, finalState.getStatus());
        assertEquals(5, finalState.getTotalSteps());
        assertEquals(5, finalState.getCompletedSteps());
    }

    @Test
    public void testInvalidAdapterInputDoesNotStartProgress() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressController progressController = buildRecordingController(resolver);

        TerminalProgressCommandAdapter nullTaskAdapter = new TerminalProgressCommandAdapter("test-invalid", progressController, null);
        nullTaskAdapter.processing();
        assertFalse(progressController.hasActiveProgress());

        TerminalProgressCommandAdapter nullControllerAdapter = new TerminalProgressCommandAdapter("test-invalid", null, new LxTerminalProgressTaskInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                LxTerminalProgressInt progress
            ) {
                return successfulTaskResult();
            }
        });
        nullControllerAdapter.processing();
        assertFalse(progressController.hasActiveProgress());

        TerminalProgressCommandAdapter emptyNameAdapter = new TerminalProgressCommandAdapter("  ", progressController, new LxTerminalProgressTaskInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                LxTerminalProgressInt progress
            ) {
                return successfulTaskResult();
            }
        });
        emptyNameAdapter.processing();
        assertFalse(progressController.hasActiveProgress());

        assertEquals(0, resolver.fetchTotalCommitInvocationCount());
    }

    @Test
    public void testInterruptHookReturnsSuccessEvenBeforeStart() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressController progressController = buildRecordingController(resolver);

        TerminalProgressCommandAdapter adapter = new TerminalProgressCommandAdapter("test-hook", progressController, new LxTerminalProgressTaskInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                LxTerminalProgressInt progress
            ) {
                return successfulTaskResult();
            }
        });

        ProcessingResult<Boolean> hookResult = adapter.interrupt();
        assertTrue(hookResult.getSuccess());
    }

    @Test
    public void testAdapterRunsRepeatedCommandsSequentially() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressController progressController = buildRecordingController(resolver);

        final java.util.concurrent.atomic.AtomicInteger runCount = new java.util.concurrent.atomic.AtomicInteger(0);

        TerminalProgressCommandAdapter adapter = new TerminalProgressCommandAdapter("test-repeat", progressController, new LxTerminalProgressTaskInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                LxTerminalProgressInt progress
            ) {
                runCount.incrementAndGet();
                return successfulTaskResult();
            }
        });

        adapter.processing();
        adapter.processing();

        assertEquals(2, runCount.get());
        assertEquals(2, TestSupport.countOccurrences(TestSupport.fetchCapturedText(captured), "test-repeat] completed in"));
        assertFalse(progressController.hasActiveProgress());
    }

    @Test
    public void testConcurrentAdapterExecutionIsRejected() throws Exception {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressController progressController = buildRecordingController(resolver);

        final CountDownLatch taskStarted = new CountDownLatch(1);
        final CountDownLatch releaseTask = new CountDownLatch(1);
        final java.util.concurrent.atomic.AtomicInteger runCount = new java.util.concurrent.atomic.AtomicInteger(0);

        TerminalProgressCommandAdapter adapter = new TerminalProgressCommandAdapter("test-overlap", progressController, new LxTerminalProgressTaskInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                LxTerminalProgressInt progress
            ) {
                runCount.incrementAndGet();
                taskStarted.countDown();

                try {
                    releaseTask.await(5, TimeUnit.SECONDS);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }

                return successfulTaskResult();
            }
        });

        Thread runnerThread = new Thread(new Runnable() {
            @Override
            public void run() {
                adapter.processing();
            }
        });
        runnerThread.start();

        assertTrue(taskStarted.await(2, TimeUnit.SECONDS));

        // the overlapping invocation must be rejected immediately instead of running twice
        adapter.processing();

        releaseTask.countDown();
        runnerThread.join(5000);

        assertFalse(runnerThread.isAlive());
        assertEquals(1, runCount.get());
        assertEquals(1, TestSupport.countOccurrences(TestSupport.fetchCapturedText(captured), "test-overlap] completed in"));
    }

    @Test
    public void testWorkerErrorFinalizesFailedNeverCompleted() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressController progressController = buildRecordingController(resolver);

        final LxTerminalProgressInt[] progressCapture = new LxTerminalProgressInt[1];

        TerminalProgressCommandAdapter adapter = new TerminalProgressCommandAdapter("test-error", progressController, new LxTerminalProgressTaskInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                LxTerminalProgressInt progress
            ) {
                progressCapture[0] = progress;
                throw new AssertionError("Intentional worker error.");
            }
        });

        adapter.processing();

        assertNotNull(progressCapture[0]);
        assertEquals(TerminalProgressStatus.FAILED, progressCapture[0].fetchState().getStatus());

        String capturedOutput = TestSupport.fetchCapturedText(captured);
        assertEquals(1, TestSupport.countOccurrences(capturedOutput, "test-error] failed after"));
        assertEquals(0, TestSupport.countOccurrences(capturedOutput, "test-error] completed."));
        assertEquals(0, TestSupport.countOccurrences(capturedOutput, "test-error] interrupted."));
    }

    @Test
    public void testAdapterRejectsProgressNameWithControlCharacters() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressController progressController = buildRecordingController(resolver);

        TerminalProgressCommandAdapter adapter = new TerminalProgressCommandAdapter("bad\nname", progressController, new LxTerminalProgressTaskInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                LxTerminalProgressInt progress
            ) {
                return successfulTaskResult();
            }
        });

        adapter.processing();

        assertFalse(progressController.hasActiveProgress());
        assertEquals(0, resolver.fetchTotalCommitInvocationCount());
    }
}
