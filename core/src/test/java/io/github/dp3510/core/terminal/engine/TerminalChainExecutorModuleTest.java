package io.github.dp3510.core.terminal.engine;
// java
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.TerminalConfigurationsModule;
import io.github.dp3510.core.terminal.engine.TerminalApprovalControllerModule.ApprovalDecision;
import io.github.dp3510.core.terminal.engine.TerminalApprovalControllerModule.SegmentApproval;
import io.github.dp3510.core.terminal.invocation.ChainGate;
import io.github.dp3510.core.terminal.invocation.TerminalCommandChain;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.terminal.invocation.TerminalCommandSegment;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// hermetic coverage of TerminalChainExecutorModule: async per-chain
// dispatch, approval-decision routing (APPROVED dispatches the patched
// copy; DECLINED/SKIPPED never dispatch), && vs &&* gating on the
// truthful outcome, degraded no-prompt trigger rule R1, await timeout /
// rejection / unknown-command / null-outcome failure mapping, concurrent
// chains, and the TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS knob wiring.
public class TerminalChainExecutorModuleTest {

    private static final long CHAIN_WAIT_MILLIS = 10000;

    private TerminalConfigurationsModule previousConfigurationsModule;

    // CONSTRUCTORS
    public TerminalChainExecutorModuleTest() {

    }

    // SUPPORT
    @BeforeEach
    public void saveConfigurationsModule() {
        this.previousConfigurationsModule =
            ModuleManager.getModule(TerminalConfigurationsModule.class);
    }

    @AfterEach
    public void restoreConfigurationsModule() {
        if (this.previousConfigurationsModule == null)
            ModuleManager.removeModule(TerminalConfigurationsModule.class);
        else
            ModuleManager.replaceModule(
                TerminalConfigurationsModule.class,
                this.previousConfigurationsModule);
    }

    private static ProcessingResult<Boolean> successOutcome() {
        return ProcessingResult.success(
            LogStatus.INFO, "segment succeeded.", true);
    }

    private static ProcessingResult<Boolean> failureOutcome() {
        return ProcessingResult.success(
            LogStatus.WARNING, "segment failed.", false);
    }

    private static EngineTestFixtures.FakeTerminal twoCommandTerminal() {
        return new EngineTestFixtures.FakeTerminal()
            .command("alpha", new EngineTestFixtures.FakeCommand())
            .command("beta", new EngineTestFixtures.FakeCommand())
            .command("gamma", new EngineTestFixtures.FakeCommand());
    }

    private static TerminalChainExecutorModule executor(
        EngineTestFixtures.OutcomeAwareCommandController controller,
        EngineTestFixtures.FakeTerminal terminal
    ) {
        // the controller itself satisfies ChainSegmentOutcomeInt —
        // exercises the instanceof fallback resolution path
        return new TerminalChainExecutorModule(controller, terminal, null, true);
    }

    private static List<String> dispatchedIds(
        EngineTestFixtures.RecordingCommandController controller
    ) {
        return controller.fetchDispatchedInvocationIds();
    }

    private static List<String> awaitedIds(
        EngineTestFixtures.RecordingCommandController controller
    ) {
        return controller.fetchAwaitedInvocationIds();
    }

    // TESTS — entry validation
    @Test
    public void testExecuteRejectsNullAndEmptyChains() {
        TerminalChainExecutorModule executor = new TerminalChainExecutorModule(
            new EngineTestFixtures.OutcomeAwareCommandController(),
            twoCommandTerminal(), null, true);

        assertFalse(executor.execute(null).getSuccess());
        assertFalse(executor.execute(null, null).getSuccess());
        assertFalse(executor.execute(
            new TerminalCommandChain(Collections.<TerminalCommandSegment>emptyList()))
            .getSuccess());
    }

    // TESTS — degraded no-prompt path (execute(chain), approvals == null)
    @Test
    public void testDegradedBareChainDispatchesEverySegment() {
        EngineTestFixtures.OutcomeAwareCommandController controller =
            new EngineTestFixtures.OutcomeAwareCommandController()
                .outcome("id-a", successOutcome())
                .outcome("id-b", successOutcome())
                .outcome("id-c", successOutcome());

        TerminalCommandChain chain = EngineTestFixtures.chain(
            EngineTestFixtures.segment("id-a", "alpha", ChainGate.FIRST),
            EngineTestFixtures.segment("id-b", "beta", ChainGate.ON_SUCCESS),
            EngineTestFixtures.segment("id-c", "gamma", ChainGate.ALWAYS));

        // single-arg execute → degraded trigger rule R1, no prompting;
        // bare invocations (zero supplied args) are dispatchable
        controller.expectOutcomes(3);
        TerminalChainExecutorModule executor = executor(controller, twoCommandTerminal());
        assertTrue(executor.execute(chain).getSuccess());
        assertTrue(controller.awaitOutcomes(CHAIN_WAIT_MILLIS));

        assertEquals(Arrays.asList("id-a", "id-b", "id-c"),
            dispatchedIds(controller));
        assertEquals(Arrays.asList("id-a", "id-b", "id-c"),
            awaitedIds(controller));
    }

    @Test
    public void testDegradedArgBearingUnapprovedIsNotRun() {
        EngineTestFixtures.OutcomeAwareCommandController controller =
            new EngineTestFixtures.OutcomeAwareCommandController()
                .outcome("id-tail", successOutcome());

        // arg-bearing + approved=false + no approval supplied →
        // DECLINED by trigger rule R1 without any prompt
        TerminalCommandChain chain = EngineTestFixtures.chain(
            EngineTestFixtures.segment("id-arg", "alpha", ChainGate.FIRST,
                EngineTestFixtures.arguments("name", "web"), false),
            EngineTestFixtures.segment("id-and", "beta", ChainGate.ON_SUCCESS),
            EngineTestFixtures.segment("id-tail", "gamma", ChainGate.ALWAYS));

        controller.expectOutcomes(1);
        TerminalChainExecutorModule executor = executor(controller, twoCommandTerminal());
        assertTrue(executor.execute(chain).getSuccess());
        assertTrue(controller.awaitOutcomes(CHAIN_WAIT_MILLIS));

        // && successor cascade-skips after the declined segment;
        // &&* tail still dispatches
        assertEquals(Collections.singletonList("id-tail"),
            dispatchedIds(controller));
        assertEquals(Collections.singletonList("id-tail"),
            awaitedIds(controller));
    }

    @Test
    public void testDegradedApprovedArgBearingDispatches() {
        EngineTestFixtures.OutcomeAwareCommandController controller =
            new EngineTestFixtures.OutcomeAwareCommandController()
                .outcome("id-approved", successOutcome());

        TerminalCommandChain chain = EngineTestFixtures.chain(
            EngineTestFixtures.segment("id-approved", "alpha", ChainGate.FIRST,
                EngineTestFixtures.arguments("name", "web"), true));

        controller.expectOutcomes(1);
        TerminalChainExecutorModule executor = executor(controller, twoCommandTerminal());
        assertTrue(executor.execute(chain).getSuccess());
        assertTrue(controller.awaitOutcomes(CHAIN_WAIT_MILLIS));

        assertEquals(Collections.singletonList("id-approved"),
            dispatchedIds(controller));
    }

    // TESTS — collected approvals path
    @Test
    public void testApprovedCopyIsWhatGetsDispatched() {
        EngineTestFixtures.OutcomeAwareCommandController controller =
            new EngineTestFixtures.OutcomeAwareCommandController()
                .outcome("id-patched", successOutcome());

        TerminalCommandInvocation patched = EngineTestFixtures.invocation(
            "id-patched", "alpha",
            EngineTestFixtures.arguments("name", "patched-value"), true);

        TerminalCommandChain chain = EngineTestFixtures.chain(
            EngineTestFixtures.segment("id-patched", "alpha", ChainGate.FIRST));

        List<SegmentApproval> approvals = Collections.singletonList(
            new SegmentApproval(patched, ApprovalDecision.APPROVED, true));

        controller.expectOutcomes(1);
        TerminalChainExecutorModule executor = executor(controller, twoCommandTerminal());
        assertTrue(executor.execute(chain, approvals).getSuccess());
        assertTrue(controller.awaitOutcomes(CHAIN_WAIT_MILLIS));

        List<TerminalCommandInvocation> dispatched =
            controller.fetchDispatchedInvocations();
        assertEquals(1, dispatched.size());
        // the APPROVED/PATCHED copy — not the chain's original segment
        // invocation — is the dispatch payload
        assertSame(patched, dispatched.get(0));
        assertTrue(dispatched.get(0).fetchApproved());
        assertEquals("patched-value",
            dispatched.get(0).fetchArguments().get("name"));
    }

    @Test
    public void testDeclinedAndSkippedApprovalsNeverDispatch() {
        EngineTestFixtures.OutcomeAwareCommandController controller =
            new EngineTestFixtures.OutcomeAwareCommandController()
                .outcome("id-run", successOutcome());

        TerminalCommandChain chain = EngineTestFixtures.chain(
            EngineTestFixtures.segment("id-declined", "alpha", ChainGate.FIRST),
            EngineTestFixtures.segment("id-skipped", "beta", ChainGate.ALWAYS),
            EngineTestFixtures.segment("id-run", "gamma", ChainGate.ALWAYS));

        List<SegmentApproval> approvals = Arrays.asList(
            new SegmentApproval(null, ApprovalDecision.DECLINED, true),
            new SegmentApproval(null, ApprovalDecision.SKIPPED, false),
            new SegmentApproval(null, ApprovalDecision.APPROVED, true));

        controller.expectOutcomes(1);
        TerminalChainExecutorModule executor = executor(controller, twoCommandTerminal());
        assertTrue(executor.execute(chain, approvals).getSuccess());
        assertTrue(controller.awaitOutcomes(CHAIN_WAIT_MILLIS));

        assertEquals(Collections.singletonList("id-run"),
            dispatchedIds(controller));
    }

    @Test
    public void testShortApprovalsListDegradesMissingEntries() {
        EngineTestFixtures.OutcomeAwareCommandController controller =
            new EngineTestFixtures.OutcomeAwareCommandController()
                .outcome("id-bare", successOutcome());

        TerminalCommandChain chain = EngineTestFixtures.chain(
            EngineTestFixtures.segment("id-bare", "alpha", ChainGate.FIRST));

        // an EMPTY approvals list → every segment falls back to the
        // degraded trigger rule (bare invocation → dispatchable)
        controller.expectOutcomes(1);
        TerminalChainExecutorModule executor = executor(controller, twoCommandTerminal());
        assertTrue(executor.execute(chain,
            Collections.<SegmentApproval>emptyList()).getSuccess());
        assertTrue(controller.awaitOutcomes(CHAIN_WAIT_MILLIS));

        assertEquals(Collections.singletonList("id-bare"),
            dispatchedIds(controller));
    }

    // TESTS — && vs &&* gating on the truthful outcome
    @Test
    public void testAndGateSkipsSuccessorAfterFailedOutcome() {
        EngineTestFixtures.OutcomeAwareCommandController controller =
            new EngineTestFixtures.OutcomeAwareCommandController()
                .outcome("id-a", failureOutcome())
                .outcome("id-c", successOutcome());

        TerminalCommandChain chain = EngineTestFixtures.chain(
            EngineTestFixtures.segment("id-a", "alpha", ChainGate.FIRST),
            EngineTestFixtures.segment("id-b", "beta", ChainGate.ON_SUCCESS),
            EngineTestFixtures.segment("id-c", "gamma", ChainGate.ALWAYS));

        controller.expectOutcomes(2);
        TerminalChainExecutorModule executor = executor(controller, twoCommandTerminal());
        assertTrue(executor.execute(chain).getSuccess());
        assertTrue(controller.awaitOutcomes(CHAIN_WAIT_MILLIS));

        // id-b was never dispatched: && requires a SUCCEEDED predecessor;
        // id-c (&&*) still ran
        assertEquals(Arrays.asList("id-a", "id-c"), dispatchedIds(controller));
        assertEquals(Arrays.asList("id-a", "id-c"), awaitedIds(controller));
    }

    @Test
    public void testAlwaysGateRunsAfterSkippedPredecessor() {
        EngineTestFixtures.OutcomeAwareCommandController controller =
            new EngineTestFixtures.OutcomeAwareCommandController()
                .outcome("id-c", successOutcome());

        TerminalCommandChain chain = EngineTestFixtures.chain(
            EngineTestFixtures.segment("id-declined", "alpha", ChainGate.FIRST,
                EngineTestFixtures.arguments("x", "1"), false),
            EngineTestFixtures.segment("id-c", "gamma", ChainGate.ALWAYS));

        controller.expectOutcomes(1);
        TerminalChainExecutorModule executor = executor(controller, twoCommandTerminal());
        assertTrue(executor.execute(chain).getSuccess());
        assertTrue(controller.awaitOutcomes(CHAIN_WAIT_MILLIS));

        assertEquals(Collections.singletonList("id-c"), dispatchedIds(controller));
    }

    @Test
    public void testNullOutcomeMapsToFailureForAndGate() {
        EngineTestFixtures.OutcomeAwareCommandController controller =
            new EngineTestFixtures.OutcomeAwareCommandController()
                // NO outcome seeded for id-a → fetchSegmentOutcome
                // returns null → completed await maps to FAILURE
                .outcome("id-c", successOutcome());

        TerminalCommandChain chain = EngineTestFixtures.chain(
            EngineTestFixtures.segment("id-a", "alpha", ChainGate.FIRST),
            EngineTestFixtures.segment("id-b", "beta", ChainGate.ON_SUCCESS),
            EngineTestFixtures.segment("id-c", "gamma", ChainGate.ALWAYS));

        controller.expectOutcomes(2);
        TerminalChainExecutorModule executor = executor(controller, twoCommandTerminal());
        assertTrue(executor.execute(chain).getSuccess());
        assertTrue(controller.awaitOutcomes(CHAIN_WAIT_MILLIS));

        assertEquals(Arrays.asList("id-a", "id-c"), dispatchedIds(controller));
    }

    @Test
    public void testMissingOutcomeSourceMapsCompletedAwaitToFailure() {
        // plain RecordingCommandController does NOT implement
        // ChainSegmentOutcomeInt and no source is injected → degraded
        // mode: completed await is NOT successful for && gating
        EngineTestFixtures.RecordingCommandController controller =
            new EngineTestFixtures.RecordingCommandController();

        TerminalCommandChain chain = EngineTestFixtures.chain(
            EngineTestFixtures.segment("id-a", "alpha", ChainGate.FIRST),
            EngineTestFixtures.segment("id-b", "beta", ChainGate.ON_SUCCESS),
            EngineTestFixtures.segment("id-c", "gamma", ChainGate.ALWAYS));

        TerminalChainExecutorModule executor = new TerminalChainExecutorModule(
            controller, twoCommandTerminal(), null, true);

        assertTrue(executor.execute(chain).getSuccess());
        assertTrue(awaitDispatchedCount(controller, 2, CHAIN_WAIT_MILLIS));

        // id-a dispatched+awaited but unverifiable → FAILED → id-b
        // &&-skipped; id-c &&* dispatched (also unverifiable → FAILED,
        // but still dispatched)
        assertEquals(Arrays.asList("id-a", "id-c"), dispatchedIds(controller));
    }

    // TESTS — dispatch/await failure mapping
    @Test
    public void testAwaitTimeoutFailsSegmentAndSkipsAndSuccessor() {
        EngineTestFixtures.OutcomeAwareCommandController controller =
            new EngineTestFixtures.OutcomeAwareCommandController()
                .outcome("id-tail", successOutcome());
        controller.hanging("id-hang");

        TerminalCommandChain chain = EngineTestFixtures.chain(
            EngineTestFixtures.segment("id-hang", "alpha", ChainGate.FIRST),
            EngineTestFixtures.segment("id-and", "beta", ChainGate.ON_SUCCESS),
            EngineTestFixtures.segment("id-tail", "gamma", ChainGate.ALWAYS));

        controller.expectOutcomes(1);
        TerminalChainExecutorModule executor = executor(controller, twoCommandTerminal());
        assertTrue(executor.execute(chain).getSuccess());
        assertTrue(controller.awaitOutcomes(CHAIN_WAIT_MILLIS));

        // the hung await returns false → FAILED → && successor skipped;
        // the &&* tail still dispatches and succeeds
        assertEquals(Arrays.asList("id-hang", "id-tail"),
            dispatchedIds(controller));
        assertEquals(Arrays.asList("id-hang", "id-tail"),
            awaitedIds(controller));
        // the configured (default 300000) timeout is what await received
        assertTrue(controller.fetchAwaitTimeouts().contains(
            Long.valueOf(TerminalChainExecutorModule.DEFAULT_CHAIN_SEGMENT_TIMEOUT_MS)));
    }

    @Test
    public void testStartCommandRejectionFailsSegment() {
        EngineTestFixtures.OutcomeAwareCommandController controller =
            new EngineTestFixtures.OutcomeAwareCommandController()
                .outcome("id-tail", successOutcome());
        controller.rejecting("id-reject");

        TerminalCommandChain chain = EngineTestFixtures.chain(
            EngineTestFixtures.segment("id-reject", "alpha", ChainGate.FIRST),
            EngineTestFixtures.segment("id-and", "beta", ChainGate.ON_SUCCESS),
            EngineTestFixtures.segment("id-tail", "gamma", ChainGate.ALWAYS));

        controller.expectOutcomes(1);
        TerminalChainExecutorModule executor = executor(controller, twoCommandTerminal());
        assertTrue(executor.execute(chain).getSuccess());
        assertTrue(controller.awaitOutcomes(CHAIN_WAIT_MILLIS));

        // rejected dispatch → FAILED, never awaited; && successor
        // skipped, &&* tail runs
        assertEquals(Arrays.asList("id-reject", "id-tail"),
            dispatchedIds(controller));
        assertEquals(Collections.singletonList("id-tail"),
            awaitedIds(controller));
    }

    @Test
    public void testUnknownCommandFailsSegmentWithoutKillingChain() {
        EngineTestFixtures.OutcomeAwareCommandController controller =
            new EngineTestFixtures.OutcomeAwareCommandController()
                .outcome("id-tail", successOutcome());

        TerminalCommandChain chain = EngineTestFixtures.chain(
            EngineTestFixtures.segment("id-ghost", "ghost", ChainGate.FIRST),
            EngineTestFixtures.segment("id-and", "beta", ChainGate.ON_SUCCESS),
            EngineTestFixtures.segment("id-tail", "gamma", ChainGate.ALWAYS));

        controller.expectOutcomes(1);
        TerminalChainExecutorModule executor = executor(controller, twoCommandTerminal());
        assertTrue(executor.execute(chain).getSuccess());
        assertTrue(controller.awaitOutcomes(CHAIN_WAIT_MILLIS));

        // unknown command → FAILED before dispatch; nothing was
        // dispatched for id-ghost/id-and; &&* tail still ran
        assertEquals(Collections.singletonList("id-tail"),
            dispatchedIds(controller));
    }

    @Test
    public void testNullSegmentInChainIsSkipped() {
        EngineTestFixtures.OutcomeAwareCommandController controller =
            new EngineTestFixtures.OutcomeAwareCommandController()
                .outcome("id-a", successOutcome())
                .outcome("id-c", successOutcome());

        List<TerminalCommandSegment> segments = new ArrayList<>();
        segments.add(EngineTestFixtures.segment("id-a", "alpha", ChainGate.FIRST));
        segments.add(null);
        segments.add(EngineTestFixtures.segment("id-c", "gamma", ChainGate.ALWAYS));

        TerminalCommandChain chain = new TerminalCommandChain(segments);

        controller.expectOutcomes(2);
        TerminalChainExecutorModule executor = executor(controller, twoCommandTerminal());
        assertTrue(executor.execute(chain).getSuccess());
        assertTrue(controller.awaitOutcomes(CHAIN_WAIT_MILLIS));

        assertEquals(Arrays.asList("id-a", "id-c"), dispatchedIds(controller));
    }

    // TESTS — concurrency (ruling R3: chains run in parallel)
    @Test
    public void testConcurrentChainsOverlapInsideAwait() throws Exception {
        EngineTestFixtures.OutcomeAwareCommandController controller =
            new EngineTestFixtures.OutcomeAwareCommandController()
                .outcome("id-x", successOutcome())
                .outcome("id-y", successOutcome());
        controller.syncAwaits(2);
        controller.syncId("id-x");
        controller.syncId("id-y");

        TerminalChainExecutorModule executorX = executor(controller, twoCommandTerminal());
        TerminalChainExecutorModule executorY = executor(controller, twoCommandTerminal());

        TerminalCommandChain chainX = EngineTestFixtures.chain(
            EngineTestFixtures.segment("id-x", "alpha", ChainGate.FIRST));
        TerminalCommandChain chainY = EngineTestFixtures.chain(
            EngineTestFixtures.segment("id-y", "beta", ChainGate.FIRST));

        controller.expectOutcomes(2);
        assertTrue(executorX.execute(chainX).getSuccess());
        assertTrue(executorY.execute(chainY).getSuccess());
        assertTrue(controller.awaitOutcomes(CHAIN_WAIT_MILLIS));

        // the shared barrier required BOTH chains inside
        // awaitCommandCompletion at once — serialized execution would
        // leave the high-water mark at 1
        assertEquals(2, controller.fetchMaxConcurrentSyncAwaits());
        assertEquals(2, dispatchedIds(controller).size());
    }

    // TESTS — env knob wiring
    @Test
    public void testConfiguredSegmentTimeoutReachesAwait() {
        TerminalConfigurationsModule configurations =
            new TerminalConfigurationsModule(
                100, 8, 64, 100, 16, 64, 3, 4242, 64);

        if (this.previousConfigurationsModule == null)
            assertTrue(ModuleManager.addModule(
                TerminalConfigurationsModule.class, configurations));
        else
            assertTrue(ModuleManager.replaceModule(
                TerminalConfigurationsModule.class, configurations));

        EngineTestFixtures.OutcomeAwareCommandController controller =
            new EngineTestFixtures.OutcomeAwareCommandController()
                .outcome("id-a", successOutcome());

        TerminalCommandChain chain = EngineTestFixtures.chain(
            EngineTestFixtures.segment("id-a", "alpha", ChainGate.FIRST));

        controller.expectOutcomes(1);
        TerminalChainExecutorModule executor = executor(controller, twoCommandTerminal());
        assertTrue(executor.execute(chain).getSuccess());
        assertTrue(controller.awaitOutcomes(CHAIN_WAIT_MILLIS));

        assertEquals(Collections.singletonList(Long.valueOf(4242)),
            controller.fetchAwaitTimeouts());
    }

    // SUPPORT — poll helper for controllers without an outcome latch
    private static boolean awaitDispatchedCount(
        EngineTestFixtures.RecordingCommandController controller,
        int expected,
        long timeoutMillis
    ) {
        return controller.awaitDispatchedCount(expected, timeoutMillis);
    }
}
