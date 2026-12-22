package io.github.dp3510.core.terminal.tools;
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
import org.junit.jupiter.api.function.Executable;
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.TerminalConfigurationsModule;
import io.github.dp3510.core.terminal.engine.EngineTestFixtures;
import io.github.dp3510.core.terminal.invocation.TerminalCommandArgSpec;
import io.github.dp3510.core.terminal.invocation.TerminalCompletionCandidate;
import io.github.dp3510.core.terminal.invocation.TerminalCompletionContext;
import io.github.dp3510.core.terminal.invocation.TerminalCompletionResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// hermetic coverage of TerminalCompletionProviderModule (line-editor.md
// §2.1): context detection (COMMAND_NAME / ARGUMENT / CHAIN_COMMAND /
// NONE), whitespace tokenization mirroring the engine grammar, meta-flag
// prefix/tail handling, $-sigil + case-insensitive prefix matching,
// declared-arg + meta-flag candidate sources, and the
// TERMINAL_COMPLETION_MAX_CANDIDATES provider-side bound.
public class TerminalCompletionProviderModuleTest {

    private TerminalConfigurationsModule previousConfigurationsModule;

    // CONSTRUCTORS
    public TerminalCompletionProviderModuleTest() {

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
        int maxCandidates
    ) {
        TerminalConfigurationsModule configurations =
            new TerminalConfigurationsModule(
                100, 8, maxCandidates, 100,
                16, 64, 3, 300000, 64);

        if (this.previousConfigurationsModule == null)
            assertTrue(ModuleManager.addModule(
                TerminalConfigurationsModule.class, configurations));
        else
            assertTrue(ModuleManager.replaceModule(
                TerminalConfigurationsModule.class, configurations));
    }

    private static EngineTestFixtures.FakeTerminal terminalWithCommands(
        String... nameAndDocsPairs
    ) {
        // nameAndDocsPairs alternates command name / short description;
        // a null description yields a command with no docs
        EngineTestFixtures.FakeTerminal terminal =
            new EngineTestFixtures.FakeTerminal();

        for (int i = 0; i + 1 < nameAndDocsPairs.length; i += 2) {
            String description = nameAndDocsPairs[i + 1];

            EngineTestFixtures.FakeCommand command =
                description == null
                    ? new EngineTestFixtures.FakeCommand()
                    : new EngineTestFixtures.FakeCommand(
                        EngineTestFixtures.docs(description, null));

            terminal.command(nameAndDocsPairs[i], command);
        }

        return terminal;
    }

    private static EngineTestFixtures.FakeTerminal coreFlagsTerminal(
    ) {
        return new EngineTestFixtures.FakeTerminal().metaFlags(Arrays.asList(
            new EngineTestFixtures.RecordingMetaFlag("-y"),
            new EngineTestFixtures.RecordingMetaFlag("--help"),
            new EngineTestFixtures.RecordingMetaFlag("--opt"),
            new EngineTestFixtures.RecordingMetaFlag("--change-args", true)));
    }

    private static List<String> insertTexts(
        TerminalCompletionResult result
    ) {
        List<String> texts = new ArrayList<>();

        for (TerminalCompletionCandidate candidate : result.fetchCandidates())
            texts.add(candidate.fetchInsertText());

        return texts;
    }

    private static TerminalCompletionCandidate candidate(
        String insertText
    ) {
        return TerminalCompletionCandidate.of(insertText);
    }

    // TESTS — degenerate inputs
    @Test
    public void testNullTerminalYieldsNoneContext() {
        TerminalCompletionProviderModule provider =
            new TerminalCompletionProviderModule(null);

        ProcessingResult<TerminalCompletionResult> result =
            provider.fetchCandidates("help", 4);

        assertTrue(result.getSuccess());
        assertEquals(TerminalCompletionContext.NONE, result.getData().fetchContext());
        assertTrue(result.getData().fetchCandidates().isEmpty());
    }

    @Test
    public void testNullAndEmptyPrefixYieldCommandNameContext() {
        TerminalCompletionProviderModule provider =
            new TerminalCompletionProviderModule(terminalWithCommands(
                "help", "Shows help", "ping", "Pings"));

        ProcessingResult<TerminalCompletionResult> nullPrefix =
            provider.fetchCandidates(null, -1);
        assertTrue(nullPrefix.getSuccess());
        assertEquals(TerminalCompletionContext.COMMAND_NAME,
            nullPrefix.getData().fetchContext());
        assertEquals(Arrays.asList("help", "ping"),
            insertTexts(nullPrefix.getData()));

        ProcessingResult<TerminalCompletionResult> emptyPrefix =
            provider.fetchCandidates("", 0);
        assertEquals(TerminalCompletionContext.COMMAND_NAME,
            emptyPrefix.getData().fetchContext());
        assertEquals(Arrays.asList("help", "ping"),
            insertTexts(emptyPrefix.getData()));
    }

    // TESTS — COMMAND_NAME context: prefix matching rules
    @Test
    public void testCommandNameContextPrefixCaseAndSigilMatching() {
        TerminalCompletionProviderModule provider =
            new TerminalCompletionProviderModule(terminalWithCommands(
                "help", "Shows help", "env-var", "Edits env", "ping", "Pings"));

        // partial token
        assertEquals(Arrays.asList("help"), insertTexts(
            provider.fetchCandidates("he", 2).getData()));

        // case-insensitive (the parser normalizes case)
        assertEquals(Arrays.asList("help"), insertTexts(
            provider.fetchCandidates("HE", 2).getData()));

        // a single leading '$' sigil is ignored (cosmetic alias)
        assertEquals(Arrays.asList("help"), insertTexts(
            provider.fetchCandidates("$he", 3).getData()));

        // no match still reports COMMAND_NAME with an empty list
        ProcessingResult<TerminalCompletionResult> noMatch =
            provider.fetchCandidates("zzz", 3);
        assertEquals(TerminalCompletionContext.COMMAND_NAME,
            noMatch.getData().fetchContext());
        assertTrue(noMatch.getData().fetchCandidates().isEmpty());
    }

    @Test
    public void testCursorOffsetIsHonoredDefensively() {
        TerminalCompletionProviderModule provider =
            new TerminalCompletionProviderModule(terminalWithCommands(
                "help", "Shows help", "ping", "Pings"));

        // cursorOffset=2 truncates "help" to "he" before tokenizing
        ProcessingResult<TerminalCompletionResult> result =
            provider.fetchCandidates("help", 2);

        assertEquals(Arrays.asList("help"), insertTexts(result.getData()));
    }

    @Test
    public void testCommandNameCandidatesCarryDocsAndAppendSpace() {
        TerminalCompletionProviderModule provider =
            new TerminalCompletionProviderModule(terminalWithCommands(
                "help", "Shows help", "ping", null));

        TerminalCompletionResult result =
            provider.fetchCandidates("", 0).getData();

        assertEquals(2, result.fetchCandidates().size());

        TerminalCompletionCandidate help = result.fetchCandidates().get(0);
        assertEquals("help", help.fetchInsertText());
        assertEquals("Shows help", help.fetchDisplayText());
        assertTrue(help.fetchAppendSpace());

        // a command without docs still completes, without a description
        TerminalCompletionCandidate ping = result.fetchCandidates().get(1);
        assertEquals("ping", ping.fetchInsertText());
        assertNull(ping.fetchDisplayText());
        assertTrue(ping.fetchAppendSpace());
    }

    // TESTS — ARGUMENT context
    @Test
    public void testArgumentContextListsArgFlagsAndMetaFlags() {
        List<TerminalCommandArgSpec> argSpecs = Arrays.asList(
            EngineTestFixtures.argSpec(
                "name", Arrays.asList("-n"), false, true, false),
            EngineTestFixtures.argSpec(
                "value", Collections.<String>emptyList(), false, false, false));

        EngineTestFixtures.FakeTerminal terminal = coreFlagsTerminal()
            .command("env-var", new EngineTestFixtures.FakeCommand(
                EngineTestFixtures.docs("Edits env vars", argSpecs)));

        TerminalCompletionProviderModule provider =
            new TerminalCompletionProviderModule(terminal);

        ProcessingResult<TerminalCompletionResult> result =
            provider.fetchCandidates("env-var ", 8);

        assertTrue(result.getSuccess());
        assertEquals(TerminalCompletionContext.ARGUMENT,
            result.getData().fetchContext());

        // declared order: --name, -n, --value, then meta-flag tokens
        assertEquals(
            Arrays.asList("--name", "-n", "--value", "-y", "--help", "--opt", "--change-args"),
            insertTexts(result.getData()));

        // value-taking flags append a space; -y/--help/--opt do not
        List<TerminalCompletionCandidate> candidates =
            result.getData().fetchCandidates();
        assertTrue(candidates.get(0).fetchAppendSpace());
        assertFalse(candidates.get(3).fetchAppendSpace());
        assertFalse(candidates.get(5).fetchAppendSpace());
        assertTrue(candidates.get(6).fetchAppendSpace());

        // arg descriptions flow into the display column
        assertEquals("Description of name", candidates.get(0).fetchDisplayText());
        assertEquals("Recording test meta flag.", candidates.get(3).fetchDisplayText());
    }

    @Test
    public void testArgumentContextPrefixFiltersCandidates() {
        List<TerminalCommandArgSpec> argSpecs = Collections.singletonList(
            EngineTestFixtures.argSpec(
                "name", Arrays.asList("-n"), false, true, false));

        EngineTestFixtures.FakeTerminal terminal = coreFlagsTerminal()
            .command("env-var", new EngineTestFixtures.FakeCommand(
                EngineTestFixtures.docs("Edits env vars", argSpecs)));

        TerminalCompletionProviderModule provider =
            new TerminalCompletionProviderModule(terminal);

        assertEquals(Collections.singletonList("--name"), insertTexts(
            provider.fetchCandidates("env-var --n", 11).getData()));

        // argument VALUES are never completed (A-editor-2): a partial
        // value token matches no flag candidate
        ProcessingResult<TerminalCompletionResult> valueResult =
            provider.fetchCandidates("env-var --name F", 16);
        assertEquals(TerminalCompletionContext.ARGUMENT,
            valueResult.getData().fetchContext());
        assertTrue(valueResult.getData().fetchCandidates().isEmpty());
    }

    @Test
    public void testUnresolvableCommandYieldsNoneContext() {
        TerminalCompletionProviderModule provider =
            new TerminalCompletionProviderModule(coreFlagsTerminal()
                .command("help", new EngineTestFixtures.FakeCommand()));

        ProcessingResult<TerminalCompletionResult> result =
            provider.fetchCandidates("bogus --", 8);

        assertEquals(TerminalCompletionContext.NONE, result.getData().fetchContext());
        assertTrue(result.getData().fetchCandidates().isEmpty());
    }

    // TESTS — CHAIN_COMMAND context
    @Test
    public void testChainCommandContextAfterOperators() {
        TerminalCompletionProviderModule provider =
            new TerminalCompletionProviderModule(terminalWithCommands(
                "deploy", "Deploys", "help", "Shows help", "ping", "Pings"));

        // first segment is COMMAND_NAME; after && the context flips
        assertEquals(TerminalCompletionContext.COMMAND_NAME,
            provider.fetchCandidates("ping", 4).getData().fetchContext());
        assertEquals(TerminalCompletionContext.CHAIN_COMMAND,
            provider.fetchCandidates("ping && ", 8).getData().fetchContext());
        assertEquals(
            Arrays.asList("deploy", "help", "ping"),
            insertTexts(provider.fetchCandidates("ping && ", 8).getData()));

        // &&* is atomic like && and the last operator wins
        assertEquals(TerminalCompletionContext.CHAIN_COMMAND,
            provider.fetchCandidates("ping &&* de", 11).getData().fetchContext());
        assertEquals(Collections.singletonList("deploy"), insertTexts(
            provider.fetchCandidates("ping &&* de", 11).getData()));

        assertEquals(TerminalCompletionContext.CHAIN_COMMAND,
            provider.fetchCandidates("ping && deploy && ", 18).getData().fetchContext());
    }

    @Test
    public void testChainWithUnresolvableCommandYieldsNone() {
        TerminalCompletionProviderModule provider =
            new TerminalCompletionProviderModule(terminalWithCommands(
                "help", "Shows help", "ping", "Pings"));

        ProcessingResult<TerminalCompletionResult> result =
            provider.fetchCandidates("ping && bogus ", 14);

        assertEquals(TerminalCompletionContext.NONE, result.getData().fetchContext());
        assertTrue(result.getData().fetchCandidates().isEmpty());
    }

    // TESTS — meta-flag prefix handling in the command-name scan
    @Test
    public void testMetaFlagBeforeCommandNameKeepsCommandContext() {
        TerminalCompletionProviderModule provider =
            new TerminalCompletionProviderModule(coreFlagsTerminal()
                .command("env-var", new EngineTestFixtures.FakeCommand())
                .command("help", new EngineTestFixtures.FakeCommand()));

        // a bare meta flag is skipped; the current token is still the
        // command-name position
        ProcessingResult<TerminalCompletionResult> flagOnly =
            provider.fetchCandidates("-y ", 3);
        assertEquals(TerminalCompletionContext.COMMAND_NAME,
            flagOnly.getData().fetchContext());
        assertEquals(Arrays.asList("env-var", "help"),
            insertTexts(flagOnly.getData()));

        // a takes-arguments meta flag swallows its tail so tail tokens
        // are never mistaken for the command name
        ProcessingResult<TerminalCompletionResult> tailSwallowed =
            provider.fetchCandidates("--change-args foo ", 19);
        assertEquals(TerminalCompletionContext.COMMAND_NAME,
            tailSwallowed.getData().fetchContext());
        assertEquals(Arrays.asList("env-var", "help"),
            insertTexts(tailSwallowed.getData()));

        // meta flag + partial command token still completes names
        assertEquals(Collections.singletonList("env-var"), insertTexts(
            provider.fetchCandidates("-y env", 6).getData()));
    }

    // TESTS — caps and failure paths
    @Test
    public void testMaxCandidatesCapIsHonored() {
        installConfigurations(3);

        EngineTestFixtures.FakeTerminal terminal =
            new EngineTestFixtures.FakeTerminal();
        for (String name : Arrays.asList("deploy", "env-var", "help", "ping", "version"))
            terminal.command(name, new EngineTestFixtures.FakeCommand());

        TerminalCompletionProviderModule provider =
            new TerminalCompletionProviderModule(terminal);

        ProcessingResult<TerminalCompletionResult> result =
            provider.fetchCandidates("", 0);

        // sorted registry order, truncated at the configured bound
        assertEquals(Arrays.asList("deploy", "env-var", "help"),
            insertTexts(result.getData()));
    }

    @Test
    public void testAbsentModuleDefaultsTo64Candidates() {
        // guarantee the absent-module path regardless of ambient
        // registrations; @AfterEach restores the previous module
        ModuleManager.removeModule(TerminalConfigurationsModule.class);

        EngineTestFixtures.FakeTerminal terminal =
            new EngineTestFixtures.FakeTerminal();

        for (int i = 0; i < 70; i++) {
            String name = String.format("cmd-%02d", i);
            terminal.command(name, new EngineTestFixtures.FakeCommand());
        }

        TerminalCompletionProviderModule provider =
            new TerminalCompletionProviderModule(terminal);

        assertEquals(64,
            provider.fetchCandidates("", 0).getData().fetchCandidates().size());
    }

    @Test
    public void testThrowingRegistryYieldsNoneContext() {
        EngineTestFixtures.FakeTerminal terminal =
            new EngineTestFixtures.FakeTerminal() {
                @Override
                public List<String> fetchCommandNames() {
                    throw new IllegalStateException("Injected registry failure.");
                }
            };

        terminal.command("help", new EngineTestFixtures.FakeCommand());

        ProcessingResult<TerminalCompletionResult> result =
            new TerminalCompletionProviderModule(terminal)
                .fetchCandidates("", 0);

        assertTrue(result.getSuccess());
        assertEquals(TerminalCompletionContext.NONE, result.getData().fetchContext());
        assertTrue(result.getData().fetchCandidates().isEmpty());
    }

    // TESTS — result DTO immutability
    @Test
    public void testCompletionResultIsImmutableAndNullTolerant() {
        TerminalCompletionResult result = TerminalCompletionResult.of(
            TerminalCompletionContext.COMMAND_NAME,
            Arrays.asList(candidate("help"), null, candidate("ping")));

        assertEquals(TerminalCompletionContext.COMMAND_NAME, result.fetchContext());
        // null candidates are dropped on copy
        assertEquals(2, result.fetchCandidates().size());

        assertThrows(UnsupportedOperationException.class, new Executable() {
            @Override
            public void execute() {
                result.fetchCandidates().add(candidate("extra"));
            }
        });

        TerminalCompletionResult nullContext =
            new TerminalCompletionResult(null, null);
        assertEquals(TerminalCompletionContext.NONE, nullContext.fetchContext());
        assertTrue(nullContext.fetchCandidates().isEmpty());

        assertEquals(TerminalCompletionContext.NONE,
            TerminalCompletionResult.none().fetchContext());
        assertTrue(TerminalCompletionResult.none().fetchCandidates().isEmpty());
    }
}
