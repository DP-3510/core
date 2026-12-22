package io.github.dp3510.core.terminal.engine;
// java
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.interfaces.commands.LxTerminalMetaFlagInt;
import io.github.dp3510.core.terminal.engine.TerminalMetaFlagControllerModule.Extraction;
import io.github.dp3510.core.terminal.engine.TerminalMetaFlagControllerModule.FlagApplication;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.terminal.invocation.TerminalMetaFlagContext;
import io.github.dp3510.core.terminal.invocation.TerminalMetaFlagOutcome;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// hermetic coverage of TerminalMetaFlagControllerModule: local registry
// place/fetch semantics (keep-existing-token, terminal-first merge),
// left-to-right token extraction with takesArguments tail consumption,
// and ordered apply dispatch with CONTINUE-patch adoption plus
// SHOW_HELP/REJECT short-circuiting and failure branches.
public class TerminalMetaFlagControllerModuleTest {

    // CONSTRUCTORS
    public TerminalMetaFlagControllerModuleTest() {

    }

    // SUPPORT
    private static TerminalCommandInvocation invocation(
        String commandName
    ) {
        return EngineTestFixtures.invocation(commandName);
    }

    private static TerminalMetaFlagContext emptyContext() {
        return new TerminalMetaFlagContext(null, null, null);
    }

    // TESTS — registry
    @Test
    public void testPlaceMetaFlagRejectsNullAndTokenlessFlags() {
        TerminalMetaFlagControllerModule controller =
            new TerminalMetaFlagControllerModule();

        assertFalse(controller.placeMetaFlag(null).getSuccess());

        LxTerminalMetaFlagInt tokenless = new EngineTestFixtures.RecordingMetaFlag(
            Collections.<String>emptyList(), false);
        assertFalse(controller.placeMetaFlag(tokenless).getSuccess());
        assertTrue(controller.fetchMetaFlags().isEmpty());
    }

    @Test
    public void testPlaceMetaFlagKeepsExistingTokenRegistration() {
        TerminalMetaFlagControllerModule controller =
            new TerminalMetaFlagControllerModule();

        EngineTestFixtures.RecordingMetaFlag first =
            new EngineTestFixtures.RecordingMetaFlag("--dup");
        EngineTestFixtures.RecordingMetaFlag second =
            new EngineTestFixtures.RecordingMetaFlag("--dup");

        assertTrue(controller.placeMetaFlag(first).getSuccess());
        // overlapping token keeps the EXISTING registration and still
        // reports success (LxTerminalInt.placeMetaFlag semantics)
        assertTrue(controller.placeMetaFlag(second).getSuccess());

        assertEquals(1, controller.fetchMetaFlags().size());
        assertSame(first, controller.fetchMetaFlags().get(0));
    }

    @Test
    public void testFetchMetaFlagsSnapshotIsUnmodifiable() {
        TerminalMetaFlagControllerModule controller =
            new TerminalMetaFlagControllerModule();
        controller.placeMetaFlag(new EngineTestFixtures.RecordingMetaFlag("--x"));

        List<LxTerminalMetaFlagInt> snapshot = controller.fetchMetaFlags();
        assertThrows(UnsupportedOperationException.class,
            new org.junit.jupiter.api.function.Executable() {
                @Override
                public void execute() {
                    snapshot.add(new EngineTestFixtures.RecordingMetaFlag("--y"));
                }
            });
    }

    @Test
    public void testFetchMetaFlagsMergesTerminalRegistryFirst() {
        EngineTestFixtures.RecordingMetaFlag terminalFlag =
            new EngineTestFixtures.RecordingMetaFlag("--term");
        EngineTestFixtures.RecordingMetaFlag localFlag =
            new EngineTestFixtures.RecordingMetaFlag("--local");

        EngineTestFixtures.FakeTerminal terminal =
            new EngineTestFixtures.FakeTerminal()
                .metaFlags(Collections.singletonList(terminalFlag));

        TerminalMetaFlagControllerModule controller =
            new TerminalMetaFlagControllerModule();
        controller.placeMetaFlag(localFlag);

        List<LxTerminalMetaFlagInt> merged = controller.fetchMetaFlags(terminal);
        assertEquals(2, merged.size());
        // terminal registry is the single source of truth — consulted
        // FIRST so its registrations win token conflicts
        assertSame(terminalFlag, merged.get(0));
        assertSame(localFlag, merged.get(1));
    }

    @Test
    public void testFetchMetaFlagsDegradesOnNullTerminalAndFailingFetch() {
        EngineTestFixtures.RecordingMetaFlag localFlag =
            new EngineTestFixtures.RecordingMetaFlag("--local");

        TerminalMetaFlagControllerModule controller =
            new TerminalMetaFlagControllerModule();
        controller.placeMetaFlag(localFlag);

        List<LxTerminalMetaFlagInt> nullTerminal =
            controller.fetchMetaFlags(null);
        assertEquals(1, nullTerminal.size());
        assertSame(localFlag, nullTerminal.get(0));

        EngineTestFixtures.FakeTerminal failing =
            new EngineTestFixtures.FakeTerminal().failMetaFlagsFetch(true);
        List<LxTerminalMetaFlagInt> degraded =
            controller.fetchMetaFlags(failing);
        assertEquals(1, degraded.size());
        assertSame(localFlag, degraded.get(0));
    }

    // TESTS — extraction
    @Test
    public void testExtractRejectsNullTokens() {
        TerminalMetaFlagControllerModule controller =
            new TerminalMetaFlagControllerModule();

        assertFalse(controller.extract(null).getSuccess());
        assertFalse(controller.extract(null,
            Collections.<LxTerminalMetaFlagInt>emptyList()).getSuccess());
    }

    @Test
    public void testExtractStripsFlagsAnywhereAndKeepsOrder() {
        EngineTestFixtures.RecordingMetaFlag yes =
            new EngineTestFixtures.RecordingMetaFlag("-y");
        EngineTestFixtures.RecordingMetaFlag verbose =
            new EngineTestFixtures.RecordingMetaFlag("--verbose");

        TerminalMetaFlagControllerModule controller =
            new TerminalMetaFlagControllerModule();
        controller.placeMetaFlag(yes);
        controller.placeMetaFlag(verbose);

        ProcessingResult<Extraction> result = controller.extract(Arrays.asList(
            "-y", "deploy", "--name", "web", "--verbose", "extra"));

        assertTrue(result.getSuccess());
        Extraction extraction = result.getData();
        assertEquals("deploy", extraction.fetchCommandNameToken());
        assertEquals(Arrays.asList("--name", "web", "extra"),
            extraction.fetchArgumentTokens());
        assertEquals(2, extraction.fetchApplications().size());
        assertSame(yes, extraction.fetchApplications().get(0).fetchFlag());
        assertSame(verbose, extraction.fetchApplications().get(1).fetchFlag());
        assertTrue(extraction.fetchApplications().get(0)
            .fetchArguments().isEmpty());
    }

    @Test
    public void testExtractConsumesTakesArgumentsTailUntilNextFlag() {
        EngineTestFixtures.RecordingMetaFlag changeArgs =
            new EngineTestFixtures.RecordingMetaFlag("--change-args", true);
        EngineTestFixtures.RecordingMetaFlag yes =
            new EngineTestFixtures.RecordingMetaFlag("-y");

        TerminalMetaFlagControllerModule controller =
            new TerminalMetaFlagControllerModule();
        controller.placeMetaFlag(changeArgs);
        controller.placeMetaFlag(yes);

        ProcessingResult<Extraction> result = controller.extract(Arrays.asList(
            "deploy", "--change-args", "--name", "a", "--env=b", "-y", "tail"));

        assertTrue(result.getSuccess());
        Extraction extraction = result.getData();
        assertEquals("deploy", extraction.fetchCommandNameToken());
        // the tail stops at the next REGISTERED flag token (-y); "tail"
        // after -y is an ordinary argument token again
        assertEquals(Collections.singletonList("tail"),
            extraction.fetchArgumentTokens());
        assertEquals(2, extraction.fetchApplications().size());

        FlagApplication changeArgsApplication =
            extraction.fetchApplications().get(0);
        assertSame(changeArgs, changeArgsApplication.fetchFlag());
        assertEquals(Arrays.asList("--name", "a", "--env=b"),
            changeArgsApplication.fetchArguments());

        FlagApplication yesApplication =
            extraction.fetchApplications().get(1);
        assertSame(yes, yesApplication.fetchFlag());
        assertTrue(yesApplication.fetchArguments().isEmpty());
    }

    @Test
    public void testExtractFlagsOnlySegmentHasNullNameToken() {
        EngineTestFixtures.RecordingMetaFlag yes =
            new EngineTestFixtures.RecordingMetaFlag("-y");

        TerminalMetaFlagControllerModule controller =
            new TerminalMetaFlagControllerModule();
        controller.placeMetaFlag(yes);

        ProcessingResult<Extraction> result =
            controller.extract(Collections.singletonList("-y"));

        assertTrue(result.getSuccess());
        assertNull(result.getData().fetchCommandNameToken());
        assertTrue(result.getData().fetchArgumentTokens().isEmpty());
        assertEquals(1, result.getData().fetchApplications().size());
    }

    @Test
    public void testExtractWithoutMatchingFlagsPassesTokensThrough() {
        TerminalMetaFlagControllerModule controller =
            new TerminalMetaFlagControllerModule();

        ProcessingResult<Extraction> result = controller.extract(Arrays.asList(
            "deploy", "--name", "web"));

        assertTrue(result.getSuccess());
        Extraction extraction = result.getData();
        assertEquals("deploy", extraction.fetchCommandNameToken());
        assertEquals(Arrays.asList("--name", "web"),
            extraction.fetchArgumentTokens());
        assertTrue(extraction.fetchApplications().isEmpty());
    }

    @Test
    public void testExtractConvenienceOverloadUsesLocalRegistry() {
        EngineTestFixtures.RecordingMetaFlag yes =
            new EngineTestFixtures.RecordingMetaFlag("-y");

        TerminalMetaFlagControllerModule controller =
            new TerminalMetaFlagControllerModule();
        controller.placeMetaFlag(yes);

        ProcessingResult<Extraction> result = controller.extract(
            Collections.singletonList("-y"));

        assertTrue(result.getSuccess());
        assertEquals(1, result.getData().fetchApplications().size());
    }

    // TESTS — apply dispatch
    @Test
    public void testApplyWithNoApplicationsContinuesUnchanged() {
        TerminalMetaFlagControllerModule controller =
            new TerminalMetaFlagControllerModule();
        TerminalCommandInvocation invocation = invocation("deploy");

        ProcessingResult<TerminalMetaFlagOutcome> emptyList =
            controller.apply(Collections.<FlagApplication>emptyList(),
                invocation, emptyContext());
        assertTrue(emptyList.getSuccess());
        assertEquals(TerminalMetaFlagOutcome.Kind.CONTINUE,
            emptyList.getData().fetchKind());
        assertSame(invocation, emptyList.getData().fetchPatchedInvocation());

        ProcessingResult<TerminalMetaFlagOutcome> nullList =
            controller.apply(null, invocation, emptyContext());
        assertTrue(nullList.getSuccess());
        assertEquals(TerminalMetaFlagOutcome.Kind.CONTINUE,
            nullList.getData().fetchKind());
    }

    @Test
    public void testApplyRejectsNullInvocation() {
        TerminalMetaFlagControllerModule controller =
            new TerminalMetaFlagControllerModule();

        assertFalse(controller.apply(
            Collections.<FlagApplication>emptyList(),
            null, emptyContext()).getSuccess());
    }

    @Test
    public void testApplyAdoptsPatchedInvocationsInOrder() {
        // flag-one patches args {patched:"one"}; flag-two must observe
        // the PATCHED invocation (ordered replay, spec §3)
        EngineTestFixtures.RecordingMetaFlag flagOne =
            new EngineTestFixtures.RecordingMetaFlag("--one")
                .outcome(TerminalMetaFlagOutcome.continueOutcome(
                    new TerminalCommandInvocation(
                        "inv-1", "deploy",
                        EngineTestFixtures.arguments("patched", "one"),
                        false, "raw", "masked")));
        EngineTestFixtures.RecordingMetaFlag flagTwo =
            new EngineTestFixtures.RecordingMetaFlag("--two");

        TerminalMetaFlagControllerModule controller =
            new TerminalMetaFlagControllerModule();

        List<FlagApplication> applications = Arrays.asList(
            new FlagApplication(flagOne, Collections.<String>emptyList()),
            new FlagApplication(flagTwo, Collections.<String>emptyList()));

        ProcessingResult<TerminalMetaFlagOutcome> result =
            controller.apply(applications, invocation("deploy"), emptyContext());

        assertTrue(result.getSuccess());
        assertEquals(TerminalMetaFlagOutcome.Kind.CONTINUE,
            result.getData().fetchKind());
        assertEquals("one", result.getData().fetchPatchedInvocation()
            .fetchArguments().get("patched"));

        // flag-two saw the patched invocation, not the original
        List<TerminalCommandInvocation> seen = flagTwo.fetchSeenInvocations();
        assertEquals(1, seen.size());
        assertEquals("one", seen.get(0).fetchArguments().get("patched"));
    }

    @Test
    public void testApplyShowHelpShortCircuitsRemainingFlags() {
        EngineTestFixtures.RecordingMetaFlag help =
            new EngineTestFixtures.RecordingMetaFlag("--help")
                .outcome(TerminalMetaFlagOutcome.showHelp("HELP TEXT"));
        EngineTestFixtures.RecordingMetaFlag after =
            new EngineTestFixtures.RecordingMetaFlag("--after");

        TerminalMetaFlagControllerModule controller =
            new TerminalMetaFlagControllerModule();

        List<FlagApplication> applications = Arrays.asList(
            new FlagApplication(help, Collections.<String>emptyList()),
            new FlagApplication(after, Collections.<String>emptyList()));

        ProcessingResult<TerminalMetaFlagOutcome> result =
            controller.apply(applications, invocation("deploy"), emptyContext());

        assertTrue(result.getSuccess());
        assertEquals(TerminalMetaFlagOutcome.Kind.SHOW_HELP,
            result.getData().fetchKind());
        assertEquals("HELP TEXT", result.getData().fetchHelpText());
        // the flag after the short-circuit never ran
        assertTrue(after.fetchSeenInvocations().isEmpty());
    }

    @Test
    public void testApplyRejectShortCircuitsRemainingFlags() {
        EngineTestFixtures.RecordingMetaFlag reject =
            new EngineTestFixtures.RecordingMetaFlag("--bad")
                .outcome(TerminalMetaFlagOutcome.reject("bad usage"));
        EngineTestFixtures.RecordingMetaFlag after =
            new EngineTestFixtures.RecordingMetaFlag("--after");

        TerminalMetaFlagControllerModule controller =
            new TerminalMetaFlagControllerModule();

        List<FlagApplication> applications = Arrays.asList(
            new FlagApplication(reject, Collections.<String>emptyList()),
            new FlagApplication(after, Collections.<String>emptyList()));

        ProcessingResult<TerminalMetaFlagOutcome> result =
            controller.apply(applications, invocation("deploy"), emptyContext());

        assertTrue(result.getSuccess());
        assertEquals(TerminalMetaFlagOutcome.Kind.REJECT,
            result.getData().fetchKind());
        assertEquals("bad usage", result.getData().fetchMessage());
        assertTrue(after.fetchSeenInvocations().isEmpty());
    }

    @Test
    public void testApplyHonorsOutcomeDataOverSuccessFlag() {
        // the built-in --help returns an error-status ProcessingResult
        // that still carries a valid REJECT outcome — data wins
        EngineTestFixtures.RecordingMetaFlag errorStatusReject =
            new EngineTestFixtures.RecordingMetaFlag("--err") {
                @Override
                public ProcessingResult<TerminalMetaFlagOutcome> apply(
                    TerminalCommandInvocation invocation,
                    List<String> flagArguments,
                    TerminalMetaFlagContext context
                ) {
                    return ProcessingResult.error(
                        ProcessingResult.LogStatus.WARNING,
                        "error status",
                        TerminalMetaFlagOutcome.reject("rejected anyway"));
                }
            };

        TerminalMetaFlagControllerModule controller =
            new TerminalMetaFlagControllerModule();

        ProcessingResult<TerminalMetaFlagOutcome> result =
            controller.apply(
                Collections.singletonList(new FlagApplication(
                    errorStatusReject, Collections.<String>emptyList())),
                invocation("deploy"), emptyContext());

        assertTrue(result.getSuccess());
        assertEquals(TerminalMetaFlagOutcome.Kind.REJECT,
            result.getData().fetchKind());
    }

    @Test
    public void testApplyFailsWhenFlagReturnsNullOrNoOutcome() {
        TerminalMetaFlagControllerModule controller =
            new TerminalMetaFlagControllerModule();

        EngineTestFixtures.RecordingMetaFlag nullResult =
            new EngineTestFixtures.RecordingMetaFlag("--null-result")
                .returnNullResult(true);
        EngineTestFixtures.RecordingMetaFlag nullData =
            new EngineTestFixtures.RecordingMetaFlag("--null-data")
                .returnNullData(true);

        assertFalse(controller.apply(
            Collections.singletonList(new FlagApplication(
                nullResult, Collections.<String>emptyList())),
            invocation("deploy"), emptyContext()).getSuccess());

        assertFalse(controller.apply(
            Collections.singletonList(new FlagApplication(
                nullData, Collections.<String>emptyList())),
            invocation("deploy"), emptyContext()).getSuccess());
    }

    @Test
    public void testApplyFailsWhenFlagThrows() {
        TerminalMetaFlagControllerModule controller =
            new TerminalMetaFlagControllerModule();

        EngineTestFixtures.RecordingMetaFlag throwing =
            new EngineTestFixtures.RecordingMetaFlag("--throw")
                .throwOnApply(true);

        assertFalse(controller.apply(
            Collections.singletonList(new FlagApplication(
                throwing, Collections.<String>emptyList())),
            invocation("deploy"), emptyContext()).getSuccess());
    }

    @Test
    public void testApplySkipsNullApplicationsAndFlags() {
        TerminalMetaFlagControllerModule controller =
            new TerminalMetaFlagControllerModule();

        List<FlagApplication> applications = new ArrayList<>();
        applications.add(null);
        applications.add(new FlagApplication(null,
            Collections.<String>emptyList()));

        ProcessingResult<TerminalMetaFlagOutcome> result =
            controller.apply(applications, invocation("deploy"), emptyContext());

        assertTrue(result.getSuccess());
        assertEquals(TerminalMetaFlagOutcome.Kind.CONTINUE,
            result.getData().fetchKind());
    }
}
