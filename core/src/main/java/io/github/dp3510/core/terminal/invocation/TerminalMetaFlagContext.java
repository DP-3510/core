package io.github.dp3510.core.terminal.invocation;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.terminal.LxTerminalInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

/**
 * Immutable service bundle handed to
 * {@code LxTerminalMetaFlagInt.apply}: the services a flag may need —
 * command/docs lookup via the {@link LxTerminalInt} terminal facade, an
 * output writer for flag-rendered text, and an invocation-id allocator
 * for flags that synthesize sub-invocations. Keeps flags dumb and
 * testable: they declare what they need through this context instead of
 * reaching into module singletons.
 *
 * <p>Any service may be {@code null} (e.g. hermetic tests that only
 * exercise arg rewriting); flags MUST tolerate absent services and
 * degrade through their returned {@link ProcessingResult} rather than
 * throwing.
 *
 * @since 2.0.0-beta
 */
public final class TerminalMetaFlagContext {

    // INTERFACES
    /**
     * Output seam a meta flag uses to print rendered text (help bodies,
     * rejection reasons). Implementations write to the terminal's current
     * output surface; one call = one logical line.
     */
    public interface LineOutputInt {

        /**
         * @param line the line to print; must not be {@code null}
         */
        public void writeLine(
            String line
        );
    }

    /**
     * Invocation-id allocation seam for flags that synthesize
     * sub-invocations. Ids MUST be unique per dispatch (same rule as the
     * parser's segment ids — they key {@code awaitCommandCompletion}).
     */
    public interface InvocationIdAllocatorInt {

        /**
         * @return a fresh unique invocation id
         */
        public String fetchNextInvocationId();
    }

    // VARIABLES
    private final LxTerminalInt TERMINAL;
    private final LineOutputInt OUTPUT;
    private final InvocationIdAllocatorInt INVOCATION_ID_ALLOCATOR;

    // CONSTRUCTORS
    public TerminalMetaFlagContext(
        LxTerminalInt terminal,
        LineOutputInt output,
        InvocationIdAllocatorInt invocationIdAllocator
    ) {
        this.TERMINAL = terminal;
        this.OUTPUT = output;
        this.INVOCATION_ID_ALLOCATOR = invocationIdAllocator;

        if (terminal == null)
            ProcessingResult.error(LogStatus.WARNING,
                "Terminal meta flag context has no terminal facade; docs lookup unavailable.");
    }

    // GETTERS
    /**
     * @return the terminal facade for command/docs lookup
     *         ({@code fetchCommand(name).fetchCommandDocs()});
     *         {@code null} when absent — flags must tolerate it
     */
    public LxTerminalInt fetchTerminal() { return this.TERMINAL; }

    /**
     * @return the output writer for flag-rendered text; {@code null}
     *         when absent — flags must tolerate it
     */
    public LineOutputInt fetchOutput() { return this.OUTPUT; }

    /**
     * @return the invocation-id allocator for synthesized
     *         sub-invocations; {@code null} when absent — flags must
     *         tolerate it
     */
    public InvocationIdAllocatorInt fetchInvocationIdAllocator() { return this.INVOCATION_ID_ALLOCATOR; }
}
