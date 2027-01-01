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
import io.github.dp3510.core.interfaces.logging.LxLogInterceptorInt;
import io.github.dp3510.core.interfaces.commands.LxTerminalMetaFlagInt;
import io.github.dp3510.core.modules.TerminalConfigurationsModule;
import io.github.dp3510.core.terminal.engine.TerminalApprovalControllerModule.ApprovalDecision;
import io.github.dp3510.core.terminal.engine.TerminalApprovalControllerModule.SegmentApproval;
import io.github.dp3510.core.terminal.engine.metaflags.ChangeArgsMetaFlagModule;
import io.github.dp3510.core.terminal.engine.metaflags.HelpMetaFlagModule;
import io.github.dp3510.core.terminal.engine.metaflags.OptMetaFlagModule;
import io.github.dp3510.core.terminal.engine.metaflags.YesApprovalMetaFlagModule;
import io.github.dp3510.core.terminal.invocation.ChainGate;
import io.github.dp3510.core.terminal.invocation.TerminalCommandArgSpec;
import io.github.dp3510.core.terminal.invocation.TerminalCommandChain;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.terminal.invocation.TerminalCommandSegment;
import io.github.dp3510.core.terminal.invocation.TerminalMetaFlagContext;
import io.github.dp3510.core.terminal.invocation.TerminalMetaFlagOutcome;
import io.github.dp3510.core.tools.debugging.LogEvent;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// logging-discipline coverage (user-mandated): every ROUTINE
// per-invocation diagnostic on the terminal command pipeline — parse,
// meta-flag extraction/application, approval collection/decisions,
// chain start/segment/finish — must emit LogStatus.INFO so the
// default-off INFO_OUT_PUT toggle suppresses it. MESSAGE is reserved
// for genuine user-facing milestones (registration, session
// start/stop). These tests pin the INFO status on the returned
// results AND on the fire-and-forget emissions inside the chain
// thread (via a recording log interceptor).
public class TerminalEngineLoggingDisciplineTest {

    private static final long CHAIN_WAIT_MILLIS = 10000;

    private TerminalConfigurationsModule previousConfigurationsModule;

    // CONSTRUCTORS
    public TerminalEngineLoggingDisciplineTest() {

    }

    // SUPPORT
    @BeforeEach
    public void saveConfigurationsModule() {
        this.previousConfigurationsModule =
            ModuleManager.getModule(TerminalConfigurationsModule.class);

        TerminalConfigurationsModule configurations =
            new TerminalConfigurationsModule(
                100, 8, 64, 100, 16, 64, 3, 300000, 64);

        if (this.previousConfigurationsModule == null)
            assertTrue(ModuleManager.addModule(
                TerminalConfigurationsModule.class, configurations));
        else
            assertTrue(ModuleManager.replaceModule(
                TerminalConfigurationsModule.class, configurations));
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

    private static TerminalMetaFlagControllerModule metaFlagsWithCoreFlags() {
        TerminalMetaFlagControllerModule controller =
            new TerminalMetaFlagControllerModule();

        assertTrue(controller.placeMetaFlag(
            new YesApprovalMetaFlagModule()).getSuccess());
        assertTrue(controller.placeMetaFlag(
            new HelpMetaFlagModule()).getSuccess());
        assertTrue(controller.placeMetaFlag(
            new OptMetaFlagModule()).getSuccess());
        assertTrue(controller.placeMetaFlag(
            new ChangeArgsMetaFlagModule()).getSuccess());

        return controller;
    }

    private static EngineTestFixtures.FakeTerminal deployTerminal() {
        TerminalCommandArgSpec name = EngineTestFixtures.argSpec(
            "name", Arrays.asList("-n"), false, false, false);

        return new EngineTestFixtures.FakeTerminal()
            .command("deploy", new EngineTestFixtures.FakeCommand(
                EngineTestFixtures.docs("Deploy command.",
                    Collections.singletonList(name))));
    }

    // TESTS — parser routine results are INFO
    @Test
    public void testParserRoutineResultsAreInfoNotMessage() {
        TerminalCommandLineParserModule parser =
            new TerminalCommandLineParserModule(
                deployTerminal(), metaFlagsWithCoreFlags(), null);

        assertEquals(LogStatus.INFO, parser.parse("ping").getLogStatus());
        assertEquals(LogStatus.INFO, parser.parse("").getLogStatus());
        assertEquals(LogStatus.INFO,
            parser.parse("   \t  ").getLogStatus());

        // per-segment parse + SHOW_HELP resolution are routine too
        assertEquals(LogStatus.INFO,
            parser.parse("deploy --name web").getLogStatus());
        assertEquals(LogStatus.INFO,
            parser.parse("deploy --name web --help").getLogStatus());
        assertEquals(LogStatus.INFO,
            parser.parse("deploy --name web --opt").getLogStatus());
    }

    // TESTS — meta-flag controller routine results are INFO
    @Test
    public void testMetaFlagControllerRoutineResultsAreInfoNotMessage() {
        TerminalMetaFlagControllerModule controller =
            metaFlagsWithCoreFlags();

        ProcessingResult<TerminalMetaFlagControllerModule.Extraction> extracted =
            controller.extract(Arrays.asList("deploy", "--name", "web", "-y"));
        assertTrue(extracted.getSuccess());
        assertEquals(LogStatus.INFO, extracted.getLogStatus());

        TerminalMetaFlagContext context =
            new TerminalMetaFlagContext(deployTerminal(), null, null);
        ProcessingResult<TerminalMetaFlagOutcome> applied =
            controller.apply(extracted.getData().fetchApplications(),
                EngineTestFixtures.invocation("deploy"),
                context);
        assertTrue(applied.getSuccess());
        assertEquals(LogStatus.INFO, applied.getLogStatus());
    }

    // TESTS — approval controller routine results are INFO
    @Test
    public void testApprovalControllerRoutineResultsAreInfoNotMessage() {
        TerminalApprovalControllerModule controller =
            new TerminalApprovalControllerModule(
                deployTerminal(), null,
                new EngineTestFixtures.QueueAnswerInput().answers("y"),
                null, null);

        // bare invocation → "approval not required" routine path
        TerminalCommandInvocation bare = EngineTestFixtures.invocation(
            EngineTestFixtures.nextInvocationId(), "deploy",
            Collections.<String, String>emptyMap(), false);
        ProcessingResult<SegmentApproval> bareResult =
            controller.approveInvocation(bare);
        assertTrue(bareResult.getSuccess());
        assertEquals(ApprovalDecision.APPROVED, bareResult.getData().fetchDecision());
        assertEquals(LogStatus.INFO, bareResult.getLogStatus());

        // arg-bearing invocation prompts; the collected-decisions result
        // and the granted decision are routine diagnostics
        TerminalCommandInvocation argBearing = EngineTestFixtures.invocation(
            EngineTestFixtures.nextInvocationId(), "deploy",
            EngineTestFixtures.arguments("name", "web"), false);
        ProcessingResult<SegmentApproval> granted =
            controller.approveInvocation(argBearing);
        assertTrue(granted.getSuccess());
        assertEquals(ApprovalDecision.APPROVED, granted.getData().fetchDecision());
        assertEquals(LogStatus.INFO, granted.getLogStatus());

        TerminalCommandChain chain = EngineTestFixtures.chain(
            EngineTestFixtures.segment("id-a", "deploy", ChainGate.FIRST));
        ProcessingResult<List<SegmentApproval>> collected =
            controller.approveChain(chain);
        assertTrue(collected.getSuccess());
        assertEquals(LogStatus.INFO, collected.getLogStatus());
    }

    // TESTS — built-in meta flags report INFO on their apply results
    @Test
    public void testCoreMetaFlagApplyResultsAreInfoNotMessage() {
        TerminalMetaFlagContext context =
            new TerminalMetaFlagContext(deployTerminal(), null, null);
        TerminalCommandInvocation invocation = EngineTestFixtures.invocation(
            EngineTestFixtures.nextInvocationId(), "deploy",
            EngineTestFixtures.arguments("name", "web"), false);

        LxTerminalMetaFlagInt[] flags = {
            new YesApprovalMetaFlagModule(),
            new HelpMetaFlagModule(),
            new OptMetaFlagModule(),
            new ChangeArgsMetaFlagModule()
        };

        for (LxTerminalMetaFlagInt flag : flags) {
            ProcessingResult<TerminalMetaFlagOutcome> result =
                flag.apply(invocation,
                    Collections.<String>emptyList(), context);
            assertNotNull(result);
            assertEquals(LogStatus.INFO, result.getLogStatus(),
                "meta flag [" + flag.fetchMetaFlagSyntax()
                    + "] must report routine results as INFO");
        }
    }

    // TESTS — chain executor start result is INFO and the per-segment
    // fire-and-forget diagnostics emitted on the chain thread are INFO
    @Test
    public void testChainExecutorDiagnosticsAreInfoNotMessage() {
        RecordingInterceptor interceptor = new RecordingInterceptor();
        LogOutputModule logOutput = LogOutputModule.getInstance();
        assertTrue(logOutput.registerLogInterceptor(interceptor).getSuccess());

        try {
            EngineTestFixtures.OutcomeAwareCommandController controller =
                new EngineTestFixtures.OutcomeAwareCommandController()
                    .outcome("id-a", ProcessingResult.success(
                        LogStatus.INFO, "segment succeeded.", true))
                    .expectOutcomes(1);

            TerminalCommandChain chain = EngineTestFixtures.chain(
                EngineTestFixtures.segment("id-a", "alpha", ChainGate.FIRST));

            TerminalChainExecutorModule executor =
                new TerminalChainExecutorModule(
                    controller,
                    new EngineTestFixtures.FakeTerminal()
                        .command("alpha", new EngineTestFixtures.FakeCommand()),
                    null, true);

            ProcessingResult<Boolean> started = executor.execute(chain);
            assertTrue(started.getSuccess());
            assertEquals(LogStatus.INFO, started.getLogStatus());

            assertTrue(controller.awaitOutcomes(CHAIN_WAIT_MILLIS));
            assertTrue(awaitChainFinished(interceptor),
                "chain finished diagnostic was not emitted in time");

            List<LogEvent<?>> routineEvents =
                interceptor.routineChainEvents();
            assertFalse(routineEvents.isEmpty(),
                "expected routine chain diagnostics to be emitted");
            for (LogEvent<?> event : routineEvents)
                assertEquals(LogStatus.INFO, event.getLogStatus(),
                    "routine chain diagnostic must be INFO: "
                        + event.getMessage());
        }
        finally {
            logOutput.unregisterLogInterceptor(interceptor);
        }
    }

    // SUPPORT — waits (bounded) for the async chain thread's "finished"
    // diagnostic so the assertions below cover the whole lifecycle
    private static boolean awaitChainFinished(
        RecordingInterceptor interceptor
    ) {
        long deadline = System.currentTimeMillis() + CHAIN_WAIT_MILLIS;
        while (System.currentTimeMillis() < deadline) {
            // events is a synchronizedList mutated by the async chain
            // thread — iteration MUST hold its monitor or a concurrent
            // add throws ConcurrentModificationException (flaky failure)
            synchronized (interceptor.events) {
                for (LogEvent<?> event : interceptor.events)
                    if (event.getMessage() != null
                        && event.getMessage().contains("finished:"))
                        return true;
            }
            try {
                Thread.sleep(25);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return false;
    }

    // RECORDING INTERCEPTOR — captures every emitted LogEvent so the
    // test can assert the STATUS of fire-and-forget diagnostics that
    // never surface as a returned ProcessingResult
    private static class RecordingInterceptor implements LxLogInterceptorInt {

        private final List<LogEvent<?>> events =
            Collections.synchronizedList(new ArrayList<>());

        @Override
        public String getInterceptorId() {
            return "logging-discipline-recorder";
        }

        @Override
        public ProcessingResult<LogEvent<?>> intercept(
            LogEvent<?> event
        ) {
            events.add(event);
            return ProcessingResult.successWithoutOutput(
                LogStatus.INFO, "event intercepted.", event);
        }

        // routine per-invocation chain diagnostics — the exact message
        // families the pipeline emits on EVERY command invocation
        List<LogEvent<?>> routineChainEvents() {
            List<LogEvent<?>> routine = new ArrayList<>();
            synchronized (events) {
                for (LogEvent<?> event : events) {
                    String message = event.getMessage();
                    if (message == null)
                        continue;
                    if (message.startsWith("Terminal command chain [")
                        || message.startsWith("chain segment [")
                        || message.startsWith("Parsed terminal command")
                        || message.startsWith("Segment [")
                        || message.startsWith("Extracted ")
                        || message.startsWith("Applied ")
                        || message.startsWith("Collected ")
                        || message.startsWith("Meta flag [")
                        || message.startsWith("Invocation ["))
                        routine.add(event);
                }
            }
            return routine;
        }
    }
}
