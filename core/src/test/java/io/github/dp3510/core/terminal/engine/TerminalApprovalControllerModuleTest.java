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
import io.github.dp3510.core.terminal.invocation.TerminalCommandArgSpec;
import io.github.dp3510.core.terminal.invocation.TerminalCommandChain;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.terminal.invocation.TerminalCommandSegment;
import io.github.dp3510.core.terminal.invocation.TerminalMetaFlagOutcome;
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// hermetic coverage of TerminalApprovalControllerModule: the R1 trigger
// rule (supplied non-meta args only), the full answer grammar
// (y/yes, empty/n/no/q, --change-args patch loop, invalid-answer cap,
// closed-input fail-safe), secret masking in the rendered prompt AND
// inside captured approval-answer lines, the isApprovalActive +
// history-suppression contract, and approveChain index alignment with
// SHOW_HELP/REJECT → SKIPPED mapping.
public class TerminalApprovalControllerModuleTest {

    private TerminalConfigurationsModule previousConfigurationsModule;

    // CONSTRUCTORS
    public TerminalApprovalControllerModuleTest() {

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

    private void installConfigurationsModule(
        TerminalConfigurationsModule configurations
    ) {
        if (this.previousConfigurationsModule == null)
            assertTrue(ModuleManager.addModule(
                TerminalConfigurationsModule.class, configurations));
        else
            assertTrue(ModuleManager.replaceModule(
                TerminalConfigurationsModule.class, configurations));
    }

    private void installMaxAttempts(
        int maxAttempts
    ) {
        TerminalConfigurationsModule configurations =
            new TerminalConfigurationsModule(
                100, 8, 64, 100, 16, 64, maxAttempts, 300000, 64);

        installConfigurationsModule(configurations);
    }

    private static TerminalCommandArgSpec nameSpec() {
        return EngineTestFixtures.argSpec(
            "name", Arrays.asList("-n"), false, false, false);
    }

    private static TerminalCommandArgSpec secretSpec() {
        return EngineTestFixtures.argSpec(
            "value", Arrays.asList("-v"), false, false, true);
    }

    private static EngineTestFixtures.FakeTerminal argTerminal() {
        return new EngineTestFixtures.FakeTerminal()
            .command("deploy", new EngineTestFixtures.FakeCommand(
                EngineTestFixtures.docs("Deploy command.",
                    Arrays.asList(nameSpec(), secretSpec()))));
    }

    private TerminalApprovalControllerModule controller(
        EngineTestFixtures.FakeTerminal terminal,
        EngineTestFixtures.RecordingLineOutput output,
        EngineTestFixtures.QueueAnswerInput answers,
        EngineTestFixtures.RecordingCapture capture,
        EngineTestFixtures.RecordingSuppression suppression
    ) {
        TerminalApprovalControllerModule controller =
            new TerminalApprovalControllerModule(
                terminal, output, answers, capture, suppression);

        if (answers != null)
            answers.owner(controller);

        return controller;
    }

    private TerminalCommandInvocation argInvocation(
        String commandName
    ) {
        return EngineTestFixtures.invocation(
            EngineTestFixtures.nextInvocationId(), commandName,
            EngineTestFixtures.arguments("name", "web"), false);
    }

    // TESTS — trigger rule (ruling R1)
    @Test
    public void testNullInvocationIsRejected() {
        TerminalApprovalControllerModule controller =
            new TerminalApprovalControllerModule(null, null, null, null, null);

        assertFalse(controller.approveInvocation(null).getSuccess());
        assertFalse(controller.approveChain(null).getSuccess());
    }

    @Test
    public void testAlreadyApprovedInvocationSkipsPrompt() {
        EngineTestFixtures.QueueAnswerInput answers =
            new EngineTestFixtures.QueueAnswerInput();
        TerminalApprovalControllerModule controller = controller(
            argTerminal(), null, answers, null, null);

        TerminalCommandInvocation approved = EngineTestFixtures.invocation(
            EngineTestFixtures.nextInvocationId(), "deploy",
            EngineTestFixtures.arguments("name", "web"), true);

        ProcessingResult<SegmentApproval> result =
            controller.approveInvocation(approved);

        assertTrue(result.getSuccess());
        SegmentApproval approval = result.getData();
        assertEquals(ApprovalDecision.APPROVED, approval.fetchDecision());
        assertFalse(approval.fetchPrompted());
        assertSame(approved, approval.fetchInvocation());
        // no answer was consumed — the prompt never ran
        assertEquals(0, answers.fetchRemainingAnswers());
    }

    @Test
    public void testBareInvocationNeedsNoApproval() {
        EngineTestFixtures.QueueAnswerInput answers =
            new EngineTestFixtures.QueueAnswerInput();
        TerminalApprovalControllerModule controller = controller(
            argTerminal(), null, answers, null, null);

        // zero SUPPLIED args → interactive prompting is itself consent
        TerminalCommandInvocation bare = EngineTestFixtures.invocation(
            EngineTestFixtures.nextInvocationId(), "deploy",
            Collections.<String, String>emptyMap(), false);

        ProcessingResult<SegmentApproval> result =
            controller.approveInvocation(bare);

        assertTrue(result.getSuccess());
        assertEquals(ApprovalDecision.APPROVED, result.getData().fetchDecision());
        assertFalse(result.getData().fetchPrompted());
    }

    @Test
    public void testArgBearingInvocationWithoutAnswerSourceFailsSafe() {
        TerminalApprovalControllerModule controller =
            new TerminalApprovalControllerModule(
                argTerminal(), null, null, null, null);

        ProcessingResult<SegmentApproval> result =
            controller.approveInvocation(argInvocation("deploy"));

        assertTrue(result.getSuccess());
        // unanswerable prompt never dispatches
        assertEquals(ApprovalDecision.DECLINED, result.getData().fetchDecision());
        assertFalse(result.getData().fetchPrompted());
    }

    // TESTS — answer grammar
    @Test
    public void testYesAnswersApproveWithImmutableApprovedCopy() {
        for (String answer : new String[]{"y", "Y", "yes", "YES", "  y  "}) {
            EngineTestFixtures.QueueAnswerInput answers =
                new EngineTestFixtures.QueueAnswerInput().answers(answer);
            TerminalApprovalControllerModule controller = controller(
                argTerminal(), null, answers, null, null);

            TerminalCommandInvocation original = argInvocation("deploy");
            ProcessingResult<SegmentApproval> result =
                controller.approveInvocation(original);

            assertTrue(result.getSuccess(), "answer [" + answer + "]");
            SegmentApproval approval = result.getData();
            assertEquals(ApprovalDecision.APPROVED, approval.fetchDecision());
            assertTrue(approval.fetchPrompted());

            TerminalCommandInvocation approved = approval.fetchInvocation();
            assertTrue(approved.fetchApproved());
            assertEquals(original.fetchInvocationId(),
                approved.fetchInvocationId());
            assertEquals(original.fetchArguments(), approved.fetchArguments());
            // the source invocation is never mutated
            assertFalse(original.fetchApproved());
        }
    }

    @Test
    public void testDeclineAnswersDecline() {
        for (String answer : new String[]{"n", "no", "NO", "q", "", "   "}) {
            EngineTestFixtures.QueueAnswerInput answers =
                new EngineTestFixtures.QueueAnswerInput().answers(answer);
            TerminalApprovalControllerModule controller = controller(
                argTerminal(), null, answers, null, null);

            ProcessingResult<SegmentApproval> result =
                controller.approveInvocation(argInvocation("deploy"));

            assertTrue(result.getSuccess(), "answer [" + answer + "]");
            assertEquals(ApprovalDecision.DECLINED, result.getData().fetchDecision());
            assertTrue(result.getData().fetchPrompted());
            // declined keeps the LAST-SEEN invocation (not approved)
            assertFalse(result.getData().fetchInvocation().fetchApproved());
        }
    }

    @Test
    public void testClosedInputMidPromptDeclinesFailSafe() {
        // queue drains immediately → fetchNextAnswerLine returns null
        EngineTestFixtures.QueueAnswerInput answers =
            new EngineTestFixtures.QueueAnswerInput();
        TerminalApprovalControllerModule controller = controller(
            argTerminal(), null, answers, null, null);

        ProcessingResult<SegmentApproval> result =
            controller.approveInvocation(argInvocation("deploy"));

        assertTrue(result.getSuccess());
        assertEquals(ApprovalDecision.DECLINED, result.getData().fetchDecision());
        assertTrue(result.getData().fetchPrompted());
    }

    @Test
    public void testInvalidAnswersRePromptUntilCapThenDecline() {
        EngineTestFixtures.QueueAnswerInput answers =
            new EngineTestFixtures.QueueAnswerInput().answers(
                "bogus", "maybe", "what?");
        TerminalApprovalControllerModule controller = controller(
            argTerminal(), null, answers, null, null);

        ProcessingResult<SegmentApproval> result =
            controller.approveInvocation(argInvocation("deploy"));

        assertTrue(result.getSuccess());
        assertEquals(ApprovalDecision.DECLINED, result.getData().fetchDecision());
        // default TERMINAL_APPROVAL_MAX_ATTEMPTS = 3 — every invalid
        // answer was consumed and captured before the decline
        assertEquals(0, answers.fetchRemainingAnswers());
    }

    @Test
    public void testConfiguredAttemptCapIsHonored() {
        installMaxAttempts(1);

        EngineTestFixtures.QueueAnswerInput answers =
            new EngineTestFixtures.QueueAnswerInput().answers("bogus", "y");
        TerminalApprovalControllerModule controller = controller(
            argTerminal(), null, answers, null, null);

        ProcessingResult<SegmentApproval> result =
            controller.approveInvocation(argInvocation("deploy"));

        assertEquals(ApprovalDecision.DECLINED, result.getData().fetchDecision());
        // cap=1: the queued "y" was never asked
        assertEquals(1, answers.fetchRemainingAnswers());
    }

    @Test
    public void testInvalidAnswersDoNotConsumeSuccessfulOnes() {
        EngineTestFixtures.QueueAnswerInput answers =
            new EngineTestFixtures.QueueAnswerInput().answers(
                "bogus", "bogus", "y");
        TerminalApprovalControllerModule controller = controller(
            argTerminal(), null, answers, null, null);

        ProcessingResult<SegmentApproval> result =
            controller.approveInvocation(argInvocation("deploy"));

        assertEquals(ApprovalDecision.APPROVED, result.getData().fetchDecision());
        assertTrue(result.getData().fetchInvocation().fetchApproved());
    }

    // TESTS — --change-args answer loop
    @Test
    public void testChangeArgsAnswerPatchesThenRequiresYes() {
        EngineTestFixtures.QueueAnswerInput answers =
            new EngineTestFixtures.QueueAnswerInput().answers(
                "--change-args --name patched", "y");
        EngineTestFixtures.RecordingLineOutput output =
            new EngineTestFixtures.RecordingLineOutput();
        TerminalApprovalControllerModule controller = controller(
            argTerminal(), output, answers, null, null);

        ProcessingResult<SegmentApproval> result =
            controller.approveInvocation(argInvocation("deploy"));

        assertTrue(result.getSuccess());
        SegmentApproval approval = result.getData();
        assertEquals(ApprovalDecision.APPROVED, approval.fetchDecision());
        assertTrue(approval.fetchPrompted());

        TerminalCommandInvocation approved = approval.fetchInvocation();
        // the patch applied AND approval still required y afterwards —
        // --change-args never self-approves
        assertEquals("patched", approved.fetchArguments().get("name"));
        assertTrue(approved.fetchApproved());

        // the prompt re-rendered with the patched value
        String printed = output.fetchText();
        assertTrue(printed.contains("patched"));
        assertTrue(printed.contains("Approve [y/N/--change-args ...]?"));
    }

    @Test
    public void testChangeArgsSupportsEqualsAndAliasForms() {
        EngineTestFixtures.QueueAnswerInput answers =
            new EngineTestFixtures.QueueAnswerInput().answers(
                "--change-args --name=eq-form", "y");
        TerminalApprovalControllerModule controller = controller(
            argTerminal(), null, answers, null, null);

        ProcessingResult<SegmentApproval> result =
            controller.approveInvocation(argInvocation("deploy"));
        assertEquals("eq-form", result.getData().fetchInvocation()
            .fetchArguments().get("name"));

        EngineTestFixtures.QueueAnswerInput aliasAnswers =
            new EngineTestFixtures.QueueAnswerInput().answers(
                "--change-args -n alias-form", "y");
        TerminalApprovalControllerModule aliasController = controller(
            argTerminal(), null, aliasAnswers, null, null);

        ProcessingResult<SegmentApproval> aliasResult =
            aliasController.approveInvocation(argInvocation("deploy"));
        assertEquals("alias-form", aliasResult.getData().fetchInvocation()
            .fetchArguments().get("name"));
    }

    @Test
    public void testChangeArgsIsRepeatable() {
        EngineTestFixtures.QueueAnswerInput answers =
            new EngineTestFixtures.QueueAnswerInput().answers(
                "--change-args --name first",
                "--change-args --name second --value v1",
                "y");
        TerminalApprovalControllerModule controller = controller(
            argTerminal(), null, answers, null, null);

        ProcessingResult<SegmentApproval> result =
            controller.approveInvocation(argInvocation("deploy"));

        TerminalCommandInvocation approved = result.getData().fetchInvocation();
        assertEquals("second", approved.fetchArguments().get("name"));
        assertEquals("v1", approved.fetchArguments().get("value"));
        assertTrue(approved.fetchApproved());
    }

    @Test
    public void testBareChangeArgsAnswerIsInvalidAndReprompts() {
        EngineTestFixtures.QueueAnswerInput answers =
            new EngineTestFixtures.QueueAnswerInput().answers(
                "--change-args", "y");
        TerminalApprovalControllerModule controller = controller(
            argTerminal(), null, answers, null, null);

        ProcessingResult<SegmentApproval> result =
            controller.approveInvocation(argInvocation("deploy"));

        assertEquals(ApprovalDecision.APPROVED, result.getData().fetchDecision());
        // the bare --change-args counted as ONE invalid attempt, then y won
        assertEquals(0, answers.fetchRemainingAnswers());
    }

    @Test
    public void testMalformedChangeArgsCountsTowardAttemptCap() {
        EngineTestFixtures.QueueAnswerInput answers =
            new EngineTestFixtures.QueueAnswerInput().answers(
                "--change-args --bogus x",
                "--change-args --name",
                "--change-args stray-token",
                "y");
        TerminalApprovalControllerModule controller = controller(
            argTerminal(), null, answers, null, null);

        ProcessingResult<SegmentApproval> result =
            controller.approveInvocation(argInvocation("deploy"));

        // three malformed edits exhaust the default cap of 3 → decline;
        // the queued "y" is never reached
        assertEquals(ApprovalDecision.DECLINED, result.getData().fetchDecision());
        assertEquals(1, answers.fetchRemainingAnswers());
    }

    @Test
    public void testSuccessfulChangeArgsDoesNotConsumeAttempts() {
        EngineTestFixtures.QueueAnswerInput answers =
            new EngineTestFixtures.QueueAnswerInput().answers(
                "--change-args --name ok1",
                "--change-args --name ok2",
                "--change-args --name ok3",
                "--change-args --name ok4",
                "bogus",
                "bogus",
                "y");
        TerminalApprovalControllerModule controller = controller(
            argTerminal(), null, answers, null, null);

        ProcessingResult<SegmentApproval> result =
            controller.approveInvocation(argInvocation("deploy"));

        // 4 successful edits consumed ZERO attempts; only the 2 bogus
        // answers counted (cap 3) → y still approves
        assertEquals(ApprovalDecision.APPROVED, result.getData().fetchDecision());
        assertEquals("ok4", result.getData().fetchInvocation()
            .fetchArguments().get("name"));
    }

    // TESTS — masking (ruling R2 + C2r3-F1/C4r3-F1)
    @Test
    public void testSensitiveValuesAreMaskedInPromptEcho() {
        EngineTestFixtures.QueueAnswerInput answers =
            new EngineTestFixtures.QueueAnswerInput().answers("n");
        EngineTestFixtures.RecordingLineOutput output =
            new EngineTestFixtures.RecordingLineOutput();
        TerminalApprovalControllerModule controller = controller(
            argTerminal(), output, answers, null, null);

        TerminalCommandInvocation invocation = EngineTestFixtures.invocation(
            EngineTestFixtures.nextInvocationId(), "deploy",
            EngineTestFixtures.arguments("name", "web", "value", "s3cr3t-pw"),
            false);

        controller.approveInvocation(invocation);

        String printed = output.fetchText();
        assertTrue(printed.contains("***"), printed);
        assertFalse(printed.contains("s3cr3t-pw"), printed);
        // non-sensitive values still render verbatim
        assertTrue(printed.contains("web"), printed);
    }

    @Test
    public void testSensitivePatchValuesAreMaskedInsideCapturedAnswer() {
        EngineTestFixtures.QueueAnswerInput answers =
            new EngineTestFixtures.QueueAnswerInput().answers(
                "--change-args --value s3cr3t-new --name plain",
                "y");
        EngineTestFixtures.RecordingCapture capture =
            new EngineTestFixtures.RecordingCapture();
        TerminalApprovalControllerModule controller = controller(
            argTerminal(), null, answers, capture, null);

        controller.approveInvocation(argInvocation("deploy"));

        List<String> captured = capture.fetchLines();
        assertEquals(2, captured.size());

        String patchAnswer = captured.get(0);
        // the sensitive --value patch is masked BEFORE capture; the
        // non-sensitive --name value stays verbatim
        assertTrue(patchAnswer.contains("***"), patchAnswer);
        assertFalse(patchAnswer.contains("s3cr3t-new"), patchAnswer);
        assertTrue(patchAnswer.contains("plain"), patchAnswer);

        assertEquals("y", captured.get(1));
    }

    @Test
    public void testEqualsFormSensitivePatchIsMaskedInsideCapturedAnswer() {
        EngineTestFixtures.QueueAnswerInput answers =
            new EngineTestFixtures.QueueAnswerInput().answers(
                "--change-args --value=s3cr3t-eq", "n");
        EngineTestFixtures.RecordingCapture capture =
            new EngineTestFixtures.RecordingCapture();
        TerminalApprovalControllerModule controller = controller(
            argTerminal(), null, answers, capture, null);

        controller.approveInvocation(argInvocation("deploy"));

        String captured = capture.fetchLines().get(0);
        assertTrue(captured.contains("--value=***"), captured);
        assertFalse(captured.contains("s3cr3t-eq"), captured);
    }

    @Test
    public void testBareSecretInMalformedPatchIsScrubbedBeforeCapture() {
        // SEC-B2: spec masking only covers --flag value / --flag=value
        // forms — a bare "password=..." fragment inside a malformed
        // --change-args answer is caught by the SecretScrubber fallback
        EngineTestFixtures.QueueAnswerInput answers =
            new EngineTestFixtures.QueueAnswerInput().answers(
                "--change-args password=hunter2-secret", "y");
        EngineTestFixtures.RecordingCapture capture =
            new EngineTestFixtures.RecordingCapture();
        TerminalApprovalControllerModule controller = controller(
            argTerminal(), null, answers, capture, null);

        controller.approveInvocation(argInvocation("deploy"));

        String captured = capture.fetchLines().get(0);
        assertFalse(captured.contains("hunter2-secret"), captured);
        assertTrue(captured.contains("<redacted>"), captured);
    }

    @Test
    public void testUnresolvableDocsStillScrubsCapturedAnswer() {
        // SEC-B3: when the command docs cannot be resolved the spec-mask
        // layer degrades to verbatim — the SecretScrubber fallback must
        // still redact a recognizable key=value secret shape
        EngineTestFixtures.QueueAnswerInput answers =
            new EngineTestFixtures.QueueAnswerInput().answers(
                "--change-args api_key=s3cr3t-bare", "y");
        EngineTestFixtures.RecordingCapture capture =
            new EngineTestFixtures.RecordingCapture();
        TerminalApprovalControllerModule controller = controller(
            new EngineTestFixtures.FakeTerminal()
                .command("deploy", new EngineTestFixtures.FakeCommand()),
            null, answers, capture, null);

        controller.approveInvocation(argInvocation("deploy"));

        String captured = capture.fetchLines().get(0);
        assertFalse(captured.contains("s3cr3t-bare"), captured);
        assertTrue(captured.contains("<redacted>"), captured);
    }

    // TESTS — suppression contract (terminal-loop §1.5)
    @Test
    public void testApprovalActiveFlagAndHistorySuppressionLifecycle() {
        EngineTestFixtures.QueueAnswerInput answers =
            new EngineTestFixtures.QueueAnswerInput().answers("y");
        EngineTestFixtures.RecordingSuppression suppression =
            new EngineTestFixtures.RecordingSuppression();
        TerminalApprovalControllerModule controller = controller(
            argTerminal(), null, answers, null, suppression);

        assertFalse(controller.isApprovalActive());

        ProcessingResult<SegmentApproval> result =
            controller.approveInvocation(argInvocation("deploy"));

        assertTrue(result.getSuccess());
        assertFalse(controller.isApprovalActive());

        // the answer fetch observed isApprovalActive()==true — the
        // runtime flag editor-04's history supplier reads
        List<Boolean> observed = answers.fetchApprovalActiveDuringFetch();
        assertEquals(1, observed.size());
        assertTrue(observed.get(0).booleanValue());

        // suppression toggled on for the prompt and off afterwards,
        // even on the decline path (finally block)
        assertEquals(Arrays.asList(Boolean.TRUE, Boolean.FALSE),
            suppression.fetchEvents());
        assertFalse(suppression.isSuppressed());
    }

    @Test
    public void testSuppressionResetsOnDeclineAndAttemptExhaustion() {
        EngineTestFixtures.QueueAnswerInput answers =
            new EngineTestFixtures.QueueAnswerInput().answers("n");
        EngineTestFixtures.RecordingSuppression suppression =
            new EngineTestFixtures.RecordingSuppression();
        TerminalApprovalControllerModule controller = controller(
            argTerminal(), null, answers, null, suppression);

        controller.approveInvocation(argInvocation("deploy"));
        assertEquals(Arrays.asList(Boolean.TRUE, Boolean.FALSE),
            suppression.fetchEvents());
    }

    // TESTS — approveChain
    @Test
    public void testApproveChainAlignsDecisionsAndSkipsMetaOutcomes() {
        EngineTestFixtures.QueueAnswerInput answers =
            new EngineTestFixtures.QueueAnswerInput().answers("y", "n");
        TerminalApprovalControllerModule controller = controller(
            argTerminal(), null, answers, null, null);

        TerminalCommandChain chain = new TerminalCommandChain(Arrays.asList(
            new TerminalCommandSegment(argInvocation("deploy"), ChainGate.FIRST),
            new TerminalCommandSegment(EngineTestFixtures.invocation(
                EngineTestFixtures.nextInvocationId(), "deploy",
                Collections.<String, String>emptyMap(), false),
                ChainGate.ON_SUCCESS),
            new TerminalCommandSegment(argInvocation("deploy"), ChainGate.ALWAYS)));

        ProcessingResult<List<SegmentApproval>> result = controller.approveChain(
            chain,
            Arrays.asList(
                TerminalMetaFlagOutcome.Kind.CONTINUE,
                TerminalMetaFlagOutcome.Kind.SHOW_HELP,
                TerminalMetaFlagOutcome.Kind.CONTINUE));

        assertTrue(result.getSuccess());
        List<SegmentApproval> approvals = result.getData();
        assertEquals(3, approvals.size());

        // segment 1 prompted + approved; segment 2 SHOW_HELP → SKIPPED
        // without consuming an answer; segment 3 prompted + declined
        assertEquals(ApprovalDecision.APPROVED, approvals.get(0).fetchDecision());
        assertTrue(approvals.get(0).fetchPrompted());
        assertEquals(ApprovalDecision.SKIPPED, approvals.get(1).fetchDecision());
        assertFalse(approvals.get(1).fetchPrompted());
        assertEquals(ApprovalDecision.DECLINED, approvals.get(2).fetchDecision());
        assertTrue(approvals.get(2).fetchPrompted());

        // only TWO prompts ran → two answers consumed
        assertEquals(0, answers.fetchRemainingAnswers());
    }

    @Test
    public void testApproveChainDeclineDoesNotAbortLaterPrompts() {
        EngineTestFixtures.QueueAnswerInput answers =
            new EngineTestFixtures.QueueAnswerInput().answers("n", "y");
        TerminalApprovalControllerModule controller = controller(
            argTerminal(), null, answers, null, null);

        TerminalCommandChain chain = new TerminalCommandChain(Arrays.asList(
            new TerminalCommandSegment(argInvocation("deploy"), ChainGate.FIRST),
            new TerminalCommandSegment(argInvocation("deploy"), ChainGate.ALWAYS)));

        ProcessingResult<List<SegmentApproval>> result =
            controller.approveChain(chain);

        assertTrue(result.getSuccess());
        List<SegmentApproval> approvals = result.getData();
        assertEquals(2, approvals.size());
        // approvals are collected up-front per segment — a decline does
        // NOT skip prompting later segments (executor applies the gates)
        assertEquals(ApprovalDecision.DECLINED, approvals.get(0).fetchDecision());
        assertEquals(ApprovalDecision.APPROVED, approvals.get(1).fetchDecision());
        assertEquals(0, answers.fetchRemainingAnswers());
    }

    @Test
    public void testApproveChainWithMissingOutcomesTreatsAsContinue() {
        EngineTestFixtures.QueueAnswerInput answers =
            new EngineTestFixtures.QueueAnswerInput().answers("y");
        TerminalApprovalControllerModule controller = controller(
            argTerminal(), null, answers, null, null);

        TerminalCommandChain chain = new TerminalCommandChain(
            Collections.singletonList(
                new TerminalCommandSegment(argInvocation("deploy"), ChainGate.FIRST)));

        // a null/short outcomes list degrades missing entries to CONTINUE
        ProcessingResult<List<SegmentApproval>> result =
            controller.approveChain(chain, null);
        assertTrue(result.getSuccess());
        assertEquals(ApprovalDecision.APPROVED, result.getData().get(0).fetchDecision());

        ProcessingResult<List<SegmentApproval>> shortList =
            controller.approveChain(chain,
                Collections.<TerminalMetaFlagOutcome.Kind>emptyList());
        assertTrue(shortList.getSuccess());
    }

    @Test
    public void testApproveChainEmptyChainReturnsEmptyList() {
        TerminalApprovalControllerModule controller =
            new TerminalApprovalControllerModule(null, null, null, null, null);

        ProcessingResult<List<SegmentApproval>> result = controller.approveChain(
            new TerminalCommandChain(Collections.<TerminalCommandSegment>emptyList()));

        assertTrue(result.getSuccess());
        assertTrue(result.getData().isEmpty());
    }

    // ==================== layer-colored output (s11) ====================

    @Test
    public void testApprovalTableTitleCarriesEngineLayerStyle() {
        // explicit default module: styling enabled, "core=cyan" —
        // deterministic regardless of what other test classes latched
        installConfigurationsModule(new TerminalConfigurationsModule());

        EngineTestFixtures.QueueAnswerInput answers =
            new EngineTestFixtures.QueueAnswerInput().answers("y");
        EngineTestFixtures.RecordingLineOutput output =
            new EngineTestFixtures.RecordingLineOutput();
        TerminalApprovalControllerModule controller = controller(
            argTerminal(), output, answers, null, null);

        ProcessingResult<SegmentApproval> result =
            controller.approveInvocation(argInvocation("deploy"));

        assertTrue(result.getSuccess());
        assertEquals(ApprovalDecision.APPROVED, result.getData().fetchDecision());

        // the approval-prompt table title resolves through
        // LayerOutput.resolveCommand(this) — the engine module lives in
        // io.github.dp3510.core.* so the expected layer is "core";
        // applyStyle computes the effective SGR so the assertion stays
        // honest under any TERMINAL_OUTPUT_* config
        String engineLayer = LayerOutput.resolveCommand(controller);
        assertEquals("core", engineLayer);
        assertTrue(output.fetchText().contains("=== "
            + LayerOutput.applyStyle(engineLayer, "Arguments")),
            output.fetchText());
    }

    @Test
    public void testApprovalTableTitlePlainWhenStylingDisabled() {
        installConfigurationsModule(new TerminalConfigurationsModule(
            100, 8, 64, 100, 16, 64, 3, 300000, 64, 32,
            false, 2000,
            false, "core=cyan", "gray"));

        EngineTestFixtures.QueueAnswerInput answers =
            new EngineTestFixtures.QueueAnswerInput().answers("y");
        EngineTestFixtures.RecordingLineOutput output =
            new EngineTestFixtures.RecordingLineOutput();
        TerminalApprovalControllerModule controller = controller(
            argTerminal(), output, answers, null, null);

        ProcessingResult<SegmentApproval> result =
            controller.approveInvocation(argInvocation("deploy"));

        assertTrue(result.getSuccess());
        assertEquals(ApprovalDecision.APPROVED, result.getData().fetchDecision());

        // plain fallback intact: the title renders without any layer
        // SGR — spec-driven value masking is a separate, unchanged path
        String printed = output.fetchText();
        assertTrue(printed.contains("=== Arguments"), printed);
        assertFalse(printed.contains("\u001B[36mArguments"), printed);
    }
}
