package io.github.dp3510.core;
// java
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.interfaces.LxTerminalProgressInt;
import io.github.dp3510.core.main.CoreBootstrapProgressController;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.progress.TerminalProgressMode;
import io.github.dp3510.core.tools.progress.TerminalProgressState;
import io.github.dp3510.core.tools.progress.TerminalProgressStatus;

public class CoreBootstrapProgressControllerTest {

    // NESTED
    private static class FakeProgressSession implements LxTerminalProgressInt {

        private int advanceStepCount;
        private int updateStepsCount;
        private long skippedStepsTotal;
        private int skipInvocationCount;
        private int markInterruptedCount;
        private int completeCount;
        private int completeInterruptedCount;
        private int completeFailedCount;

        @Override
        public ProcessingResult<TerminalProgressState> updatePercent(
            int percent
        ) {
            return ProcessingResult.success(ProcessingResult.LogStatus.INFO, "Fake update.", null);
        }

        @Override
        public ProcessingResult<TerminalProgressState> updateSteps(
            long completedSteps
        ) {
            this.updateStepsCount++;
            return ProcessingResult.success(ProcessingResult.LogStatus.INFO, "Fake update.", null);
        }

        @Override
        public ProcessingResult<TerminalProgressState> advanceStep() {
            this.advanceStepCount++;
            return ProcessingResult.success(ProcessingResult.LogStatus.INFO, "Fake advance.", null);
        }

        @Override
        public ProcessingResult<TerminalProgressState> advanceSteps(
            long steps
        ) {
            this.advanceStepCount = this.advanceStepCount + (int) steps;
            return ProcessingResult.success(ProcessingResult.LogStatus.INFO, "Fake advance.", null);
        }

        @Override
        public ProcessingResult<TerminalProgressState> advanceSkippedSteps(
            long steps
        ) {
            this.skipInvocationCount++;
            this.skippedStepsTotal = this.skippedStepsTotal + steps;
            return ProcessingResult.success(ProcessingResult.LogStatus.INFO, "Fake skip.", null);
        }

        @Override
        public ProcessingResult<TerminalProgressState> markInterrupted() {
            this.markInterruptedCount++;
            return ProcessingResult.success(ProcessingResult.LogStatus.INFO, "Fake mark.", null);
        }

        @Override
        public ProcessingResult<TerminalProgressState> complete() {
            this.completeCount++;
            return ProcessingResult.success(ProcessingResult.LogStatus.MESSAGE, "Fake completion.", null);
        }

        @Override
        public ProcessingResult<TerminalProgressState> completeInterrupted() {
            this.completeInterruptedCount++;
            return ProcessingResult.error(ProcessingResult.LogStatus.WARNING, "Fake interrupted completion.");
        }

        @Override
        public ProcessingResult<TerminalProgressState> completeFailed() {
            this.completeFailedCount++;
            return ProcessingResult.error(ProcessingResult.LogStatus.ERROR, "Fake failed completion.");
        }

        @Override
        public TerminalProgressState fetchState() {
            return new TerminalProgressState("terminal-progress-1", "core-bootstrap", TerminalProgressMode.STEPS, 0, 0, 0, 13, TerminalProgressStatus.RUNNING, false, 0, System.nanoTime(), null, -1, 0, System.nanoTime());
        }
    }

    // NESTED
    private static class ThrowingOnceProgressSession extends FakeProgressSession {

        private int completeAttempts;

        @Override
        public ProcessingResult<TerminalProgressState> complete() {
            this.completeAttempts++;

            if (this.completeAttempts == 1)
                throw new IllegalStateException("Intentional completion failure.");

            return super.complete();
        }
    }

    // TESTS
    @Test
    public void testCanonicalFullBootstrapOrderAdvancesTwelveUnitsWithoutSkips() {
        FakeProgressSession fakeSession = new FakeProgressSession();
        CoreBootstrapProgressController controller = new CoreBootstrapProgressController(fakeSession);

        controller.start();

        for (int i = 0; i < 12; i++)
            controller.advance();

        controller.completeNormally();

        assertEquals(12, fakeSession.advanceStepCount);
        assertEquals(0, fakeSession.skipInvocationCount);
        assertEquals(1, fakeSession.completeCount);
        assertEquals(0, fakeSession.completeInterruptedCount);
        assertEquals(0, fakeSession.completeFailedCount);
    }

    @Test
    public void testBasicBootstrapSkipIsOneAggregateUpdate() {
        FakeProgressSession fakeSession = new FakeProgressSession();
        CoreBootstrapProgressController controller = new CoreBootstrapProgressController(fakeSession);

        controller.start();

        for (int i = 0; i < 6; i++)
            controller.advance();

        controller.skipFullBootstrapUnits();
        controller.completeNormally();

        assertEquals(6, fakeSession.advanceStepCount);
        assertEquals(1, fakeSession.skipInvocationCount);
        assertEquals(6, fakeSession.skippedStepsTotal);
        assertEquals(1, fakeSession.completeCount);
    }

    @Test
    public void testFailureCompletionRoutesToCompleteFailed() {
        FakeProgressSession fakeSession = new FakeProgressSession();
        CoreBootstrapProgressController controller = new CoreBootstrapProgressController(fakeSession);

        controller.start();
        controller.advance();
        controller.completeFailed();

        assertEquals(1, fakeSession.completeFailedCount);
        assertEquals(0, fakeSession.completeCount);
        assertEquals(0, fakeSession.completeInterruptedCount);
    }

    @Test
    public void testInterruptedCompletionRoutesToCompleteInterrupted() {
        FakeProgressSession fakeSession = new FakeProgressSession();
        CoreBootstrapProgressController controller = new CoreBootstrapProgressController(fakeSession);

        controller.start();
        controller.completeInterrupted();

        assertEquals(1, fakeSession.completeInterruptedCount);
        assertEquals(0, fakeSession.completeCount);
        assertEquals(0, fakeSession.completeFailedCount);
    }

    @Test
    public void testFinalizationHappensExactlyOnce() {
        FakeProgressSession fakeSession = new FakeProgressSession();
        CoreBootstrapProgressController controller = new CoreBootstrapProgressController(fakeSession);

        controller.start();

        ProcessingResult<TerminalProgressState> firstCompletion = controller.completeNormally();
        ProcessingResult<TerminalProgressState> secondCompletion = controller.completeNormally();

        assertTrue(firstCompletion.getSuccess());
        assertFalse(secondCompletion.getSuccess());
        assertEquals(1, fakeSession.completeCount);
    }

    @Test
    public void testFailedCompletionAttemptDoesNotStickTheFinalizationFlag() {
        ThrowingOnceProgressSession throwingSession = new ThrowingOnceProgressSession();
        CoreBootstrapProgressController controller = new CoreBootstrapProgressController(throwingSession);

        controller.start();

        ProcessingResult<TerminalProgressState> firstCompletion = controller.completeNormally();
        assertFalse(firstCompletion.getSuccess());

        // the optimistic finalization flag must be rolled back so a retry is possible
        ProcessingResult<TerminalProgressState> secondCompletion = controller.completeNormally();
        assertTrue(secondCompletion.getSuccess());
        assertEquals(2, throwingSession.completeAttempts);
    }

    @Test
    public void testAdvanceWithoutSessionIsHarmless() {
        CoreBootstrapProgressController controller = new CoreBootstrapProgressController(new FakeProgressSession());

        controller.advance();
        controller.skipFullBootstrapUnits();

        ProcessingResult<TerminalProgressState> completionResult = controller.completeNormally();
        assertTrue(completionResult.getSuccess());
    }
}
