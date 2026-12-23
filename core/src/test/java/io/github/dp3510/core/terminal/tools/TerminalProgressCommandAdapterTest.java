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
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.interfaces.progress.LxProgressSessionInt;
import io.github.dp3510.core.interfaces.progress.LxProgressTaskInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.terminal.TerminalCommandControllerModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.modules.DebuggingModule;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.progress.TerminalProgressControllerModule;
import io.github.dp3510.core.tools.progress.TerminalProgressLineBuilderModule;
import io.github.dp3510.core.tools.progress.TerminalProgressState;
import io.github.dp3510.core.tools.progress.TerminalProgressStatus;

public class TerminalProgressCommandAdapterTest {

    private final DebuggingModule originalDebuggingModule = ModuleManager.getDebuggingModule();
    private final Scanner originalScanner = ModuleManager.getScanner();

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
        ModuleManager.setScanner(originalScanner == null ? new Scanner(System.in) : originalScanner);
        Thread.interrupted();
    }

    // SUPPORT
    private TerminalProgressControllerModule buildRecordingController(
        RecordingTerminalProgressRendererResolver resolver
    ) {
        return new TerminalProgressControllerModule(resolver, new TerminalProgressLineBuilderModule());
    }

    private ProcessingResult<Boolean> successfulTaskResult() {
        return ProcessingResult.success(ProcessingResult.LogStatus.INFO, "Test task succeeded.", true);
    }

    private TerminalCommandInvocation invocationFor(
        String invocationId,
        String commandName
    ) {
        return new TerminalCommandInvocation(
            invocationId,
            commandName,
            null,
            true,
            "$ " + commandName
        );
    }

    // TESTS
    @Test
    public void testNormalCompletionProducesExactlyOneCompletedFinalEmission() throws Exception {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressControllerModule progressController = buildRecordingController(resolver);

        final LxProgressSessionInt[] progressCapture = new LxProgressSessionInt[1];

        TerminalProgressCommandAdapter adapter = new TerminalProgressCommandAdapter("test-normal", progressController, new LxProgressTaskInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                LxProgressSessionInt progress
            ) {
                progressCapture[0] = progress;
                return successfulTaskResult();
            }
        });

        TerminalCommandControllerModule commandController = new TerminalCommandControllerModule(true);
        assertTrue(commandController.startCommand(invocationFor("test-normal-id", "test-normal"), adapter).getSuccess());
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
    public void testProgressTaskWorkerRunsOnDaemonThread() throws Exception {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressControllerModule progressController = buildRecordingController(resolver);

        final boolean[] workerDaemonFlag = new boolean[1];

        TerminalProgressCommandAdapter adapter = new TerminalProgressCommandAdapter("test-daemon-worker", progressController, new LxProgressTaskInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                LxProgressSessionInt progress
            ) {
                // the flag is read on the worker thread itself: the
                // terminal-progress-task-* thread must be a daemon so it can
                // never pin JVM exit while a command task is still running
                workerDaemonFlag[0] = Thread.currentThread().isDaemon();
                return successfulTaskResult();
            }
        });

        TerminalCommandControllerModule commandController = new TerminalCommandControllerModule(true);
        assertTrue(commandController.startCommand(invocationFor("test-daemon-worker-id", "test-daemon-worker"), adapter).getSuccess());
        assertTrue(commandController.waitForActiveCommand(3000));

        assertTrue(workerDaemonFlag[0]);
    }

    @Test
    public void testTaskFailureProducesFailedFinalEmissionNotInterrupted() throws Exception {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressControllerModule progressController = buildRecordingController(resolver);

        final LxProgressSessionInt[] progressCapture = new LxProgressSessionInt[1];

        TerminalProgressCommandAdapter adapter = new TerminalProgressCommandAdapter("test-failure", progressController, new LxProgressTaskInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                LxProgressSessionInt progress
            ) {
                progressCapture[0] = progress;
                return ProcessingResult.error(ProcessingResult.LogStatus.ERROR, "Intentional test task failure.");
            }
        });

        TerminalCommandControllerModule commandController = new TerminalCommandControllerModule(true);
        assertTrue(commandController.startCommand(invocationFor("test-failure-id", "test-failure"), adapter).getSuccess());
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
        TerminalProgressControllerModule progressController = buildRecordingController(resolver);

        final CountDownLatch taskStarted = new CountDownLatch(1);
        final LxProgressSessionInt[] progressCapture = new LxProgressSessionInt[1];

        TerminalProgressCommandAdapter adapter = new TerminalProgressCommandAdapter("test-interrupt", progressController, new LxProgressTaskInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                LxProgressSessionInt progress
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

        TerminalCommandControllerModule commandController = new TerminalCommandControllerModule(true);
        assertTrue(commandController.startCommand(invocationFor("test-interrupt-id", "test-interrupt"), adapter).getSuccess());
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
        TerminalProgressControllerModule progressController = buildRecordingController(resolver);

        final CountDownLatch taskStarted = new CountDownLatch(1);
        final LxProgressSessionInt[] progressCapture = new LxProgressSessionInt[1];

        TerminalProgressCommandAdapter adapter = new TerminalProgressCommandAdapter("test-red", progressController, new LxProgressTaskInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                LxProgressSessionInt progress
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

        TerminalCommandControllerModule commandController = new TerminalCommandControllerModule(true);
        assertTrue(commandController.startCommand(invocationFor("test-red-id", "test-red"), adapter).getSuccess());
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
        TerminalProgressControllerModule progressController = buildRecordingController(resolver);

        final LxProgressSessionInt[] progressCapture = new LxProgressSessionInt[1];

        TerminalProgressCommandAdapter adapter = new TerminalProgressCommandAdapter("test-race", progressController, new LxProgressTaskInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                LxProgressSessionInt progress
            ) {
                progressCapture[0] = progress;
                return successfulTaskResult();
            }
        });

        // the hook fires before the command processing starts, as when interruption wins the startup race
        assertTrue(adapter.interrupt().getSuccess());

        TerminalCommandControllerModule commandController = new TerminalCommandControllerModule(true);
        assertTrue(commandController.startCommand(invocationFor("test-race-id", "test-race"), adapter).getSuccess());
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
        TerminalProgressControllerModule progressController = buildRecordingController(resolver);

        final CountDownLatch taskStarted = new CountDownLatch(1);
        final LxProgressSessionInt[] progressCapture = new LxProgressSessionInt[1];

        TerminalProgressCommandAdapter adapter = new TerminalProgressCommandAdapter("test-clearing", progressController, new LxProgressTaskInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                LxProgressSessionInt progress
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

        TerminalCommandControllerModule commandController = new TerminalCommandControllerModule(true);
        assertTrue(commandController.startCommand(invocationFor("test-clearing-id", "test-clearing"), adapter).getSuccess());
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
        TerminalProgressControllerModule progressController = buildRecordingController(resolver);

        final LxProgressSessionInt[] progressCapture = new LxProgressSessionInt[1];

        TerminalProgressCommandAdapter adapter = new TerminalProgressCommandAdapter("test-steps", 5, progressController, new LxProgressTaskInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                LxProgressSessionInt progress
            ) {
                progressCapture[0] = progress;
                progress.advanceSteps(2);
                return successfulTaskResult();
            }
        });

        TerminalCommandControllerModule commandController = new TerminalCommandControllerModule(true);
        assertTrue(commandController.startCommand(invocationFor("test-steps-id", "test-steps"), adapter).getSuccess());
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
        TerminalProgressControllerModule progressController = buildRecordingController(resolver);

        TerminalProgressCommandAdapter nullTaskAdapter = new TerminalProgressCommandAdapter("test-invalid", progressController, null);
        assertFalse(nullTaskAdapter.processing(TerminalCommandInvocation.EMPTY).getSuccess());
        assertFalse(progressController.hasActiveProgress());

        TerminalProgressCommandAdapter nullControllerAdapter = new TerminalProgressCommandAdapter("test-invalid", null, new LxProgressTaskInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                LxProgressSessionInt progress
            ) {
                return successfulTaskResult();
            }
        });
        assertFalse(nullControllerAdapter.processing(TerminalCommandInvocation.EMPTY).getSuccess());
        assertFalse(progressController.hasActiveProgress());

        TerminalProgressCommandAdapter emptyNameAdapter = new TerminalProgressCommandAdapter("  ", progressController, new LxProgressTaskInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                LxProgressSessionInt progress
            ) {
                return successfulTaskResult();
            }
        });
        assertFalse(emptyNameAdapter.processing(TerminalCommandInvocation.EMPTY).getSuccess());
        assertFalse(progressController.hasActiveProgress());

        assertEquals(0, resolver.fetchTotalCommitInvocationCount());
    }

    @Test
    public void testInterruptHookReturnsSuccessEvenBeforeStart() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressControllerModule progressController = buildRecordingController(resolver);

        TerminalProgressCommandAdapter adapter = new TerminalProgressCommandAdapter("test-hook", progressController, new LxProgressTaskInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                LxProgressSessionInt progress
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
        TerminalProgressControllerModule progressController = buildRecordingController(resolver);

        final java.util.concurrent.atomic.AtomicInteger runCount = new java.util.concurrent.atomic.AtomicInteger(0);

        TerminalProgressCommandAdapter adapter = new TerminalProgressCommandAdapter("test-repeat", progressController, new LxProgressTaskInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                LxProgressSessionInt progress
            ) {
                runCount.incrementAndGet();
                return successfulTaskResult();
            }
        });

        assertTrue(adapter.processing(TerminalCommandInvocation.EMPTY).getSuccess());
        assertTrue(adapter.processing(TerminalCommandInvocation.EMPTY).getSuccess());

        assertEquals(2, runCount.get());
        assertEquals(2, TestSupport.countOccurrences(TestSupport.fetchCapturedText(captured), "test-repeat] completed in"));
        assertFalse(progressController.hasActiveProgress());
    }

    @Test
    public void testConcurrentAdapterExecutionIsRejected() throws Exception {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressControllerModule progressController = buildRecordingController(resolver);

        final CountDownLatch taskStarted = new CountDownLatch(1);
        final CountDownLatch releaseTask = new CountDownLatch(1);
        final java.util.concurrent.atomic.AtomicInteger runCount = new java.util.concurrent.atomic.AtomicInteger(0);

        TerminalProgressCommandAdapter adapter = new TerminalProgressCommandAdapter("test-overlap", progressController, new LxProgressTaskInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                LxProgressSessionInt progress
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
                adapter.processing(TerminalCommandInvocation.EMPTY);
            }
        });
        runnerThread.start();

        assertTrue(taskStarted.await(2, TimeUnit.SECONDS));

        // the overlapping invocation must be rejected immediately instead of running twice
        assertFalse(adapter.processing(TerminalCommandInvocation.EMPTY).getSuccess());

        releaseTask.countDown();
        runnerThread.join(5000);

        assertFalse(runnerThread.isAlive());
        assertEquals(1, runCount.get());
        assertEquals(1, TestSupport.countOccurrences(TestSupport.fetchCapturedText(captured), "test-overlap] completed in"));
    }

    @Test
    public void testWorkerErrorFinalizesFailedNeverCompleted() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressControllerModule progressController = buildRecordingController(resolver);

        final LxProgressSessionInt[] progressCapture = new LxProgressSessionInt[1];

        TerminalProgressCommandAdapter adapter = new TerminalProgressCommandAdapter("test-error", progressController, new LxProgressTaskInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                LxProgressSessionInt progress
            ) {
                progressCapture[0] = progress;
                throw new AssertionError("Intentional worker error.");
            }
        });

        assertFalse(adapter.processing(TerminalCommandInvocation.EMPTY).getSuccess());

        assertNotNull(progressCapture[0]);
        assertEquals(TerminalProgressStatus.FAILED, progressCapture[0].fetchState().getStatus());

        String capturedOutput = TestSupport.fetchCapturedText(captured);
        assertEquals(1, TestSupport.countOccurrences(capturedOutput, "test-error] failed after"));
        assertEquals(0, TestSupport.countOccurrences(capturedOutput, "test-error] completed."));
        assertEquals(0, TestSupport.countOccurrences(capturedOutput, "test-error] interrupted."));
    }

    @Test
    public void testConcurrentAwaitersOnSameInvocationKeepSingleAwaiterContract() throws Exception {
        // review F1 regression: two threads awaiting ONE invocationId —
        // the genuine joiner must get true and the concurrent second
        // awaiter must get an immediate false (single-awaiter), never
        // steal the retained entry in the post-join consume gap
        TerminalCommandControllerModule commandController = new TerminalCommandControllerModule(true);

        final CountDownLatch commandStarted = new CountDownLatch(1);

        LxCommandInt slowCommand = new LxCommandInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                TerminalCommandInvocation invocation
            ) {
                commandStarted.countDown();
                try {
                    Thread.sleep(500);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return ProcessingResult.success(ProcessingResult.LogStatus.INFO, "Slow command done.", true);
            }

            @Override
            public boolean fetchInteractiveInput() {
                return false;
            }
        };

        TerminalCommandInvocation invocation = invocationFor("await-race-id", "await-race");
        ProcessingResult<Boolean> startResult = commandController.startCommand(invocation, slowCommand);
        assertTrue(startResult.getSuccess());
        assertTrue(startResult.getData());
        assertTrue(commandStarted.await(2, TimeUnit.SECONDS));

        final boolean[] firstAwaitResult = new boolean[1];
        final boolean[] secondAwaitResult = new boolean[1];

        Thread firstAwaiter = new Thread(new Runnable() {
            @Override
            public void run() {
                firstAwaitResult[0] = commandController.awaitCommandCompletion(invocation, 5000);
            }
        });
        firstAwaiter.start();

        // let the first awaiter enter its join before the second arrives
        Thread.sleep(150);

        Thread secondAwaiter = new Thread(new Runnable() {
            @Override
            public void run() {
                secondAwaitResult[0] = commandController.awaitCommandCompletion(invocation, 5000);
            }
        });
        secondAwaiter.start();

        firstAwaiter.join(10000);
        secondAwaiter.join(10000);

        assertFalse(firstAwaiter.isAlive());
        assertFalse(secondAwaiter.isAlive());
        // the genuine joiner observed completion within its timeout
        assertTrue(firstAwaitResult[0]);
        // the concurrent second awaiter was rejected by the
        // single-awaiter marker instead of consuming the retained entry
        assertFalse(secondAwaitResult[0]);
        // after consumption a re-await reports completed
        assertTrue(commandController.awaitCommandCompletion(invocation, 1000));
        // and the outcome stayed retrievable exactly once
        ProcessingResult<Boolean> outcome = commandController.fetchSegmentOutcome(invocation);
        assertNotNull(outcome);
        assertTrue(outcome.getData());
        assertNull(commandController.fetchSegmentOutcome(invocation));
    }

    @Test
    public void testAdapterRejectsProgressNameWithControlCharacters() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressControllerModule progressController = buildRecordingController(resolver);

        TerminalProgressCommandAdapter adapter = new TerminalProgressCommandAdapter("bad\nname", progressController, new LxProgressTaskInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                LxProgressSessionInt progress
            ) {
                return successfulTaskResult();
            }
        });

        assertFalse(adapter.processing(TerminalCommandInvocation.EMPTY).getSuccess());

        assertFalse(progressController.hasActiveProgress());
        assertEquals(0, resolver.fetchTotalCommitInvocationCount());
    }
}
