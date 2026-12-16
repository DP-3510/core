package io.github.dp3510.core.tools.progress;
// java
import java.util.concurrent.atomic.AtomicBoolean;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.RecordingTerminalProgressRendererResolver;
import io.github.dp3510.core.interfaces.progress.LxProgressControllerInt;
import io.github.dp3510.core.interfaces.progress.LxProgressSessionInt;
import io.github.dp3510.core.interfaces.progress.LxProgressTaskInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class TerminalProgressRunnerModuleTest {

    // SUPPORT
    private TerminalProgressControllerModule buildRecordingController(
        RecordingTerminalProgressRendererResolver resolver
    ) {
        return new TerminalProgressControllerModule(resolver, new TerminalProgressLineBuilderModule());
    }

    private ProcessingResult<Boolean> successfulTaskResult() {
        return ProcessingResult.success(ProcessingResult.LogStatus.INFO, "Test task succeeded.", true);
    }

    private ProcessingResult<Boolean> failingTaskResult() {
        return ProcessingResult.error(ProcessingResult.LogStatus.ERROR, "Test task failed.");
    }

    // CLEANUP
    @AfterEach
    public void clearInterruptFlag() {
        Thread.interrupted();
    }

    // TESTS
    @Test
    public void testSuccessfulTaskFinalizesCompleted() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressControllerModule controller = buildRecordingController(resolver);
        TerminalProgressRunnerModule runner = new TerminalProgressRunnerModule(controller);

        final LxProgressSessionInt[] taskProgressCapture = new LxProgressSessionInt[1];

        ProcessingResult<Boolean> runResult = runner.processing("test-run", 3, new LxProgressTaskInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                LxProgressSessionInt progress
            ) {
                taskProgressCapture[0] = progress;
                progress.advanceStep();
                return successfulTaskResult();
            }
        });

        assertTrue(runResult.getSuccess());
        assertEquals("Test task succeeded.", runResult.getMessage());

        TerminalProgressState finalState = taskProgressCapture[0].fetchState();
        assertEquals(TerminalProgressStatus.COMPLETED, finalState.getStatus());
        assertEquals(100, finalState.getPercent());
        assertEquals(3, finalState.getCompletedSteps());
        assertEquals(0, finalState.getSkippedSteps());
        assertEquals(3, finalState.getTotalSteps());

        assertEquals(1, resolver.fetchTotalCommitInvocationCount());
    }

    @Test
    public void testDescriptionOverloadStartsProgressWithDescription() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressControllerModule controller = buildRecordingController(resolver);
        TerminalProgressRunnerModule runner = new TerminalProgressRunnerModule(controller);

        final LxProgressSessionInt[] taskProgressCapture = new LxProgressSessionInt[1];

        ProcessingResult<Boolean> runResult = runner.processing("test-run", 3, "Load market data", new LxProgressTaskInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                LxProgressSessionInt progress
            ) {
                taskProgressCapture[0] = progress;
                progress.advanceStep();
                return successfulTaskResult();
            }
        });

        assertTrue(runResult.getSuccess());
        assertEquals("Load market data", taskProgressCapture[0].fetchState().getProgressDescription());
        assertEquals(TerminalProgressStatus.COMPLETED, taskProgressCapture[0].fetchState().getStatus());

        final LxProgressSessionInt[] noDescriptionProgressCapture = new LxProgressSessionInt[1];

        assertTrue(runner.processing("second-run", 3, new LxProgressTaskInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                LxProgressSessionInt progress
            ) {
                noDescriptionProgressCapture[0] = progress;
                return successfulTaskResult();
            }
        }).getSuccess());

        assertNull(noDescriptionProgressCapture[0].fetchState().getProgressDescription());
    }

    @Test
    public void testUnsuccessfulTaskResultFinalizesFailed() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressControllerModule controller = buildRecordingController(resolver);
        TerminalProgressRunnerModule runner = new TerminalProgressRunnerModule(controller);

        final LxProgressSessionInt[] taskProgressCapture = new LxProgressSessionInt[1];

        ProcessingResult<Boolean> runResult = runner.processing("test-run", 3, new LxProgressTaskInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                LxProgressSessionInt progress
            ) {
                taskProgressCapture[0] = progress;
                return failingTaskResult();
            }
        });

        assertFalse(runResult.getSuccess());
        assertEquals(TerminalProgressStatus.FAILED, taskProgressCapture[0].fetchState().getStatus());
        assertFalse(taskProgressCapture[0].fetchState().getInterrupted());
    }

    @Test
    public void testTaskExceptionFinalizesFailed() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressControllerModule controller = buildRecordingController(resolver);
        TerminalProgressRunnerModule runner = new TerminalProgressRunnerModule(controller);

        final LxProgressSessionInt[] taskProgressCapture = new LxProgressSessionInt[1];

        ProcessingResult<Boolean> runResult = runner.processing("test-run", 3, new LxProgressTaskInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                LxProgressSessionInt progress
            ) {
                taskProgressCapture[0] = progress;
                throw new IllegalStateException("Intentional test task exception.");
            }
        });

        assertFalse(runResult.getSuccess());
        assertEquals(TerminalProgressStatus.FAILED, taskProgressCapture[0].fetchState().getStatus());
    }

    @Test
    public void testNullTaskResultFinalizesFailed() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressControllerModule controller = buildRecordingController(resolver);
        TerminalProgressRunnerModule runner = new TerminalProgressRunnerModule(controller);

        final LxProgressSessionInt[] taskProgressCapture = new LxProgressSessionInt[1];

        ProcessingResult<Boolean> runResult = runner.processing("test-run", 3, new LxProgressTaskInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                LxProgressSessionInt progress
            ) {
                taskProgressCapture[0] = progress;
                return null;
            }
        });

        assertFalse(runResult.getSuccess());
        assertEquals(TerminalProgressStatus.FAILED, taskProgressCapture[0].fetchState().getStatus());
    }

    @Test
    public void testInterruptedThreadFinalizesInterrupted() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressControllerModule controller = buildRecordingController(resolver);
        TerminalProgressRunnerModule runner = new TerminalProgressRunnerModule(controller);

        final LxProgressSessionInt[] taskProgressCapture = new LxProgressSessionInt[1];

        runner.processing("test-run", 3, new LxProgressTaskInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                LxProgressSessionInt progress
            ) {
                taskProgressCapture[0] = progress;
                Thread.currentThread().interrupt();
                return successfulTaskResult();
            }
        });

        assertEquals(TerminalProgressStatus.INTERRUPTED, taskProgressCapture[0].fetchState().getStatus());
    }

    @Test
    public void testStickyInterruptionFinalizesInterruptedEvenWhenTaskSucceeds() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressControllerModule controller = buildRecordingController(resolver);
        TerminalProgressRunnerModule runner = new TerminalProgressRunnerModule(controller);

        final LxProgressSessionInt[] taskProgressCapture = new LxProgressSessionInt[1];

        runner.processing("test-run", 3, new LxProgressTaskInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                LxProgressSessionInt progress
            ) {
                taskProgressCapture[0] = progress;
                progress.markInterrupted();
                return successfulTaskResult();
            }
        });

        assertEquals(TerminalProgressStatus.INTERRUPTED, taskProgressCapture[0].fetchState().getStatus());
    }

    @Test
    public void testInterruptionDominatesTaskFailure() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressControllerModule controller = buildRecordingController(resolver);
        TerminalProgressRunnerModule runner = new TerminalProgressRunnerModule(controller);

        final LxProgressSessionInt[] taskProgressCapture = new LxProgressSessionInt[1];

        runner.processing("test-run", 3, new LxProgressTaskInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                LxProgressSessionInt progress
            ) {
                taskProgressCapture[0] = progress;
                progress.markInterrupted();
                return failingTaskResult();
            }
        });

        assertEquals(TerminalProgressStatus.INTERRUPTED, taskProgressCapture[0].fetchState().getStatus());
    }

    @Test
    public void testInvalidInputIsRejectedAndTaskNeverRuns() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressControllerModule controller = buildRecordingController(resolver);
        TerminalProgressRunnerModule runner = new TerminalProgressRunnerModule(controller);

        final AtomicBoolean taskRan = new AtomicBoolean(false);
        LxProgressTaskInt recordingTask = new LxProgressTaskInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                LxProgressSessionInt progress
            ) {
                taskRan.set(true);
                return successfulTaskResult();
            }
        };

        assertFalse(runner.processing(null, 3, recordingTask).getSuccess());
        assertFalse(runner.processing("", 3, recordingTask).getSuccess());
        assertFalse(runner.processing("test-run", 0, recordingTask).getSuccess());
        assertFalse(runner.processing("test-run", 3, null).getSuccess());

        assertFalse(taskRan.get());

        TerminalProgressRunnerModule nullControllerRunner = new TerminalProgressRunnerModule(null);
        assertFalse(nullControllerRunner.processing("test-run", 3, recordingTask).getSuccess());
        assertFalse(taskRan.get());
    }

    @Test
    public void testRunNestsUnderActiveSessionAndExecutesTask() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressControllerModule controller = buildRecordingController(resolver);
        TerminalProgressRunnerModule runner = new TerminalProgressRunnerModule(controller);

        ProcessingResult<LxProgressSessionInt> blockingStartResult = controller.startStepProgress("blocking-progress", 3);
        assertTrue(blockingStartResult.getSuccess());

        final AtomicBoolean taskRan = new AtomicBoolean(false);

        ProcessingResult<Boolean> runResult = runner.processing("test-run", 3, new LxProgressTaskInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                LxProgressSessionInt progress
            ) {
                taskRan.set(true);
                return successfulTaskResult();
            }
        });

        // a second start no longer rejects: the run nests under the blocking
        // session, executes its task and finalizes only its own session
        assertTrue(runResult.getSuccess());
        assertTrue(taskRan.get());
        assertTrue(controller.hasActiveProgress());

        assertTrue(blockingStartResult.getData().complete().getSuccess());
        assertFalse(controller.hasActiveProgress());
    }

    @Test
    public void testSequentialRunsAreAcceptedAfterFinalization() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressControllerModule controller = buildRecordingController(resolver);
        TerminalProgressRunnerModule runner = new TerminalProgressRunnerModule(controller);

        LxProgressTaskInt successfulTask = new LxProgressTaskInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                LxProgressSessionInt progress
            ) {
                return successfulTaskResult();
            }
        };

        assertTrue(runner.processing("first-run", 3, successfulTask).getSuccess());
        assertTrue(runner.processing("second-run", 3, successfulTask).getSuccess());

        assertEquals(2, resolver.fetchTotalCommitInvocationCount());
    }
}
