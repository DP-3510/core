package io.github.dp3510.core.tools.progress;
// java
import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.RecordingTerminalProgressRenderer;
import io.github.dp3510.core.RecordingTerminalProgressRendererResolver;
import io.github.dp3510.core.interfaces.LxTerminalProgressInt;
import io.github.dp3510.core.interfaces.LxTerminalProgressRendererInt;
import io.github.dp3510.core.interfaces.LxTerminalProgressRendererResolverInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class TerminalProgressControllerTest {

    // SUPPORT
    private TerminalProgressController buildRecordingController(
        RecordingTerminalProgressRendererResolver resolver
    ) {
        return new TerminalProgressController(resolver, new TerminalProgressLineBuilder());
    }

    // TESTS
    @Test
    public void testPercentFactoryCreatesPercentModeSession() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressController controller = buildRecordingController(resolver);

        ProcessingResult<LxTerminalProgressInt> startResult = controller.startProgress("test-progress");

        assertTrue(startResult.getSuccess());
        assertNotNull(startResult.getData());
        assertEquals(TerminalProgressMode.PERCENT, startResult.getData().fetchState().getMode());
        assertEquals("test-progress", startResult.getData().fetchState().getProgressName());
    }

    @Test
    public void testStepFactoryCreatesStepModeSession() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressController controller = buildRecordingController(resolver);

        ProcessingResult<LxTerminalProgressInt> startResult = controller.startStepProgress("test-progress", 13);

        assertTrue(startResult.getSuccess());
        assertEquals(TerminalProgressMode.STEPS, startResult.getData().fetchState().getMode());
        assertEquals(13, startResult.getData().fetchState().getTotalSteps());
    }

    @Test
    public void testStartProgressWithDescriptionStoresAndRendersIt() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressController controller = buildRecordingController(resolver);

        ProcessingResult<LxTerminalProgressInt> startResult = controller.startProgress("test-progress", "  loading  ");

        assertTrue(startResult.getSuccess());
        assertEquals("loading", startResult.getData().fetchState().getProgressDescription());
        assertTrue(startResult.getMessage().contains("loading"));

        RecordingTerminalProgressRenderer renderer = resolver.fetchCreatedRenderers().get(0);
        assertEquals(1, renderer.fetchRenderCaptionInvocationCount());
        assertEquals(1, renderer.fetchRenderedCaptionLines().size());
        assertEquals("loading", renderer.fetchRenderedCaptionLines().get(0).getPlainText());
        assertFalse(renderer.fetchRenderedLines().get(0).getPlainText().contains("loading"));
    }

    @Test
    public void testStartStepProgressWithDescriptionStoresIt() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressController controller = buildRecordingController(resolver);

        ProcessingResult<LxTerminalProgressInt> startResult = controller.startStepProgress("test-progress", 13, "collecting frames");

        assertTrue(startResult.getSuccess());
        assertEquals(TerminalProgressMode.STEPS, startResult.getData().fetchState().getMode());
        assertEquals("collecting frames", startResult.getData().fetchState().getProgressDescription());
    }

    @Test
    public void testBlankDescriptionIsTreatedAsAbsent() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressController controller = buildRecordingController(resolver);

        ProcessingResult<LxTerminalProgressInt> startResult = controller.startProgress("test-progress", "   ");

        assertTrue(startResult.getSuccess());
        assertNull(startResult.getData().fetchState().getProgressDescription());
        assertEquals("Terminal progress [test-progress] was started.", startResult.getMessage());
    }

    @Test
    public void testDescriptionWithControlCharactersIsRejected() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressController controller = buildRecordingController(resolver);

        assertFalse(controller.startProgress("test-progress", "bad\ndescription").getSuccess());
        assertFalse(controller.startProgress("test-progress", "bad\u001B[2Jdescription").getSuccess());
        assertFalse(controller.startStepProgress("test-progress", 5, "bad\tdescription").getSuccess());

        assertEquals(0, resolver.fetchCreatedRenderers().size());
        assertFalse(controller.hasActiveProgress());
    }

    @Test
    public void testInjectedResolverIsUsedAndInitialZeroPercentRenderOccurs() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressController controller = buildRecordingController(resolver);

        assertTrue(controller.startProgress("test-progress").getSuccess());

        assertEquals(1, resolver.fetchCreatedRenderers().size());

        RecordingTerminalProgressRenderer renderer = resolver.fetchCreatedRenderers().get(0);
        assertEquals(1, renderer.fetchRenderInvocationCount());
        assertTrue(renderer.fetchRenderedLines().get(0).getPlainText().contains("] 0 %"));
    }

    @Test
    public void testSecondNonFinalSessionIsRejectedWithWarning() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressController controller = buildRecordingController(resolver);

        assertTrue(controller.startProgress("first-progress").getSuccess());
        assertTrue(controller.hasActiveProgress());

        ProcessingResult<LxTerminalProgressInt> conflictResult = controller.startStepProgress("second-progress", 5);

        assertFalse(conflictResult.getSuccess());
        assertEquals(ProcessingResult.LogStatus.WARNING, conflictResult.getLogStatus());
        assertTrue(conflictResult.getMessage().contains("first-progress"));
        assertTrue(conflictResult.getMessage().contains("second-progress"));
        assertNull(conflictResult.getData());
    }

    @Test
    public void testNewSessionIsAcceptedAfterFinalization() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressController controller = buildRecordingController(resolver);

        ProcessingResult<LxTerminalProgressInt> firstStartResult = controller.startProgress("first-progress");
        assertTrue(firstStartResult.getSuccess());

        assertTrue(firstStartResult.getData().complete().getSuccess());
        assertFalse(controller.hasActiveProgress());
        assertNull(controller.fetchActiveState());

        ProcessingResult<LxTerminalProgressInt> secondStartResult = controller.startProgress("second-progress");
        assertTrue(secondStartResult.getSuccess());
        assertTrue(controller.hasActiveProgress());

        assertNotEquals(firstStartResult.getData().fetchState().getProgressId(), secondStartResult.getData().fetchState().getProgressId());
    }

    @Test
    public void testProgressIdsAreUniquePerController() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressController controller = buildRecordingController(resolver);

        ProcessingResult<LxTerminalProgressInt> firstStartResult = controller.startProgress("first-progress");
        assertTrue(firstStartResult.getSuccess());
        assertTrue(firstStartResult.getData().complete().getSuccess());

        ProcessingResult<LxTerminalProgressInt> secondStartResult = controller.startProgress("second-progress");
        assertTrue(secondStartResult.getSuccess());
        assertTrue(secondStartResult.getData().complete().getSuccess());

        assertEquals("terminal-progress-1", firstStartResult.getData().fetchState().getProgressId());
        assertEquals("terminal-progress-2", secondStartResult.getData().fetchState().getProgressId());
    }

    @Test
    public void testInvalidInputIsRejectedBeforeResolution() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressController controller = buildRecordingController(resolver);

        assertFalse(controller.startProgress(null).getSuccess());
        assertFalse(controller.startProgress("").getSuccess());
        assertFalse(controller.startProgress("   ").getSuccess());
        assertFalse(controller.startStepProgress("test-progress", 0).getSuccess());
        assertFalse(controller.startStepProgress("test-progress", -3).getSuccess());

        assertEquals(0, resolver.fetchCreatedRenderers().size());
        assertFalse(controller.hasActiveProgress());
    }

    @Test
    public void testProgressNameWithControlCharactersIsRejected() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressController controller = buildRecordingController(resolver);

        assertFalse(controller.startProgress("bad\nname").getSuccess());
        assertFalse(controller.startProgress("bad\rname").getSuccess());
        assertFalse(controller.startProgress("bad\u001B[2Jname").getSuccess());
        assertFalse(controller.startStepProgress("bad\tname", 5).getSuccess());

        assertEquals(0, resolver.fetchCreatedRenderers().size());
        assertFalse(controller.hasActiveProgress());
    }

    @Test
    public void testProgressNameIsTrimmed() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressController controller = buildRecordingController(resolver);

        ProcessingResult<LxTerminalProgressInt> startResult = controller.startProgress("  test-progress  ");

        assertTrue(startResult.getSuccess());
        assertEquals("test-progress", startResult.getData().fetchState().getProgressName());
    }

    @Test
    public void testFetchActiveStateTracksNonFinalSession() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressController controller = buildRecordingController(resolver);

        assertNull(controller.fetchActiveState());

        ProcessingResult<LxTerminalProgressInt> startResult = controller.startProgress("test-progress");
        assertTrue(startResult.getSuccess());

        TerminalProgressState activeState = controller.fetchActiveState();
        assertNotNull(activeState);
        assertEquals("test-progress", activeState.getProgressName());
    }

    @Test
    public void testFailingResolverFallsBackToSimpleRenderer() {
        LxTerminalProgressRendererResolverInt failingResolver = new LxTerminalProgressRendererResolverInt() {
            @Override
            public ProcessingResult<LxTerminalProgressRendererInt> processing() {
                return ProcessingResult.error(ProcessingResult.LogStatus.ERROR, "Intentional test resolution failure.");
            }
        };

        TerminalProgressController controller = new TerminalProgressController(failingResolver, new TerminalProgressLineBuilder());

        ProcessingResult<LxTerminalProgressInt> startResult = controller.startProgress("test-progress");

        assertTrue(startResult.getSuccess());
        assertTrue(startResult.getData().complete().getSuccess());
    }

    @Test
    public void testThrowingResolverFallsBackToSimpleRenderer() {
        LxTerminalProgressRendererResolverInt throwingResolver = new LxTerminalProgressRendererResolverInt() {
            @Override
            public ProcessingResult<LxTerminalProgressRendererInt> processing() {
                throw new IllegalStateException("Intentional test resolution exception.");
            }
        };

        TerminalProgressController controller = new TerminalProgressController(throwingResolver, new TerminalProgressLineBuilder());

        ProcessingResult<LxTerminalProgressInt> startResult = controller.startProgress("test-progress");

        assertTrue(startResult.getSuccess());
        assertTrue(startResult.getData().complete().getSuccess());
    }

    @Test
    public void testNullConstructorArgumentsUseProductionDefaults() {
        TerminalProgressController controller = new TerminalProgressController(null, null);

        assertNotNull(controller);
        assertFalse(controller.hasActiveProgress());
    }

    @Test
    public void testConcurrentStartAttemptsProduceExactlyOneActiveSession() throws Exception {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        final TerminalProgressController controller = buildRecordingController(resolver);

        final int threadCount = 8;
        final CountDownLatch startGate = new CountDownLatch(1);
        final AtomicInteger successCount = new AtomicInteger(0);
        final AtomicInteger rejectionCount = new AtomicInteger(0);
        final ArrayList<Thread> threads = new ArrayList<>();

        for (int i = 0; i < threadCount; i++) {
            final int threadIndex = i;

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

                    ProcessingResult<LxTerminalProgressInt> startResult = controller.startProgress("racer-progress-" + threadIndex);
                    if (startResult.getSuccess())
                        successCount.incrementAndGet();
                    else
                        rejectionCount.incrementAndGet();
                }
            });

            threads.add(racerThread);
            racerThread.start();
        }

        startGate.countDown();

        for (int i = 0; i < threads.size(); i++)
            threads.get(i).join(5000);

        assertEquals(1, successCount.get());
        assertEquals(threadCount - 1, rejectionCount.get());
        assertTrue(controller.hasActiveProgress());

        TerminalProgressState activeState = controller.fetchActiveState();
        assertNotNull(activeState);
        assertTrue(activeState.getProgressName().startsWith("racer-progress-"));
    }

    @Test
    public void testLoserRendererNeverRenders() throws Exception {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        final TerminalProgressController controller = buildRecordingController(resolver);

        final CountDownLatch startGate = new CountDownLatch(1);
        final ArrayList<Thread> threads = new ArrayList<>();

        for (int i = 0; i < 4; i++) {
            final int threadIndex = i;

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

                    controller.startProgress("racer-progress-" + threadIndex);
                }
            });

            threads.add(racerThread);
            racerThread.start();
        }

        startGate.countDown();

        for (int i = 0; i < threads.size(); i++)
            threads.get(i).join(5000);

        int totalRenderInvocations = resolver.fetchTotalRenderInvocationCount();
        assertEquals(1, totalRenderInvocations);
    }
}
