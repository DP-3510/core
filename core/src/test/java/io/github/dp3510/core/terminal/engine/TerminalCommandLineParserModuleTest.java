package io.github.dp3510.core.terminal.engine;
// java
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.commands.LxTerminalMetaFlagInt;
import io.github.dp3510.core.modules.TerminalConfigurationsModule;
import io.github.dp3510.core.terminal.engine.metaflags.ChangeArgsMetaFlagModule;
import io.github.dp3510.core.terminal.engine.metaflags.HelpMetaFlagModule;
import io.github.dp3510.core.terminal.engine.metaflags.YesApprovalMetaFlagModule;
import io.github.dp3510.core.terminal.invocation.ChainGate;
import io.github.dp3510.core.terminal.invocation.TerminalCommandArgSpec;
import io.github.dp3510.core.terminal.invocation.TerminalCommandChain;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.terminal.invocation.TerminalCommandSegment;
import io.github.dp3510.core.terminal.invocation.TerminalMetaFlagOutcome;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// hermetic coverage of TerminalCommandLineParserModule: logical-line
// preparation, tokenization, &&/&&* chain splitting, per-segment caps,
// $-sigil normalization, kebab name validation, argument binding against
// declared ArgSpecs (and the lenient generic path for unresolvable
// commands), meta-flag extraction/apply, sensitive-value masking in
// maskedSegment/maskedLine, and SHOW_HELP outcome reporting.
public class TerminalCommandLineParserModuleTest {

    private TerminalConfigurationsModule previousConfigurationsModule;

    // CONSTRUCTORS
    public TerminalCommandLineParserModuleTest() {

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

    private void installConfigurations(
        int maxChainSegments,
        int maxSegmentTokens
    ) {
        TerminalConfigurationsModule configurations =
            new TerminalConfigurationsModule(
                100, 8, 64, 100,
                maxChainSegments, maxSegmentTokens, 3, 300000, 64);

        if (this.previousConfigurationsModule == null)
            assertTrue(ModuleManager.addModule(
                TerminalConfigurationsModule.class, configurations));
        else
            assertTrue(ModuleManager.replaceModule(
                TerminalConfigurationsModule.class, configurations));
    }

    private TerminalMetaFlagControllerModule metaFlagsWithCoreFlags() {
        TerminalMetaFlagControllerModule controller =
            new TerminalMetaFlagControllerModule();

        assertTrue(controller.placeMetaFlag(
            new YesApprovalMetaFlagModule()).getSuccess());
        assertTrue(controller.placeMetaFlag(
            new HelpMetaFlagModule()).getSuccess());
        assertTrue(controller.placeMetaFlag(
            new ChangeArgsMetaFlagModule()).getSuccess());

        return controller;
    }

    private TerminalCommandLineParserModule parserWithCommands(
        EngineTestFixtures.FakeTerminal terminal,
        TerminalMetaFlagControllerModule metaFlags,
        EngineTestFixtures.RecordingLineOutput output
    ) {
        return new TerminalCommandLineParserModule(
            terminal, metaFlags, output);
    }

    private static List<TerminalCommandArgSpec> specs(
        TerminalCommandArgSpec... specs
    ) {
        return new ArrayList<>(Arrays.asList(specs));
    }

    // TESTS — line preparation / empty input
    @Test
    public void testNullLineIsRejected() {
        TerminalCommandLineParserModule parser =
            new TerminalCommandLineParserModule(
                new EngineTestFixtures.FakeTerminal(), null, null);

        ProcessingResult<TerminalCommandChain> result = parser.parse(null);

        assertFalse(result.getSuccess());
        assertTrue(parser.fetchLastSegmentOutcomes().isEmpty());
    }

    @Test
    public void testEmptyAndBlankLinesYieldEmptyChain() {
        TerminalCommandLineParserModule parser =
            new TerminalCommandLineParserModule(
                new EngineTestFixtures.FakeTerminal(), null, null);

        ProcessingResult<TerminalCommandChain> empty = parser.parse("");
        assertTrue(empty.getSuccess());
        assertTrue(empty.getData().fetchSegments().isEmpty());

        ProcessingResult<TerminalCommandChain> blank = parser.parse("   \t  ");
        assertTrue(blank.getSuccess());
        assertTrue(blank.getData().fetchSegments().isEmpty());
    }

    // TESTS — single segment parsing and name normalization
    @Test
    public void testSingleCommandParsesWithFirstGate() {
        TerminalCommandLineParserModule parser =
            new TerminalCommandLineParserModule(
                new EngineTestFixtures.FakeTerminal(), null, null);

        ProcessingResult<TerminalCommandChain> result = parser.parse("ping");

        assertTrue(result.getSuccess());
        List<TerminalCommandSegment> segments =
            result.getData().fetchSegments();
        assertEquals(1, segments.size());
        assertEquals(ChainGate.FIRST, segments.get(0).fetchGate());
        assertEquals("ping", segments.get(0).fetchInvocation()
            .fetchCommandName());
        assertTrue(segments.get(0).fetchInvocation()
            .fetchArguments().isEmpty());
        assertEquals("ping", segments.get(0).fetchInvocation()
            .fetchRawSegment());
        assertEquals("ping", result.getData().maskedLine());
    }

    @Test
    public void testDollarSigilAndCaseNormalizeToBareName() {
        TerminalCommandLineParserModule parser =
            new TerminalCommandLineParserModule(
                new EngineTestFixtures.FakeTerminal(), null, null);

        for (String line : new String[]{"$ ping", "$ping", "PING", "  $  Ping  "}) {
            ProcessingResult<TerminalCommandChain> result = parser.parse(line);
            assertTrue(result.getSuccess(), "line [" + line + "] must parse");
            assertEquals("ping", result.getData().fetchSegments().get(0)
                .fetchInvocation().fetchCommandName());
        }
    }

    @Test
    public void testStandaloneDollarSigilUsesFirstArgumentAsName() {
        TerminalCommandLineParserModule parser =
            new TerminalCommandLineParserModule(
                new EngineTestFixtures.FakeTerminal(), null, null);

        ProcessingResult<TerminalCommandChain> result = parser.parse("$ help");

        assertTrue(result.getSuccess());
        assertEquals("help", result.getData().fetchSegments().get(0)
            .fetchInvocation().fetchCommandName());
    }

    @Test
    public void testInvalidCommandNamesAreRejected() {
        TerminalCommandLineParserModule parser =
            new TerminalCommandLineParserModule(
                new EngineTestFixtures.FakeTerminal(), null, null);

        for (String line : new String[]{"Bad_Name", "-foo", "cmd!", "a_b", "ping&&deploy"}) {
            ProcessingResult<TerminalCommandChain> result = parser.parse(line);
            assertFalse(result.getSuccess(), "line [" + line + "] must be rejected");
        }
    }

    // TESTS — chain splitting and gates
    @Test
    public void testChainSplitAssignsOnSuccessAndAlwaysGates() {
        TerminalCommandLineParserModule parser =
            new TerminalCommandLineParserModule(
                new EngineTestFixtures.FakeTerminal(), null, null);

        ProcessingResult<TerminalCommandChain> result =
            parser.parse("alpha && beta &&* gamma && delta");

        assertTrue(result.getSuccess());
        List<TerminalCommandSegment> segments =
            result.getData().fetchSegments();
        assertEquals(4, segments.size());
        assertEquals(ChainGate.FIRST, segments.get(0).fetchGate());
        assertEquals(ChainGate.ON_SUCCESS, segments.get(1).fetchGate());
        assertEquals(ChainGate.ALWAYS, segments.get(2).fetchGate());
        assertEquals(ChainGate.ON_SUCCESS, segments.get(3).fetchGate());
        assertEquals("alpha && beta &&* gamma && delta",
            result.getData().maskedLine());
    }

    @Test
    public void testMalformedChainsAreRejected() {
        TerminalCommandLineParserModule parser =
            new TerminalCommandLineParserModule(
                new EngineTestFixtures.FakeTerminal(), null, null);

        for (String line : new String[]{
            "&& alpha", "alpha &&", "alpha && && beta", "&&", "&&*", "alpha &&*"}) {
            ProcessingResult<TerminalCommandChain> result = parser.parse(line);
            assertFalse(result.getSuccess(), "line [" + line + "] must be rejected");
        }
    }

    @Test
    public void testChainSegmentCapIsEnforced() {
        installConfigurations(3, 64);
        TerminalCommandLineParserModule parser =
            new TerminalCommandLineParserModule(
                new EngineTestFixtures.FakeTerminal(), null, null);

        ProcessingResult<TerminalCommandChain> within =
            parser.parse("a && b && c");
        assertTrue(within.getSuccess());
        assertEquals(3, within.getData().fetchSegments().size());

        ProcessingResult<TerminalCommandChain> over =
            parser.parse("a && b && c && d");
        assertFalse(over.getSuccess());
        assertTrue(over.getMessage().contains("segment cap"));
    }

    @Test
    public void testSegmentTokenCapIsEnforced() {
        installConfigurations(16, 3);
        TerminalCommandLineParserModule parser =
            new TerminalCommandLineParserModule(
                new EngineTestFixtures.FakeTerminal(), null, null);

        ProcessingResult<TerminalCommandChain> within =
            parser.parse("cmd a b");
        assertTrue(within.getSuccess());

        ProcessingResult<TerminalCommandChain> over =
            parser.parse("cmd a b c");
        assertFalse(over.getSuccess());
        assertTrue(over.getMessage().contains("token cap"));
    }

    // TESTS — continuation joiner tolerance
    @Test
    public void testBackslashContinuationPreservesTokenSeparation() {
        TerminalCommandLineParserModule parser =
            new TerminalCommandLineParserModule(
                new EngineTestFixtures.FakeTerminal(), null, null);

        ProcessingResult<TerminalCommandChain> chain =
            parser.parse("ping &&\ndeploy");
        assertTrue(chain.getSuccess());
        List<TerminalCommandSegment> segments =
            chain.getData().fetchSegments();
        assertEquals(2, segments.size());
        assertEquals("deploy", segments.get(1).fetchInvocation()
            .fetchCommandName());
        assertEquals(ChainGate.ON_SUCCESS, segments.get(1).fetchGate());
        assertEquals("ping && deploy", chain.getData().maskedLine());

        ProcessingResult<TerminalCommandChain> glued =
            parser.parse("foo\\\nbar");
        assertTrue(glued.getSuccess());
        assertEquals(1, glued.getData().fetchSegments().size());
        assertEquals("foo", glued.getData().fetchSegments().get(0)
            .fetchInvocation().fetchCommandName());
        // the joiner collapses to ONE space — "bar" stays a separate
        // argument token, never glues into "foobar"
        assertEquals("bar", glued.getData().fetchSegments().get(0)
            .fetchInvocation().fetchArguments().get("arg1"));

        ProcessingResult<TerminalCommandChain> trailing =
            parser.parse("ping \\");
        assertTrue(trailing.getSuccess());
        assertEquals(1, trailing.getData().fetchSegments().size());
    }

    // TESTS — argument binding against declared specs
    private EngineTestFixtures.FakeTerminal deployTerminal() {
        TerminalCommandArgSpec name = EngineTestFixtures.argSpec(
            "name", Arrays.asList("-n"), false, false, false);
        TerminalCommandArgSpec env = EngineTestFixtures.argSpec(
            "env", Arrays.asList("-e"), false, true, false);
        TerminalCommandArgSpec target = EngineTestFixtures.argSpec(
            "target", null, false, true, false);
        TerminalCommandArgSpec secret = EngineTestFixtures.argSpec(
            "value", Arrays.asList("-v"), false, false, true);

        return new EngineTestFixtures.FakeTerminal()
            .command("deploy", new EngineTestFixtures.FakeCommand(
                EngineTestFixtures.docs("Deploy command.",
                    specs(name, env, target, secret))));
    }

    @Test
    public void testArgumentBindingFormsResolveCanonicalNames() {
        TerminalCommandLineParserModule parser =
            parserWithCommands(deployTerminal(), null, null);

        ProcessingResult<TerminalCommandChain> result = parser.parse(
            "deploy --name web --env=prod -v s3cr3t -n alt");

        assertTrue(result.getSuccess());
        TerminalCommandInvocation invocation = result.getData()
            .fetchSegments().get(0).fetchInvocation();

        // last-wins on duplicate flags; every alias form binds the
        // canonical declared name
        assertEquals("alt", invocation.fetchArguments().get("name"));
        assertEquals("prod", invocation.fetchArguments().get("env"));
        assertEquals("s3cr3t", invocation.fetchArguments().get("value"));
        assertFalse(invocation.fetchArguments().containsKey("-n"));
        assertFalse(invocation.fetchArguments().containsKey("--name"));
    }

    @Test
    public void testPositionalArgumentsFillDeclarationOrder() {
        TerminalCommandLineParserModule parser =
            parserWithCommands(deployTerminal(), null, null);

        ProcessingResult<TerminalCommandChain> result =
            parser.parse("deploy first-pos second-pos");

        assertTrue(result.getSuccess());
        TerminalCommandInvocation invocation = result.getData()
            .fetchSegments().get(0).fetchInvocation();
        assertEquals("first-pos", invocation.fetchArguments().get("env"));
        assertEquals("second-pos", invocation.fetchArguments().get("target"));
    }

    @Test
    public void testUnknownArgumentIsRejected() {
        TerminalCommandLineParserModule parser =
            parserWithCommands(deployTerminal(), null, null);

        ProcessingResult<TerminalCommandChain> result =
            parser.parse("deploy --bogus x");
        assertFalse(result.getSuccess());
        assertTrue(result.getMessage().contains("Unknown argument"));
    }

    @Test
    public void testMissingFlagValueIsRejected() {
        TerminalCommandLineParserModule parser =
            parserWithCommands(deployTerminal(), null, null);

        ProcessingResult<TerminalCommandChain> result =
            parser.parse("deploy --name");
        assertFalse(result.getSuccess());
        assertTrue(result.getMessage().contains("Missing value"));
    }

    @Test
    public void testPositionalOverflowIsRejected() {
        TerminalCommandLineParserModule parser =
            parserWithCommands(deployTerminal(), null, null);

        ProcessingResult<TerminalCommandChain> result =
            parser.parse("deploy one two three");
        assertFalse(result.getSuccess());
        assertTrue(result.getMessage().contains("no free positional slot"));
    }

    @Test
    public void testMissingRequiredArgumentIsRejected() {
        TerminalCommandArgSpec required = EngineTestFixtures.argSpec(
            "cluster", null, true, false, false);
        EngineTestFixtures.FakeTerminal terminal =
            new EngineTestFixtures.FakeTerminal()
                .command("scale", new EngineTestFixtures.FakeCommand(
                    EngineTestFixtures.docs("Scale command.",
                        specs(required))));
        TerminalCommandLineParserModule parser =
            parserWithCommands(terminal, null, null);

        ProcessingResult<TerminalCommandChain> result = parser.parse("scale");
        assertFalse(result.getSuccess());
        assertTrue(result.getMessage().contains("Missing required argument(s)"));
        assertTrue(result.getMessage().contains("cluster"));

        ProcessingResult<TerminalCommandChain> supplied =
            parser.parse("scale --cluster prod");
        assertTrue(supplied.getSuccess());
    }

    @Test
    public void testUnresolvedCommandBindsArgumentsGenerically() {
        TerminalCommandLineParserModule parser =
            parserWithCommands(new EngineTestFixtures.FakeTerminal(), null, null);

        ProcessingResult<TerminalCommandChain> result =
            parser.parse("mystery --foo bar baz");

        assertTrue(result.getSuccess());
        TerminalCommandInvocation invocation = result.getData()
            .fetchSegments().get(0).fetchInvocation();
        assertEquals("mystery", invocation.fetchCommandName());
        // generic binding: dash-tokens keyed by stripped lowercase name,
        // bare tokens under arg<N> placeholders — the segment still
        // parses so per-segment dispatch reports the unknown command
        assertEquals("", invocation.fetchArguments().get("foo"));
        assertEquals("bar", invocation.fetchArguments().get("arg1"));
        assertEquals("baz", invocation.fetchArguments().get("arg2"));
        assertEquals("mystery --foo bar baz",
            invocation.fetchMaskedSegment());
    }

    // TESTS — meta flags
    @Test
    public void testYesFlagApprovesInvocationAndNeverEntersArgMap() {
        TerminalCommandLineParserModule parser = parserWithCommands(
            deployTerminal(), metaFlagsWithCoreFlags(), null);

        ProcessingResult<TerminalCommandChain> result =
            parser.parse("deploy --name web -y");

        assertTrue(result.getSuccess());
        TerminalCommandInvocation invocation = result.getData()
            .fetchSegments().get(0).fetchInvocation();
        assertTrue(invocation.fetchApproved());
        assertEquals("web", invocation.fetchArguments().get("name"));
        assertFalse(invocation.fetchArguments().containsKey("-y"));
        assertEquals(TerminalMetaFlagOutcome.Kind.CONTINUE,
            parser.fetchLastSegmentOutcomes().get(0));
    }

    @Test
    public void testHelpFlagProducesShowHelpOutcomeAndPrintsDocs() {
        EngineTestFixtures.RecordingLineOutput output =
            new EngineTestFixtures.RecordingLineOutput();
        TerminalCommandLineParserModule parser = parserWithCommands(
            deployTerminal(), metaFlagsWithCoreFlags(), output);

        ProcessingResult<TerminalCommandChain> result =
            parser.parse("deploy --name web --help");

        assertTrue(result.getSuccess());
        // the SHOW_HELP segment stays in the chain (maskedLine keeps the
        // full typed line) and its kind is reported per index
        assertEquals(1, result.getData().fetchSegments().size());
        assertEquals(TerminalMetaFlagOutcome.Kind.SHOW_HELP,
            parser.fetchLastSegmentOutcomes().get(0));

        String printed = output.fetchText();
        assertTrue(printed.contains("=== deploy ==="),
            "help output must render the command docs header");
        assertTrue(printed.contains("Deploy command."));
    }

    @Test
    public void testHelpFlagShortCircuitsArgumentValidationErrors() {
        TerminalCommandLineParserModule parser = parserWithCommands(
            deployTerminal(), metaFlagsWithCoreFlags(), null);

        // --bogus would fail arg binding, but SHOW_HELP wins per spec §2.6
        ProcessingResult<TerminalCommandChain> result =
            parser.parse("deploy --help --bogus");

        assertTrue(result.getSuccess());
        assertEquals(TerminalMetaFlagOutcome.Kind.SHOW_HELP,
            parser.fetchLastSegmentOutcomes().get(0));
    }

    @Test
    public void testHelpFlagBeforeCommandNameResolves() {
        EngineTestFixtures.RecordingLineOutput output =
            new EngineTestFixtures.RecordingLineOutput();
        TerminalCommandLineParserModule parser = parserWithCommands(
            deployTerminal(), metaFlagsWithCoreFlags(), output);

        ProcessingResult<TerminalCommandChain> result =
            parser.parse("--help deploy");

        assertTrue(result.getSuccess());
        assertEquals("deploy", result.getData().fetchSegments().get(0)
            .fetchInvocation().fetchCommandName());
        assertEquals(TerminalMetaFlagOutcome.Kind.SHOW_HELP,
            parser.fetchLastSegmentOutcomes().get(0));
    }

    @Test
    public void testHelpOnUnresolvableCommandRejectsParse() {
        TerminalCommandLineParserModule parser = parserWithCommands(
            new EngineTestFixtures.FakeTerminal(),
            metaFlagsWithCoreFlags(), null);

        ProcessingResult<TerminalCommandChain> result =
            parser.parse("ghost --help");

        assertFalse(result.getSuccess());
    }

    @Test
    public void testChangeArgsFlagPatchesArgumentsWithoutSelfApproving() {
        TerminalCommandLineParserModule parser = parserWithCommands(
            deployTerminal(), metaFlagsWithCoreFlags(), null);

        ProcessingResult<TerminalCommandChain> result = parser.parse(
            "deploy --name web --change-args --name patched --env=stage -v sec1");

        assertTrue(result.getSuccess());
        TerminalCommandInvocation invocation = result.getData()
            .fetchSegments().get(0).fetchInvocation();
        assertEquals("patched", invocation.fetchArguments().get("name"));
        assertEquals("stage", invocation.fetchArguments().get("env"));
        assertEquals("sec1", invocation.fetchArguments().get("value"));
        // --change-args NEVER self-approves (spec §4)
        assertFalse(invocation.fetchApproved());
    }

    @Test
    public void testChangeArgsTailStopsAtNextMetaFlagToken() {
        TerminalCommandLineParserModule parser = parserWithCommands(
            deployTerminal(), metaFlagsWithCoreFlags(), null);

        ProcessingResult<TerminalCommandChain> result = parser.parse(
            "deploy --change-args --name patched -y");

        assertTrue(result.getSuccess());
        TerminalCommandInvocation invocation = result.getData()
            .fetchSegments().get(0).fetchInvocation();
        assertEquals("patched", invocation.fetchArguments().get("name"));
        assertTrue(invocation.fetchApproved());
    }

    @Test
    public void testChangeArgsRejectsUndeclaredArgument() {
        TerminalCommandLineParserModule parser = parserWithCommands(
            deployTerminal(), metaFlagsWithCoreFlags(), null);

        ProcessingResult<TerminalCommandChain> result = parser.parse(
            "deploy --change-args --bogus x");

        assertFalse(result.getSuccess());
        assertTrue(result.getMessage().contains("Unknown argument"));
    }

    @Test
    public void testMetaFlagOutcomesAlignWithChainSegments() {
        TerminalCommandLineParserModule parser = parserWithCommands(
            deployTerminal(), metaFlagsWithCoreFlags(), null);

        ProcessingResult<TerminalCommandChain> result = parser.parse(
            "deploy --name a && deploy --help && deploy --name b");

        assertTrue(result.getSuccess());
        assertEquals(3, result.getData().fetchSegments().size());
        List<TerminalMetaFlagOutcome.Kind> outcomes =
            parser.fetchLastSegmentOutcomes();
        assertEquals(3, outcomes.size());
        assertEquals(TerminalMetaFlagOutcome.Kind.CONTINUE, outcomes.get(0));
        assertEquals(TerminalMetaFlagOutcome.Kind.SHOW_HELP, outcomes.get(1));
        assertEquals(TerminalMetaFlagOutcome.Kind.CONTINUE, outcomes.get(2));
    }

    @Test
    public void testFailedParseClearsSegmentOutcomes() {
        TerminalCommandLineParserModule parser = parserWithCommands(
            deployTerminal(), metaFlagsWithCoreFlags(), null);

        assertTrue(parser.parse("deploy --name a").getSuccess());
        assertEquals(1, parser.fetchLastSegmentOutcomes().size());

        assertFalse(parser.parse("deploy --bogus").getSuccess());
        assertTrue(parser.fetchLastSegmentOutcomes().isEmpty());
    }

    // TESTS — invocation identity
    @Test
    public void testInvocationIdsAreUniqueAcrossSegmentsAndParses() {
        TerminalCommandLineParserModule parser =
            new TerminalCommandLineParserModule(
                new EngineTestFixtures.FakeTerminal(), null, null);

        ProcessingResult<TerminalCommandChain> first =
            parser.parse("a && b");
        ProcessingResult<TerminalCommandChain> second = parser.parse("c");

        assertTrue(first.getSuccess());
        assertTrue(second.getSuccess());

        List<String> ids = new ArrayList<>();
        for (TerminalCommandSegment segment : first.getData().fetchSegments())
            ids.add(segment.fetchInvocation().fetchInvocationId());
        ids.add(second.getData().fetchSegments().get(0)
            .fetchInvocation().fetchInvocationId());

        assertEquals(3, new java.util.HashSet<>(ids).size());
        for (String id : ids)
            assertTrue(id.startsWith("terminal-invocation-"));
    }

    // TESTS — sensitive masking (ruling R2)
    @Test
    public void testSensitiveArgumentValueIsMaskedInMaskedSegment() {
        TerminalCommandLineParserModule parser = parserWithCommands(
            deployTerminal(), null, null);

        ProcessingResult<TerminalCommandChain> result = parser.parse(
            "deploy --name web --value s3cr3t-value");

        assertTrue(result.getSuccess());
        TerminalCommandInvocation invocation = result.getData()
            .fetchSegments().get(0).fetchInvocation();

        assertTrue(invocation.fetchArguments()
            .get("value").equals("s3cr3t-value"));
        assertFalse(invocation.fetchMaskedSegment()
            .contains("s3cr3t-value"));
        assertTrue(invocation.fetchMaskedSegment().contains("***"));
        // the raw segment keeps the typed text — only maskedSegment is
        // safe for capture/echo
        assertTrue(invocation.fetchRawSegment().contains("s3cr3t-value"));
    }

    @Test
    public void testInlineEqualsSensitiveValueKeepsFlagAndMasksValue() {
        TerminalCommandLineParserModule parser = parserWithCommands(
            deployTerminal(), null, null);

        ProcessingResult<TerminalCommandChain> result = parser.parse(
            "deploy --value=s3cr3t-value");

        assertTrue(result.getSuccess());
        String masked = result.getData().fetchSegments().get(0)
            .fetchInvocation().fetchMaskedSegment();
        assertTrue(masked.contains("--value=***"), masked);
        assertFalse(masked.contains("s3cr3t-value"));
    }

    @Test
    public void testChangeArgsTailValuesAreMaskedEvenWhenOverwritten() {
        TerminalCommandLineParserModule parser = parserWithCommands(
            deployTerminal(), metaFlagsWithCoreFlags(), null);

        // both patch values are sensitive-bound; only the last survives
        // in the final argument map but BOTH must be masked
        ProcessingResult<TerminalCommandChain> result = parser.parse(
            "deploy --change-args --value p@ss1 --value p@ss2");

        assertTrue(result.getSuccess());
        TerminalCommandInvocation invocation = result.getData()
            .fetchSegments().get(0).fetchInvocation();
        String masked = invocation.fetchMaskedSegment();
        assertFalse(masked.contains("p@ss1"), masked);
        assertFalse(masked.contains("p@ss2"), masked);
        assertEquals(2, countOccurrences(masked, "***"));
    }

    @Test
    public void testMaskedLineMasksSecretsInEveryChainSegment() {
        TerminalCommandLineParserModule parser = parserWithCommands(
            deployTerminal(), null, null);

        // secret in a LATER segment must not leak into the full masked
        // line (per-segment masking alone is insufficient — C2r2-2)
        ProcessingResult<TerminalCommandChain> result = parser.parse(
            "ping && deploy --value s3cr3t-late");

        assertTrue(result.getSuccess());
        String maskedLine = result.getData().maskedLine();
        assertFalse(maskedLine.contains("s3cr3t-late"), maskedLine);
        assertTrue(maskedLine.contains("***"));
        assertTrue(maskedLine.contains("ping"));
        assertTrue(maskedLine.contains("deploy"));

        ProcessingResult<TerminalCommandChain> reversed = parser.parse(
            "deploy --value s3cr3t-early && ping");
        assertTrue(reversed.getSuccess());
        String reversedLine = reversed.getData().maskedLine();
        assertFalse(reversedLine.contains("s3cr3t-early"), reversedLine);
        assertTrue(reversedLine.contains(" && "));
    }

    @Test
    public void testNonSensitiveArgumentsAreNotMasked() {
        TerminalCommandLineParserModule parser = parserWithCommands(
            deployTerminal(), null, null);

        ProcessingResult<TerminalCommandChain> result = parser.parse(
            "deploy --name visible-value");

        assertTrue(result.getSuccess());
        String masked = result.getData().fetchSegments().get(0)
            .fetchInvocation().fetchMaskedSegment();
        assertTrue(masked.contains("visible-value"));
        assertFalse(masked.contains("***"));
    }

    // TESTS — custom meta flag through the local registry
    @Test
    public void testCustomMetaFlagIsExtractedAndApplied() {
        EngineTestFixtures.RecordingMetaFlag custom =
            new EngineTestFixtures.RecordingMetaFlag("--verbose");
        TerminalMetaFlagControllerModule metaFlags =
            new TerminalMetaFlagControllerModule();
        assertTrue(metaFlags.placeMetaFlag(custom).getSuccess());

        TerminalCommandLineParserModule parser = parserWithCommands(
            new EngineTestFixtures.FakeTerminal(), metaFlags, null);

        ProcessingResult<TerminalCommandChain> result =
            parser.parse("mystery --verbose --foo bar");

        assertTrue(result.getSuccess());
        // the flag token is stripped before arg binding and never
        // reaches the argument map
        TerminalCommandInvocation invocation = result.getData()
            .fetchSegments().get(0).fetchInvocation();
        assertFalse(invocation.fetchArguments().containsKey("verbose"));
        assertEquals("bar", invocation.fetchArguments().get("arg1"));
        assertEquals(1, custom.fetchSeenInvocations().size());
    }

    // TOOLS
    private static int countOccurrences(
        String text,
        String token
    ) {
        int count = 0;
        int index = 0;
        while ((index = text.indexOf(token, index)) >= 0) {
            count++;
            index += token.length();
        }
        return count;
    }
}
