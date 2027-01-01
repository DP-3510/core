package io.github.dp3510.core.terminal.invocation;
// java
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// test-01 (contract-03 absorbed): contract-level coverage for the
// terminal command DTOs and the LxCommandInt default-method surface —
// immutability/copy-on-construct, EMPTY sentinel, maskedSegment vs
// rawSegment, maskedLine chain rendering, docs group/sensitive
// semantics, meta-flag outcome/context DTOs, and the default
// interrupt()/fetchInteractiveInput()/fetchCommandDocs()/
// fetchCommandLayer()/execute()
// bridges. Hermetic: no TerminalModule, no ModuleManager state.
public class TerminalCommandContractTest {

    // =====================================================================
    // TerminalCommandInvocation
    // =====================================================================

    @Test
    public void testEmptyInvocationConstantContract() {
        assertNotNull(TerminalCommandInvocation.EMPTY);
        assertEquals("programmatic", TerminalCommandInvocation.EMPTY.fetchInvocationId());
        assertEquals("", TerminalCommandInvocation.EMPTY.fetchCommandName());
        assertNotNull(TerminalCommandInvocation.EMPTY.fetchArguments());
        assertTrue(TerminalCommandInvocation.EMPTY.fetchArguments().isEmpty());
        assertFalse(TerminalCommandInvocation.EMPTY.fetchApproved());
        assertEquals("", TerminalCommandInvocation.EMPTY.fetchRawSegment());
        assertEquals("", TerminalCommandInvocation.EMPTY.fetchMaskedSegment());
    }

    @Test
    public void testInvocationCopiesArgumentsAndStaysImmutable() {
        Map<String, String> source = new LinkedHashMap<>();
        source.put("first", "one");
        source.put("second", "two");

        TerminalCommandInvocation invocation = new TerminalCommandInvocation(
            "inv-1",
            "probe-command",
            source,
            true,
            "probe-command --first one --second two",
            "probe-command --first *** --second two"
        );

        // post-construction mutation of the source map must not leak in
        source.put("injected", "late");
        source.put("first", "mutated");

        Map<String, String> arguments = invocation.fetchArguments();
        assertEquals(2, arguments.size());
        assertEquals("one", arguments.get("first"));
        assertNull(arguments.get("injected"));

        // the exposed map is an unmodifiable snapshot
        assertThrows(UnsupportedOperationException.class,
            () -> arguments.put("blocked", "value"));

        // declaration order is preserved (LinkedHashMap semantics)
        List<String> keys = new ArrayList<>(arguments.keySet());
        assertEquals(Arrays.asList("first", "second"), keys);

        assertEquals("inv-1", invocation.fetchInvocationId());
        assertEquals("probe-command", invocation.fetchCommandName());
        assertTrue(invocation.fetchApproved());
        assertEquals("probe-command --first one --second two", invocation.fetchRawSegment());
        assertEquals("probe-command --first *** --second two", invocation.fetchMaskedSegment());
    }

    @Test
    public void testInvocationNullArgumentsBecomeEmptyMap() {
        TerminalCommandInvocation invocation = new TerminalCommandInvocation(
            "inv-null-args",
            "probe-command",
            null,
            false,
            "probe-command"
        );

        assertNotNull(invocation.fetchArguments());
        assertTrue(invocation.fetchArguments().isEmpty());
    }

    @Test
    public void testInvocationMaskedSegmentDefaultsToRawSegment() {
        TerminalCommandInvocation invocation = new TerminalCommandInvocation(
            "inv-5-arg",
            "probe-command",
            null,
            false,
            "probe-command raw"
        );

        // the 5-arg convenience constructor defaults maskedSegment to rawSegment
        assertEquals("probe-command raw", invocation.fetchMaskedSegment());
        assertEquals(invocation.fetchRawSegment(), invocation.fetchMaskedSegment());
    }

    // =====================================================================
    // TerminalCommandSegment / TerminalCommandChain
    // =====================================================================

    @Test
    public void testSegmentNullInvocationAndGateDegrade() {
        TerminalCommandSegment segment = new TerminalCommandSegment(null, null);

        // null invocation degrades to EMPTY, null gate to FIRST — logged,
        // never thrown
        assertSame(TerminalCommandInvocation.EMPTY, segment.fetchInvocation());
        assertEquals(ChainGate.FIRST, segment.fetchGate());
    }

    @Test
    public void testChainMaskedLineJoinsSegmentsWithGateTokens() {
        TerminalCommandChain chain = new TerminalCommandChain(Arrays.asList(
            new TerminalCommandSegment(
                invocation("seg-1", "alpha-command", "alpha-command --secret ***"),
                ChainGate.FIRST
            ),
            new TerminalCommandSegment(
                invocation("seg-2", "beta-command", "beta-command"),
                ChainGate.ON_SUCCESS
            ),
            new TerminalCommandSegment(
                invocation("seg-3", "gamma-command", "gamma-command --token ***"),
                ChainGate.ALWAYS
            )
        ));

        // maskedLine re-renders EVERY segment's maskedSegment joined by
        // its gate token — a secret in a later segment cannot leak
        // (C2r2-2)
        assertEquals(
            "alpha-command --secret *** && beta-command &&* gamma-command --token ***",
            chain.maskedLine()
        );

        assertEquals(3, chain.fetchSegments().size());
    }

    @Test
    public void testChainMaskedLineToleratesParserInvariantViolations() {
        // a FIRST gate on a non-first segment renders as a plain space
        // separator (parser invariant violation, tolerated per javadoc)
        TerminalCommandChain chain = new TerminalCommandChain(Arrays.asList(
            new TerminalCommandSegment(
                invocation("seg-1", "alpha-command", "alpha"),
                ChainGate.FIRST
            ),
            new TerminalCommandSegment(
                invocation("seg-2", "beta-command", "beta"),
                ChainGate.FIRST
            )
        ));

        assertEquals("alpha beta", chain.maskedLine());
    }

    @Test
    public void testChainNullAndEmptySegmentsTolerated() {
        assertEquals("", new TerminalCommandChain(null).maskedLine());
        assertTrue(new TerminalCommandChain(null).fetchSegments().isEmpty());

        List<TerminalCommandSegment> segments = new ArrayList<>();
        segments.add(new TerminalCommandSegment(
            invocation("seg-1", "alpha-command", "alpha"),
            ChainGate.FIRST
        ));
        segments.add(null);

        TerminalCommandChain chain = new TerminalCommandChain(segments);

        // the null element is skipped in rendering
        assertEquals("alpha", chain.maskedLine());
        assertEquals(2, chain.fetchSegments().size());
    }

    @Test
    public void testChainSegmentsAreImmutableSnapshot() {
        List<TerminalCommandSegment> segments = new ArrayList<>();
        segments.add(new TerminalCommandSegment(
            invocation("seg-1", "alpha-command", "alpha"),
            ChainGate.FIRST
        ));

        TerminalCommandChain chain = new TerminalCommandChain(segments);

        // mutating the source list must not leak into the chain
        segments.add(new TerminalCommandSegment(
            invocation("seg-2", "beta-command", "beta"),
            ChainGate.ON_SUCCESS
        ));
        assertEquals(1, chain.fetchSegments().size());
        assertEquals("alpha", chain.maskedLine());

        // the exposed list is unmodifiable
        assertThrows(UnsupportedOperationException.class,
            () -> chain.fetchSegments().add(new TerminalCommandSegment(null, null)));
    }

    // =====================================================================
    // TerminalCommandDocs / TerminalCommandArgSpec
    // =====================================================================

    @Test
    public void testDocsEmptyFactoryDefaults() {
        TerminalCommandDocs docs = TerminalCommandDocs.empty("Short description");

        assertEquals(TerminalCommandDocs.DEFAULT_GROUP, docs.fetchGroup());
        assertEquals("Application", docs.fetchGroup());
        assertEquals("Short description", docs.fetchShortDescription());
        assertNull(docs.fetchLongDescription());
        assertNotNull(docs.fetchArgs());
        assertTrue(docs.fetchArgs().isEmpty());
        assertNotNull(docs.fetchExamples());
        assertTrue(docs.fetchExamples().isEmpty());
        assertNotNull(docs.fetchNotes());
        assertTrue(docs.fetchNotes().isEmpty());
    }

    @Test
    public void testDocsGroupAndListSemantics() {
        TerminalCommandArgSpec arg = new TerminalCommandArgSpec(
            "value", null, false, true, true, "a value", "--value x"
        );
        List<TerminalCommandArgSpec> args = new ArrayList<>();
        args.add(arg);
        List<String> examples = new ArrayList<>();
        examples.add("probe-command --value example");
        List<String> notes = new ArrayList<>();
        notes.add("a note");

        TerminalCommandDocs docs = TerminalCommandDocs.of(
            "Status",
            "Grouped command",
            "Long description",
            args,
            examples,
            notes
        );

        // explicit group is preserved verbatim
        assertEquals("Status", docs.fetchGroup());
        assertEquals("Grouped command", docs.fetchShortDescription());
        assertEquals("Long description", docs.fetchLongDescription());
        assertEquals(1, docs.fetchArgs().size());
        assertSame(arg, docs.fetchArgs().get(0));
        assertEquals(1, docs.fetchExamples().size());
        assertEquals("probe-command --value example", docs.fetchExamples().get(0));
        assertEquals(1, docs.fetchNotes().size());
        assertEquals("a note", docs.fetchNotes().get(0));

        // mutating the source lists must not leak into the docs
        args.clear();
        examples.clear();
        assertEquals(1, docs.fetchArgs().size());
        assertEquals(1, docs.fetchExamples().size());

        // exposed lists are unmodifiable
        assertThrows(UnsupportedOperationException.class,
            () -> docs.fetchArgs().clear());
        assertThrows(UnsupportedOperationException.class,
            () -> docs.fetchExamples().clear());
        assertThrows(UnsupportedOperationException.class,
            () -> docs.fetchNotes().clear());
    }

    @Test
    public void testDocsNullGroupResolvesToDefault() {
        TerminalCommandDocs docs = TerminalCommandDocs.of(
            null, "desc", null, null, null, null
        );

        assertEquals(TerminalCommandDocs.DEFAULT_GROUP, docs.fetchGroup());
        assertNotNull(docs.fetchArgs());
        assertTrue(docs.fetchArgs().isEmpty());
    }

    @Test
    public void testArgSpecCopiesAliasesAndExposesFlags() {
        List<String> aliases = new ArrayList<>();
        aliases.add("-v");
        aliases.add("--value");

        TerminalCommandArgSpec spec = new TerminalCommandArgSpec(
            "value",
            aliases,
            true,
            false,
            true,
            "the value",
            "--value example"
        );

        assertEquals("value", spec.fetchName());
        assertEquals(Arrays.asList("-v", "--value"), spec.fetchAliases());
        assertTrue(spec.fetchRequired());
        assertFalse(spec.fetchPositional());
        // contract-04 sensitive flag: marks args whose VALUES must be
        // masked in approval rendering, --change-args echoes, --help
        // examples and the session-capture maskedSegment
        assertTrue(spec.fetchSensitive());
        assertEquals("the value", spec.fetchDescription());
        assertEquals("--value example", spec.fetchExample());

        // mutating the source list must not leak in
        aliases.add("--injected");
        assertEquals(2, spec.fetchAliases().size());

        // exposed aliases are unmodifiable
        assertThrows(UnsupportedOperationException.class,
            () -> spec.fetchAliases().add("--blocked"));
    }

    @Test
    public void testArgSpecNullAliasesBecomeEmptyList() {
        TerminalCommandArgSpec spec = new TerminalCommandArgSpec(
            "plain", null, false, true, false, null, null
        );

        assertNotNull(spec.fetchAliases());
        assertTrue(spec.fetchAliases().isEmpty());
        assertFalse(spec.fetchRequired());
        assertTrue(spec.fetchPositional());
        assertFalse(spec.fetchSensitive());
        assertNull(spec.fetchDescription());
        assertNull(spec.fetchExample());
    }

    // =====================================================================
    // LxCommandInt default methods (contract-01 surface)
    // =====================================================================

    @Test
    public void testDefaultInterruptIsSuccessNoOp() {
        LxCommandInt command = new DefaultContractProbeCommand();

        ProcessingResult<Boolean> result = command.interrupt();

        assertNotNull(result);
        assertTrue(result.getSuccess());
        assertEquals(Boolean.TRUE, result.getData());
    }

    @Test
    public void testDefaultFetchInteractiveInputIsFalse() {
        // release-2.0.0 S4 ruling: the default flipped true -> false.
        // Interactive commands MUST now opt in with an explicit
        // fetchInteractiveInput()=true override — an unreviewed
        // implementation can no longer silently occupy the single
        // interactive-input slot.
        LxCommandInt command = new DefaultContractProbeCommand();

        assertFalse(command.fetchInteractiveInput());
    }

    @Test
    public void testExplicitFetchInteractiveInputTrueIsHonored() {
        // the opt-in path interactive commands rely on
        LxCommandInt command = new LxCommandInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                TerminalCommandInvocation invocation
            ) {
                return ProcessingResult.success(LogStatus.MESSAGE, "ok", true);
            }

            @Override
            public boolean fetchInteractiveInput() {
                return true;
            }
        };

        assertTrue(command.fetchInteractiveInput());
    }

    @Test
    public void testDefaultFetchCommandDocsUsesSimpleName() {
        LxCommandInt command = new DefaultContractProbeCommand();

        TerminalCommandDocs docs = command.fetchCommandDocs();

        assertNotNull(docs);
        assertEquals("DefaultContractProbeCommand", docs.fetchShortDescription());
        assertNotNull(docs.fetchArgs());
        assertTrue(docs.fetchArgs().isEmpty());
        assertEquals(TerminalCommandDocs.DEFAULT_GROUP, docs.fetchGroup());
    }

    @Test
    public void testDefaultFetchCommandLayerIsNull() {
        // layer-colored-output s05a: the declared-layer seam defaults
        // to null so every existing command keeps the honest
        // package-inference path in LayerOutput.resolveCommand —
        // declaring is opt-in for commands generic resolution
        // mislabels
        LxCommandInt command = new DefaultContractProbeCommand();

        assertNull(command.fetchCommandLayer());
    }

    @Test
    public void testExecuteDelegatesToProcessingWithEmptyInvocation() {
        DefaultContractProbeCommand command = new DefaultContractProbeCommand();

        ProcessingResult<Boolean> result = command.execute();

        assertTrue(result.getSuccess());
        assertEquals(Boolean.TRUE, result.getData());
        // the no-arg bridge dispatches TerminalCommandInvocation.EMPTY
        assertSame(TerminalCommandInvocation.EMPTY, command.lastInvocation);
    }

    @Test
    public void testExecuteNullInvocationDegradesToEmpty() {
        DefaultContractProbeCommand command = new DefaultContractProbeCommand();

        ProcessingResult<Boolean> result = command.execute(null);

        assertTrue(result.getSuccess());
        assertSame(TerminalCommandInvocation.EMPTY, command.lastInvocation);
    }

    @Test
    public void testExecuteNullProcessingResultMapsToError() {
        LxCommandInt command = new LxCommandInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                TerminalCommandInvocation invocation
            ) {
                return null;
            }
        };

        ProcessingResult<Boolean> result = command.execute(
            TerminalCommandInvocation.EMPTY);

        assertFalse(result.getSuccess());
        assertEquals(LogStatus.EXCEPTION, result.getLogStatus());
    }

    @Test
    public void testExecuteThrowableMapsToExceptionResult() {
        LxCommandInt command = new LxCommandInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                TerminalCommandInvocation invocation
            ) {
                throw new IllegalStateException("probe failure");
            }
        };

        ProcessingResult<Boolean> result = command.execute();

        assertFalse(result.getSuccess());
        assertEquals(LogStatus.EXCEPTION, result.getLogStatus());
    }

    // =====================================================================
    // TerminalMetaFlagOutcome / TerminalMetaFlagContext (meta-flag seam)
    // =====================================================================

    @Test
    public void testMetaFlagOutcomeFactoriesAndPayloads() {
        TerminalCommandInvocation patched = invocation(
            "inv-patched", "patched-command", "patched-command --value ***");

        TerminalMetaFlagOutcome continueOutcome =
            TerminalMetaFlagOutcome.continueOutcome(patched);
        assertEquals(TerminalMetaFlagOutcome.Kind.CONTINUE, continueOutcome.fetchKind());
        assertSame(patched, continueOutcome.fetchPatchedInvocation());
        assertNull(continueOutcome.fetchHelpText());
        assertNull(continueOutcome.fetchMessage());

        // null patched invocation = continue with the invocation unchanged
        TerminalMetaFlagOutcome bareContinue =
            TerminalMetaFlagOutcome.continueOutcome(null);
        assertEquals(TerminalMetaFlagOutcome.Kind.CONTINUE, bareContinue.fetchKind());
        assertNull(bareContinue.fetchPatchedInvocation());

        TerminalMetaFlagOutcome showHelp =
            TerminalMetaFlagOutcome.showHelp("rendered help text");
        assertEquals(TerminalMetaFlagOutcome.Kind.SHOW_HELP, showHelp.fetchKind());
        assertEquals("rendered help text", showHelp.fetchHelpText());
        assertNull(showHelp.fetchPatchedInvocation());
        assertNull(showHelp.fetchMessage());

        // null helpText is tolerated — the engine renders the command
        // docs itself
        TerminalMetaFlagOutcome bareHelp = TerminalMetaFlagOutcome.showHelp(null);
        assertEquals(TerminalMetaFlagOutcome.Kind.SHOW_HELP, bareHelp.fetchKind());
        assertNull(bareHelp.fetchHelpText());

        TerminalMetaFlagOutcome reject =
            TerminalMetaFlagOutcome.reject("bad usage");
        assertEquals(TerminalMetaFlagOutcome.Kind.REJECT, reject.fetchKind());
        assertEquals("bad usage", reject.fetchMessage());
        assertNull(reject.fetchPatchedInvocation());
        assertNull(reject.fetchHelpText());
    }

    @Test
    public void testMetaFlagOutcomeNullKindDegradesToReject() {
        TerminalMetaFlagOutcome outcome = new TerminalMetaFlagOutcome(
            null, null, null, null
        );

        assertEquals(TerminalMetaFlagOutcome.Kind.REJECT, outcome.fetchKind());
    }

    @Test
    public void testMetaFlagContextToleratesAbsentServices() {
        // every service is nullable — hermetic flags must degrade through
        // their ProcessingResult rather than throwing
        TerminalMetaFlagContext context = new TerminalMetaFlagContext(
            null, null, null
        );

        assertNull(context.fetchTerminal());
        assertNull(context.fetchOutput());
        assertNull(context.fetchInvocationIdAllocator());
    }

    @Test
    public void testMetaFlagContextCarriesServices() {
        TerminalMetaFlagContext.LineOutputInt output =
            new TerminalMetaFlagContext.LineOutputInt() {
                @Override
                public void writeLine(
                    String line
                ) {
                }
            };
        TerminalMetaFlagContext.InvocationIdAllocatorInt allocator =
            new TerminalMetaFlagContext.InvocationIdAllocatorInt() {
                @Override
                public String fetchNextInvocationId() {
                    return "allocated-id";
                }
            };

        TerminalMetaFlagContext context = new TerminalMetaFlagContext(
            null, output, allocator
        );

        assertSame(output, context.fetchOutput());
        assertSame(allocator, context.fetchInvocationIdAllocator());
        assertEquals("allocated-id",
            context.fetchInvocationIdAllocator().fetchNextInvocationId());
    }

    // =====================================================================
    // HELPERS
    // =====================================================================

    private static TerminalCommandInvocation invocation(
        String invocationId,
        String commandName,
        String maskedSegment
    ) {
        return new TerminalCommandInvocation(
            invocationId,
            commandName,
            null,
            false,
            maskedSegment,
            maskedSegment
        );
    }

    // named probe so fetchCommandDocs()'s default
    // getClass().getSimpleName() is assertable
    private static class DefaultContractProbeCommand implements LxCommandInt {

        private TerminalCommandInvocation lastInvocation;

        @Override
        public ProcessingResult<Boolean> processing(
            TerminalCommandInvocation invocation
        ) {
            this.lastInvocation = invocation;
            return ProcessingResult.success(LogStatus.INFO,
                "Probe command finished.", true);
        }
    }
}
