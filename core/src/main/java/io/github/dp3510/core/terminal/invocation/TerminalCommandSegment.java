package io.github.dp3510.core.terminal.invocation;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

/**
 * Immutable one segment of a parsed {@link TerminalCommandChain}: the
 * {@link TerminalCommandInvocation} to dispatch plus the
 * {@link ChainGate} declaring how it relates to the previous segment's
 * outcome.
 *
 * <p>A {@code null} invocation degrades to
 * {@link TerminalCommandInvocation#EMPTY} and a {@code null} gate to
 * {@link ChainGate#FIRST}; both degradations are logged, never thrown.
 *
 * @since 2.0.0-beta
 */
public final class TerminalCommandSegment {

    // VARIABLES
    private final TerminalCommandInvocation INVOCATION;
    private final ChainGate GATE;

    // CONSTRUCTORS
    public TerminalCommandSegment(
        TerminalCommandInvocation invocation,
        ChainGate gate
    ) {
        this.INVOCATION = invocation != null
            ? invocation
            : TerminalCommandInvocation.EMPTY;
        this.GATE = gate != null
            ? gate
            : ChainGate.FIRST;

        if (invocation == null)
            ProcessingResult.error(LogStatus.ERROR,
                "Terminal command segment invocation is null; using EMPTY.");
        if (gate == null)
            ProcessingResult.error(LogStatus.ERROR,
                "Terminal command segment gate is null; using FIRST.");
    }

    // GETTERS
    public TerminalCommandInvocation fetchInvocation() { return this.INVOCATION; }
    public ChainGate fetchGate() { return this.GATE; }
}
