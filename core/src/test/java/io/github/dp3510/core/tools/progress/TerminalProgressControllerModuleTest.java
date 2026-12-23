package io.github.dp3510.core.tools.progress;
// java
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.RecordingTerminalProgressBlockRenderer;
import io.github.dp3510.core.RecordingTerminalProgressRenderer;
import io.github.dp3510.core.RecordingTerminalProgressRendererResolver;
import io.github.dp3510.core.interfaces.progress.LxProgressSessionInt;
import io.github.dp3510.core.interfaces.terminal.LxTerminalProgressRendererInt;
import io.github.dp3510.core.interfaces.terminal.LxTerminalProgressRendererResolverInt;
import io.github.dp3510.core.terminal.tools.TerminalFooterBlock;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class TerminalProgressControllerModuleTest {

    // SUPPORT
    private TerminalProgressControllerModule buildRecordingController(
        RecordingTerminalProgressRendererResolver resolver
    ) {
        return new TerminalProgressControllerModule(resolver, new TerminalProgressLineBuilderModule());
    }

    // TESTS
    @Test
    public void testPercentFactoryCreatesPercentModeSession() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressControllerModule controller = buildRecordingController(resolver);

        ProcessingResult<LxProgressSessionInt> startResult = controller.startProgress("test-progress");

        assertTrue(startResult.getSuccess());
        assertNotNull(startResult.getData());
        assertEquals(TerminalProgressMode.PERCENT, startResult.getData().fetchState().getMode());
        assertEquals("test-progress", startResult.getData().fetchState().getProgressName());
    }

    @Test
    public void testStepFactoryCreatesStepModeSession() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressControllerModule controller = buildRecordingController(resolver);

        ProcessingResult<LxProgressSessionInt> startResult = controller.startStepProgress("test-progress", 13);

        assertTrue(startResult.getSuccess());
        assertEquals(TerminalProgressMode.STEPS, startResult.getData().fetchState().getMode());
        assertEquals(13, startResult.getData().fetchState().getTotalSteps());
    }

    @Test
    public void testStartProgressWithDescriptionStoresAndRendersIt() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressControllerModule controller = buildRecordingController(resolver);

        ProcessingResult<LxProgressSessionInt> startResult = controller.startProgress("test-progress", "  loading  ");

        assertTrue(startResult.getSuccess());
        assertEquals("loading", startResult.getData().fetchState().getProgressDescription());
        assertTrue(startResult.getMessage().contains("loading"));

        RecordingTerminalProgressRenderer renderer = resolver.fetchCreatedRenderers().get(0);
        assertFalse(renderer.fetchRenderedLines().isEmpty());
        assertTrue(renderer.fetchRenderedLines().get(0).getPlainText().contains("loading"));
    }

    @Test
    public void testStartStepProgressWithDescriptionStoresIt() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressControllerModule controller = buildRecordingController(resolver);

        ProcessingResult<LxProgressSessionInt> startResult = controller.startStepProgress("test-progress", 13, "collecting frames");

        assertTrue(startResult.getSuccess());
        assertEquals(TerminalProgressMode.STEPS, startResult.getData().fetchState().getMode());
        assertEquals("collecting frames", startResult.getData().fetchState().getProgressDescription());
    }

    @Test
    public void testBlankDescriptionIsTreatedAsAbsent() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressControllerModule controller = buildRecordingController(resolver);

        ProcessingResult<LxProgressSessionInt> startResult = controller.startProgress("test-progress", "   ");

        assertTrue(startResult.getSuccess());
        assertNull(startResult.getData().fetchState().getProgressDescription());
        assertEquals("Terminal progress [test-progress] was started.", startResult.getMessage());
    }

    @Test
    public void testDescriptionWithControlCharactersIsRejected() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressControllerModule controller = buildRecordingController(resolver);

        assertFalse(controller.startProgress("test-progress", "bad\ndescription").getSuccess());
        assertFalse(controller.startProgress("test-progress", "bad\u001B[2Jdescription").getSuccess());
        assertFalse(controller.startStepProgress("test-progress", 5, "bad\tdescription").getSuccess());

        assertEquals(0, resolver.fetchCreatedRenderers().size());
        assertFalse(controller.hasActiveProgress());
    }

    @Test
    public void testInjectedResolverIsUsedAndInitialZeroPercentRenderOccurs() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressControllerModule controller = buildRecordingController(resolver);

        assertTrue(controller.startProgress("test-progress").getSuccess());

        assertEquals(1, resolver.fetchCreatedRenderers().size());

        RecordingTerminalProgressRenderer renderer = resolver.fetchCreatedRenderers().get(0);
        assertEquals(1, renderer.fetchRenderInvocationCount());
        assertTrue(renderer.fetchRenderedLines().get(0).getPlainText().contains("0.000000000%"));
    }

    @Test
    public void testSecondNonFinalSessionNestsAsChildOfInnermost() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressControllerModule controller = buildRecordingController(resolver);

        assertTrue(controller.startProgress("first-progress").getSuccess());
        assertTrue(controller.hasActiveProgress());

        ProcessingResult<LxProgressSessionInt> nestedStartResult = controller.startStepProgress("second-progress", 5);

        assertTrue(nestedStartResult.getSuccess());
        assertNotNull(nestedStartResult.getData());

        List<TerminalProgressState> activeStates = controller.fetchActiveStates();
        assertEquals(2, activeStates.size());
        assertEquals("first-progress", activeStates.get(0).getProgressName());
        assertEquals("second-progress", activeStates.get(1).getProgressName());

        TerminalProgressState activeState = controller.fetchActiveState();
        assertNotNull(activeState);
        assertEquals("second-progress", activeState.getProgressName());
    }

    @Test
    public void testNestedSessionsReportStackInRootToLeafOrder() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressControllerModule controller = buildRecordingController(resolver);

        ProcessingResult<LxProgressSessionInt> rootStartResult = controller.startProgress("root-progress");
        ProcessingResult<LxProgressSessionInt> childStartResult = controller.startStepProgress("child-progress", 4);
        ProcessingResult<LxProgressSessionInt> leafStartResult = controller.startProgress("leaf-progress");

        assertTrue(rootStartResult.getSuccess());
        assertTrue(childStartResult.getSuccess());
        assertTrue(leafStartResult.getSuccess());

        List<TerminalProgressState> activeStates = controller.fetchActiveStates();
        assertEquals(3, activeStates.size());
        assertEquals("root-progress", activeStates.get(0).getProgressName());
        assertEquals("child-progress", activeStates.get(1).getProgressName());
        assertEquals("leaf-progress", activeStates.get(2).getProgressName());
        assertEquals("leaf-progress", controller.fetchActiveState().getProgressName());

        assertTrue(leafStartResult.getData().complete().getSuccess());

        activeStates = controller.fetchActiveStates();
        assertEquals(2, activeStates.size());
        assertEquals("root-progress", activeStates.get(0).getProgressName());
        assertEquals("child-progress", activeStates.get(1).getProgressName());
        assertEquals("child-progress", controller.fetchActiveState().getProgressName());

        assertTrue(childStartResult.getData().complete().getSuccess());
        assertTrue(rootStartResult.getData().complete().getSuccess());

        assertFalse(controller.hasActiveProgress());
        assertNull(controller.fetchActiveState());
        assertTrue(controller.fetchActiveStates().isEmpty());
    }

    @Test
    public void testFetchActiveStateReturnsInnermostSessionNotLatest() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressControllerModule controller = buildRecordingController(resolver);

        ProcessingResult<LxProgressSessionInt> rootStartResult = controller.startProgress("root-progress");
        ProcessingResult<LxProgressSessionInt> childStartResult = controller.startProgress("child-progress");
        ProcessingResult<LxProgressSessionInt> leafStartResult = controller.startProgress("leaf-progress");
        assertTrue(rootStartResult.getSuccess());
        assertTrue(childStartResult.getSuccess());
        assertTrue(leafStartResult.getSuccess());

        // an explicit parent to the root makes a shallower sibling that was
        // started after the deepest session; the innermost state must still
        // report the deepest live session
        ProcessingResult<LxProgressSessionInt> shallowStartResult = controller.startProgress("shallow-progress", null, rootStartResult.getData());
        assertTrue(shallowStartResult.getSuccess());

        TerminalProgressState activeState = controller.fetchActiveState();
        assertNotNull(activeState);
        assertEquals("leaf-progress", activeState.getProgressName());

        List<TerminalProgressState> activeStates = controller.fetchActiveStates();
        assertEquals(4, activeStates.size());
        assertEquals("root-progress", activeStates.get(0).getProgressName());
        assertEquals("child-progress", activeStates.get(1).getProgressName());
        assertEquals("leaf-progress", activeStates.get(2).getProgressName());
        assertEquals("shallow-progress", activeStates.get(3).getProgressName());
    }

    @Test
    public void testExplicitParentMustBeLiveSessionOfSameController() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressControllerModule controller = buildRecordingController(resolver);

        RecordingTerminalProgressRendererResolver foreignResolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressControllerModule foreignController = buildRecordingController(foreignResolver);

        ProcessingResult<LxProgressSessionInt> ownedParentResult = controller.startProgress("owned-parent");
        ProcessingResult<LxProgressSessionInt> foreignParentResult = foreignController.startProgress("foreign-parent");
        assertTrue(ownedParentResult.getSuccess());
        assertTrue(foreignParentResult.getSuccess());

        ProcessingResult<LxProgressSessionInt> foreignParentStartResult = controller.startProgress("foreign-child", null, foreignParentResult.getData());
        assertFalse(foreignParentStartResult.getSuccess());
        assertEquals(ProcessingResult.LogStatus.WARNING, foreignParentStartResult.getLogStatus());
        assertNull(foreignParentStartResult.getData());

        ProcessingResult<LxProgressSessionInt> completedParentResult = controller.startProgress("completed-parent");
        assertTrue(completedParentResult.getSuccess());
        assertTrue(completedParentResult.getData().complete().getSuccess());

        ProcessingResult<LxProgressSessionInt> completedParentStartResult = controller.startProgress("orphan-child", null, completedParentResult.getData());
        assertFalse(completedParentStartResult.getSuccess());
        assertEquals(ProcessingResult.LogStatus.WARNING, completedParentStartResult.getLogStatus());
        assertNull(completedParentStartResult.getData());

        ProcessingResult<LxProgressSessionInt> validParentStartResult = controller.startProgress("real-child", null, ownedParentResult.getData());
        assertTrue(validParentStartResult.getSuccess());
        assertNotNull(validParentStartResult.getData());

        List<TerminalProgressState> activeStates = controller.fetchActiveStates();
        assertEquals(2, activeStates.size());
        assertEquals("owned-parent", activeStates.get(0).getProgressName());
        assertEquals("real-child", activeStates.get(1).getProgressName());
    }

    @Test
    public void testChildSessionMayOutliveCompletedParent() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressControllerModule controller = buildRecordingController(resolver);

        ProcessingResult<LxProgressSessionInt> parentStartResult = controller.startProgress("parent-progress");
        ProcessingResult<LxProgressSessionInt> childStartResult = controller.startProgress("child-progress");
        assertTrue(parentStartResult.getSuccess());
        assertTrue(childStartResult.getSuccess());

        assertTrue(parentStartResult.getData().complete().getSuccess());

        assertTrue(controller.hasActiveProgress());

        List<TerminalProgressState> activeStates = controller.fetchActiveStates();
        assertEquals(1, activeStates.size());
        assertEquals("child-progress", activeStates.get(0).getProgressName());

        assertTrue(childStartResult.getData().complete().getSuccess());
        assertFalse(controller.hasActiveProgress());
    }

    @Test
    public void testFinalSessionsAreRemovedFromRegistryLazily() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressControllerModule controller = buildRecordingController(resolver);

        ProcessingResult<LxProgressSessionInt> parentStartResult = controller.startProgress("parent-progress");
        ProcessingResult<LxProgressSessionInt> childStartResult = controller.startProgress("child-progress");
        assertTrue(parentStartResult.getSuccess());
        assertTrue(childStartResult.getSuccess());

        assertEquals(2, controller.fetchLiveSessionCount());

        assertTrue(childStartResult.getData().complete().getSuccess());
        assertEquals(1, controller.fetchLiveSessionCount());

        assertTrue(parentStartResult.getData().complete().getSuccess());
        assertEquals(0, controller.fetchLiveSessionCount());
    }

    @Test
    public void testSingleSessionReportsOneEntryStack() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressControllerModule controller = buildRecordingController(resolver);

        ProcessingResult<LxProgressSessionInt> startResult = controller.startProgress("single-progress");
        assertTrue(startResult.getSuccess());

        List<TerminalProgressState> activeStates = controller.fetchActiveStates();
        assertEquals(1, activeStates.size());
        assertEquals("single-progress", activeStates.get(0).getProgressName());
        assertEquals("single-progress", controller.fetchActiveState().getProgressName());

        assertTrue(startResult.getData().complete().getSuccess());
        assertTrue(controller.fetchActiveStates().isEmpty());
    }

    @Test
    public void testSessionsShareOneCompositeDisplayBlock() {
        RecordingTerminalProgressBlockRenderer blockRenderer = new RecordingTerminalProgressBlockRenderer(80);
        TerminalProgressDisplayControllerModule displayController = new TerminalProgressDisplayControllerModule(blockRenderer);
        AtomicInteger sessionCounter = new AtomicInteger(0);

        LxTerminalProgressRendererResolverInt facadeResolver = new LxTerminalProgressRendererResolverInt() {
            @Override
            public ProcessingResult<LxTerminalProgressRendererInt> processing() {
                return ProcessingResult.error(ProcessingResult.LogStatus.ERROR, "Bare resolution is not used by this test.");
            }

            @Override
            public ProcessingResult<LxTerminalProgressRendererInt> processing(
                TerminalProgressDisplayControllerModule resolvedDisplayController
            ) {
                int sessionNumber = sessionCounter.incrementAndGet();
                return ProcessingResult.success(ProcessingResult.LogStatus.INFO, "Facade test renderer was resolved.", new NestedTerminalProgressSessionRendererModule(resolvedDisplayController, "wired-session-" + sessionNumber));
            }
        };

        TerminalProgressControllerModule controller = new TerminalProgressControllerModule(facadeResolver, new TerminalProgressLineBuilderModule(), displayController);

        ProcessingResult<LxProgressSessionInt> firstStartResult = controller.startProgress("first-progress");
        ProcessingResult<LxProgressSessionInt> secondStartResult = controller.startStepProgress("second-progress", 4);
        assertTrue(firstStartResult.getSuccess());
        assertTrue(secondStartResult.getSuccess());

        // footer lines carry no session name, so the root row is identified by
        // giving the root session a distinct percent before reading the block
        assertTrue(firstStartResult.getData().updatePercent(42).getSuccess());

        TerminalFooterBlock lastBlock = blockRenderer.fetchLastRenderedBlock();
        assertNotNull(lastBlock);
        assertEquals(2, lastBlock.getLines().size());
        assertTrue(lastBlock.getLines().get(0).getPlainText().contains("42.000000000%"));
        assertFalse(lastBlock.getLines().get(1).getPlainText().contains("42.000000000%"));

        assertTrue(secondStartResult.getData().complete().getSuccess());

        lastBlock = blockRenderer.fetchLastRenderedBlock();
        assertNotNull(lastBlock);
        assertEquals(1, lastBlock.getLines().size());
        assertTrue(lastBlock.getLines().get(0).getPlainText().contains("42.000000000%"));
        assertEquals(0, blockRenderer.fetchCommitInvocationCount());

        assertTrue(firstStartResult.getData().complete().getSuccess());
        assertEquals(1, blockRenderer.fetchCommitInvocationCount());
    }

    @Test
    public void testNewSessionIsAcceptedAfterFinalization() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressControllerModule controller = buildRecordingController(resolver);

        ProcessingResult<LxProgressSessionInt> firstStartResult = controller.startProgress("first-progress");
        assertTrue(firstStartResult.getSuccess());

        assertTrue(firstStartResult.getData().complete().getSuccess());
        assertFalse(controller.hasActiveProgress());
        assertNull(controller.fetchActiveState());

        ProcessingResult<LxProgressSessionInt> secondStartResult = controller.startProgress("second-progress");
        assertTrue(secondStartResult.getSuccess());
        assertTrue(controller.hasActiveProgress());

        assertNotEquals(firstStartResult.getData().fetchState().getProgressId(), secondStartResult.getData().fetchState().getProgressId());
    }

    @Test
    public void testProgressIdsAreUniquePerController() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressControllerModule controller = buildRecordingController(resolver);

        ProcessingResult<LxProgressSessionInt> firstStartResult = controller.startProgress("first-progress");
        assertTrue(firstStartResult.getSuccess());
        assertTrue(firstStartResult.getData().complete().getSuccess());

        ProcessingResult<LxProgressSessionInt> secondStartResult = controller.startProgress("second-progress");
        assertTrue(secondStartResult.getSuccess());
        assertTrue(secondStartResult.getData().complete().getSuccess());

        assertEquals("terminal-progress-1", firstStartResult.getData().fetchState().getProgressId());
        assertEquals("terminal-progress-2", secondStartResult.getData().fetchState().getProgressId());
    }

    @Test
    public void testInvalidInputIsRejectedBeforeResolution() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressControllerModule controller = buildRecordingController(resolver);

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
        TerminalProgressControllerModule controller = buildRecordingController(resolver);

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
        TerminalProgressControllerModule controller = buildRecordingController(resolver);

        ProcessingResult<LxProgressSessionInt> startResult = controller.startProgress("  test-progress  ");

        assertTrue(startResult.getSuccess());
        assertEquals("test-progress", startResult.getData().fetchState().getProgressName());
    }

    @Test
    public void testFetchActiveStateTracksNonFinalSession() {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        TerminalProgressControllerModule controller = buildRecordingController(resolver);

        assertNull(controller.fetchActiveState());

        ProcessingResult<LxProgressSessionInt> startResult = controller.startProgress("test-progress");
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

        TerminalProgressControllerModule controller = new TerminalProgressControllerModule(failingResolver, new TerminalProgressLineBuilderModule());

        ProcessingResult<LxProgressSessionInt> startResult = controller.startProgress("test-progress");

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

        TerminalProgressControllerModule controller = new TerminalProgressControllerModule(throwingResolver, new TerminalProgressLineBuilderModule());

        ProcessingResult<LxProgressSessionInt> startResult = controller.startProgress("test-progress");

        assertTrue(startResult.getSuccess());
        assertTrue(startResult.getData().complete().getSuccess());
    }

    @Test
    public void testNullConstructorArgumentsUseProductionDefaults() {
        TerminalProgressControllerModule controller = new TerminalProgressControllerModule(null, null);

        assertNotNull(controller);
        assertFalse(controller.hasActiveProgress());
    }

    @Test
    public void testConcurrentStartAttemptsAllNestAsLiveSessions() throws Exception {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        final TerminalProgressControllerModule controller = buildRecordingController(resolver);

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
                        startGate.await(15, TimeUnit.SECONDS);
                    }
                    catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return;
                    }

                    ProcessingResult<LxProgressSessionInt> startResult = controller.startProgress("racer-progress-" + threadIndex);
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
            threads.get(i).join(15000);

        assertEquals(threadCount, successCount.get());
        assertEquals(0, rejectionCount.get());
        assertTrue(controller.hasActiveProgress());

        List<TerminalProgressState> activeStates = controller.fetchActiveStates();
        assertEquals(threadCount, activeStates.size());

        HashSet<String> progressIds = new HashSet<>();
        for (int i = 0; i < activeStates.size(); i++) {
            assertTrue(activeStates.get(i).getProgressName().startsWith("racer-progress-"));
            assertTrue(progressIds.add(activeStates.get(i).getProgressId()));
        }
    }

    @Test
    public void testEveryConcurrentSessionRendersItsInitialFrame() throws Exception {
        RecordingTerminalProgressRendererResolver resolver = new RecordingTerminalProgressRendererResolver(80);
        final TerminalProgressControllerModule controller = buildRecordingController(resolver);

        final CountDownLatch startGate = new CountDownLatch(1);
        final ArrayList<Thread> threads = new ArrayList<>();

        for (int i = 0; i < 4; i++) {
            final int threadIndex = i;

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

                    controller.startProgress("racer-progress-" + threadIndex);
                }
            });

            threads.add(racerThread);
            racerThread.start();
        }

        startGate.countDown();

        for (int i = 0; i < threads.size(); i++)
            threads.get(i).join(15000);

        // each concurrent start resolves its own renderer and renders its
        // initial frame synchronously inside startProgress; afterwards the
        // shared blink clock legitimately re-renders live sessions on every
        // tick, so the total invocation count is timing-dependent and must
        // not be asserted. The real contract is per-session: every created
        // renderer saw at least its initial frame.
        List<RecordingTerminalProgressRenderer> createdRenderers = resolver.fetchCreatedRenderers();
        assertEquals(4, createdRenderers.size());

        for (int i = 0; i < createdRenderers.size(); i++) {
            RecordingTerminalProgressRenderer renderer = createdRenderers.get(i);
            assertTrue(renderer.fetchRenderInvocationCount() >= 1,
                "Renderer [" + i + "] never rendered its initial frame.");
            assertFalse(renderer.fetchRenderedLines().isEmpty(),
                "Renderer [" + i + "] recorded no rendered lines.");
        }
    }
}
