package io.github.dp3510.core.terminal.engine.metaflags;
// java
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.interfaces.commands.LxTerminalMetaFlagInt;
import io.github.dp3510.core.terminal.engine.EngineTestFixtures;
import io.github.dp3510.core.terminal.invocation.TerminalCommandArgSpec;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.terminal.invocation.TerminalMetaFlagContext;
import io.github.dp3510.core.terminal.invocation.TerminalMetaFlagOutcome;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// hermetic coverage of the three built-in meta flags
// (engine-02): -y approval patching, --help docs rendering via the
// context terminal, and --change-args pair parsing/validation against
// declared arg specs — including the never-self-approves rule and the
// spec-unresolvable literal-name degradation.
public class CoreMetaFlagsTest {

    // CONSTRUCTORS
    public CoreMetaFlagsTest() {

    }

    // SUPPORT
    private static TerminalMetaFlagContext contextFor(
        EngineTestFixtures.FakeTerminal terminal
    ) {
        return new TerminalMetaFlagContext(terminal, null, null);
    }

    private static TerminalCommandInvocation invocation(
        String commandName,
        java.util.Map<String, String> arguments,
        boolean approved
    ) {
        return EngineTestFixtures.invocation(
            EngineTestFixtures.nextInvocationId(), commandName,
            arguments, approved);
    }

    private static EngineTestFixtures.FakeTerminal deployLikeTerminal() {
        TerminalCommandArgSpec name = EngineTestFixtures.argSpec(
            "name", Arrays.asList("-n"), false, false, false);
        TerminalCommandArgSpec value = EngineTestFixtures.argSpec(
            "value", Arrays.asList("-v"), false, false, true);

        TerminalCommandDocs docs = EngineTestFixtures.docs(
            "Deploy-like command.", Arrays.asList(name, value));

        return new EngineTestFixtures.FakeTerminal()
            .command("deploy", new EngineTestFixtures.FakeCommand(docs));
    }

    // TESTS — contract surface
    @Test
    public void testFlagContractMetadata() {
        LxTerminalMetaFlagInt yes = new YesApprovalMetaFlagModule();
        assertEquals(Collections.singletonList("-y"), yes.fetchMetaFlagTokens());
        assertEquals("-y", yes.fetchMetaFlagSyntax());
        assertFalse(yes.fetchMetaFlagTakesArguments());
        assertNotNull(yes.fetchMetaFlagDescription());

        LxTerminalMetaFlagInt help = new HelpMetaFlagModule();
        assertEquals(Collections.singletonList("--help"), help.fetchMetaFlagTokens());
        assertFalse(help.fetchMetaFlagTakesArguments());

        LxTerminalMetaFlagInt changeArgs = new ChangeArgsMetaFlagModule();
        assertEquals(Collections.singletonList("--change-args"), changeArgs.fetchMetaFlagTokens());
        assertTrue(changeArgs.fetchMetaFlagTakesArguments());
    }

    // TESTS — -y
    @Test
    public void testYesFlagPatchesApprovedWithoutMutatingOriginal() {
        YesApprovalMetaFlagModule flag = new YesApprovalMetaFlagModule();
        TerminalCommandInvocation original = invocation("deploy", null, false);

        ProcessingResult<TerminalMetaFlagOutcome> result = flag.apply(
            original, Collections.<String>emptyList(), contextFor(null));

        assertTrue(result.getSuccess());
        TerminalMetaFlagOutcome outcome = result.getData();
        assertEquals(TerminalMetaFlagOutcome.Kind.CONTINUE, outcome.fetchKind());

        TerminalCommandInvocation patched = outcome.fetchPatchedInvocation();
        assertNotNull(patched);
        assertTrue(patched.fetchApproved());
        // same identity fields carried over
        assertEquals(original.fetchInvocationId(), patched.fetchInvocationId());
        assertEquals(original.fetchCommandName(), patched.fetchCommandName());
        assertEquals(original.fetchArguments(), patched.fetchArguments());
        // the ORIGINAL immutable snapshot is never mutated (protocol §3)
        assertFalse(original.fetchApproved());
    }

    @Test
    public void testYesFlagToleratesNullInvocation() {
        YesApprovalMetaFlagModule flag = new YesApprovalMetaFlagModule();

        ProcessingResult<TerminalMetaFlagOutcome> result = flag.apply(
            null, Collections.<String>emptyList(), contextFor(null));

        assertTrue(result.getSuccess());
        assertEquals(TerminalMetaFlagOutcome.Kind.CONTINUE,
            result.getData().fetchKind());
        assertNull(result.getData().fetchPatchedInvocation());
    }

    // TESTS — --help
    @Test
    public void testHelpFlagRendersDocsThroughContextTerminal() {
        HelpMetaFlagModule flag = new HelpMetaFlagModule();
        TerminalCommandInvocation invocation = invocation("deploy", null, false);

        ProcessingResult<TerminalMetaFlagOutcome> result = flag.apply(
            invocation, Collections.<String>emptyList(),
            contextFor(deployLikeTerminal()));

        assertTrue(result.getSuccess());
        TerminalMetaFlagOutcome outcome = result.getData();
        assertEquals(TerminalMetaFlagOutcome.Kind.SHOW_HELP, outcome.fetchKind());
        String helpText = outcome.fetchHelpText();
        assertNotNull(helpText);
        assertTrue(helpText.contains("=== deploy ==="));
        assertTrue(helpText.contains("Deploy-like command."));
    }

    @Test
    public void testHelpFlagRejectsWithoutTerminalFacade() {
        HelpMetaFlagModule flag = new HelpMetaFlagModule();

        ProcessingResult<TerminalMetaFlagOutcome> result = flag.apply(
            invocation("deploy", null, false),
            Collections.<String>emptyList(), contextFor(null));

        // error-status result still carries a valid REJECT outcome
        assertFalse(result.getSuccess());
        assertEquals(TerminalMetaFlagOutcome.Kind.REJECT,
            result.getData().fetchKind());
    }

    @Test
    public void testHelpFlagRejectsBlankNameAndUnknownCommand() {
        HelpMetaFlagModule flag = new HelpMetaFlagModule();
        TerminalMetaFlagContext context = contextFor(deployLikeTerminal());

        ProcessingResult<TerminalMetaFlagOutcome> blank = flag.apply(
            invocation("", null, false),
            Collections.<String>emptyList(), context);
        assertEquals(TerminalMetaFlagOutcome.Kind.REJECT,
            blank.getData().fetchKind());

        ProcessingResult<TerminalMetaFlagOutcome> unknown = flag.apply(
            invocation("ghost", null, false),
            Collections.<String>emptyList(), context);
        assertEquals(TerminalMetaFlagOutcome.Kind.REJECT,
            unknown.getData().fetchKind());
        assertTrue(unknown.getData().fetchMessage().contains("ghost"));
    }

    @Test
    public void testHelpFlagRendersNoDocumentationNoticeForNullDocs() {
        HelpMetaFlagModule flag = new HelpMetaFlagModule();
        EngineTestFixtures.FakeTerminal terminal =
            new EngineTestFixtures.FakeTerminal()
                .command("bare", new EngineTestFixtures.FakeCommand(null));

        ProcessingResult<TerminalMetaFlagOutcome> result = flag.apply(
            invocation("bare", null, false),
            Collections.<String>emptyList(), contextFor(terminal));

        assertTrue(result.getSuccess());
        assertEquals(TerminalMetaFlagOutcome.Kind.SHOW_HELP,
            result.getData().fetchKind());
        assertTrue(result.getData().fetchHelpText()
            .contains("No documentation"));
    }

    // TESTS — --change-args
    @Test
    public void testChangeArgsEmptyTailIsDocumentedNoOp() {
        ChangeArgsMetaFlagModule flag = new ChangeArgsMetaFlagModule();
        TerminalCommandInvocation original =
            invocation("deploy", EngineTestFixtures.arguments("name", "web"), false);

        ProcessingResult<TerminalMetaFlagOutcome> result = flag.apply(
            original, Collections.<String>emptyList(),
            contextFor(deployLikeTerminal()));

        assertTrue(result.getSuccess());
        assertEquals(TerminalMetaFlagOutcome.Kind.CONTINUE,
            result.getData().fetchKind());
        assertNull(result.getData().fetchPatchedInvocation());
    }

    @Test
    public void testChangeArgsRejectsNullInvocationWithPairs() {
        ChangeArgsMetaFlagModule flag = new ChangeArgsMetaFlagModule();

        ProcessingResult<TerminalMetaFlagOutcome> result = flag.apply(
            null, Arrays.asList("--name", "x"), contextFor(null));

        assertEquals(TerminalMetaFlagOutcome.Kind.REJECT,
            result.getData().fetchKind());
    }

    @Test
    public void testChangeArgsPatchesPairsInAllForms() {
        ChangeArgsMetaFlagModule flag = new ChangeArgsMetaFlagModule();
        TerminalCommandInvocation original = invocation("deploy",
            EngineTestFixtures.arguments("name", "web"), false);

        ProcessingResult<TerminalMetaFlagOutcome> result = flag.apply(
            original,
            Arrays.asList("--name", "patched", "--value=sec1", "-v", "sec2"),
            contextFor(deployLikeTerminal()));

        assertTrue(result.getSuccess());
        TerminalMetaFlagOutcome outcome = result.getData();
        assertEquals(TerminalMetaFlagOutcome.Kind.CONTINUE, outcome.fetchKind());

        TerminalCommandInvocation patched = outcome.fetchPatchedInvocation();
        assertNotNull(patched);
        // --name value, --value=value and -v value all resolve through
        // the declared specs/aliases to canonical names
        assertEquals("patched", patched.fetchArguments().get("name"));
        assertEquals("sec2", patched.fetchArguments().get("value"));
        // never self-approves: approved copied UNCHANGED
        assertFalse(patched.fetchApproved());
        assertEquals(original.fetchInvocationId(), patched.fetchInvocationId());
        // original untouched
        assertEquals("web", original.fetchArguments().get("name"));
    }

    @Test
    public void testChangeArgsPreservesApprovedFlagUnchanged() {
        ChangeArgsMetaFlagModule flag = new ChangeArgsMetaFlagModule();
        TerminalCommandInvocation approved = invocation("deploy", null, true);

        ProcessingResult<TerminalMetaFlagOutcome> result = flag.apply(
            approved, Arrays.asList("--name", "x"),
            contextFor(deployLikeTerminal()));

        assertTrue(result.getSuccess());
        // approved stays TRUE — the flag copies it verbatim, it neither
        // grants nor revokes approval
        assertTrue(result.getData().fetchPatchedInvocation().fetchApproved());
    }

    @Test
    public void testChangeArgsRejectsUndeclaredMissingAndBareTokens() {
        ChangeArgsMetaFlagModule flag = new ChangeArgsMetaFlagModule();
        TerminalCommandInvocation original = invocation("deploy", null, false);
        TerminalMetaFlagContext context = contextFor(deployLikeTerminal());

        ProcessingResult<TerminalMetaFlagOutcome> undeclared = flag.apply(
            original, Arrays.asList("--bogus", "x"), context);
        assertEquals(TerminalMetaFlagOutcome.Kind.REJECT,
            undeclared.getData().fetchKind());

        ProcessingResult<TerminalMetaFlagOutcome> missingValue = flag.apply(
            original, Collections.singletonList("--name"), context);
        assertEquals(TerminalMetaFlagOutcome.Kind.REJECT,
            missingValue.getData().fetchKind());

        ProcessingResult<TerminalMetaFlagOutcome> bareToken = flag.apply(
            original, Arrays.asList("--name", "x", "stray"), context);
        assertEquals(TerminalMetaFlagOutcome.Kind.REJECT,
            bareToken.getData().fetchKind());
    }

    @Test
    public void testChangeArgsDegradesToLiteralNamesWithoutSpecs() {
        ChangeArgsMetaFlagModule flag = new ChangeArgsMetaFlagModule();
        // no terminal facade → arg specs unresolvable → literal
        // dash-stripped keys; downstream validation still guards
        TerminalCommandInvocation original =
            invocation("ghost", null, false);

        ProcessingResult<TerminalMetaFlagOutcome> result = flag.apply(
            original, Arrays.asList("--foo", "bar"), contextFor(null));

        assertTrue(result.getSuccess());
        assertEquals(TerminalMetaFlagOutcome.Kind.CONTINUE,
            result.getData().fetchKind());
        assertEquals("bar", result.getData().fetchPatchedInvocation()
            .fetchArguments().get("foo"));
    }
}
